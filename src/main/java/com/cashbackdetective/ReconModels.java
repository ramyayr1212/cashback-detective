package com.cashbackdetective;

import com.fasterxml.jackson.annotation.JsonFormat;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import static com.cashbackdetective.LedgerModels.Kind;

final class ReconModels {
    private ReconModels() {}

    enum Status { MATCHED, PENDING, POTENTIAL_DISCREPANCY, INSUFFICIENT_INFORMATION }
    enum Subject { CASHBACK, REFUND }
    enum LinkType { CASHBACK, REFUND, PURCHASE_ADJUSTMENT, EXCLUDED }
    enum Timing { DOCUMENTED, USER_ENTERED, UNKNOWN }

    record Period(LocalDate start, LocalDate endExclusive) {
        boolean contains(LocalDate date) {
            return !date.isBefore(start) && date.isBefore(endExclusive);
        }
        boolean intersects(LocalDate from, LocalDate to) {
            return start.isBefore(to) && from.isBefore(endExclusive);
        }
    }

    record Policy(int cycleDay, int settlementDays, RoundingMode rounding,
                  @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal minimumAmount,
                  @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal monthlyCap,
                  @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal defaultPercent,
                  Map<String, BigDecimal> merchantPercents, List<String> eligibleCategories,
                  List<String> excludedCategories, List<String> excludedMerchants) {}

    record Rule(UUID id, String productKey) {}
    record Version(UUID id, UUID ruleId, int version, LocalDate effectiveFrom, LocalDate effectiveToExclusive,
                   String source, Policy policy, boolean approved, String reviewNote) {
        boolean applies(LocalDate date) {
            return approved && !date.isBefore(effectiveFrom) && date.isBefore(effectiveToExclusive);
        }
    }

    record Classification(UUID transactionId, int ledgerRevision, String merchant, String category,
                          boolean excluded, String evidence) {}

    record Fact(UUID id, int revision, UUID sourceRowId, LocalDate postedOn, Kind kind,
                @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal amount, Classification classification) {}

    record Coverage(UUID statementId, Period period) {}
    record Refund(UUID id, UUID purchaseId, @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal expectedAmount,
                  LocalDate dueOn, Timing timingBasis, String evidence, int revision) {}
    record Link(UUID creditId, int ledgerRevision, LinkType subjectType, String subjectKey, int revision,
                String reason) {}
    record Snapshot(String engine, Period period, LocalDate asOf, String productKey,
                    List<Version> policies, List<Coverage> coverage, List<Fact> facts,
                    List<Refund> refunds, List<Link> links) {}

    record Credit(UUID transactionId, int revision, UUID sourceRowId, LocalDate postedOn,
                  @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal amount) {
        static Credit from(Fact fact) {
            return new Credit(fact.id(), fact.revision(), fact.sourceRowId(), fact.postedOn(), fact.amount().abs());
        }
    }

    record Line(UUID transactionId, int revision, UUID sourceRowId, LocalDate postedOn, UUID ruleVersionId,
                String ruleSource, String exclusion,
                @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal originalAmount,
                @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal adjustmentAmount,
                @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal eligibleAmount,
                @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal percent,
                @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal rawCashback,
                @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal roundedCashback,
                @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal monthlyCap,
                @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal capRemainingBefore,
                @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal expectedCashback,
                List<Credit> adjustments) {}

    record Finding(Subject subjectType, String subjectKey, Status status, List<String> reasonCodes,
                   LocalDate windowStart, LocalDate deadline, String currency,
                   @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal expectedAmount,
                   @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal creditedAmount,
                   @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal difference,
                   List<Line> calculations, List<Credit> credits, List<Credit> reviewCandidates,
                   List<UUID> coverageStatementIds, List<Version> ruleVersions, Refund refund,
                   UUID purchaseSourceRowId, LocalDate purchasePostedOn) {}

    record Result(UUID id, UUID runId, UUID cardId, Period cycle, LocalDate asOf,
                  @com.fasterxml.jackson.annotation.JsonUnwrapped Finding finding) {}

    record Run(UUID id, UUID cardId, Period cycle, LocalDate asOf, String state,
               Map<Status, Long> counts) {}
}
