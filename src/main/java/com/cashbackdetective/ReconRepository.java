package com.cashbackdetective;

import static com.cashbackdetective.ReconModels.*;
import static com.cashbackdetective.LedgerModels.Kind;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class ReconRepository {
    private static final String RESULT = """
            select r.id,r.run_id,r.detail,u.card_id,u.period_start,u.period_end,u.as_of
            from reconciliation_result r join reconciliation_run u on u.id=r.run_id
            """;
    private final JdbcClient db;
    private final ObjectMapper json;

    ReconRepository(JdbcClient db, ObjectMapper json) {
        this.db = db;
        this.json = json;
    }

    void lockOwner(UUID owner) {
        db.sql("select id from account where id=:owner for no key update").param("owner", owner)
                .query(UUID.class).optional().orElseThrow(ApiError::missing);
    }

    List<Rule> rules(UUID owner, String product) {
        return db.sql("""
                select id,product_key from cashback_rule where owner_id=:owner
                and (cast(:product as text) is null or product_key=:product) order by product_key
                """).param("owner", owner).param("product", product).query(ReconRepository::rule).list();
    }

    Rule rule(UUID owner, UUID id) {
        return db.sql("select id,product_key from cashback_rule where owner_id=:owner and id=:id")
                .param("owner", owner).param("id", id).query(ReconRepository::rule).optional().orElseThrow(ApiError::missing);
    }

    Rule createRule(UUID owner, String product) {
        UUID id = UUID.randomUUID();
        int inserted = db.sql("""
                insert into cashback_rule(id,owner_id,product_key) values (:id,:owner,:product)
                on conflict(owner_id,product_key) do nothing
                """).param("id", id).param("owner", owner).param("product", product).update();
        if (inserted == 0) {
            throw ApiError.conflict("RULE_ALREADY_EXISTS");
        }
        return new Rule(id, product);
    }

    List<Version> versions(UUID rule) {
        return db.sql("select * from cashback_rule_version where rule_id=:rule order by version_no")
                .param("rule", rule).query(this::version).list();
    }

    Version createVersion(UUID rule, LocalDate start, LocalDate end, String source, Policy policy) {
        UUID id = UUID.randomUUID();
        int version = db.sql("""
                insert into cashback_rule_version(id,rule_id,version_no,effective_from,effective_to,source,policy)
                select :id,:rule,coalesce(max(version_no),0)+1,:start,:end,:source,cast(:policy as jsonb)
                from cashback_rule_version where rule_id=:rule returning version_no
                """).param("id", id).param("rule", rule).param("start", start).param("end", end)
                .param("source", source).param("policy", json(policy)).query(Integer.class).single();
        return new Version(id, rule, version, start, end, source, policy, false, null);
    }

    void approve(UUID id, String note, UUID owner, String product) {
        db.sql("update cashback_rule_version set approved_at=now(),review_note=:note where id=:id")
                .param("note", note).param("id", id).update();
        db.sql("""
                delete from published_reconciliation p using credit_card c
                where p.card_id=c.id and c.owner_id=:owner and c.product_key=:product
                """).param("owner", owner).param("product", product).update();
    }

    List<Fact> facts(UUID card, LocalDate asOf) {
        var found = db.sql("""
                select f.*, e.merchant,e.category,e.excluded,e.evidence
                from ledger_transaction t
                  cross join lateral (select * from transaction_revision r where r.transaction_id=t.id
                    order by r.revision desc limit 1) f
                  left join merchant_evidence e on e.transaction_id=f.transaction_id and e.ledger_revision=f.revision
                where t.card_id=:card and f.posted_on<=:asOf order by f.posted_on,f.transaction_id limit 5001
                """).param("card", card).param("asOf", asOf).query((rs, index) -> {
            UUID id = uuid(rs, "transaction_id");
            int revision = rs.getInt("revision");
            String evidence = rs.getString("evidence");
            Classification classification = evidence == null ? null : new Classification(id, revision,
                    rs.getString("merchant"), rs.getString("category"), rs.getBoolean("excluded"), evidence);
            return new Fact(id, revision, uuid(rs, "source_row_id"), date(rs, "posted_on"),
                    Kind.valueOf(rs.getString("kind")), rs.getBigDecimal("signed_amount"), classification);
        }).list();
        if (found.size() > 5000) {
            throw ApiError.invalid("RECONCILIATION_INPUT_LIMIT");
        }
        return found;
    }

    List<Coverage> coverage(UUID card, LocalDate asOf) {
        return db.sql("""
                select id,start_date,end_exclusive from statement where card_id=:card and state='CONFIRMED'
                  and coverage_complete and start_date<=:asOf order by start_date,id
                """).param("card", card).param("asOf", asOf)
                .query((rs, index) -> new Coverage(uuid(rs, "id"), new Period(date(rs, "start_date"), date(rs, "end_exclusive"))))
                .list();
    }

    void classify(UUID card, Classification item) {
        db.sql("""
                insert into merchant_evidence(card_id,transaction_id,ledger_revision,merchant,category,excluded,evidence)
                values (:card,:id,:revision,:merchant,:category,:excluded,:evidence)
                on conflict(transaction_id,ledger_revision) do update set merchant=excluded.merchant,
                  category=excluded.category,excluded=excluded.excluded,evidence=excluded.evidence
                """).param("card", card).param("id", item.transactionId()).param("revision", item.ledgerRevision())
                .param("merchant", item.merchant()).param("category", item.category()).param("excluded", item.excluded())
                .param("evidence", item.evidence()).update();
        invalidate(card);
    }

    List<Refund> refunds(UUID card) {
        return db.sql("select * from refund_case where card_id=:card order by id")
                .param("card", card).query(ReconRepository::refund).list();
    }

    UUID refundCard(UUID owner, UUID refund) {
        return db.sql("""
                select f.card_id from refund_case f join credit_card c on c.id=f.card_id
                where f.id=:id and c.owner_id=:owner
                """).param("id", refund).param("owner", owner).query(UUID.class).optional().orElseThrow(ApiError::missing);
    }

    Refund refund(UUID card, UUID id) {
        return db.sql("select * from refund_case where id=:id and card_id=:card").param("id", id).param("card", card)
                .query(ReconRepository::refund).optional().orElseThrow(ApiError::missing);
    }

    void saveRefund(UUID card, Refund refund, boolean create) {
        String sql = create ? """
                insert into refund_case(id,card_id,purchase_id,expected_amount,due_on,timing_basis,evidence,revision)
                values(:id,:card,:purchase,:amount,:due,:basis,:evidence,:revision)
                on conflict(purchase_id) do nothing
                """ : """
                update refund_case set expected_amount=:amount,due_on=:due,timing_basis=:basis,evidence=:evidence,
                  revision=:revision where id=:id and card_id=:card
                """;
        int updated = db.sql(sql).param("id", refund.id()).param("card", card).param("purchase", refund.purchaseId())
                .param("amount", refund.expectedAmount()).param("due", refund.dueOn()).param("basis", refund.timingBasis().name())
                .param("evidence", refund.evidence()).param("revision", refund.revision()).update();
        if (updated == 0) {
            throw ApiError.conflict("REFUND_ALREADY_TRACKED");
        }
        invalidate(card);
    }

    List<Link> links(UUID card) {
        return db.sql("select * from review_credit_link where card_id=:card order by credit_id")
                .param("card", card).query(ReconRepository::link).list();
    }

    Optional<Link> link(UUID card, UUID credit) {
        return db.sql("select * from review_credit_link where card_id=:card and credit_id=:id")
                .param("card", card).param("id", credit).query(ReconRepository::link).optional();
    }

    void saveLink(UUID card, Link link) {
        db.sql("""
                insert into review_credit_link(card_id,credit_id,ledger_revision,subject_type,subject_key,decision_revision,reason)
                values (:card,:credit,:ledger,:type,:key,:revision,:reason)
                on conflict(credit_id) do update set ledger_revision=excluded.ledger_revision,
                  subject_type=excluded.subject_type,subject_key=excluded.subject_key,
                  decision_revision=excluded.decision_revision,reason=excluded.reason
                """).param("card", card).param("credit", link.creditId()).param("ledger", link.ledgerRevision())
                .param("type", link.subjectType().name()).param("key", link.subjectKey()).param("revision", link.revision())
                .param("reason", link.reason()).update();
        invalidate(card);
    }

    record Replay(UUID runId, String requestDigest) {}

    Optional<Replay> replay(UUID card, String key) {
        return db.sql("select run_id,request_digest from reconciliation_request where card_id=:card and request_key=:key")
                .param("card", card).param("key", key)
                .query((rs, index) -> new Replay(uuid(rs, "run_id"), rs.getString("request_digest"))).optional();
    }

    Optional<UUID> snapshotId(UUID card, String digest) {
        return db.sql("select id from reconciliation_run where card_id=:card and digest=:digest")
                .param("card", card).param("digest", digest).query(UUID.class).optional();
    }

    void store(UUID owner, UUID card, UUID run, String digest, Snapshot input, List<Finding> findings) {
        db.sql("""
                insert into reconciliation_run(id,owner_id,card_id,period_start,period_end,as_of,digest,manifest)
                values (:id,:owner,:card,:start,:end,:asOf,:digest,cast(:manifest as jsonb))
                """).param("id", run).param("owner", owner).param("card", card).param("start", input.period().start())
                .param("end", input.period().endExclusive()).param("asOf", input.asOf())
                .param("digest", digest).param("manifest", json(input)).update();
        for (var finding : findings) {
            UUID result = UUID.randomUUID();
            db.sql("""
                    insert into reconciliation_result(id,run_id,subject_type,subject_key,status,detail)
                    values (:id,:run,:type,:key,:status,cast(:detail as jsonb))
                    """).param("id", result).param("run", run).param("type", finding.subjectType().name())
                    .param("key", finding.subjectKey()).param("status", finding.status().name())
                    .param("detail", json(finding)).update();
            for (var credit : finding.credits()) {
                db.sql("""
                        insert into credit_allocation(run_id,result_id,credit_id,ledger_revision,credited_amount)
                        values (:run,:result,:credit,:revision,:amount)
                        """).param("run", run).param("result", result).param("credit", credit.transactionId())
                        .param("revision", credit.revision()).param("amount", credit.amount()).update();
            }
        }
    }

    void publish(UUID card, Snapshot input, UUID run, String key, String requestDigest) {
        db.sql("""
                insert into reconciliation_request(card_id,request_key,request_digest,run_id)
                values (:card,:key,:digest,:run)
                """).param("card", card).param("key", key).param("digest", requestDigest).param("run", run).update();
        db.sql("""
                insert into published_reconciliation(card_id,period_start,period_end,run_id)
                values (:card,:start,:end,:run)
                on conflict(card_id,period_start) do update set period_end=excluded.period_end,run_id=excluded.run_id
                where (select as_of from reconciliation_run where id=published_reconciliation.run_id)
                      <= (select as_of from reconciliation_run where id=excluded.run_id)
                """).param("card", card).param("start", input.period().start())
                .param("end", input.period().endExclusive()).param("run", run).update();
    }

    Run run(UUID owner, UUID id) {
        record Base(UUID id, UUID card, Period period, LocalDate asOf) {}
        var base = db.sql("select * from reconciliation_run where owner_id=:owner and id=:id")
                .param("owner", owner).param("id", id).query((rs, index) ->
                        new Base(uuid(rs,"id"), uuid(rs,"card_id"), period(rs), date(rs,"as_of")))
                .optional().orElseThrow(ApiError::missing);
        var counts = new EnumMap<Status, Long>(Status.class);
        db.sql("select status,count(*) as total from reconciliation_result where run_id=:id group by status")
                .param("id", id).query((rs, index) -> Map.entry(Status.valueOf(rs.getString("status")),rs.getLong("total")))
                .list().forEach(entry -> counts.put(entry.getKey(), entry.getValue()));
        return new Run(id, base.card(), base.period(), base.asOf(), "SUCCEEDED", counts);
    }

    List<Result> results(UUID owner, UUID run, Status status, Subject subject, UUID cursor, int size) {
        return db.sql(RESULT + """
                where u.owner_id=:owner and u.id=:run
                  and (cast(:status as text) is null or r.status=:status)
                  and (cast(:subject as text) is null or r.subject_type=:subject)
                  and (cast(:cursor as uuid) is null or r.id>:cursor)
                order by r.id limit :size
                """).param("owner", owner).param("run", run).param("status", status == null ? null : status.name())
                .param("subject", subject == null ? null : subject.name()).param("cursor", cursor).param("size", size)
                .query(this::result).list();
    }

    Result result(UUID owner, UUID id) {
        return db.sql(RESULT + " where u.owner_id=:owner and r.id=:id").param("owner", owner).param("id", id)
                .query(this::result).optional().orElseThrow(ApiError::missing);
    }

    List<Result> published(UUID owner, UUID card, LocalDate cycle, Status status, UUID cursor, int size) {
        return db.sql(RESULT + """
                 join published_reconciliation p on p.run_id=u.id
                 where u.owner_id=:owner and (cast(:card as uuid) is null or u.card_id=:card)
                   and (cast(:cycle as date) is null or u.period_start=:cycle)
                   and (cast(:status as text) is null or r.status=:status)
                   and (cast(:cursor as uuid) is null or r.id>:cursor)
                 order by r.id limit :size
                """).param("owner", owner).param("card", card).param("cycle", cycle)
                .param("status", status == null ? null : status.name()).param("cursor", cursor).param("size", size)
                .query(this::result).list();
    }

    List<UUID> merchantMatches(UUID owner, UUID card, String merchant) {
        return db.sql("""
                with matching_facts as materialized (
                  select u.id as run_id,
                    bool_or((fact->>'postedOn')::date>=u.period_start and (fact->>'postedOn')::date<u.period_end) as cashback,
                    array_agg(fact->>'sourceRowId') as source_rows
                  from published_reconciliation p join reconciliation_run u on u.id=p.run_id
                  cross join lateral jsonb_array_elements(u.manifest->'facts') fact
                  where u.owner_id=:owner and (cast(:card as uuid) is null or u.card_id=:card)
                    and fact->>'kind'='PURCHASE'
                    and strpos(lower(fact->'classification'->>'merchant'),:merchant)>0
                  group by u.id
                )
                select r.id from matching_facts m join reconciliation_result r on r.run_id=m.run_id
                where (r.subject_type='CASHBACK' and m.cashback)
                   or (r.subject_type='REFUND' and r.detail->>'purchaseSourceRowId'=any(m.source_rows))
                order by r.id limit 5001
                """).param("owner", owner).param("card", card).param("merchant", merchant).query(UUID.class).list();
    }

    void assertPublished(UUID run) {
        boolean exists = db.sql("select exists(select 1 from published_reconciliation where run_id=:run)")
                .param("run", run).query(Boolean.class).single();
        if (!exists) {
            throw ApiError.conflict("RECONCILIATION_STALE");
        }
    }

    void invalidate(UUID card) {
        db.sql("delete from published_reconciliation where card_id=:card").param("card", card).update();
    }

    String json(Object value) {
        try {
            return json.writer().with(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS).writeValueAsString(value);
        } catch (JsonProcessingException error) {
            throw new IllegalStateException("Invalid reconciliation representation", error);
        }
    }

    private <T> T read(String value, Class<T> type) {
        try {
            return json.readValue(value, type);
        } catch (JsonProcessingException error) {
            throw new IllegalStateException("Invalid persisted reconciliation representation", error);
        }
    }

    private Version version(ResultSet rs, int index) throws SQLException {
        return new Version(uuid(rs, "id"), uuid(rs, "rule_id"), rs.getInt("version_no"), date(rs, "effective_from"),
                date(rs, "effective_to"), rs.getString("source"), read(rs.getString("policy"), Policy.class),
                rs.getTimestamp("approved_at") != null, rs.getString("review_note"));
    }

    private Result result(ResultSet rs, int index) throws SQLException {
        return new Result(uuid(rs, "id"), uuid(rs, "run_id"), uuid(rs, "card_id"), period(rs), date(rs, "as_of"),
                read(rs.getString("detail"), Finding.class));
    }

    private static Rule rule(ResultSet rs, int index) throws SQLException {
        return new Rule(uuid(rs, "id"), rs.getString("product_key"));
    }

    private static Refund refund(ResultSet rs, int index) throws SQLException {
        return new Refund(uuid(rs, "id"), uuid(rs, "purchase_id"), rs.getBigDecimal("expected_amount"),
                date(rs, "due_on"), Timing.valueOf(rs.getString("timing_basis")), rs.getString("evidence"), rs.getInt("revision"));
    }

    private static Link link(ResultSet rs, int index) throws SQLException {
        return new Link(uuid(rs, "credit_id"), rs.getInt("ledger_revision"), LinkType.valueOf(rs.getString("subject_type")),
                rs.getString("subject_key"), rs.getInt("decision_revision"), rs.getString("reason"));
    }

    private static Period period(ResultSet rs) throws SQLException {
        return new Period(date(rs, "period_start"), date(rs, "period_end"));
    }

    private static UUID uuid(ResultSet rs, String field) throws SQLException { return rs.getObject(field, UUID.class); }
    private static LocalDate date(ResultSet rs, String field) throws SQLException { return rs.getObject(field, LocalDate.class); }
}
