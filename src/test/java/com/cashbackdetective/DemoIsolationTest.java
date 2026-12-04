package com.cashbackdetective;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Path;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@SpringBootTest(properties = {
        "cashback.automation.worker-enabled=false",
        "spring.datasource.url=${SPRING_DATASOURCE_URL:jdbc:postgresql://127.0.0.1:${POSTGRES_HOST_PORT:5432}/${POSTGRES_DB:cashback_detective}}"
})
@AutoConfigureMockMvc
@ActiveProfiles("synthetic-demo")
@EnabledIfEnvironmentVariable(named = "CASHBACK_RUN_DB_TESTS", matches = "1")
class DemoIsolationTest {
    private static final String SCHEMA = "demo_" + UUID.randomUUID().toString().replace("-", "");
    @TempDir static Path files;
    @Autowired MockMvc mvc;
    @Autowired JdbcClient db;
    @Autowired ObjectMapper json;
    @Autowired ReconciliationAutomation automation;
    @Autowired javax.sql.DataSource dataSource;
    @Autowired org.springframework.boot.autoconfigure.flyway.FlywayMigrationStrategy migrationStrategy;

    @DynamicPropertySource
    static void isolated(DynamicPropertyRegistry registry) {
        registry.add("spring.flyway.default-schema", () -> SCHEMA);
        registry.add("spring.datasource.hikari.schema", () -> SCHEMA);
        registry.add("cashback.data-dir", () -> files.toString());
    }

