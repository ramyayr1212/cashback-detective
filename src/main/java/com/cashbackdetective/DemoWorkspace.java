package com.cashbackdetective;

import static com.cashbackdetective.LedgerModels.*;
import static com.cashbackdetective.ReconModels.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Service
@Profile("synthetic-demo")
class DemoWorkspace implements ApplicationRunner {
    private static final LocalDate START = LocalDate.parse("2026-01-01");
    private static final LocalDate END = LocalDate.parse("2026-06-07");
    private static final String FIXTURE_DIGEST = "0".repeat(64);
    private static final String PRACTICE_CARD = "Synthetic import practice";
    private final JdbcClient db;
    private final LedgerRepository ledger;
    private final ReconRepository rules;
    private final ReconciliationService reconciliation;
    private final StatementService statements;
    private final StatementParser parser;
    private final Quarantine quarantine;
    private final ObjectMapper json;
    private final Environment environment;
    private final String migratedSchema;
    private final boolean secureCookie;

    DemoWorkspace(JdbcClient db, LedgerRepository ledger, ReconRepository rules, ReconciliationService reconciliation,
                  StatementService statements, StatementParser parser, Quarantine quarantine, ObjectMapper json,
                  Environment environment, Flyway flyway, @Value("${server.servlet.session.cookie.secure}") boolean secureCookie) {
        this.db = db;
        this.ledger = ledger;
        this.rules = rules;
        this.reconciliation = reconciliation;
        this.statements = statements;
        this.parser = parser;
        this.quarantine = quarantine;
        this.json = json;
        this.environment = environment;
        this.migratedSchema = DemoDatabaseBoundary.schema(flyway.getConfiguration());
        this.secureCookie = secureCookie;
    }

    @Override
    public void run(ApplicationArguments args) {
        requireDemoStorage();
    }

    private void requireDemoStorage() {
        if (!secureCookie || environment.acceptsProfiles(Profiles.of("local"))) {
            throw new IllegalStateException("Synthetic demo requires Secure cookies and cannot run with the local profile");
        }
        String schema = db.sql("select current_schema()").query(String.class).single();
        if (!migratedSchema.equals(schema) || db.sql("""
                select exists(select 1 from account where demo_expires_at is null)
                """).query(Boolean.class).single()) {
            throw new IllegalStateException("Synthetic demo requires a dedicated demo_ schema without ordinary accounts");
        }
    }

    record Start(String login, UUID cardId) {}

    @Transactional
    public Start start() {
        requireDemoStorage();
        // Serialize the capacity check across visitors and application instances.
        db.sql("select true from pg_advisory_xact_lock(63270164)").query(Boolean.class).single();
        if (db.sql("select count(*) from account where demo_expires_at is not null").query(Long.class).single() >= 100) {
            throw new ApiError(HttpStatus.SERVICE_UNAVAILABLE, "DEMO_CAPACITY");
        }
        UUID owner = UUID.randomUUID();
        String login = "demo-" + owner;
        db.sql("""
                insert into account(id,login,password_hash,curator,demo_expires_at)
                values(:id,:login,'disabled',false,now()+interval '2 hours')
                """).param("id", owner).param("login", login).update();
        return new Start(login, seed(owner));
    }

    @Transactional
    public UUID reset(UUID owner) {
        lockDemo(owner);
        cleanCards(owner);
        ledger.audit(owner, owner, "SYNTHETIC_DEMO_RESET");
        return seed(owner);
    }

    @Transactional
    public Statement practice(UUID owner, boolean confirm) {
        lockDemo(owner);
        var card = ledger.cards(owner, null, 10).stream().filter(item -> item.nickname().equals(PRACTICE_CARD))
                .findFirst().orElseGet(() -> ledger.createCard(owner, "SYNTHETIC", PRACTICE_CARD, null));
        var statement = fixture(owner, card.id());
        return confirm ? confirm(owner, statement) : statement;
    }

    private void lockDemo(UUID owner) {
        rules.lockOwner(owner);
        if (!db.sql("select demo_expires_at>now() from account where id=:id and demo_expires_at is not null")
                .param("id", owner).query(Boolean.class).optional().orElse(false)) {
            throw ApiError.missing();
        }
    }

    private void cleanCards(UUID owner) {
        for (var card : ledger.cards(owner, null, 10)) {
            ledger.deleteCard(owner, card.id()).forEach(id -> StatementService.removeAfterCommit(quarantine, id));
        }
    }

    @Scheduled(fixedDelay = 60_000, initialDelay = 60_000)
    @Transactional
    public void expire() {
        var expired = db.sql("""
                select id from account where demo_expires_at<=now() order by demo_expires_at limit 5 for update skip locked
                """).query(UUID.class).list();
        for (UUID owner : expired) {
            cleanCards(owner);
            db.sql("delete from cashback_rule where owner_id=:owner").param("owner", owner).update();
            // The two-hour demo retention policy explicitly includes all synthetic audit records.
            db.sql("delete from audit_event where owner_id=:owner").param("owner", owner).update();
            db.sql("delete from account where id=:owner").param("owner", owner).update();
        }
    }

