package com.cashbackdetective;

import static com.cashbackdetective.LedgerModels.*;
import java.io.IOException;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

@Service
class StatementService {
    private final LedgerRepository ledger;
    private final Quarantine quarantine;

    StatementService(LedgerRepository ledger, Quarantine quarantine) {
        this.ledger = ledger;
        this.quarantine = quarantine;
    }

    record Upload(Statement statement, boolean created) {}

    @Transactional
    Upload upload(UUID owner, UUID card, MultipartFile file, LocalDate start, LocalDate end) {
        if ((start == null) != (end == null) || (start != null && !start.isBefore(end))) {
            throw ApiError.invalid("INVALID_PERIOD");
        }
        ledger.requireCard(owner, card, true);
        UUID id = UUID.randomUUID();
        var staged = quarantine.stage(id, card, file);
        var existing = ledger.byDigest(owner, card, staged.digest());
        if (existing.isPresent()) {
            quarantine.remove(id);
            return new Upload(existing.get(), false);
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status != STATUS_COMMITTED) {
                    quarantine.remove(id);
                }
            }
        });
        ledger.queue(id, owner, card, staged.digest(), staged.format(), start, end);
        ledger.audit(owner, id, "IMPORT_QUEUED");
        return new Upload(ledger.statement(owner, id, false), true);
    }

    @Transactional
    Statement review(UUID owner, UUID statementId, UUID rowId, int version, Entry entry, boolean exclude) {
        var statement = ledger.statement(owner, statementId, true);
        requirePreview(statement, version);
        ledger.editRow(statementId, rowId, entry, exclude);
        ledger.bump(statementId);
        ledger.audit(owner, statementId, "ROW_REVIEWED");
        return ledger.statement(owner, statementId, false);
    }

    @Transactional
    Statement confirm(UUID owner, UUID id, int version, boolean complete, List<UUID> distinctRows) {
        var preliminary = ledger.statement(owner, id, false);
        ledger.requireCard(owner, preliminary.cardId(), true);
        var statement = ledger.statement(owner, id, true);
        if (statement.state().equals("CONFIRMED")) {
            if (version == statement.revision() - 1 && complete == statement.coverageComplete()) {
                return statement;
            }
            throw ApiError.conflict("ALREADY_CONFIRMED");
        }
        requirePreview(statement, version);
        if (complete && statement.startDate() == null) {
            throw ApiError.invalid("PERIOD_REQUIRED");
        }
        var rows = ledger.rows(owner, id, null, 1000);
        if (distinctRows.stream().anyMatch(rowId -> rows.stream().noneMatch(row -> row.id().equals(rowId)))) {
            throw ApiError.invalid("INVALID_REVIEW_ROWS");
        }
        boolean accepted = false;
        for (var row : rows) {
            if (row.excluded()) {
                if (complete) {
                    throw ApiError.invalid("COVERAGE_HAS_EXCLUSIONS");
                }
                continue;
            }
            var entry = row.entry();
            if (entry == null) {
                throw ApiError.conflict("ROWS_NEED_REVIEW");
            }
            if (statement.startDate() != null && (entry.postedOn().isBefore(statement.startDate()) ||
                    !entry.postedOn().isBefore(statement.endDateExclusive()))) {
                throw ApiError.invalid("ROW_OUTSIDE_PERIOD");
            }
            ledger.link(row.id(), resolve(owner, statement, row, distinctRows.contains(row.id())));
            accepted = true;
        }
        if (!accepted) {
            throw ApiError.invalid("NO_ACCEPTED_ROWS");
        }
        ledger.confirm(id, complete);
        ledger.audit(owner, id, "IMPORT_CONFIRMED");
        return ledger.statement(owner, id, false);
    }

    private UUID resolve(UUID owner, Statement statement, ReviewRow row, boolean markedDistinct) {
        var entry = row.entry();
        if (entry.issuerReference() != null) {
            var known = ledger.byReference(statement.cardId(), entry.issuerReference());
            if (known.isPresent()) {
                if (!known.get().entry().equals(entry)) {
                    throw ApiError.conflict("REFERENCE_CONFLICT");
                }
                return known.get().id();
            }
        }
        if (!markedDistinct && ledger.overlapCandidate(statement.cardId(), entry, statement.id())) {
            throw ApiError.conflict("POSSIBLE_DUPLICATE");
        }
        return ledger.addTransaction(owner, statement.cardId(), row.id(), entry);
    }

    @Transactional
    Transaction amend(UUID owner, UUID id, int revision, Entry entry, String reason) {
        var before = ledger.transaction(owner, id);
        ledger.requireCard(owner, before.cardId(), true);
        var current = ledger.transaction(owner, id).value();
        if (revision != current.revision()) {
            throw ApiError.conflict("STALE_REVISION");
        }
        if (!java.util.Objects.equals(current.entry().issuerReference(), entry.issuerReference())) {
            throw ApiError.invalid("IMMUTABLE_REFERENCE");
        }
        ledger.addRevision(owner, before.cardId(), id, current.sourceRowId(), revision + 1, entry, reason);
        ledger.invalidateReconciliation(before.cardId());
        ledger.audit(owner, id, "TRANSACTION_AMENDED");
        return ledger.transaction(owner, id).value();
    }

    @Transactional
    void discard(UUID owner, UUID id, Runnable reauthenticate) {
        var initial = ledger.statement(owner, id, false);
        ledger.requireCard(owner, initial.cardId(), true);
        var statement = ledger.statement(owner, id, true);
        if (statement.state().equals("CONFIRMED")) {
            reauthenticate.run();
            if (ledger.hasSharedSource(id)) {
                throw ApiError.conflict("SHARED_TRANSACTION_SOURCE");
            }
            ledger.deleteConfirmed(id);
        } else {
            ledger.discard(id);
        }
        ledger.audit(owner, id, "IMPORT_DISCARDED");
        removeAfterCommit(id);
    }

    @Transactional
    void deleteCard(UUID owner, UUID card, Runnable reauthenticate) {
        ledger.requireCard(owner, card, true);
        reauthenticate.run();
        ledger.deleteCard(owner, card).forEach(this::removeAfterCommit);
        ledger.audit(owner, card, "CARD_DELETED");
    }

    static void removeAfterCommit(Quarantine store, UUID id) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override public void afterCommit() { store.remove(id); }
        });
    }

    private void removeAfterCommit(UUID id) { removeAfterCommit(quarantine, id); }

    private static void requirePreview(Statement statement, int revision) {
        if (statement.revision() != revision) {
            throw ApiError.conflict("STALE_REVISION");
        }
        if (!statement.state().equals("PREVIEW")) {
            throw ApiError.conflict("PREVIEW_REQUIRED");
        }
    }
}