    @AfterAll
    static void cleanup(@Autowired JdbcClient db,
                        @Autowired @Qualifier("statementScheduler") ThreadPoolTaskScheduler parser,
                        @Autowired @Qualifier("taskScheduler") ThreadPoolTaskScheduler scheduler) throws Exception {
        for (var pool : java.util.List.of(parser, scheduler)) {
            pool.getScheduledThreadPoolExecutor().shutdown();
            assertThat(pool.getScheduledThreadPoolExecutor().awaitTermination(5, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
        }
        db.sql("drop schema " + SCHEMA + " cascade").update();
    }

    record Visit(MockHttpSession session, String header, String token, UUID card) {
        MockHttpServletRequestBuilder authorized(MockHttpServletRequestBuilder builder) {
            return builder.session(session).header(header, token);
        }
    }

    private Visit enter() throws Exception {
        var session = new MockHttpSession();
        var before = read(mvc.perform(get("/api/v1/session").session(session))
                .andExpect(jsonPath("$.syntheticDemo").value(true)).andReturn());
        var card = read(mvc.perform(post("/api/v1/demo/start").session(session)
                .header(before.path("csrfHeader").asText(), before.path("csrfToken").asText()))
                .andExpect(status().isOk()).andReturn()).path("cardId").asText();
        var after = read(mvc.perform(get("/api/v1/session").session(session))
                .andExpect(jsonPath("$.authenticated").value(true)).andReturn());
        return new Visit(session,after.path("csrfHeader").asText(),after.path("csrfToken").asText(),UUID.fromString(card));
    }

    @Test
    void demoMigrationRefusesAnOrdinaryTargetBeforeConnecting() {
        var mockSource = org.mockito.Mockito.mock(javax.sql.DataSource.class);
        var flyway = org.flywaydb.core.Flyway.configure().dataSource(mockSource).defaultSchema("ordinary_qa").load();
        assertThatThrownBy(() -> migrationStrategy.migrate(flyway))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("dedicated demo_ schema");
        org.mockito.Mockito.verifyNoInteractions(mockSource);
    }

    @Test
    void demoMigrationRefusesOrdinaryAccountsInAnOtherwiseValidSchema() {
        UUID id = UUID.randomUUID();
        db.sql("""
                insert into account(id,login,password_hash,curator) values(:id,'synthetic-ordinary-guard','disabled',false)
                """).param("id",id).update();
        try {
            var flyway = org.flywaydb.core.Flyway.configure().dataSource(dataSource).defaultSchema(SCHEMA).load();
            assertThatThrownBy(() -> migrationStrategy.migrate(flyway))
                    .isInstanceOf(IllegalStateException.class).hasMessageContaining("ordinary accounts");
            assertThat(db.sql("select count(*) from account where id=:id")
                    .param("id",id).query(Integer.class).single()).isEqualTo(1);
        } finally {
            db.sql("delete from account where id=:id").param("id",id).update();
        }
    }

    @Test
    void manualReconciliationBudgetDoesNotChangePublishedFindings() throws Exception {
        var visit = enter();
        var reference = februaryRun(visit);
        var path = "/api/v1/cards/{card}/runs";
        var payload = """
                {"periodStart":"2026-02-01","periodEndExclusive":"2026-03-01","asOf":"2026-03-06"}
                """;
        for (int i = 0; i < 12; i++) {
            mvc.perform(visit.authorized(post(path, visit.card())).contentType("application/json").content(payload))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.id").value(reference));
        }
        mvc.perform(visit.authorized(post(path, visit.card())).contentType("application/json").content(payload))
                .andExpect(status().isTooManyRequests()).andExpect(header().string("Retry-After", "60"));
        assertThat(februaryRun(visit)).isEqualTo(reference);
    }

    @Test
    void permitsBundledImportAndRejectsClientIntroducedData() throws Exception {
        var visit = enter();
        byte[] harmless = "fictional,fixture".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        var part = new MockMultipartFile("file", "statement.csv", "text/csv", harmless);
        mvc.perform(visit.authorized(multipart("/api/v1/cards/{id}/statements",visit.card()).file(part)))
                .andExpect(status().isForbidden());
        mvc.perform(visit.authorized(multipart("/api/v1/demo/import").file(part)))
                .andExpect(status().isForbidden());
        mvc.perform(visit.authorized(post("/api/v1/cards")).contentType("application/json")
                .content("{\"productKey\":\"SYNTHETIC\",\"nickname\":\"Supplied fictional input\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(visit.authorized(post("/api/v1/session")).contentType("application/json").content("{}"))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/demo/import").session(visit.session())).andExpect(status().isForbidden());
        var preview = read(mvc.perform(visit.authorized(post("/api/v1/demo/import")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.state").value("PREVIEW"))
                .andExpect(jsonPath("$.rowCount").value(14)).andReturn());
        mvc.perform(visit.authorized(post("/api/v1/demo/confirm")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.id").value(preview.path("id").asText()))
                .andExpect(jsonPath("$.state").value("CONFIRMED"));
        mvc.perform(visit.authorized(post("/api/v1/demo/import")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.id").value(preview.path("id").asText()))
                .andExpect(jsonPath("$.state").value("CONFIRMED"));
        assertThat(db.sql("select count(*) from ledger_transaction where card_id=:card")
                .param("card",UUID.fromString(preview.path("cardId").asText())).query(Integer.class).single()).isEqualTo(14);
        assertThat(java.nio.file.Files.exists(files.resolve("quarantine").resolve(preview.path("id").asText() + ".upload"))).isFalse();
    }

    @Test
    void resetIsIsolatedAndPreservesTheActiveVisitorsSyntheticAudit() throws Exception {
        var a = enter();
        var b = enter();
        mvc.perform(get("/api/v1/cards/{card}", b.card()).session(a.session())).andExpect(status().isNotFound());
        String peerRun = februaryRun(b);
        mvc.perform(get("/api/v1/reports/reconciliation").param("runId",peerRun).session(a.session()))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/reports/reconciliation").param("runId",peerRun))
                .andExpect(status().isUnauthorized());
        var newCard = read(mvc.perform(a.authorized(post("/api/v1/demo/reset")))
                .andExpect(status().isOk()).andReturn()).path("cardId").asText();
        assertThat(newCard).isNotEqualTo(a.card().toString()).isNotEqualTo(b.card().toString());
        mvc.perform(get("/api/v1/cards/{card}", a.card()).session(a.session())).andExpect(status().isNotFound());
        assertThat(februaryRun(b)).isEqualTo(peerRun);
        assertThat(db.sql("""
                select count(*) from audit_event e join credit_card c on c.owner_id=e.owner_id
                where c.id=:card and e.action='SYNTHETIC_DEMO_RESET'
                """).param("card",UUID.fromString(newCard)).query(Long.class).single()).isEqualTo(1);
    }

    @Test
    void bundledResultsAndScheduledRunKeepTheSyntheticShortfall() throws Exception {
        var visit = enter();
        mvc.perform(visit.authorized(put("/api/v1/cards/{id}/schedule",visit.card())).contentType("application/json")
                .content("{\"enabled\":true,\"zoneId\":\"Asia/Kolkata\",\"monthlyDay\":7,\"localTime\":\"09:00\"}"))
                .andExpect(status().isOk());
        db.sql("update reconciliation_schedule set next_run_at='2026-03-07T03:30:00Z' where card_id=:card")
                .param("card",visit.card()).update();
        automation.poll();
        String run = februaryRun(visit);
        assertThat(db.sql("select run_id from reconciliation_execution where card_id=:card and status='SUCCEEDED'")
                .param("card",visit.card()).query(UUID.class).single().toString()).isEqualTo(run);
        var csv = mvc.perform(get("/api/v1/reports/reconciliation").session(visit.session()).param("runId", run))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(csv).contains("Expected cashback,\"INR 1,768.00\"", "Actual credited cashback,INR 0.00",
                "Potential cashback discrepancy,\"INR 1,768.00\"").doesNotContain("Synthetic Harbor Home");
        mvc.perform(get("/api/v1/reports/reconciliation").session(visit.session()).param("runId", run).param("format","PDF"))
                .andExpect(status().isOk()).andExpect(content().contentTypeCompatibleWith("application/pdf"));
    }

    private String februaryRun(Visit visit) throws Exception {
        return read(mvc.perform(get("/api/v1/dashboard").session(visit.session()).param("cardId",visit.card().toString())
                .param("cycle","2026-02-01")).andExpect(status().isOk())
                .andExpect(jsonPath("$.cashback.expectedAmount").value("1768.00"))
                .andExpect(jsonPath("$.cashback.creditedAmount").value("0.00")).andReturn())
                .path("currentRunIds").get(0).asText();
    }

    private JsonNode read(MvcResult response) throws Exception {
        return json.readTree(response.getResponse().getContentAsByteArray());
    }
}
