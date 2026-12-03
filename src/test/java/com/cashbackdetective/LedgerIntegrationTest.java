package com.cashbackdetective;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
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
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@SpringBootTest(properties = "cashback.import-delay-ms=50")
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "CASHBACK_RUN_DB_TESTS", matches = "1")
class LedgerIntegrationTest {
    private static final String SCHEMA = "test_" + UUID.randomUUID().toString().replace("-", "");
    @TempDir static Path files;
    @Autowired MockMvc mvc;
    @Autowired JdbcClient db;
    @Autowired ObjectMapper json;
    @Autowired PasswordEncoder passwords;
    private Login alice;
    private Login bob;

    @DynamicPropertySource
    static void testProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.flyway.default-schema", () -> SCHEMA);
        registry.add("spring.datasource.hikari.schema", () -> SCHEMA);
        registry.add("cashback.data-dir", () -> files.toString());
    }

    @AfterAll
    static void cleanup(@Autowired JdbcClient db) {
        db.sql("drop schema if exists " + SCHEMA + " cascade").update();
    }

    @BeforeEach
    void accounts() throws Exception {
        alice = signIn();
        bob = signIn();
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

    @Test
    void ambiguousOverlapRequiresExplicitDistinctDecision() throws Exception {
        String card = card(alice);
        String first = upload(alice, card, "first.csv", "text/csv",
                csv("2026-11-09,,Synthetic Books,100.10,PURCHASE,"), 202);
        int firstRevision = await(alice, first, "PREVIEW").path("revision").intValue();
        mvc.perform(alice.mutation(post("/api/v1/statements/{id}/confirm", first))
                .contentType("application/json").content(json.writeValueAsString(Map.of("revision", firstRevision))))
                .andExpect(status().isOk());
        String second = upload(alice, card, "second.csv", "text/csv", csv(StatementParserTest.ROW), 202);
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

    private Login signIn() throws Exception {
        String login = "test_" + UUID.randomUUID();
        String password = UUID.randomUUID().toString();
        db.sql("insert into account(id,login,password_hash) values (:id,:login,:hash)")
                .param("id", UUID.randomUUID()).param("login", login).param("hash", passwords.encode(password)).update();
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
