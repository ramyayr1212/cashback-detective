package com.cashbackdetective;

import static com.cashbackdetective.ReconModels.*;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class ComplaintService {
    record Evidence(UUID resultId, UUID runId, Subject subjectType, List<UUID> statementIds,
                    List<UUID> purchaseRows, List<Credit> confirmedCredits) {}
    record Draft(String subject, String body, List<Evidence> evidence) {}

    private final ReconRepository reconciliation;
    private final LedgerRepository ledger;

    ComplaintService(ReconRepository reconciliation, LedgerRepository ledger) {
        this.reconciliation = reconciliation;
        this.ledger = ledger;
    }

    @Transactional
    Draft draft(UUID owner, List<UUID> ids) {
        var selected = ids.stream().distinct().map(id -> reconciliation.result(owner, id)).toList();
        var first = selected.getFirst();
        var card = ledger.card(owner, first.cardId());
        ledger.requireCard(owner, card.id(), true);
        var text = new StringBuilder("Hello,\n\nPlease review the following statement observations. ");
        if (card.productKey().equals("SYNTHETIC")) {
            text.insert(0, "[SYNTHETIC DEMONSTRATION — user review only]\n\n");
        }
        text.append("Card reference: ").append(card.lastFour() == null ? "masked card" : "•••• " + card.lastFour())
                .append(". Please confirm the applicable terms and posting dates.\n");
        var evidence = new ArrayList<Evidence>();
        for (var result : selected) {
            if (!result.cardId().equals(card.id())) {
                throw ApiError.invalid("ONE_CARD_REQUIRED");
            }
            reconciliation.assertPublished(result.runId());
            var finding = result.finding();
            if (finding.status() != Status.POTENTIAL_DISCREPANCY || finding.difference() == null
                    || finding.difference().signum() <= 0 || finding.deadline() == null
                    || !result.asOf().isAfter(finding.deadline())) {
                throw ApiError.invalid("OVERDUE_SHORTFALL_REQUIRED");
            }
            List<UUID> purchaseRows = finding.purchaseSourceRowId() == null
                    ? finding.calculations().stream().map(Line::sourceRowId).toList()
                    : List.of(finding.purchaseSourceRowId());
            evidence.add(new Evidence(result.id(), result.runId(), finding.subjectType(),
                    finding.coverageStatementIds(), purchaseRows, finding.credits()));
            text.append("\n").append(finding.subjectType() == Subject.CASHBACK ? "Cycle-level cashback" : "Expected refund")
                    .append(" for ").append(result.cycle().start()).append(" to ").append(result.cycle().endExclusive().minusDays(1))
                    .append(". As of ").append(result.asOf()).append(", expected INR ").append(finding.expectedAmount().toPlainString())
                    .append(", observed INR ").append(finding.creditedAmount().toPlainString())
                    .append(", difference INR ").append(finding.difference().toPlainString())
                    .append(". Deadline: ").append(finding.deadline()).append(".\n");
            if (finding.refund() != null) {
                text.append("Purchase source row ").append(finding.purchaseSourceRowId()).append(" posted ")
                        .append(finding.purchasePostedOn()).append(". Deadline basis: ").append(finding.refund().timingBasis())
                        .append(".\n");
            }
            text.append("Supporting statement IDs: ").append(finding.coverageStatementIds()).append(".\n");
            for (var line : finding.calculations()) {
                text.append("Source row ").append(line.sourceRowId()).append(", posted ").append(line.postedOn())
                        .append(", original INR ").append(line.originalAmount().toPlainString()).append(", eligible INR ")
                        .append(line.eligibleAmount().toPlainString()).append(", rate ")
                        .append(line.percent() == null ? line.exclusion() : line.percent().toPlainString() + "%")
                        .append(", monthly cap INR ").append(line.monthlyCap().toPlainString())
                        .append(", expected INR ").append(line.expectedCashback().toPlainString())
                        .append(", rule version ").append(line.ruleVersionId()).append(" (").append(line.ruleSource()).append(").\n");
            }
            for (var credit : finding.credits()) {
                text.append("Observed credit source row ").append(credit.sourceRowId()).append(", posted ")
                        .append(credit.postedOn()).append(", INR ").append(credit.amount().toPlainString()).append(".\n");
            }
        }
        text.append("\nPlease confirm whether any additional credits or adjustments were posted.\n\nThank you.");
        return new Draft(card.productKey().equals("SYNTHETIC")
                ? "[Synthetic demo] Statement credit review request" : "Statement credit review request",
                text.toString(), List.copyOf(evidence));
    }
}