    private UUID seed(UUID owner) {
        setupRule(owner);
        UUID card = ledger.createCard(owner, "SYNTHETIC", "Harbor · Synthetic demo", null).id();
        confirm(owner, fixture(owner, card));
        var byReference = new HashMap<String, Transaction>();
        for (var tx : ledger.transactions(owner, card, null, null, null, 25)) {
            String ref = tx.entry().issuerReference();
            byReference.put(ref, tx);
            if (tx.entry().kind() != Kind.PURCHASE) {
                continue;
            }
            String merchant = ref.startsWith("DEMO_REFUND") ? "returns" : ref.equals("DEMO_MAR_PART") ? "nova"
                    : ref.equals("DEMO_EXCLUDED") ? "bills" : "harbor";
            String category = merchant.equals("returns") ? "refund-desk" : merchant.equals("bills") ? "bills" : "retail";
            reconciliation.classify(owner, card, tx.id(), tx.revision(), merchant, category, false, "Synthetic fixture classification");
        }
        refund(owner, card, byReference, "FULL", "800.00", "2026-01-25");
        refund(owner, card, byReference, "PARTIAL", "500.00", "2026-02-20");
        refund(owner, card, byReference, "DELAY", "350.00", "2026-02-22");
        var dates = List.of("2026-02-06", "2026-03-06", "2026-04-06", "2026-05-03", "2026-06-06");
        for (int month = 0; month < dates.size(); month++) {
            var start = START.plusMonths(month);
            reconciliation.reconcile(owner, card, start, start.plusMonths(1), LocalDate.parse(dates.get(month)), "demo-" + month);
        }
        UUID unverified = ledger.createCard(owner, "FLIPKART_AXIS", "Unverified policy · Synthetic data", null).id();
        confirm(owner, fixture(owner, unverified));
        reconciliation.reconcile(owner, unverified, START.plusMonths(1), START.plusMonths(2),
                LocalDate.parse(dates.get(1)), "demo-unverified");
        return card;
    }

    private record FixturePolicy(LocalDate effectiveFrom, LocalDate effectiveToExclusive, String source, Policy policy) {}

    private void setupRule(UUID owner) {
        if (!rules.rules(owner, "SYNTHETIC").isEmpty()) {
            return;
        }
        try (var input = new ClassPathResource("synthetic-demo/policy.json").getInputStream()) {
            var policy = json.readValue(input, FixturePolicy.class);
            var rule = reconciliation.createRule(owner, "SYNTHETIC");
            var version = reconciliation.createVersion(owner, rule.id(), policy.effectiveFrom(), policy.effectiveToExclusive(),
                    policy.source(), policy.policy());
            reconciliation.approve(owner, rule.id(), version.id(), "Reviewed fictional demonstration fixture");
        } catch (IOException failure) {
            throw new IllegalStateException("Bundled synthetic policy unavailable", failure);
        }
    }

    private Statement fixture(UUID owner, UUID card) {
        var existing = ledger.byDigest(owner, card, FIXTURE_DIGEST);
        if (existing.isPresent()) {
            return existing.get();
        }
        try (var input = new ClassPathResource("synthetic-demo/statement.csv").getInputStream()) {
            var rows = parser.bundledCsv(input);
            UUID id = UUID.randomUUID();
            ledger.queue(id, owner, card, FIXTURE_DIGEST, Format.CSV, START, END);
            var job = new LedgerRepository.ImportJob(id, owner, card, Format.CSV);
            rows.forEach(row -> ledger.addRow(job, row));
            ledger.importState(id, "PREVIEW", null);
            ledger.audit(owner, id, "SYNTHETIC_IMPORT_PREPARED");
            return ledger.statement(owner, id, false);
        } catch (IOException failure) {
            throw new IllegalStateException("Bundled synthetic statement unavailable", failure);
        }
    }

    private Statement confirm(UUID owner, Statement statement) {
        return statement.state().equals("CONFIRMED") ? statement
                : statements.confirm(owner, statement.id(), statement.revision(), true, List.of());
    }

    private void refund(UUID owner, UUID card, Map<String, Transaction> transactions, String type, String amount, String due) {
        var purchase = transactions.get("DEMO_REFUND_" + type);
        var refund = reconciliation.createRefund(owner, card, purchase.id(), new BigDecimal(amount),
                LocalDate.parse(due), Timing.USER_ENTERED, "Synthetic refund acknowledgment");
        var credit = transactions.get(type.equals("PARTIAL") ? "DEMO_CREDIT_PART" : "DEMO_CREDIT_" + type);
        if (credit != null) {
            reconciliation.link(owner, card, credit.id(), credit.revision(), 0, LinkType.REFUND,
                    refund.id().toString(), "Synthetic refund receipt");
        }
    }
}

@RestController
@Profile("synthetic-demo")
@RequestMapping("/api/v1/demo")
class DemoApi {
    private final DemoWorkspace demo;
    private final WorkspaceAccounts accounts;
    private final LedgerRepository ledger;
    private final RequestBudgets budgets;

    DemoApi(DemoWorkspace demo, WorkspaceAccounts accounts, LedgerRepository ledger, RequestBudgets budgets) {
        this.demo = demo;
        this.accounts = accounts;
        this.ledger = ledger;
        this.budgets = budgets;
    }

    @PostMapping("/start")
    Map<String, UUID> start(Authentication user, HttpServletRequest request, HttpServletResponse response) {
        if (user != null) {
            throw ApiError.conflict("DEMO_ALREADY_STARTED");
        }
        budgets.demo(request.getRemoteAddr());
        var workspace = demo.start();
        accounts.openDemo(workspace.login(), request, response);
        return Map.of("cardId", workspace.cardId());
    }

    @PostMapping("/reset")
    Map<String, UUID> reset(Authentication user) {
        budgets.upload(user.getName());
        return Map.of("cardId", demo.reset(ledger.owner(user.getName())));
    }

    @PostMapping("/import")
    Statement practice(Authentication user) {
        budgets.upload(user.getName());
        return demo.practice(ledger.owner(user.getName()), false);
    }

    @PostMapping("/confirm")
    Statement confirm(Authentication user) {
        budgets.upload(user.getName());
        return demo.practice(ledger.owner(user.getName()), true);
    }
}
