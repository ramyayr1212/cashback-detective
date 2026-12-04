package com.cashbackdetective;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.net.CookieManager;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.web.servlet.ServletListenerRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import jakarta.servlet.http.HttpSessionEvent;
import jakarta.servlet.http.HttpSessionListener;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {"cashback.import-delay-ms=50", "cashback.automation.worker-enabled=false", "cashback.limits.login-client=200", "cashback.limits.login-account=100", "cashback.limits.upload=50"})
@Import({LedgerIntegrationTest.ShortSessions.class, LedgerIntegrationTest.ControlledAutomationClock.class})
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "CASHBACK_RUN_DB_TESTS", matches = "1")
class LedgerIntegrationTest {
    private static final String SCHEMA = "test_" + UUID.randomUUID().toString().replace("-", "");
    @TempDir static Path files;
    @LocalServerPort int port;
    @Autowired MockMvc mvc;
    @Autowired JdbcClient db;
    @Autowired ObjectMapper json;
    @Autowired PasswordEncoder passwords;
    @Autowired RequestBudgets requestBudgets;
    @Autowired TestClock automationClock;
    @Autowired ReconciliationAutomation automation;
    @Autowired AutomationRepository automationRepository;
    @Autowired LedgerRepository ledgerRepository;
    @Autowired ReconRepository reconRepository;
    @Autowired ReconciliationService reconciliationService;
    @Autowired org.springframework.transaction.PlatformTransactionManager transactionManager;
    private Login alice;
    private Login bob;