@Service
@org.springframework.context.annotation.Profile("!synthetic-demo")
class ImportWorker {
    private final LedgerRepository ledger;
    private final Quarantine quarantine;
    private final StatementParser parser;
    private final org.springframework.jdbc.core.simple.JdbcClient db;

    ImportWorker(LedgerRepository ledger, Quarantine quarantine, StatementParser parser,
                 org.springframework.jdbc.core.simple.JdbcClient db) {
        this.ledger = ledger;
        this.quarantine = quarantine;
        this.parser = parser;
        this.db = db;
    }

    @Scheduled(fixedDelayString = "${cashback.import-delay-ms:750}", scheduler = "statementScheduler")
    @Transactional
    public void poll() {
        ledger.job().ifPresent(this::process);
    }

    private void process(LedgerRepository.ImportJob job) {
        List<ParsedRow> rows;
        try {
            rows = parser.parse(quarantine.path(job.id()), job.format());
        } catch (IOException | RuntimeException failure) {
            ledger.importState(job.id(), "FAILED", "INVALID_OR_UNSUPPORTED_STATEMENT");
            ledger.audit(job.ownerId(), job.id(), "IMPORT_FAILED");
            StatementService.removeAfterCommit(quarantine, job.id());
            return;
        }
        rows.forEach(row -> ledger.addRow(job, row));
        ledger.importState(job.id(), "PREVIEW", null);
        ledger.audit(job.ownerId(), job.id(), "IMPORT_PARSED");
        StatementService.removeAfterCommit(quarantine, job.id());
    }

    @Scheduled(fixedDelay = 300_000, initialDelay = 300_000, scheduler = "statementScheduler")
    @Transactional
    public void expire() {
        for (var id : ledger.expire()) {
            StatementService.removeAfterCommit(quarantine, id);
        }
        quarantine.sweep(id -> db.sql("select exists(select 1 from statement where id=:id and state='QUEUED')")
                .param("id", id).query(Boolean.class).single());
    }
}
