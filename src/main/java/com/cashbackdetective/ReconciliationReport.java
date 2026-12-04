package com.cashbackdetective;

import static com.cashbackdetective.ReconModels.*;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.StringWriter;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVPrinter;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
class ReconciliationReport {
    static final int MAX_FINDINGS = 501;
    enum Format { PDF, CSV }
    record Export(String filename, byte[] bytes) {}
    record Row(String label, String value) {}
    record Section(String title, List<Row> rows) {}

    private final LedgerRepository ledger;
    private final ReconRepository reconciliation;

    ReconciliationReport(LedgerRepository ledger, ReconRepository reconciliation) {
        this.ledger = ledger;
        this.reconciliation = reconciliation;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public List<Section> load(UUID owner, UUID runId) {
        var run = reconciliation.run(owner, runId);
        reconciliation.assertPublished(runId);
        var card = ledger.card(owner, run.cardId());
        var results = reconciliation.results(owner, runId, null, null, null, MAX_FINDINGS + 1);
        if (results.size() > MAX_FINDINGS) {
            throw ApiError.invalid("REPORT_LIMIT");
        }
        if (results.isEmpty()) {
            throw ApiError.invalid("REPORT_EMPTY");
        }

        var sections = new ArrayList<Section>();
        sections.add(new Section("Report overview", List.of(
                row("Card reference", card.lastFour() == null ? "Masked card (no last four recorded)" : "Ending " + card.lastFour()),
                row("Billing cycle start", run.cycle().start()),
                row("Billing cycle end (exclusive)", run.cycle().endExclusive()),
                row("Credits observed through", run.asOf()),
                row("Generated date (UTC)", LocalDate.now(ZoneOffset.UTC)),
                row("Run reference", run.id()),
                row("Policy scope", card.productKey().equals("SYNTHETIC") ? "Synthetic demonstration policy" : "Issuer terms unverified"),
                row("Currency", "INR"))));
        sections.add(summary(results));
        sections.add(new Section("How to read this report", List.of(
                row("Credit allocation", "Cashback credits are attributed to the billing cycle. Purchase calculations explain expectations."),
                row("Uncertainty", "Pending and insufficient information findings require review. A potential discrepancy is not a confirmed loss."),
                row("Policy", "Synthetic rules are fictional. Flipkart Axis Bank terms are unverified."),
                row("Evidence", "Internal references identify records in the workspace. Raw statement content is excluded."))));
        for (Subject subject : Subject.values()) {
            for (var result : results) {
                if (result.finding().subjectType() == subject) {
                    appendFinding(sections, result);
                }
            }
        }
        return List.copyOf(sections);
    }

    private static Section summary(List<Result> results) {
        var rows = new ArrayList<Row>();
        for (Subject subject : Subject.values()) {
            var findings = results.stream().map(Result::finding).filter(value -> value.subjectType() == subject).toList();
            long unknown = findings.stream().filter(value -> value.expectedAmount() == null).count();
            var expected = findings.stream().map(Finding::expectedAmount)
                    .filter(java.util.Objects::nonNull).reduce(BigDecimal.ZERO, BigDecimal::add);
            var credited = findings.stream().map(Finding::creditedAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
            var shortfall = findings.stream().filter(value -> value.status() == Status.POTENTIAL_DISCREPANCY
                            && value.difference() != null && value.difference().signum() > 0)
                    .map(Finding::difference).reduce(BigDecimal.ZERO, BigDecimal::add);
            String label = subject == Subject.CASHBACK ? "cashback" : "refunds";
            rows.add(row("Expected " + label, unknown == 0 ? money(expected) : unknown == findings.size()
                    ? "Unknown" : money(expected) + " known (" + unknown + " unknown)"));
            rows.add(row("Actual credited " + label, money(credited)));
            rows.add(row(subject == Subject.CASHBACK ? "Potential cashback discrepancy" : "Potential refund shortfall",
                    shortfall.signum() == 0 ? "None established" : money(shortfall)));
            var excess = findings.stream().filter(value -> value.status() == Status.POTENTIAL_DISCREPANCY
                            && value.difference() != null && value.difference().signum() < 0)
                    .map(value -> value.difference().abs()).reduce(BigDecimal.ZERO, BigDecimal::add);
            if (excess.signum() > 0) {
                rows.add(row("Potential excess " + label, money(excess)));
            }
            rows.add(row("Pending / insufficient (" + label + ")", findings.stream()
                    .filter(value -> value.status() == Status.PENDING).count() + " / " + findings.stream()
                    .filter(value -> value.status() == Status.INSUFFICIENT_INFORMATION).count()));
        }
        return new Section("Cycle summary", List.copyOf(rows));
    }

    private static void appendFinding(List<Section> sections, Result result) {
        var finding = result.finding();
        boolean cashback = finding.subjectType() == Subject.CASHBACK;
        var rows = new ArrayList<>(List.of(
                row("Finding reference", result.id()),
                row("Status", readable(finding.status().name())),
                row("Expected", money(finding.expectedAmount())),
                row("Credited", money(finding.creditedAmount())),
                row("Difference", money(finding.difference())),
                row("Window start", finding.windowStart()),
                row("Settlement deadline (inclusive)", finding.deadline()),
                row("Reason codes", String.join(", ", finding.reasonCodes())),
                row("Covered statements", finding.coverageStatementIds().size()),
                row("Credit candidates needing review", finding.reviewCandidates().size())));
        finding.coverageStatementIds().stream().limit(5).forEach(id -> rows.add(row("Coverage reference", id)));
        if (finding.coverageStatementIds().size() > 5) {
            rows.add(row("Coverage detail", "First five references shown. See the finding for the full list."));
        }
        if (finding.refund() != null) {
            rows.add(row("Recorded refund expectation", money(finding.refund().expectedAmount())));
            rows.add(row("Refund timing basis", readable(finding.refund().timingBasis().name())));
            rows.add(row("Purchase posted on", finding.purchasePostedOn()));
            rows.add(row("Purchase source row", finding.purchaseSourceRowId()));
        }
        for (var credit : finding.credits()) {
            rows.add(row("Applied credit", credit.postedOn() + " | " + money(credit.amount()) + " | row " + credit.sourceRowId()));
        }
        sections.add(new Section(cashback ? "Cashback finding" : "Refund finding", List.copyOf(rows)));

        if (cashback) {
            var policyRows = new ArrayList<Row>();
            if (finding.ruleVersions().isEmpty()) {
                policyRows.add(row("Verification", "No applicable verified issuer terms or approved synthetic rule"));
            }
            for (var version : finding.ruleVersions()) {
                policyRows.add(row("Rule version " + version.version(), version.id()));
                policyRows.add(row("Verification", version.source().startsWith("synthetic:")
                        ? "Approved synthetic rule - fictional" : "Issuer verification unavailable"));
                policyRows.add(row("Effective period", version.effectiveFrom() + " to " + version.effectiveToExclusive() + " (exclusive)"));
                policyRows.add(row("Rounding / monthly cap", readable(version.policy().rounding().name()) + " / " + money(version.policy().monthlyCap())));
            }
            sections.add(new Section("Applicable policy", List.copyOf(policyRows)));
        }
        if (!finding.calculations().isEmpty()) {
            var calculations = new ArrayList<Row>();
            for (var line : finding.calculations()) {
                calculations.add(row("Purchase source row", line.sourceRowId()));
                calculations.add(row("Posted / rule version", line.postedOn() + " / " + value(line.ruleVersionId())));
                calculations.add(row("Original / adjustment / eligible", money(line.originalAmount()) + " / "
                        + money(line.adjustmentAmount()) + " / " + money(line.eligibleAmount())));
                calculations.add(row("Rate / rounded / expected", (line.percent() == null ? "Unknown" : line.percent().toPlainString() + "%")
                        + " / " + money(line.roundedCashback()) + " / " + money(line.expectedCashback())));
                calculations.add(row("Cap before / exclusion", money(line.capRemainingBefore()) + " / "
                        + (line.exclusion() == null ? "None" : readable(line.exclusion()))));
            }
            sections.add(new Section("Cashback calculation breakdown", List.copyOf(calculations)));
        }
    }

    static Export render(Format format, List<Section> sections) throws IOException {
        byte[] bytes;
        if (format == Format.PDF) {
            try (var output = new ByteArrayOutputStream()) {
                ReportPdf.write(sections, output);
                bytes = output.toByteArray();
            }
        } else {
            var output = new StringWriter();
            try (var csv = new CSVPrinter(output, CSVFormat.RFC4180)) {
                csv.printRecord("Section", "Field", "Value");
                for (var section : sections) {
                    for (var row : section.rows()) {
                        csv.printRecord(csvCell(section.title()), csvCell(row.label()), csvCell(row.value()));
                    }
                }
            }
            bytes = output.toString().getBytes(StandardCharsets.UTF_8);
        }
        return new Export("cashback-detective-reconciliation." + format.name().toLowerCase(Locale.ROOT), bytes);
    }

    static String csvCell(String value) {
        int first = value.codePoints()
                .dropWhile(cp -> Character.isWhitespace(cp) || Character.isSpaceChar(cp)
                        || Character.getType(cp) == Character.FORMAT)
                .findFirst().orElse(-1);
        return "=+-@＝＋－＠".indexOf(first) >= 0
                || (!value.isEmpty() && "\t\r\n".indexOf(value.charAt(0)) >= 0) ? "'" + value : value;
    }

    private static Row row(String label, Object value) {
        return new Row(label, value(value));
    }

    private static String value(Object value) {
        return value == null ? "Unknown" : value.toString();
    }

    private static String readable(String code) {
        return code.replace('_', ' ').toLowerCase(Locale.ROOT);
    }

    private static String money(BigDecimal amount) {
        return amount == null ? "Unknown" : "INR " +
                new DecimalFormat("#,##0.00", DecimalFormatSymbols.getInstance(Locale.ROOT)).format(amount);
    }
}