    @DynamicPropertySource
    static void testProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.flyway.default-schema", () -> SCHEMA);
        registry.add("spring.datasource.hikari.schema", () -> SCHEMA);
        registry.add("cashback.data-dir", () -> files.toString());
    }

    @AfterAll
    static void cleanup(@Autowired JdbcClient db,
                        @Autowired @org.springframework.beans.factory.annotation.Qualifier("statementScheduler")
                        org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler scheduler)
            throws InterruptedException {
        var worker = scheduler.getScheduledThreadPoolExecutor();
        worker.shutdown();
        assertThat(worker.awaitTermination(5, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
        db.sql("drop schema if exists " + SCHEMA + " cascade").update();
    }

    @BeforeEach
    void accounts() throws Exception {
        automationClock.at("2026-03-05T00:00:00Z");
        alice = signIn(true);
        bob = signIn(false);
    }

    @Test
    void changingPasswordRequiresCurrentPasswordAndInvalidatesAllExistingSessions() throws Exception {
        String card = card(alice);
        String login = db.sql("select a.login from account a join credit_card c on c.owner_id=a.id where c.id=:id")
                .param("id",UUID.fromString(card)).query(String.class).single();
        var other = new MockHttpSession();
        send(token(other),post("/api/v1/session"),Map.of("login",login,"password",alice.password()),200);
        mvc.perform(get("/api/v1/cards").session(other)).andExpect(status().isOk());
        String replacement = UUID.randomUUID().toString();
        send(alice,put("/api/v1/session/password"),
                Map.of("currentPassword","synthetic incorrect","newPassword",replacement),403);
        mvc.perform(get("/api/v1/cards").session(other)).andExpect(status().isOk());
        long auditsBefore = db.sql("select count(*) from audit_event where action='PASSWORD_CHANGED'").query(Long.class).single();
        send(alice,put("/api/v1/session/password"),
                Map.of("currentPassword",alice.password(),"newPassword",replacement),204);
        assertThat(alice.session().isInvalid()).isTrue();
        mvc.perform(get("/api/v1/cards/{id}",card).session(other)).andExpect(status().isUnauthorized());
        var newSession = new MockHttpSession();
        send(token(newSession),post("/api/v1/session"),Map.of("login",login,"password",alice.password()),401);
        send(token(newSession),post("/api/v1/session"),Map.of("login",login,"password",replacement),200);
        mvc.perform(get("/api/v1/cards/{id}",card).session(newSession)).andExpect(status().isOk());
        assertThat(db.sql("select count(*) from audit_event where action='PASSWORD_CHANGED'").query(Long.class).single())
                .isEqualTo(auditsBefore + 1);
    }

    @Test
    void exhaustedLoginBudgetReturnsSanitizedRetryResponse() throws Exception {
        String login = "synthetic-qa-" + UUID.randomUUID();
        for (int attempt = 0; attempt < 100; attempt++) {
            requestBudgets.login("synthetic-test-client", login);
        }
        var anonymous = token(new MockHttpSession());
        var result = mvc.perform(anonymous.mutation(post("/api/v1/session")).contentType("application/json")
                .content(json.writeValueAsString(Map.of("login",login,"password","synthetic wrong password"))))
                .andExpect(status().isTooManyRequests()).andExpect(header().string("Retry-After", "60"))
                .andExpect(jsonPath("$.code").value("RATE_LIMITED")).andReturn();
        assertThat(result.getResponse().getContentAsString()).doesNotContain(login,"synthetic wrong password");
    }

    @Test
    void appliesUploadBudgetBeforeImportAndRejectsOversizedJson() throws Exception {
        String card = card(alice);
        String login = db.sql("select a.login from account a join credit_card c on c.owner_id=a.id where c.id=:id")
                .param("id",UUID.fromString(card)).query(String.class).single();
        for (int i=0; i<50; i++) {
            requestBudgets.upload(login);
        }
        mvc.perform(alice.mutation(multipart("/api/v1/cards/{id}/statements",card)
                .file(new MockMultipartFile("file","fixture.csv","text/csv",csv(StatementParserTest.ROW)))))
                .andExpect(status().isTooManyRequests()).andExpect(header().string("Retry-After","60"));
        mvc.perform(get("/api/v1/cards/{id}/statements",card).session(alice.session()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(0));
        mvc.perform(alice.mutation(post("/api/v1/cards")).contentType("application/json")
                .content("{\"nickname\":\"" + "x".repeat(65_536) + "\"}"))
                .andExpect(status().isPayloadTooLarge()).andExpect(jsonPath("$.code").value("REQUEST_TOO_LARGE"));
    }

    @Test
    void importsConfirmsAndDeduplicatesAcrossFiles() throws Exception {
        String card = card(alice);
        byte[] first = csv(StatementParserTest.ROW);
        String imported = upload(alice, card, "synthetic.csv", "text/csv", first, 202);
        var statement = await(alice, imported, "PREVIEW");
        mvc.perform(alice.mutation(post("/api/v1/statements/{id}/confirm", imported))
                .contentType("application/json").content(json.writeValueAsString(Map.of(
                        "revision", statement.path("revision").intValue(), "coverageComplete", true))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.coverageComplete").value(true));
        assertThat(upload(alice, card, "copy.csv", "text/csv", first, 200)).isEqualTo(imported);

        String second = upload(alice, card, "overlap.csv", "text/csv",
                csv(StatementParserTest.ROW, "2026-11-11,,Synthetic credit,-5.00,CASHBACK_CREDIT,demo_2"), 202);
        var overlap = await(alice, second, "PREVIEW");
        mvc.perform(alice.mutation(post("/api/v1/statements/{id}/confirm", second))
                .contentType("application/json").content("{\"revision\":" + overlap.path("revision").intValue() + "}"))
                .andExpect(status().isOk());
        mvc.perform(get("/api/v1/cards/{card}/transactions", card).session(alice.session()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(2));
        try (var remaining = Files.list(files.resolve("quarantine"))) {
            assertThat(remaining.noneMatch(path -> path.toString().endsWith(".upload"))).isTrue();
        }
    }

    @Test
    void ownerIsolationCsrfAndUploadValidation() throws Exception {
        String card = card(alice);
        mvc.perform(get("/api/v1/cards/{id}", card).session(bob.session()))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("NOT_FOUND"));
        mvc.perform(get("/api/v1/cards")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/cards").session(alice.session())).andExpect(status().isForbidden());
        mvc.perform(alice.mutation(multipart("/api/v1/cards/{id}/statements", card)
                .file(new MockMultipartFile("file", "fake.pdf", "application/pdf", csv(StatementParserTest.ROW)))))
                .andExpect(status().isUnsupportedMediaType());
        String runs = upload(alice, card, "bad.csv", "text/csv", "bad header".getBytes(StandardCharsets.UTF_8), 202);
        await(alice, runs, "FAILED");
        mvc.perform(alice.mutation(delete("/api/v1/statements/{id}", runs))).andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/statements/{id}", runs).session(alice.session())).andExpect(status().isNotFound());
    }

    @Test
    void reviewRejectsStaleRevisionAndCommitsCorrectedDecimals() throws Exception {
        String card = card(alice);
        String imported = upload(alice, card, "bad-row.csv", "text/csv",
                csv("2026-11-09,,Synthetic Books,99.999,PURCHASE,demo_1"), 202);
        int version = await(alice, imported, "PREVIEW").path("revision").intValue();
        var rows = read(mvc.perform(get("/api/v1/statements/{id}/rows", imported).session(alice.session()))
                .andExpect(status().isOk()).andReturn()).path("items");
        String row = rows.get(0).path("id").asText();
        String correction = """
                {"revision":%d,"entry":{"postedOn":"2026-11-09","description":"Synthetic Books",
                  "signedAmount":"99.99","kind":"PURCHASE","issuerReference":"demo_1"}}
                """.formatted(version);
        mvc.perform(alice.mutation(patch("/api/v1/statements/{id}/rows/{row}", imported, row))
                .contentType("application/json").content(correction)).andExpect(status().isOk());
        mvc.perform(alice.mutation(patch("/api/v1/statements/{id}/rows/{row}", imported, row))
                .contentType("application/json").content(correction)).andExpect(status().isConflict());
        mvc.perform(alice.mutation(post("/api/v1/statements/{id}/confirm", imported))
                .contentType("application/json").content("{\"revision\":" + (version + 1) + "}"))
                .andExpect(status().isOk());
        mvc.perform(get("/api/v1/cards/{card}/transactions", card).session(alice.session()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].entry.signedAmount").value("99.99"));
    }

    @Test
    void confirmedDeletionRequiresReauthenticationAndRemovesLedger() throws Exception {
        String card = card(alice);
        String imported = upload(alice, card, "delete.csv", "text/csv", csv(StatementParserTest.ROW), 202);
        int version = await(alice, imported, "PREVIEW").path("revision").intValue();
        mvc.perform(alice.mutation(post("/api/v1/statements/{id}/confirm", imported))
                .contentType("application/json").content("{\"revision\":" + version + "}"))
                .andExpect(status().isOk());
        mvc.perform(alice.mutation(delete("/api/v1/statements/{id}", imported)))
                .andExpect(status().isForbidden());
        mvc.perform(alice.mutation(delete("/api/v1/statements/{id}", imported)).contentType("application/json")
                .content(json.writeValueAsString(Map.of("password", alice.password()))))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/cards/{card}/transactions", card).session(alice.session()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(0));
        mvc.perform(alice.mutation(delete("/api/v1/cards/{id}", card)).contentType("application/json")
                        .content(json.writeValueAsString(Map.of("password", alice.password()))))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/cards/{id}", card).session(alice.session())).andExpect(status().isNotFound());
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {false, true})
    void ambiguousOverlapRequiresExplicitDistinctDecision(boolean firstHasReference) throws Exception {
        String card = card(alice);
        String withoutReference = "2026-11-09,,Synthetic Books,100.10,PURCHASE,";
        String first = upload(alice, card, "first.csv", "text/csv",
                csv(firstHasReference ? StatementParserTest.ROW : withoutReference), 202);
        int firstRevision = await(alice, first, "PREVIEW").path("revision").intValue();
        mvc.perform(alice.mutation(post("/api/v1/statements/{id}/confirm", first))
                .contentType("application/json").content(json.writeValueAsString(Map.of("revision", firstRevision))))
                .andExpect(status().isOk());
        String second = upload(alice, card, "second.csv", "text/csv",
                csv(firstHasReference ? withoutReference : StatementParserTest.ROW), 202);
        int revision = await(alice, second, "PREVIEW").path("revision").intValue();
        mvc.perform(alice.mutation(post("/api/v1/statements/{id}/confirm", second))
                .contentType("application/json").content(json.writeValueAsString(Map.of("revision", revision))))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("POSSIBLE_DUPLICATE"));
        var rows = read(mvc.perform(get("/api/v1/statements/{id}/rows", second).session(alice.session()))
                .andExpect(status().isOk()).andReturn()).path("items");
        mvc.perform(alice.mutation(post("/api/v1/statements/{id}/confirm", second))
                .contentType("application/json").content(json.writeValueAsString(Map.of(
                        "revision", revision, "distinctRows", java.util.List.of(rows.get(0).path("id").asText())))))
                .andExpect(status().isOk());
        mvc.perform(get("/api/v1/cards/{card}/transactions", card).session(alice.session()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(2));
    }

    @Test
    void referenceConflictRollsBackEarlierRowsInConfirmation() throws Exception {
        String card = card(alice);
        String first = upload(alice, card, "original.csv", "text/csv", csv(StatementParserTest.ROW), 202);
        confirmDemo(alice, first, false);

        String second = upload(alice, card, "rollback.csv", "text/csv",
                csv("2026-11-09,,Synthetic new,25.00,PURCHASE,qa_new\n"
                        + "2026-11-09,,Synthetic other,30.00,PURCHASE,qa_other"), 202);
        int revision = await(alice, second, "PREVIEW").path("revision").intValue();
        var rows = read(mvc.perform(get("/api/v1/statements/{id}/rows", second).session(alice.session()))
                .andExpect(status().isOk()).andReturn()).path("items");
        String firstNewId = rows.get(0).path("id").asText();
        String secondNewId = rows.get(1).path("id").asText();
        var edited = send(alice, patch("/api/v1/statements/{id}/rows/{row}", second, secondNewId),
                Map.of("revision", revision, "entry", Map.of("postedOn", "2026-11-09",
                        "description", "Synthetic conflicting reference", "signedAmount", "101.00",
                        "kind", "PURCHASE", "issuerReference", "demo_1")), 200);
        var failure = send(alice, post("/api/v1/statements/{id}/confirm", second),
                Map.of("revision", edited.path("revision").intValue()), 409);
        assertThat(failure.path("code").asText()).isEqualTo("REFERENCE_CONFLICT");
        mvc.perform(get("/api/v1/cards/{card}/transactions", card).session(alice.session()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(1));
        var preview = await(alice, second, "PREVIEW");
        assertThat(preview.path("revision").asInt()).isEqualTo(edited.path("revision").asInt());
        assertThat(db.sql("select transaction_id is null from statement_row where id=:id")
                .param("id", UUID.fromString(firstNewId)).query(Boolean.class).single()).isTrue();
    }

    @Test
    void reportPreservesUnknownsAndRejectsEmptyRuns() throws Exception {
        String card = send(alice, post("/api/v1/cards"),
                Map.of("productKey","FLIPKART_AXIS","nickname","Synthetic unverified"),201).path("id").asText();
        String run = run(alice,card,"2026-02-01","2026-03-01","2026-03-06","empty-report",202);
        var request = get("/api/v1/reports/reconciliation").param("runId",run).session(alice.session());
        var response = mvc.perform(request).andExpect(status().isOk()).andReturn().getResponse();
        assertThat(response.getContentAsString(StandardCharsets.UTF_8)).contains(
                "Expected cashback,Unknown", "Potential cashback discrepancy,None established",
                "insufficient information", "Issuer terms unverified");
        db.sql("delete from reconciliation_result where run_id=:run")
                .param("run",UUID.fromString(run)).update();
        mvc.perform(request).andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("REPORT_EMPTY"));
    }

    private void assertMerchantSearch(String card, JsonNode february, JsonNode march, String partial, String delayed)
            throws Exception {
        String endpoint = "/api/v1/dashboard/merchant-matches";
        var nova = read(mvc.perform(get(endpoint).param("cardId",card).param("merchant"," NoVa ")
                .session(alice.session())).andExpect(status().isOk()).andReturn());
        assertThat(nova).hasSize(1);
        assertThat(nova.get(0).asText()).isEqualTo(march.path("id").asText());
        var returns = read(mvc.perform(get(endpoint).param("merchant","returns").session(alice.session()))
                .andExpect(status().isOk()).andReturn());
        assertThat(returns).hasSize(5);
        assertThat(returns.toString()).contains(february.path("id").asText());
        String februaryRun = february.path("runId").asText();
        assertThat(returns.toString()).contains(finding(alice,februaryRun,partial).path("id").asText(),
                finding(alice,februaryRun,delayed).path("id").asText());
        mvc.perform(get(endpoint).param("merchant","%").session(alice.session()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
        mvc.perform(get(endpoint).param("merchant","   ").session(alice.session()))
                .andExpect(status().isUnprocessableEntity());
        mvc.perform(get(endpoint).param("merchant","returns").session(bob.session()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
        mvc.perform(get(endpoint).param("cardId",card).param("merchant","returns").session(bob.session()))
                .andExpect(status().isNotFound());
        mvc.perform(get(endpoint).param("merchant","returns")).andExpect(status().isUnauthorized());
        assertFinding(finding(alice,februaryRun,"2026-02-01"),"POTENTIAL_DISCREPANCY","1768.00","0.00","1768.00");
    }

    private void assertReconciliationReports(String february, String april) throws Exception {
        String path = "/api/v1/reports/reconciliation";
        mvc.perform(get(path).param("runId",february).param("format","PDF")).andExpect(status().isUnauthorized());
        mvc.perform(get(path).param("runId",february).param("format","PDF").session(bob.session()))
                .andExpect(status().isNotFound());
        mvc.perform(get(path).param("runId",february).param("format","CSV").session(bob.session()))
                .andExpect(status().isNotFound());
        var csv = mvc.perform(get(path).param("runId",february).session(alice.session()))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control","no-store"))
                .andExpect(header().string("Content-Disposition","attachment; filename=\"cashback-detective-reconciliation.csv\""))
                .andExpect(content().contentTypeCompatibleWith("text/csv")).andReturn().getResponse();
        assertThat(csv.getContentAsString(StandardCharsets.UTF_8)).contains(
                "Ending 4321", "Billing cycle start,2026-02-01", "Actual credited cashback,INR 0.00",
                "Potential cashback discrepancy,\"INR 1,768.00\"", "Expected cashback,\"INR 1,768.00\"",
                "Refund finding", "Expected refunds,INR 850.00", "Actual credited refunds,INR 200.00",
                "Approved synthetic rule - fictional", "Cashback calculation breakdown", "Coverage reference")
                .doesNotContain("DEMO_FEB_SHORT","Fixture nickname",alice.password());
        var pdf = mvc.perform(get(path).param("runId",february).param("format","PDF").session(alice.session()))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control","no-store"))
                .andExpect(header().string("Content-Disposition","attachment; filename=\"cashback-detective-reconciliation.pdf\""))
                .andExpect(content().contentTypeCompatibleWith("application/pdf")).andReturn().getResponse();
        try (var document = org.apache.pdfbox.Loader.loadPDF(pdf.getContentAsByteArray())) {
            assertThat(document.getNumberOfPages()).isEqualTo(3);
            String text = new org.apache.pdfbox.text.PDFTextStripper().getText(document);
            assertThat(text).contains("Ending 4321","INR 1,768.00","Actual credited cashback","INR 0.00",
                    "Refund finding","Cashback calculation breakdown","Approved synthetic rule - fictional")
                    .doesNotContain("DEMO_FEB_SHORT","Fixture nickname",alice.password());
        }
        var pending = mvc.perform(get(path).param("runId",april).session(alice.session()))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(pending).contains("Status,pending", "Potential cashback discrepancy,None established");
    }

    @Test
    void automationStartsDisabledAndSettingsAreOwnerScoped() throws Exception {
        String card = card(alice);
        var original = schedule(alice, card);
        assertThat(original.path("enabled").asBoolean()).isFalse();
        assertThat(original.path("zoneId").asText()).isEqualTo("Asia/Kolkata");
        mvc.perform(get("/api/v1/cards/{card}/schedule",card)).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/cards/{card}/schedule",card).session(bob.session())).andExpect(status().isNotFound());
        mvc.perform(put("/api/v1/cards/{card}/schedule",card).session(alice.session())
                .contentType("application/json").content(json.writeValueAsString(scheduleInput(true))))
                .andExpect(status().isForbidden());
        send(bob,put("/api/v1/cards/{card}/schedule", card),scheduleInput(true),404);
        var invalid = send(alice,put("/api/v1/cards/{card}/schedule",card),
                Map.of("enabled",true,"monthlyDay",6,"zoneId","Invalid/Test","localTime","09:00"),422);
        assertThat(invalid.path("code").asText()).isEqualTo("INVALID_SCHEDULE_ZONE");
        enableSchedule(card);
        send(alice,put("/api/v1/cards/{card}/schedule",card),scheduleInput(false),200);
        automationClock.at("2026-03-07T03:30:00Z");
        automation.poll();
        var disabled = schedule(alice, card);
        assertThat(disabled.path("nextRunAt").isNull()).isTrue();
        assertThat(disabled.path("history").isEmpty()).isTrue();
    }

    @Test
    void failureRollsBackPartialPublicationAndRestartedWorkerRetriesSameSlot() throws Exception {
        String card = card(alice);
        enableSchedule(card);
        UUID cardId = UUID.fromString(card);
        db.sql("alter table reconciliation_request add constraint synthetic_request_failure "
                + "check(card_id <> '" + cardId + "') not valid").update();
        try {
            automationClock.at("2026-03-06T03:31:00Z");
            pollConcurrently();
            var failed = schedule(alice, card);
            assertThat(failed.path("history").size()).isEqualTo(1);
            assertThat(failed.path("lastExecution").path("status").asText()).isEqualTo("FAILED");
            assertThat(failed.path("lastExecution").path("errorCode").asText()).isEqualTo("DATA_UNAVAILABLE");
            assertThat(failed.path("lastExecution").path("runId").isNull()).isTrue();
            assertThat(failed.path("nextRetryAt").asText()).isEqualTo("2026-03-06T03:46:00Z");
            assertThat(db.sql("select count(*) from reconciliation_run where card_id=:card")
                    .param("card",cardId).query(Integer.class).single()).isZero();
            assertThat(db.sql("select count(*) from published_reconciliation where card_id=:card")
                    .param("card",cardId).query(Integer.class).single()).isZero();
        } finally {
            db.sql("alter table reconciliation_request drop constraint synthetic_request_failure").update();
        }

        var restarted = new ReconciliationAutomation(automationRepository, ledgerRepository, reconRepository,
                reconciliationService, transactionManager, automationClock);
        automationClock.at("2026-03-06T03:45:59Z");
        restarted.poll();
        assertThat(schedule(alice, card).path("history").size()).isEqualTo(1);
        automationClock.at("2026-03-08T00:00:00Z");
        restarted.poll();
        restarted.poll();
        var recovered = schedule(alice, card);
        assertThat(recovered.path("history").size()).isEqualTo(2);
        var last = recovered.path("lastExecution");
        assertThat(last.path("attempt").asInt()).isEqualTo(2);
        assertThat(last.path("status").asText()).isEqualTo("INSUFFICIENT_INFORMATION");
        assertThat(last.path("asOf").asText()).isEqualTo("2026-03-06");
        assertThat(recovered.path("nextRunAt").asText()).isEqualTo("2026-04-06T03:30:00Z");
        var finding = finding(alice,last.path("runId").asText(),"2026-02-01");
        assertThat(finding.path("status").asText()).isEqualTo("INSUFFICIENT_INFORMATION");
        assertThat(finding.path("difference").isNull()).isTrue();
        assertThat(finding.path("reasonCodes").toString()).contains("MISSING_EARNING_COVERAGE");
    }

    @Test
    void overlappingManualAndScheduledRunsShareOneSnapshot() throws Exception {
        String card = card(alice);
        enableSchedule(card);
        automationClock.at("2026-03-06T03:30:00Z");
        UUID cardId = UUID.fromString(card);
        UUID ownerId = db.sql("select owner_id from credit_card where id=:card")
                .param("card",cardId).query(UUID.class).single();
        var barrier = new java.util.concurrent.CyclicBarrier(2);
        String manualRun;
        try (var workers = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var scheduled = workers.submit(() -> {
                barrier.await(5,java.util.concurrent.TimeUnit.SECONDS);
                automation.poll();
                return null;
            });
            var manual = workers.submit(() -> {
                barrier.await(5,java.util.concurrent.TimeUnit.SECONDS);
                return reconciliationService.reconcile(ownerId, cardId,
                        java.time.LocalDate.parse("2026-02-01"), java.time.LocalDate.parse("2026-03-01"),
                        java.time.LocalDate.parse("2026-03-06"), "parallel-manual").run().id().toString();
            });
            scheduled.get(10,java.util.concurrent.TimeUnit.SECONDS);
            manualRun = manual.get(10,java.util.concurrent.TimeUnit.SECONDS);
        }
        var history = schedule(alice, card).path("history");
        assertThat(history.size()).isEqualTo(1);
        assertThat(history.get(0).path("runId").asText()).isEqualTo(manualRun);
        assertThat(db.sql("select count(*) from reconciliation_run where card_id=:card")
                .param("card",cardId).query(Integer.class).single()).isEqualTo(1);
    }

    private void pollConcurrently() throws Exception {
        try (var workers = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var first = workers.submit(automation::poll);
            var second = workers.submit(automation::poll);
            first.get(10,java.util.concurrent.TimeUnit.SECONDS);
            second.get(10,java.util.concurrent.TimeUnit.SECONDS);
        }
    }

    private void enableSchedule(String card) throws Exception {
        send(alice,put("/api/v1/cards/{card}/schedule",card),scheduleInput(true),200);
    }

    private static Map<String,Object> scheduleInput(boolean enabled) {
        return Map.of("enabled",enabled,"monthlyDay",6,"zoneId","Asia/Kolkata","localTime","09:00");
    }

    private JsonNode schedule(Login user, String card) throws Exception {
        return read(mvc.perform(get("/api/v1/cards/{card}/schedule",card).session(user.session()))
                .andExpect(status().isOk()).andReturn());
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class ControlledAutomationClock {
        @Bean
        @org.springframework.context.annotation.Primary
        TestClock testAutomationClock() {
            return new TestClock();
        }
    }

    static final class TestClock extends java.time.Clock {
        private volatile Instant instant = Instant.EPOCH;

        void at(String value) {
            instant = Instant.parse(value);
        }

        @Override public java.time.ZoneId getZone() { return java.time.ZoneOffset.UTC; }
        @Override public java.time.Clock withZone(java.time.ZoneId zone) { return java.time.Clock.fixed(instant, zone); }
        @Override public Instant instant() { return instant; }
    }

    private static final Path DEMO = Path.of("fixtures/synthetic/reconciliation");

    @Test
    void syntheticDatasetExercisesCreditAndRefundOutcomesAndComplaint() throws Exception {
        String card = send(alice, post("/api/v1/cards"),
                Map.of("productKey", "SYNTHETIC", "nickname", "=Fixture nickname","lastFour","4321"), 201).path("id").asText();
        configureRule(alice, "SYNTHETIC");
        byte[] statement = Files.readAllBytes(DEMO.resolve("statement.csv"));
        String imported = demoUpload(alice, card, statement, "statement.csv", 202);
        confirmDemo(alice, imported, true);
        assertThat(demoUpload(alice, card, statement, "duplicate.csv", 200)).isEqualTo(imported);
        confirmDemo(alice, demoUpload(alice, card, Files.readAllBytes(DEMO.resolve("overlap.csv")), "overlap.csv", 202), false);

        var transactions = new java.util.HashMap<String, String>();
        read(mvc.perform(get("/api/v1/cards/{id}/transactions", card).session(alice.session()))
                .andExpect(status().isOk()).andReturn()).path("items").forEach(tx ->
                transactions.put(tx.path("entry").path("issuerReference").asText(), tx.path("id").asText()));
        assertThat(transactions).hasSize(14);
        for (var ref : java.util.List.of("DEMO_JAN_MATCH","DEMO_FEB_SHORT","DEMO_MAR_PART","DEMO_EXCLUDED",
                "DEMO_APR_PENDING","DEMO_MAY_CAP","DEMO_REFUND_FULL","DEMO_REFUND_PARTIAL","DEMO_REFUND_DELAY")) {
            String merchant = ref.contains("REFUND") ? "returns" : ref.contains("MAR") ? "nova"
                    : ref.contains("EXCLUDED") ? "bills" : "harbor";
            String category = ref.contains("REFUND") ? "refund-desk" : ref.contains("EXCLUDED") ? "bills" : "retail";
            send(alice, put("/api/v1/cards/{card}/transactions/{id}/classification",card,transactions.get(ref)),
                    Map.of("ledgerRevision",1,"merchant",merchant,"category",category,"evidence","Synthetic fixture"), 200);
        }
        String full = refund(card, transactions.get("DEMO_REFUND_FULL"), "800.00", "2026-01-25");
        String partial = refund(card, transactions.get("DEMO_REFUND_PARTIAL"), "500.00", "2026-02-20");
        String delayed = refund(card, transactions.get("DEMO_REFUND_DELAY"), "350.00", "2026-02-22");
        send(alice, post("/api/v1/cards/{card}/refunds",card), Map.of("purchaseId",transactions.get("DEMO_REFUND_FULL"),
                "expectedAmount","800.00","dueOn","2026-01-25","timingBasis","USER_ENTERED","evidence","Synthetic case"),409);

        String beforeReview = run(alice,card,"2026-02-01","2026-03-01","2026-03-06","before-review",202);
        assertFinding(finding(alice,beforeReview,partial),"INSUFFICIENT_INFORMATION","500.00","0.00",null);
        link(card, transactions.get("DEMO_CREDIT_FULL"), full);
        link(card, transactions.get("DEMO_CREDIT_PART"), partial);
        send(alice,put("/api/v1/cards/{card}/credit-links/{id}",card,transactions.get("DEMO_CREDIT_PART")),
                Map.of("ledgerRevision",1,"revision",0,"subjectType","REFUND","subjectKey",delayed,"reason","Stale decision"),409);

        String january = run(alice,card,"2026-01-01","2026-02-01","2026-02-06","january",202);
        assertFinding(finding(alice,january,"2026-01-01"), "MATCHED","200.00","200.00","0.00");
        assertFinding(finding(alice,january,full), "MATCHED","800.00","800.00","0.00");
        enableSchedule(card);
        automationClock.at("2026-03-06T03:30:00Z");
        pollConcurrently();
        var lastScheduled = schedule(alice, card).path("lastExecution");
        assertThat(lastScheduled.path("status").asText()).isEqualTo("SUCCEEDED");
        assertThat(lastScheduled.path("cycleStart").asText()).isEqualTo("2026-02-01");
        assertThat(lastScheduled.path("scheduledAt").asText()).isEqualTo("2026-03-06T03:30:00Z");
        assertThat(schedule(alice, card).path("history").size()).isEqualTo(1);
        String february = run(alice,card,"2026-02-01","2026-03-01","2026-03-06","february",200);
        assertThat(february).isEqualTo(lastScheduled.path("runId").asText());
        var missing = finding(alice,february,"2026-02-01");
        assertFinding(missing,"POTENTIAL_DISCREPANCY","1768.00","0.00","1768.00");
        assertFinding(finding(alice,february,partial),"POTENTIAL_DISCREPANCY","500.00","200.00","300.00");
        var lateRefund = finding(alice,february,delayed);
        assertFinding(lateRefund,"POTENTIAL_DISCREPANCY","350.00","0.00","350.00");
        assertThat(run(alice,card,"2026-02-01","2026-03-01","2026-03-06","february",200)).isEqualTo(february);
        assertThat(run(alice,card,"2026-02-01","2026-03-01","2026-03-06","february-repeat",200)).isEqualTo(february);
        assertThat(db.sql("select count(*) from reconciliation_result where run_id=:id")
                .param("id",UUID.fromString(february)).query(Integer.class).single()).isEqualTo(3);
        run(alice,card,"2026-02-01","2026-03-01","2026-03-07","february",409);

        String march = run(alice,card,"2026-03-01","2026-04-01","2026-04-06","march",202);
        var partialReward = finding(alice,march,"2026-03-01");
        assertFinding(partialReward,"POTENTIAL_DISCREPANCY","1200.00","600.00","600.00");
        assertThat(partialReward.path("calculations").get(1).path("exclusion").asText()).isEqualTo("POLICY_EXCLUSION");
        String april = run(alice,card,"2026-04-01","2026-05-01","2026-05-03","april",202);
        assertFinding(finding(alice,april,"2026-04-01"),"PENDING","300.00","0.00","300.00");
        String may = run(alice,card,"2026-05-01","2026-06-01","2026-06-06","may",202);
        assertFinding(finding(alice,may,"2026-05-01"),"MATCHED","2000.00","2000.00","0.00");

        assertMerchantSearch(card, missing, partialReward, partial, delayed);
        assertReconciliationReports(february, april);
        mvc.perform(get("/api/v1/reports/reconciliation").session(alice.session()).param("runId",beforeReview))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("RECONCILIATION_STALE"));

        var draft = send(alice,post("/api/v1/complaint-drafts"),
                Map.of("resultIds",java.util.List.of(missing.path("id").asText(),lateRefund.path("id").asText())),200);
        assertThat(draft.path("body").asText()).contains("SYNTHETIC DEMONSTRATION","1768.00","350.00","Cycle-level cashback")
                .doesNotContain("DEMO_FEB_SHORT");
        mvc.perform(get("/api/v1/dashboard").session(alice.session()).param("cardId",card).param("cycle","2026-02-01"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.cashback.expectedAmount").value("1768.00"));
        mvc.perform(get("/api/v1/discrepancies/{id}",missing.path("id").asText()).session(alice.session()))
                .andExpect(status().isOk());
        mvc.perform(get("/api/v1/runs/{id}/results",february).session(bob.session())).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/results/{id}",missing.path("id").asText()).session(bob.session())).andExpect(status().isNotFound());
        send(bob,post("/api/v1/complaint-drafts"),Map.of("resultIds",java.util.List.of(missing.path("id").asText())),404);
        mvc.perform(post("/api/v1/complaint-drafts").session(alice.session())).andExpect(status().isForbidden());

        var updated = send(alice,patch("/api/v1/refunds/{id}",delayed),Map.of("revision",1,"expectedAmount","350.00",
                "timingBasis","UNKNOWN","evidence","Synthetic date withdrawn"),200);
        assertThat(updated.path("revision").intValue()).isEqualTo(2);
        send(alice,post("/api/v1/complaint-drafts"),Map.of("resultIds",java.util.List.of(missing.path("id").asText())),409);
        String updatedRun = run(alice,card,"2026-02-01","2026-03-01","2026-03-06","revised-refund",202);
        assertFinding(finding(alice,updatedRun,delayed),"INSUFFICIENT_INFORMATION","350.00","0.00",null);
        send(alice,delete("/api/v1/cards/{id}",card),Map.of("password",alice.password()),204);
        mvc.perform(get("/api/v1/runs/{id}",february).session(alice.session())).andExpect(status().isNotFound());
    }

    @Test
    void verifiedDatesCuratorAndIssuerApprovalAreEnforced() throws Exception {
        mvc.perform(get("/api/v1/session").session(alice.session()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.canCurate").value(true));
        mvc.perform(get("/api/v1/session").session(bob.session()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.canCurate").value(false));
        send(bob,post("/api/v1/rules"),Map.of("productKey","SYNTHETIC"),403);
        String rule = configureRule(alice,"SYNTHETIC");
        var policy = json.readTree(Files.readString(DEMO.resolve("policy.json")));
        String overlapping = send(alice,post("/api/v1/rules/{id}/versions",rule),policy,201).path("id").asText();
        send(alice,post("/api/v1/rules/{id}/versions/{version}/approval",rule,overlapping),
                Map.of("reviewNote","Synthetic overlap"),409);
        mvc.perform(get("/api/v1/rules/{id}/versions",rule).session(bob.session())).andExpect(status().isNotFound());
        String issuerRule = send(alice,post("/api/v1/rules"),Map.of("productKey","FLIPKART_AXIS"),201).path("id").asText();
        send(alice,post("/api/v1/rules/{id}/versions",issuerRule),policy,422);
        // No issuer terms are encoded. The issuer product has no approved version.
        String card = send(alice,post("/api/v1/cards"),Map.of("productKey","FLIPKART_AXIS","nickname","Synthetic test input"),201)
                .path("id").asText();
        confirmDemo(alice,demoUpload(alice,card,Files.readAllBytes(DEMO.resolve("statement.csv")),"synthetic.csv",202), true);
        String run = run(alice,card,"2026-02-01","2026-03-01","2026-03-06","unknown-issuer",202);
        var result = finding(alice,run,"2026-02-01");
        assertFinding(result,"INSUFFICIENT_INFORMATION",null,"0.00",null);
        assertThat(result.path("ruleVersions").size()).isZero();
        send(alice,post("/api/v1/complaint-drafts"),Map.of("resultIds",java.util.List.of(result.path("id").asText())),422);
    }

    @Test
    void invalidUploadInputsDoNotCreateLedgerEntries() throws Exception {
        String card = card(alice);
        String uploadPath = "/api/v1/cards/{id}/statements";
        mvc.perform(alice.mutation(multipart(uploadPath, card)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));
        mvc.perform(alice.mutation(multipart(uploadPath, card)
                        .file(new MockMultipartFile("file", "empty.csv", "text/csv", new byte[0]))))
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("EMPTY_UPLOAD"));
        mvc.perform(alice.mutation(multipart(uploadPath, card)
                        .file(new MockMultipartFile("file", "fictional.txt", "text/plain", csv(StatementParserTest.ROW)))))
                .andExpect(status().isUnsupportedMediaType()).andExpect(jsonPath("$.code").value("UNSUPPORTED_FORMAT"));

        var headerOnly = StatementParserTest.HEADER.getBytes(StandardCharsets.UTF_8);
        var malformed = (StatementParserTest.HEADER + "\n2026-11-09,,\"unclosed description").getBytes(StandardCharsets.UTF_8);
        for (var file : java.util.List.of(headerOnly, malformed)) {
            String id = upload(alice, card, "broken.csv", "text/csv", file, 202);
            var failed = await(alice, id, "FAILED");
            assertThat(failed.path("warning").asText()).isEqualTo("INVALID_OR_UNSUPPORTED_STATEMENT");
            assertThat(failed.path("rowCount").asInt()).isZero();
            send(alice,post("/api/v1/statements/{id}/confirm",id),Map.of("revision",failed.path("revision").asInt()),409);
        }
        mvc.perform(get("/api/v1/cards/{id}/transactions",card).session(alice.session()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(0));
    }

    @Test
    void repeatedTransactionAndCreditReferencesProduceOneAllocationAndStableDashboard() throws Exception {
        String card = card(alice);
        String rule = send(alice,post("/api/v1/rules"),Map.of("productKey","SYNTHETIC"),201).path("id").asText();
        var versionInput = json.readTree("""
                {"effectiveFrom":"2026-01-01","effectiveToExclusive":"2027-01-01","source":"synthetic:qa-duplicates",
                 "policy":{"cycleDay":1,"settlementDays":3,"rounding":"HALF_UP","minimumAmount":"0.00",
                  "monthlyCap":"1000.00","defaultPercent":"6.25","merchantPercents":{},
                  "eligibleCategories":[],"excludedCategories":[],"excludedMerchants":[]}}
                """);
        String version = send(alice,post("/api/v1/rules/{id}/versions",rule),versionInput,201).path("id").asText();
        send(alice,post("/api/v1/rules/{id}/versions/{version}/approval",rule,version),
                Map.of("reviewNote","Reviewed fictional QA policy"),200);

        String purchase = "2026-03-06,,Synthetic shop,320.00,PURCHASE,QA_PURCHASE";
        String credit = "2026-04-02,,Synthetic cashback,-12.30,CASHBACK_CREDIT,QA_CREDIT";
        var first = csv(purchase, purchase, credit, credit);
        String imported = demoUpload(alice,card,first,"duplicate-lines.csv",202);
        confirmDemo(alice, imported, true);
        assertThat(demoUpload(alice,card,first,"unchanged.csv",200)).isEqualTo(imported);
        confirmDemo(alice,demoUpload(alice,card,csv(credit),"overlap.csv",202),false);
        mvc.perform(get("/api/v1/cards/{id}/transactions",card).session(alice.session()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(2));

        String id = run(alice,card,"2026-03-01","2026-04-01","2026-04-05","qa-duplicates",202);
        assertThat(run(alice,card,"2026-03-01","2026-04-01","2026-04-05","qa-duplicates",200)).isEqualTo(id);
        assertThat(run(alice,card,"2026-03-01","2026-04-01","2026-04-05","qa-retry",200)).isEqualTo(id);
        var actual = finding(alice,id,"2026-03-01");
        // 320.00 × 6.25% = 20.00. One 12.30 credit leaves 7.70.
        assertFinding(actual,"POTENTIAL_DISCREPANCY","20.00","12.30","7.70");
        assertThat(actual.path("calculations").size()).isEqualTo(1);
        assertThat(actual.path("credits").size()).isEqualTo(1);
        assertThat(db.sql("select count(*) from credit_allocation where run_id=:id")
                .param("id",UUID.fromString(id)).query(Integer.class).single()).isEqualTo(1);
        mvc.perform(get("/api/v1/dashboard").session(alice.session()).param("cardId",card).param("cycle","2026-03-01"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.cashback.expectedAmount").value("20.00"))
                .andExpect(jsonPath("$.cashback.creditedAmount").value("12.30"));
    }

    @Test
    void revisedPurchaseWithAnEarlierRefundDeadlineCannotGenerateAnOverdueDraft() throws Exception {
        String card = card(alice);
        String imported = demoUpload(alice,card,
                csv("2026-03-02,,Synthetic purchase,120.00,PURCHASE,QA_REDATE"),"redate.csv",202);
        confirmDemo(alice,imported,true);
        var ledger = read(mvc.perform(get("/api/v1/cards/{id}/transactions",card).session(alice.session()))
                .andExpect(status().isOk()).andReturn()).path("items").get(0);
        String purchase = ledger.path("id").asText();
        String expectation = refund(card,purchase,"80.00","2026-03-10");
        String before = run(alice,card,"2026-03-01","2026-04-01","2026-03-09","qa-before-redate",202);
        assertFinding(finding(alice,before,expectation),"PENDING","80.00","0.00","80.00");

        send(alice,patch("/api/v1/transactions/{id}",purchase),Map.of(
                "revision",1,"reason","Synthetic posted-date correction",
                "entry",Map.of("postedOn","2026-03-12","description","Synthetic purchase","signedAmount","120.00",
                        "kind","PURCHASE","issuerReference","QA_REDATE")),200);
        String revised = run(alice,card,"2026-03-01","2026-04-01","2026-03-20","qa-after-redate",202);
        var invalidated = finding(alice,revised,expectation);
        assertFinding(invalidated,"INSUFFICIENT_INFORMATION","80.00","0.00",null);
        assertThat(invalidated.path("reasonCodes").toString()).contains("PURCHASE_CHANGED_SINCE_REVIEW");
        send(alice,post("/api/v1/complaint-drafts"),
                Map.of("resultIds",java.util.List.of(invalidated.path("id").asText())),422);

        String unaffected = run(alice,card,"2026-04-01","2026-05-01","2026-05-04","qa-unaffected-cycle",202);
        // Recreate the superseded engine's persisted finding in the disposable schema.
        UUID legacyRunId = UUID.fromString(revised);
        db.sql("""
                update reconciliation_result
                set status='POTENTIAL_DISCREPANCY',
                    detail=jsonb_set(jsonb_set(detail,'{status}',to_jsonb('POTENTIAL_DISCREPANCY'::text)),
                                     '{difference}',to_jsonb('80.00'::text))
                where id=:id
                """).param("id", UUID.fromString(invalidated.path("id").asText())).update();
        var migration = new org.springframework.core.io.ClassPathResource(
                "db/migration/V4__withdraw_inconsistent_refund_publications.sql");
        try (var stream = migration.getInputStream()) {
            db.sql(new String(stream.readAllBytes(), StandardCharsets.UTF_8)).update();
        }
        assertThat(db.sql("select run_id from published_reconciliation where card_id=:card")
                .param("card", UUID.fromString(card)).query(UUID.class).list()).containsExactly(UUID.fromString(unaffected));
        assertThat(db.sql("select count(*) from reconciliation_run where id=:id")
                .param("id", legacyRunId).query(Integer.class).single()).isEqualTo(1);
        send(alice,post("/api/v1/complaint-drafts"),
                Map.of("resultIds",java.util.List.of(invalidated.path("id").asText())),409);

        send(alice,patch("/api/v1/refunds/{id}",expectation),Map.of(
                "revision",1,"expectedAmount","80.00","dueOn","2026-03-22","timingBasis","USER_ENTERED",
                "evidence","Synthetic confirmed deadline"),200);
        String reviewed = run(alice,card,"2026-03-01","2026-04-01","2026-03-20","qa-updated-deadline",202);
        assertFinding(finding(alice,reviewed,expectation),"PENDING","80.00","0.00","80.00");
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class ShortSessions {
        @Bean
        ServletListenerRegistrationBean<HttpSessionListener> shortSessionTimeout() {
            return new ServletListenerRegistrationBean<>(new HttpSessionListener() {
                @Override public void sessionCreated(HttpSessionEvent event) {
                    event.getSession().setMaxInactiveInterval(2);
                }
            });
        }
    }

    @Test
    void embeddedServerRotatesSessionsAndRejectsLoggedOutAndExpiredCookies() throws Exception {
        // A quote is literal account data, not part of the SQL query.
        String login = "qa'review-" + UUID.randomUUID();
        String password = UUID.randomUUID().toString();
        String hash = passwords.encode(password);
        assertThat(hash).startsWith("$2a$10$").hasSize(60).isNotEqualTo(password);
        db.sql("insert into account(id,login,password_hash) values (:id,:login,:hash)")
                .param("id",UUID.randomUUID()).param("login",login).param("hash",hash).update();
        String body = json.writeValueAsString(Map.of("login", login, "password", password));
        try (var anonymous = HttpClient.newHttpClient()) {
            var cookies = new CookieManager();
            try (var browser = HttpClient.newBuilder().cookieHandler(cookies).build()) {
                JsonNode token = httpSession(browser);
                String old = sessionCookie(cookies);
                var response = httpAuth(browser, token, body);
                assertThat(response.statusCode()).isEqualTo(200);
                assertThat(response.body()).doesNotContain(password, hash);
                String signedIn = sessionCookie(cookies);
                assertThat(signedIn).isNotEqualTo(old);
                assertThat(cardWithCookie(anonymous, old)).isEqualTo(401);
                assertThat(cardWithCookie(anonymous, signedIn)).isEqualTo(200);

                var fresh = httpSession(browser);
                var logout = httpRequest("/api/v1/session").DELETE()
                        .header(fresh.path("csrfHeader").asText(),fresh.path("csrfToken").asText()).build();
                assertThat(browser.send(logout,HttpResponse.BodyHandlers.discarding()).statusCode()).isEqualTo(204);
                assertThat(cardWithCookie(anonymous, signedIn)).isEqualTo(401);
            }

            var expiringCookies = new CookieManager();
            try (var browser = HttpClient.newBuilder().cookieHandler(expiringCookies).build()) {
                assertThat(httpAuth(browser, httpSession(browser), body).statusCode()).isEqualTo(200);
                String expiring = sessionCookie(expiringCookies);
                assertThat(cardWithCookie(anonymous, expiring)).isEqualTo(200);
                Thread.sleep(2300);
                assertThat(cardWithCookie(anonymous, expiring)).isEqualTo(401);
            }
        }
    }

    @Test
    void malformedFormatsAreRejectedAndOriginalsRemoved() throws Exception {
        String card = card(alice);
        mvc.perform(alice.mutation(multipart("/api/v1/cards/{id}/statements",card)
                        .file(new MockMultipartFile("file","oversized.csv","text/csv",new byte[10_000_001]))))
                .andExpect(status().isPayloadTooLarge()).andExpect(jsonPath("$.code").value("UPLOAD_LIMIT"));
        var specimens = java.util.List.of(
                new MockMultipartFile("file", "fictional.pdf", "application/pdf", "%PDF-1.6\nSynthetic incomplete document".getBytes(StandardCharsets.UTF_8)),
                new MockMultipartFile("file", "fictional.xlsx",
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", new byte[]{80,75,3,4,0}),
                new MockMultipartFile("file", "fictional.csv", "text/csv", "not,a,supported,header".getBytes(StandardCharsets.UTF_8)));
        for (var file : specimens) {
            var queued = read(mvc.perform(alice.mutation(multipart("/api/v1/cards/{id}/statements",card).file(file)))
                    .andExpect(status().isAccepted()).andReturn());
            String id = queued.path("id").asText();
            var failed = await(alice,id,"FAILED");
            assertThat(failed.path("warning").asText()).isEqualTo("INVALID_OR_UNSUPPORTED_STATEMENT");
            assertThat(failed.path("rowCount").asInt()).isZero();
            // Cleanup is an after-commit action, so wait briefly for the generated original only.
            Path original = files.resolve("quarantine").resolve(id+".upload");
            var until = Instant.now().plus(Duration.ofSeconds(2));
            while (Files.exists(original) && Instant.now().isBefore(until)) {
                Thread.sleep(20);
            }
            assertThat(original).doesNotExist();
            mvc.perform(get("/api/v1/statements/{id}",id).session(bob.session())).andExpect(status().isNotFound());
        }
    }

    @Test
    void maskedLedgerAndDraftExcludeRawPrivateFieldsAndOtherAccounts() throws Exception {
        String card = send(alice,post("/api/v1/cards"),Map.of("productKey","SYNTHETIC","nickname","Fictional mask check",
                "lastFour","4321"),201).path("id").asText();
        String rule = configureRule(alice,"SYNTHETIC");
        mvc.perform(get("/api/v1/rules/{id}/versions",rule).session(bob.session())).andExpect(status().isNotFound());
        String raw = "0000\t1111\u00a02222\u20113333";
        String contact = "privacy-probe@example.invalid";
        String imported = demoUpload(alice,card,csv("2026-03-05,,Synthetic " + raw + " " + contact +
                ",1000.00,PURCHASE,QA_PRIVACY"),"privacy-fixture.csv",202);
        int revision = await(alice,imported,"PREVIEW").path("revision").asInt();
        var rows = read(mvc.perform(get("/api/v1/statements/{id}/rows",imported).session(alice.session()))
                .andExpect(status().isOk()).andReturn()).path("items");
        assertThat(rows.get(0).path("entry").path("description").asText()).isEqualTo("Synthetic [masked] [masked]");
        mvc.perform(get("/api/v1/statements/{id}/rows",imported).session(bob.session())).andExpect(status().isNotFound());
        send(alice,post("/api/v1/statements/{id}/confirm",imported),Map.of("revision",revision,"coverageComplete",true),200);
        var ledger = read(mvc.perform(get("/api/v1/cards/{id}/transactions",card).session(alice.session()))
                .andExpect(status().isOk()).andReturn()).path("items").get(0);
        assertThat(ledger.path("entry").path("description").asText()).isEqualTo("Synthetic [masked] [masked]");
        send(alice,put("/api/v1/cards/{card}/transactions/{id}/classification",card,ledger.path("id").asText()),
                Map.of("ledgerRevision",1,"merchant","harbor","category","retail","evidence","Fictional policy evidence"),200);
        String reconciliation = run(alice,card,"2026-03-01","2026-04-01","2026-04-06","privacy-fixture",202);
        var finding = finding(alice,reconciliation,"2026-03-01");
        var draft = send(alice,post("/api/v1/complaint-drafts"),Map.of("resultIds",java.util.List.of(finding.path("id").asText())),200);
        assertThat(draft.path("body").asText()).contains("•••• 4321","INR 100.00");
        assertThat(draft.toString()).doesNotContain(contact,"0000 1111","2222\u20113333","QA_PRIVACY");
        send(bob,post("/api/v1/complaint-drafts"),Map.of("resultIds",java.util.List.of(finding.path("id").asText())),404);
        send(bob,delete("/api/v1/cards/{id}",card),Map.of("password",bob.password()),404);
        send(alice,delete("/api/v1/cards/{id}",card),Map.of("password","invalid-fictional-password"),403);
        send(alice,delete("/api/v1/cards/{id}",card),Map.of("password",alice.password()),204);
        mvc.perform(get("/api/v1/runs/{id}",reconciliation).session(alice.session())).andExpect(status().isNotFound());
    }

    @Test
    void errorResponsesDoNotEchoSensitiveInputOrDiagnostics() throws Exception {
        String marker = "FICTIONAL-PRIVATE-INPUT";
        var response = mvc.perform(alice.mutation(post("/api/v1/cards")).contentType("application/json")
                        .content("{\"productKey\":\"SYNTHETIC\",\"nickname\":\"" + marker))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"))
                .andExpect(jsonPath("$.requestId").isString()).andReturn();
        assertThat(response.getResponse().getContentAsString()).doesNotContain(marker,"stackTrace","JsonParseException");
    }

    private JsonNode httpSession(HttpClient browser) throws Exception {
        var response = browser.send(httpRequest("/api/v1/session").GET().build(),HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).isEqualTo(200);
        return json.readTree(response.body());
    }

    private HttpResponse<String> httpAuth(HttpClient browser, JsonNode token, String body) throws Exception {
        var login = httpRequest("/api/v1/session").header("Content-Type","application/json")
                .header(token.path("csrfHeader").asText(),token.path("csrfToken").asText())
                .POST(HttpRequest.BodyPublishers.ofString(body)).build();
        return browser.send(login,HttpResponse.BodyHandlers.ofString());
    }

    private int cardWithCookie(HttpClient client, String cookie) throws Exception {
        return client.send(httpRequest("/api/v1/cards").header("Cookie","JSESSIONID="+cookie).GET().build(),
                HttpResponse.BodyHandlers.discarding()).statusCode();
    }

    private HttpRequest.Builder httpRequest(String path) {
        return HttpRequest.newBuilder(URI.create("http://127.0.0.1:"+port+path)).timeout(Duration.ofSeconds(4));
    }

    private static String sessionCookie(CookieManager cookies) {
        return cookies.getCookieStore().getCookies().stream().filter(cookie -> cookie.getName().equals("JSESSIONID"))
                .findFirst().orElseThrow().getValue();
    }

    private String configureRule(Login login, String product) throws Exception {
        String rule = send(login,post("/api/v1/rules"),Map.of("productKey",product),201).path("id").asText();
        var input = json.readTree(Files.readString(DEMO.resolve("policy.json")));
        String version = send(login,post("/api/v1/rules/{id}/versions",rule),input,201).path("id").asText();
        send(login,post("/api/v1/rules/{id}/versions/{version}/approval",rule,version),
                Map.of("reviewNote","Reviewed fictional fixture"),200);
        return rule;
    }

    private String demoUpload(Login login,String card,byte[] input,String name,int code) throws Exception {
        return read(mvc.perform(login.mutation(multipart("/api/v1/cards/{id}/statements",card)
                        .file(new MockMultipartFile("file",name,"text/csv",input))
                        .param("startDate","2026-01-01").param("endDateExclusive","2026-06-07")))
                .andExpect(status().is(code)).andReturn()).path("id").asText();
    }

    private void confirmDemo(Login login,String statement,boolean coverage) throws Exception {
        int revision = await(login,statement,"PREVIEW").path("revision").asInt();
        send(login,post("/api/v1/statements/{id}/confirm",statement),Map.of("revision",revision,"coverageComplete",coverage),200);
    }

    private String refund(String card,String purchase,String amount,String date) throws Exception {
        return send(alice,post("/api/v1/cards/{card}/refunds",card),Map.of("purchaseId",purchase,"expectedAmount",amount,
                "dueOn",date,"timingBasis","USER_ENTERED","evidence","Synthetic return acknowledgement"),201).path("id").asText();
    }

    private void link(String card,String credit,String refund) throws Exception {
        send(alice,put("/api/v1/cards/{card}/credit-links/{id}",card,credit),
                Map.of("ledgerRevision",1,"revision",0,"subjectType","REFUND","subjectKey",refund,"reason","Synthetic receipt"),200);
    }

    private String run(Login login,String card,String start,String end,String asOf,String key,int code) throws Exception {
        return send(login,post("/api/v1/cards/{card}/runs",card).header("Idempotency-Key",key),
                Map.of("periodStart",start,"periodEndExclusive",end,"asOf",asOf),code).path("id").asText();
    }

    private JsonNode finding(Login login,String run,String key) throws Exception {
        var response = read(mvc.perform(get("/api/v1/runs/{id}/results",run).session(login.session()))
                .andExpect(status().isOk()).andReturn()).path("items");
        for (var item : response) {
            if (item.path("subjectKey").asText().equals(key)) {
                return item;
            }
        }
        throw new AssertionError("Missing result for requested subject");
    }

    private JsonNode send(Login login,MockHttpServletRequestBuilder request,Object body,int code) throws Exception {
        var result = mvc.perform(login.mutation(request).contentType("application/json").content(json.writeValueAsString(body)))
                .andExpect(status().is(code)).andReturn();
        return code == 204 ? json.nullNode() : read(result);
    }

    private static void assertFinding(JsonNode finding,String status,String expected,String credited,String difference) {
        assertThat(finding.path("status").asText()).isEqualTo(status);
        assertThat(finding.path("expectedAmount").asText(null)).isEqualTo(expected);
        assertThat(finding.path("creditedAmount").asText()).isEqualTo(credited);
        assertThat(finding.path("difference").asText(null)).isEqualTo(difference);
    }

    private Login signIn(boolean curator) throws Exception {
        String login = "test_" + UUID.randomUUID();
        String password = UUID.randomUUID().toString();
        db.sql("insert into account(id,login,password_hash,curator) values (:id,:login,:hash,:curator)")
                .param("id", UUID.randomUUID()).param("login", login).param("hash", passwords.encode(password)).param("curator", curator).update();
        var session = new MockHttpSession();
        var anonymous = token(session);
        mvc.perform(anonymous.mutation(post("/api/v1/session")).contentType("application/json")
                .content(json.writeValueAsString(Map.of("login", login, "password", password))))
                .andExpect(status().isOk());
        var authenticated = token(session);
        return new Login(session, authenticated.header(), authenticated.token(), password);
    }

    private Login token(MockHttpSession session) throws Exception {
        var response = read(mvc.perform(get("/api/v1/session").session(session)).andExpect(status().isOk()).andReturn());
        return new Login(session, response.path("csrfHeader").asText(), response.path("csrfToken").asText(), null);
    }

    private String card(Login login) throws Exception {
        return read(mvc.perform(login.mutation(post("/api/v1/cards")).contentType("application/json")
                        .content("{\"productKey\":\"SYNTHETIC\",\"nickname\":\"Demo card\"}"))
                .andExpect(status().isCreated()).andReturn()).path("id").asText();
    }

    private String upload(Login login, String card, String name, String type, byte[] bytes, int code) throws Exception {
        return read(mvc.perform(login.mutation(multipart("/api/v1/cards/{id}/statements", card)
                .file(new MockMultipartFile("file", name, type, bytes))
                .param("startDate", "2026-11-01").param("endDateExclusive", "2026-12-01")))
                .andExpect(status().is(code)).andReturn()).path("id").asText();
    }

    private JsonNode await(Login login, String id, String state) throws Exception {
        var deadline = Instant.now().plus(Duration.ofSeconds(8));
        do {
            var statement = read(mvc.perform(get("/api/v1/statements/{id}", id).session(login.session()))
                    .andExpect(status().isOk()).andReturn());
            if (statement.path("state").asText().equals(state)) {
                return statement;
            }
            Thread.sleep(40);
        } while (Instant.now().isBefore(deadline));
        throw new AssertionError("Import did not reach " + state);
    }

    private JsonNode read(MvcResult result) throws Exception {
        return json.readTree(result.getResponse().getContentAsByteArray());
    }

    private static byte[] csv(String... rows) {
        return (StatementParserTest.HEADER + "\n" + String.join("\n", rows) + "\n").getBytes(StandardCharsets.UTF_8);
    }

    private record Login(MockHttpSession session, String header, String token, String password) {
        MockHttpServletRequestBuilder mutation(MockHttpServletRequestBuilder request) {
            return request.session(session).header(header, token);
        }
    }
}
