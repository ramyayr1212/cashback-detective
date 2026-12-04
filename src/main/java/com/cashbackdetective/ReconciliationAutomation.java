package com.cashbackdetective;

import static com.cashbackdetective.AutomationRepository.*;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.dao.DataAccessException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@Service
class ReconciliationAutomation {
    private static final int MAX_ATTEMPTS = 3;
    private static final Duration RETRY_DELAY = Duration.ofMinutes(15);
    private static final org.slf4j.Logger LOG = LoggerFactory.getLogger(ReconciliationAutomation.class);

    record View(boolean enabled, String zoneId, int monthlyDay, String localTime, Instant nextRunAt,
                Instant nextRetryAt, Execution lastExecution, List<Execution> history) {}

    private final AutomationRepository automation;
    private final LedgerRepository ledger;
    private final ReconRepository runs;
    private final ReconciliationService reconciliation;
    private final TransactionTemplate transaction;
    private final Clock clock;

    ReconciliationAutomation(AutomationRepository automation, LedgerRepository ledger, ReconRepository runs,
                             ReconciliationService reconciliation, PlatformTransactionManager manager, Clock clock) {
        this.automation = automation;
        this.ledger = ledger;
        this.runs = runs;
        this.reconciliation = reconciliation;
        this.transaction = new TransactionTemplate(manager);
        this.clock = clock;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public View view(Target target) {
        ledger.requireCard(target.owner(), target.card(), false);
        return settings(target);
    }

    @Transactional
    public View update(Target target, MonthlySchedule schedule) {
        ledger.requireCard(target.owner(), target.card(), true);
        var current = automation.slot(target);
        if (current.isEmpty() || !schedule.equals(current.get().schedule())) {
            automation.save(target, schedule, schedule.enabled() ? schedule.nextAfter(clock.instant()) : null);
        }
        return settings(target);
    }

    private View settings(Target target) {
        var slot = automation.slot(target).orElseGet(() -> new Slot(MonthlySchedule.DEFAULT, null, null));
        var schedule = slot.schedule();
        var history = automation.history(target);
        return new View(schedule.enabled(), schedule.zoneId(), schedule.monthlyDay(), schedule.localTime().toString(),
                slot.nextRunAt(), slot.retryAt(), history.isEmpty() ? null : history.getFirst(), history);
    }

    void poll() {
        List<Target> due;
        try {
            due = automation.due(clock.instant());
        } catch (DataAccessException failure) {
            LOG.warn("Monthly reconciliation queue temporarily unavailable");
            return;
        }
        for (var target : due) {
            process(target);
        }
    }

    private void process(Target target) {
        try {
            transaction.executeWithoutResult(transactionStatus -> {
                lock(target);
                var slot = automation.slot(target).filter(value -> value.due(clock.instant())).orElse(null);
                if (slot == null) {
                    return;
                }
                var asOf = slot.schedule().dateAt(slot.nextRunAt());
                var cycle = reconciliation.lastClosedCycle(target.owner(), target.card(), asOf);
                int attempt = automation.nextAttempt(target.card(), slot.nextRunAt());
                RunOutcome outcome = outcome(target, cycle, asOf);
                var finished = clock.instant();
                boolean retry = outcome.status() == Status.FAILED && attempt < MAX_ATTEMPTS;
                automation.finish(target, new Execution(slot.nextRunAt(), attempt, finished, cycle.start(),
                        cycle.endExclusive(), asOf, outcome.status(), outcome.errorCode(), outcome.runId()),
                        retry ? slot.nextRunAt() : slot.schedule().following(slot.nextRunAt()),
                        retry ? finished.plus(RETRY_DELAY) : null);
            });
        } catch (RuntimeException failure) {
            // If the database cannot commit the outcome, the slot remains eligible on the next poll.
            LOG.warn("Monthly reconciliation could not commit an attempt; the due slot will be retried");
        }
    }

    private record RunOutcome(Status status, String errorCode, UUID runId) {}

    private RunOutcome outcome(Target target, ReconModels.Period cycle, java.time.LocalDate asOf) {
        try {
            var result = reconciliation.reconcileScheduled(target.owner(), target.card(), cycle, asOf);
            var status = result.counts().containsKey(ReconModels.Status.INSUFFICIENT_INFORMATION)
                    ? Status.INSUFFICIENT_INFORMATION : Status.SUCCEEDED;
            return new RunOutcome(status, null, result.id());
        } catch (RuntimeException failure) {
            String code = failure instanceof ApiError error ? error.code
                    : failure instanceof DataAccessException ? "DATA_UNAVAILABLE" : "RECONCILIATION_FAILED";
            return new RunOutcome(Status.FAILED, code, null);
        }
    }

    private void lock(Target target) {
        runs.lockOwner(target.owner());
        ledger.requireCard(target.owner(), target.card(), true);
    }
}

@Configuration(proxyBeanMethods = false)
class AutomationTime {
    @Bean
    Clock automationClock() {
        return Clock.systemUTC();
    }
}

@Component
@ConditionalOnProperty(name = "cashback.automation.worker-enabled", havingValue = "true", matchIfMissing = true)
class AutomationPoller {
    private final ReconciliationAutomation automation;

    AutomationPoller(ReconciliationAutomation automation) {
        this.automation = automation;
    }

    @Scheduled(fixedDelayString = "${cashback.automation.poll-ms:60000}",
            initialDelayString = "${cashback.automation.initial-delay-ms:10000}")
    public void tick() {
        automation.poll();
    }
}
