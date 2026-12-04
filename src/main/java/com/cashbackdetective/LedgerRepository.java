package com.cashbackdetective;

import static com.cashbackdetective.LedgerModels.*;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class LedgerRepository {
    private static final String STATEMENT = """
            select s.*, (select count(*) from statement_row r where r.statement_id=s.id) as row_count
            from statement s
            """;
    private final JdbcClient db;

    LedgerRepository(JdbcClient db) { this.db = db; }

    UUID owner(String login) {
        return db.sql("select id from account where login=:login").param("login", login)
                .query(UUID.class).optional().orElseThrow(ApiError::missing);
    }

    List<Card> cards(UUID owner, UUID cursor, int size) {
        return db.sql("""
                select * from credit_card where owner_id=:owner
                and (cast(:cursor as uuid) is null or id>:cursor) order by id limit :size
                """).param("owner", owner).param("cursor", cursor).param("size", size)
                .query(LedgerRepository::card).list();
    }

    Card card(UUID owner, UUID id) {
        return db.sql("select * from credit_card where owner_id=:owner and id=:id")
                .param("owner", owner).param("id", id).query(LedgerRepository::card).optional()
                .orElseThrow(ApiError::missing);
    }

    Card createCard(UUID owner, String product, String nickname, String lastFour) {
        UUID id = UUID.randomUUID();
        db.sql("insert into credit_card (id,owner_id,product_key,nickname,last_four) values (:id,:owner,:product,:name,:last)")
                .param("id", id).param("owner", owner).param("product", product).param("name", nickname)
                .param("last", lastFour).update();
        return new Card(id, product, nickname, lastFour, "INR");
    }

    void requireCard(UUID owner, UUID card, boolean lock) {
        db.sql("select id from credit_card where owner_id=:owner and id=:card" + (lock ? " for update" : ""))
                .param("owner", owner).param("card", card).query(UUID.class).optional().orElseThrow(ApiError::missing);
    }

    Optional<Statement> byDigest(UUID owner, UUID card, String digest) {
        return db.sql(STATEMENT + " where s.owner_id=:owner and s.card_id=:card and s.keyed_digest=:digest")
                .param("owner", owner).param("card", card).param("digest", digest)
                .query(LedgerRepository::statement).optional();
    }

    Statement statement(UUID owner, UUID id, boolean lock) {
        return db.sql(STATEMENT + " where s.owner_id=:owner and s.id=:id" + (lock ? " for update of s" : ""))
                .param("owner", owner).param("id", id).query(LedgerRepository::statement).optional()
                .orElseThrow(ApiError::missing);
    }

    List<Statement> statements(UUID owner, UUID card, UUID cursor, int size) {
        return db.sql(STATEMENT + """
                 where s.owner_id=:owner and s.card_id=:card
                 and (cast(:cursor as uuid) is null or s.id > :cursor)
                 order by s.id limit :size
                """).param("owner", owner).param("card", card).param("cursor", cursor).param("size", size)
                .query(LedgerRepository::statement).list();
    }

    void queue(UUID id, UUID owner, UUID card, String digest, Format format, LocalDate start, LocalDate end) {
        db.sql("""
                insert into statement(id,owner_id,card_id,keyed_digest,format,state,start_date,end_exclusive)
                values(:id,:owner,:card,:digest,:format,'QUEUED',:start,:end)
                """).param("id", id).param("owner", owner).param("card", card).param("digest", digest)
                .param("format", format.name()).param("start", start).param("end", end).update();
    }

    record ImportJob(UUID id, UUID ownerId, UUID cardId, Format format) {}

    Optional<ImportJob> job() {
        return db.sql("""
                select id,owner_id,card_id,format from statement where state='QUEUED'
                order by created_at,id limit 1 for update skip locked
                """).query((rs, row) -> new ImportJob(uuid(rs,"id"), uuid(rs,"owner_id"),
                uuid(rs,"card_id"), Format.valueOf(rs.getString("format")))).optional();
    }

    void importState(UUID id, String state, String warning) {
        db.sql("update statement set state=:state, warning=:warning, revision=revision+1 where id=:id")
                .param("state", state).param("warning", warning).param("id", id).update();
    }

    void addRow(ImportJob job, ParsedRow row) {
        entryParams(db.sql("""
                insert into statement_row(id,owner_id,card_id,statement_id,locator,posted_on,purchase_on,
                    description,signed_amount,kind,issuer_reference,warning)
                values(:id,:owner,:card,:statement,:locator,:posted,:purchase,:description,:amount,:kind,:reference,:warning)
                """), row.entry()).param("id", UUID.randomUUID()).param("owner", job.ownerId())
                .param("card", job.cardId()).param("statement", job.id()).param("locator", row.locator())
                .param("warning", row.warning()).update();
    }

    List<ReviewRow> rows(UUID owner, UUID statement, UUID cursor, int size) {
        return db.sql("""
                select * from statement_row where owner_id=:owner and statement_id=:statement
                and (cast(:cursor as uuid) is null or id > :cursor) order by id limit :size
                """).param("owner", owner).param("statement", statement).param("cursor", cursor).param("size", size)
                .query((rs, i) -> new ReviewRow(uuid(rs,"id"), rs.getString("locator"), entry(rs),
                        rs.getString("warning"), rs.getBoolean("excluded"), uuid(rs,"transaction_id"))).list();
    }

    void editRow(UUID statement, UUID row, Entry entry, boolean exclude) {
        int count = entryParams(db.sql("""
                update statement_row set posted_on=:posted,purchase_on=:purchase,description=:description,
                  signed_amount=:amount,kind=:kind,issuer_reference=:reference,warning=null,excluded=:excluded
                where statement_id=:statement and id=:id
                """), entry).param("statement", statement).param("id", row).param("excluded", exclude).update();
        if (count == 0) { throw ApiError.missing(); }
    }

    void bump(UUID statement) {
        db.sql("update statement set revision=revision+1 where id=:id").param("id", statement).update();
    }

    Optional<Transaction> byReference(UUID card, String reference) {
        return db.sql("""
                select t.issuer_reference, r.* from ledger_transaction t
                join transaction_revision r on r.transaction_id=t.id
                where t.card_id=:card and t.issuer_reference=:reference and r.revision=1
                """).param("card", card).param("reference", reference).query(LedgerRepository::transaction).optional();
    }

    boolean overlapCandidate(UUID card, Entry entry, UUID statement) {
        String referencePredicate = entry.issuerReference() == null ? "" : " and issuer_reference is null";
        return db.sql("""
                select exists(select 1 from statement_row where card_id=:card and statement_id<>:statement
                  and transaction_id is not null and posted_on=:posted and signed_amount=:amount
                  and description=:description and kind=:kind
                """ + referencePredicate + ")").param("card", card).param("statement", statement)
                .param("posted", entry.postedOn()).param("amount", entry.signedAmount())
                .param("description", entry.description()).param("kind", entry.kind().name())
                .query(Boolean.class).single();
    }

    UUID addTransaction(UUID owner, UUID card, UUID source, Entry entry) {
        UUID id = UUID.randomUUID();
        db.sql("insert into ledger_transaction(id,owner_id,card_id,issuer_reference) values(:id,:owner,:card,:reference)")
                .param("id", id).param("owner", owner).param("card", card).param("reference", entry.issuerReference()).update();
        addRevision(owner, card, id, source, 1, entry, null);
        return id;
    }

    void addRevision(UUID owner, UUID card, UUID id, UUID source, int version, Entry entry, String reason) {
        db.sql("""
                insert into transaction_revision(transaction_id,revision,owner_id,card_id,source_row_id,posted_on,
                    purchase_on,description,signed_amount,kind,correction_reason)
                values(:id,:revision,:owner,:card,:source,:posted,:purchase,:description,:amount,:kind,:reason)
                """).param("id", id).param("revision", version).param("owner", owner).param("card", card)
                .param("source", source).param("posted", entry.postedOn()).param("purchase", entry.purchaseOn())
                .param("description", entry.description()).param("amount", entry.signedAmount())
                .param("kind", entry.kind().name()).param("reason", reason).update();
    }

    void link(UUID row, UUID transaction) {
        db.sql("update statement_row set transaction_id=:transaction where id=:row")
                .param("transaction", transaction).param("row", row).update();
    }

    void confirm(UUID statement, boolean complete) {
        UUID card = db.sql("""
                update statement set state='CONFIRMED',coverage_complete=:complete,revision=revision+1
                where id=:id returning card_id
                """).param("complete", complete).param("id", statement).query(UUID.class).single();
        invalidateReconciliation(card);
    }

    List<Transaction> transactions(UUID owner, UUID card, UUID cursor, LocalDate from, LocalDate to, int size) {
        return db.sql("""
                select t.issuer_reference, r.* from ledger_transaction t
                cross join lateral (select * from transaction_revision x where x.transaction_id=t.id
                   order by x.revision desc limit 1) r
                where t.owner_id=:owner and t.card_id=:card
                   and (cast(:cursor as uuid) is null or t.id>:cursor)
                   and (cast(:from as date) is null or r.posted_on>=:from)
                   and (cast(:to as date) is null or r.posted_on<:to)
                order by t.id limit :size
                """).param("owner", owner).param("card", card).param("cursor", cursor)
                .param("from", from).param("to", to).param("size", size).query(LedgerRepository::transaction).list();
    }

    record OwnedTransaction(UUID cardId, Transaction value) {}

    OwnedTransaction transaction(UUID owner, UUID id) {
        return db.sql("""
                select t.issuer_reference, r.* from ledger_transaction t
                join transaction_revision r on r.transaction_id=t.id
                where t.owner_id=:owner and t.id=:id order by r.revision desc limit 1
                """).param("owner", owner).param("id", id)
                .query((rs, i) -> new OwnedTransaction(uuid(rs,"card_id"), transaction(rs, i))).optional()
                .orElseThrow(ApiError::missing);
    }

    void discard(UUID id) {
        db.sql("delete from statement where id=:id and state<>'CONFIRMED'").param("id", id).update();
    }

    boolean hasSharedSource(UUID statement) {
        return db.sql("""
                select exists(
                   select 1 from statement_row origin
                   join transaction_revision rev on rev.source_row_id=origin.id
                   join statement_row other on other.transaction_id=rev.transaction_id
                   where origin.statement_id=:statement and other.statement_id<>:statement
                )
                """).param("statement", statement).query(Boolean.class).single();
    }

    void deleteConfirmed(UUID statement) {
        var ids = db.sql("""
                select distinct rev.transaction_id from transaction_revision rev
                join statement_row r on r.id=rev.source_row_id where r.statement_id=:statement
                """).param("statement", statement).query(UUID.class).list();
        UUID card = db.sql("select card_id from statement where id=:id").param("id", statement).query(UUID.class).single();
        db.sql("delete from reconciliation_run where card_id=:card").param("card", card).update();
        db.sql("update statement_row set transaction_id=null where statement_id=:statement")
                .param("statement", statement).update();
        if (!ids.isEmpty()) {
            db.sql("""
                    delete from review_credit_link where card_id=:card and
                      ((subject_type='PURCHASE_ADJUSTMENT' and subject_key in
                         (select id::text from ledger_transaction where id in (:ids)))
                       or (subject_type='REFUND' and subject_key in
                         (select id::text from refund_case where purchase_id in (:ids))))
                    """).param("card", card).param("ids", ids).update();
            db.sql("delete from transaction_revision where transaction_id in (:ids)").param("ids", ids).update();
            db.sql("delete from ledger_transaction where id in (:ids)").param("ids", ids).update();
        }
        db.sql("delete from statement where id=:statement").param("statement", statement).update();
    }

    List<UUID> deleteCard(UUID owner, UUID card) {
        var statements = db.sql("select id from statement where card_id=:card for update")
                .param("card", card).query(UUID.class).list();
        db.sql("delete from reconciliation_run where card_id=:card").param("card", card).update();
        db.sql("update statement_row set transaction_id=null where card_id=:card").param("card", card).update();
        db.sql("delete from transaction_revision where card_id=:card").param("card", card).update();
        db.sql("delete from ledger_transaction where card_id=:card").param("card", card).update();
        db.sql("delete from statement where card_id=:card").param("card", card).update();
        db.sql("delete from credit_card where id=:card and owner_id=:owner")
                .param("card", card).param("owner", owner).update();
        return statements;
    }

    List<UUID> expire() {
        return db.sql("""
                delete from statement where id in (
                  select id from statement where state<>'CONFIRMED' and expires_at<now()
                  limit 25 for update skip locked
                ) returning id
                """).query(UUID.class).list();
    }

    void invalidateReconciliation(UUID card) {
        db.sql("delete from published_reconciliation where card_id=:card").param("card", card).update();
    }

    void audit(UUID owner, UUID subject, String action) {
        db.sql("insert into audit_event(id,owner_id,subject_id,action) values(:id,:owner,:subject,:action)")
                .param("id", UUID.randomUUID()).param("owner", owner).param("subject", subject)
                .param("action", action).update();
    }

    private static JdbcClient.StatementSpec entryParams(JdbcClient.StatementSpec sql, Entry entry) {
        return sql.param("posted", entry == null ? null : entry.postedOn())
                .param("purchase", entry == null ? null : entry.purchaseOn())
                .param("description", entry == null ? null : entry.description())
                .param("amount", entry == null ? null : entry.signedAmount())
                .param("kind", entry == null ? null : entry.kind().name())
                .param("reference", entry == null ? null : entry.issuerReference());
    }

    private static UUID uuid(ResultSet rs, String field) throws SQLException { return rs.getObject(field, UUID.class); }

    private static Card card(ResultSet rs, int line) throws SQLException {
        return new Card(uuid(rs,"id"),rs.getString("product_key"),rs.getString("nickname"),
                rs.getString("last_four"),rs.getString("currency"));
    }

    private static Statement statement(ResultSet rs, int line) throws SQLException {
        return new Statement(uuid(rs,"id"),uuid(rs,"card_id"),rs.getString("format"),rs.getString("state"),
                rs.getString("warning"),rs.getObject("start_date",LocalDate.class),rs.getObject("end_exclusive",LocalDate.class),
                rs.getBoolean("coverage_complete"),rs.getInt("revision"),rs.getLong("row_count"));
    }

    private static Entry entry(ResultSet rs) throws SQLException {
        String kind = rs.getString("kind");
        return kind == null ? null : new Entry(rs.getObject("posted_on",LocalDate.class),
                rs.getObject("purchase_on",LocalDate.class),rs.getString("description"),rs.getBigDecimal("signed_amount"),
                Kind.valueOf(kind),rs.getString("issuer_reference"));
    }

    private static Transaction transaction(ResultSet rs, int i) throws SQLException {
        return new Transaction(uuid(rs,"transaction_id"),rs.getInt("revision"),uuid(rs,"source_row_id"),entry(rs));
    }
}
