package com.cashbackdetective;

import static com.cashbackdetective.LedgerModels.Kind;
import static com.cashbackdetective.ReconModels.*;
import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class FinancialAcceptanceTest {
    private static final Period MARCH = period("2026-03-01", "2026-04-01");
    private static final String SOURCE = "synthetic:financial-acceptance";

    @ParameterizedTest
    @CsvSource({
        "127.35, 2.75, HALF_UP,   3.502125,  3.50",
        "123.45, 7.125, HALF_UP,  8.7958125, 8.80",
        "10.09,  5, HALF_UP,     0.5045,    0.50",
        "10.10,  5, HALF_UP,     0.505,     0.51",
        "10.11,  5, HALF_UP,     0.5055,    0.51",
        "10.10,  5, HALF_EVEN,   0.505,     0.50",
        "10.30,  5, HALF_EVEN,   0.515,     0.52",
        "12.50,  6.25, DOWN,     0.78125,   0.78"
    })
    void appliesPercentageWithIndependentExactAndRoundedValues(
            String amount, String rate, RoundingMode rounding, String raw, String rounded) {
        var policy = policy(1, 3, rounding, "0", "1000", rate);
        var finding = cashback(MARCH, "2026-04-04", policy, List.of(purchase(1, "2026-03-03", amount)));
        var line = finding.calculations().getFirst();
        assertThat(line.rawCashback()).isEqualByComparingTo(raw);
        assertThat(line.roundedCashback()).isEqualTo(new BigDecimal(rounded));
        assertThat(finding.expectedAmount()).isEqualTo(new BigDecimal(rounded));
    }

    @Test
    void minimumAmountIncludesExactThresholdAndExcludesThePaiseBelow() {
        var policy = policy(1, 3, RoundingMode.HALF_UP, "100.00", "1000", "10");
        var finding = cashback(MARCH, "2026-04-04", policy, List.of(
                purchase(1, "2026-03-02", "99.99"),
                purchase(2, "2026-03-02", "100.00"),
                purchase(3, "2026-03-02", "100.01")));
        assertThat(finding.calculations()).extracting(Line::expectedCashback)
                .containsExactly(money("0.00"), money("10.00"), money("10.00"));
        assertThat(finding.calculations().getFirst().exclusion()).isEqualTo("BELOW_MINIMUM");
        assertThat(finding.expectedAmount()).isEqualTo(money("20.00"));
    }

    @Test
    void exclusionsTakePrecedenceOverMerchantOverrideRates() {
        var policy = new Policy(1, 3, RoundingMode.HALF_UP, money("0.00"), money("1000.00"),
                money("5"), Map.of("preferred", money("12.50"), "excluded", money("25")),
                List.of("retail"), List.of("utility"), List.of("excluded"));
        var finding = cashback(MARCH, "2026-04-04", policy, List.of(
                classified(1, "preferred", "retail"),
                classified(2, "excluded", "retail"),
                classified(3, "preferred", "utility"),
                classified(4, "other", "retail")));
        assertThat(finding.expectedAmount()).isEqualTo(money("35.00"));
        assertThat(finding.calculations()).extracting(Line::expectedCashback)
                .containsExactly(money("25.00"), money("0.00"), money("0.00"), money("10.00"));
        assertThat(finding.calculations()).extracting(Line::exclusion)
                .containsExactly(null, "POLICY_EXCLUSION", "POLICY_EXCLUSION", null);
    }

    @Test
    void capResetsAtNonCalendarAnchorAndTheEffectiveBoundarySelectsNextVersion() {
        var first = period("2026-05-17", "2026-06-17");
        var next = period("2026-06-17", "2026-07-17");
        var v1 = version(1, "2026-01-01", "2026-06-17", policy(17, 3, RoundingMode.HALF_UP, "0", "12", "10"), true);
        var v2 = version(2, "2026-06-17", "2027-01-01", policy(17, 3, RoundingMode.HALF_UP, "0", "12", "20"), true);
        var facts = List.of(
                purchase(1, "2026-05-17", "100.00"),
                purchase(2, "2026-06-16", "100.00"),
                purchase(3, "2026-06-17", "50.00"),
                fact(4, "2026-06-17", "-12.00", Kind.CASHBACK_CREDIT),
                fact(5, "2026-07-19", "-10.00", Kind.CASHBACK_CREDIT));
        var evidence = List.of(covered(1, "2026-05-17", "2026-07-21"));
        var a = engine(first, "2026-07-20", "SYNTHETIC", List.of(v1, v2), evidence, facts, List.of(), List.of())
                .calculate().getFirst();
        var b = engine(next, "2026-07-20", "SYNTHETIC", List.of(v1, v2), evidence, facts, List.of(), List.of())
                .calculate().getFirst();
        assertMoneyAndState(a, "12.00", "12.00", "0.00", Status.MATCHED);
        assertMoneyAndState(b, "10.00", "10.00", "0.00", Status.MATCHED);
        assertThat(a.calculations()).extracting(Line::expectedCashback).containsExactly(money("10.00"), money("2.00"));
        assertThat(a.calculations()).extracting(Line::ruleVersionId).containsOnly(v1.id());
        assertThat(b.calculations()).extracting(Line::ruleVersionId).containsExactly(v2.id());
        assertThat(a.credits()).extracting(Credit::transactionId).containsExactly(id(4));
        assertThat(b.credits()).extracting(Credit::transactionId).containsExactly(id(5));
    }

    @ParameterizedTest
    @CsvSource({
        "2026-04-03,  0.00, 25.00, PENDING,               WINDOW_OPEN",
        "2026-04-04,  0.00, 25.00, POTENTIAL_DISCREPANCY, OVERDUE_MISSING_CREDIT",
        "2026-04-03,  9.25, 15.75, PENDING,               WINDOW_OPEN",
        "2026-04-04,  9.25, 15.75, POTENTIAL_DISCREPANCY, OVERDUE_PARTIAL_CREDIT",
        "2026-04-04, 25.00,  0.00, MATCHED,               RECONCILED",
        "2026-04-04, 25.01, -0.01, POTENTIAL_DISCREPANCY, EXCESS_CREDIT"
    })
    void reconcilesCreditAgainstIndependentlyCalculatedSettlementOutcomes(
            String asOf, String credit, String difference, Status state, String reason) {
        var policy = policy(1, 3, RoundingMode.HALF_UP, "0", "1000", "5");
        var facts = new ArrayList<>(List.of(purchase(1, "2026-03-03", "500.00")));
        if (!credit.equals("0.00")) {
            facts.add(fact(2, "2026-04-03", "-" + credit, Kind.CASHBACK_CREDIT));
        }
        var result = cashback(MARCH, asOf, policy, facts);
        assertMoneyAndState(result, "25.00", credit, difference, state);
        assertThat(result.deadline()).isEqualTo(date("2026-04-03"));
        assertThat(result.reasonCodes()).contains(reason);
    }

    @Test
    void statementGapWithholdsOverdueClaimWhileAdjacentStatementsCloseCoverage() {
        var version = version(1, "2026-01-01", "2027-01-01", policy(1, 3, RoundingMode.HALF_UP, "0", "1000", "5"), true);
        var facts = List.of(purchase(1, "2026-03-15", "500.00"));
        var earning = covered(1, "2026-03-01", "2026-04-02");
        var gap = List.of(earning, covered(2, "2026-04-03", "2026-04-05"));
        var complete = List.of(earning, covered(2, "2026-04-02", "2026-04-05"));
        var unknown = engine(MARCH, "2026-04-04", "SYNTHETIC", List.of(version), gap, facts, List.of(), List.of())
                .calculate().getFirst();
        assertThat(unknown.expectedAmount()).isEqualTo(money("25.00"));
        assertThat(unknown.status()).isEqualTo(Status.INSUFFICIENT_INFORMATION);
        assertThat(unknown.difference()).isNull();
        assertThat(unknown.reasonCodes()).contains("MISSING_SETTLEMENT_COVERAGE");
        var overdue = engine(MARCH, "2026-04-04", "SYNTHETIC", List.of(version), complete, facts, List.of(), List.of())
                .calculate().getFirst();
        assertMoneyAndState(overdue, "25.00", "0.00", "25.00", Status.POTENTIAL_DISCREPANCY);
    }

    @Test
    void unreviewedVersionAndIssuerProductDoNotProduceEstimatedAmounts() {
        var policy = policy(1, 3, RoundingMode.HALF_UP, "0", "1000", "5");
        var facts = List.of(purchase(1, "2026-03-15", "500.00"));
        var coverage = List.of(covered(1, "2026-03-01", "2026-04-05"));
        var draft = version(1, "2026-01-01", "2027-01-01", policy, false);
        var approved = version(1, "2026-01-01", "2027-01-01", policy, true);
        var withoutApproved = engine(MARCH, "2026-04-04", "SYNTHETIC", List.of(draft), coverage, facts, List.of(), List.of())
                .calculate().getFirst();
        var issuerWithWrongProductRule = engine(MARCH, "2026-04-04", "FLIPKART_AXIS", List.of(approved),
                coverage, facts, List.of(), List.of()).calculate().getFirst();
        for (Finding result : List.of(withoutApproved, issuerWithWrongProductRule)) {
            assertThat(result.status()).isEqualTo(Status.INSUFFICIENT_INFORMATION);
            assertThat(result.expectedAmount()).isNull();
            assertThat(result.ruleVersions()).isEmpty();
        }
    }

    @Test
    void refundCreditRequiresReviewAndCanSettleAnExpectationWithoutADeadline() {
        var purchase = purchase(1, "2026-03-12", "89.90");
        var creditOne = fact(2, "2026-03-15", "-40.10", Kind.REFUND_CREDIT);
        var creditTwo = fact(3, "2026-04-02", "-49.80", Kind.REFUND_CREDIT);
        var refund = new Refund(id(10), purchase.id(), money("89.90"), null, Timing.UNKNOWN, "Fictional return", 1);
        var coverage = List.of(covered(1, "2026-03-01", "2026-04-05"));
        var facts = List.of(purchase, creditOne, creditTwo);
        var ambiguous = engine(MARCH, "2026-04-04", "SYNTHETIC", List.of(), coverage, facts,
                List.of(refund), List.of(link(creditOne, refund))).calculate().getLast();
        assertThat(ambiguous.status()).isEqualTo(Status.INSUFFICIENT_INFORMATION);
        assertThat(ambiguous.creditedAmount()).isEqualTo(money("40.10"));
        assertThat(ambiguous.reviewCandidates()).extracting(Credit::transactionId).containsExactly(creditTwo.id());
        assertThat(ambiguous.difference()).isNull();
        var matched = engine(MARCH, "2026-04-04", "SYNTHETIC", List.of(), coverage, facts,
                List.of(refund), List.of(link(creditOne, refund), link(creditTwo, refund))).calculate().getLast();
        assertMoneyAndState(matched, "89.90", "89.90", "0.00", Status.MATCHED);
        assertThat(matched.deadline()).isNull();
    }

    @Test
    void correctedPurchaseDateCannotMakeAnImpossibleRefundDeadlineOverdue() {
        var corrected = new Fact(id(1), 2, id(101), date("2026-03-12"), Kind.PURCHASE, money("120.00"), null);
        var refund = new Refund(id(10), corrected.id(), money("80.00"), date("2026-03-10"),
                Timing.USER_ENTERED, "Fictional return agreed before correction", 1);
        var result = engine(MARCH, "2026-03-20", "SYNTHETIC", List.of(),
                List.of(covered(1, "2026-03-01", "2026-04-01")), List.of(corrected), List.of(refund), List.of())
                .calculate().getLast();
        assertThat(result.status()).isEqualTo(Status.INSUFFICIENT_INFORMATION);
        assertThat(result.reasonCodes()).contains("PURCHASE_CHANGED_SINCE_REVIEW");
        assertThat(result.difference()).isNull();
    }

    @Test
    void shuffledFactsProduceTheSameFinancialTraceAndExpectedCappedShortfall() {
        var facts = new ArrayList<>(List.of(
                fact(3, "2026-04-01", "-8.00", Kind.CASHBACK_CREDIT),
                purchase(2, "2026-03-20", "129.99"),
                purchase(1, "2026-03-20", "100.00")));
        var policy = policy(1, 3, RoundingMode.HALF_UP, "0", "16", "7.5");
        var before = cashback(MARCH, "2026-04-04", policy, facts);
        Collections.reverse(facts);
        var after = cashback(MARCH, "2026-04-04", policy, facts);
        assertThat(before).isEqualTo(after);
        assertMoneyAndState(after, "16.00", "8.00", "8.00", Status.POTENTIAL_DISCREPANCY);
        assertThat(after.calculations()).extracting(Line::expectedCashback)
                .containsExactly(money("7.50"), money("8.50"));
    }

    private static Finding cashback(Period cycle, String asOf, Policy policy, List<Fact> facts) {
        var approved = version(1, "2026-01-01", "2027-01-01", policy, true);
        return engine(cycle, asOf, "SYNTHETIC", List.of(approved),
                List.of(new Coverage(id(301), new Period(cycle.start(), date(asOf).plusDays(1)))),
                facts, List.of(), List.of()).calculate().getFirst();
    }

    private static ReconciliationEngine engine(Period cycle, String asOf, String product, List<Version> versions,
                                               List<Coverage> coverage, List<Fact> facts, List<Refund> refunds, List<Link> links) {
        return new ReconciliationEngine(new Snapshot("qa", cycle, date(asOf), product, versions, coverage, facts, refunds, links));
    }

    private static Policy policy(int anchor, int days, RoundingMode rounding, String min, String cap, String rate) {
        return new Policy(anchor, days, rounding, money(min), money(cap).setScale(2), money(rate), Map.of(),
                List.of(), List.of(), List.of());
    }

    private static Version version(int number, String from, String to, Policy policy, boolean approved) {
        return new Version(id(201 + number), id(201), number, date(from), date(to), SOURCE, policy, approved, "Fictional QA rule");
    }

    private static Fact purchase(int number, String posted, String amount) {
        return fact(number, posted, amount, Kind.PURCHASE);
    }

    private static Fact classified(int number, String merchant, String category) {
        var purchase = purchase(number, "2026-03-03", "200.00");
        return new Fact(purchase.id(), 1, purchase.sourceRowId(), purchase.postedOn(), Kind.PURCHASE, purchase.amount(),
                new Classification(purchase.id(), 1, merchant, category, false, "Fictional merchant evidence"));
    }

    private static Fact fact(int number, String posted, String amount, Kind kind) {
        return new Fact(id(number), 1, id(100+number), date(posted), kind, money(amount), null);
    }

    private static Link link(Fact credit, Refund refund) {
        return new Link(credit.id(), credit.revision(), LinkType.REFUND, refund.id().toString(), 1, "Fictional credit match");
    }

    private static Coverage covered(int number, String from, String to) {
        return new Coverage(id(300+number), period(from, to));
    }

    private static void assertMoneyAndState(Finding result, String expected, String credited, String difference, Status state) {
        assertThat(result.status()).isEqualTo(state);
        assertThat(result.expectedAmount()).isEqualByComparingTo(expected);
        assertThat(result.creditedAmount()).isEqualByComparingTo(credited);
        assertThat(result.difference()).isEqualByComparingTo(difference);
    }

    private static Period period(String from, String to) { return new Period(date(from), date(to)); }
    private static LocalDate date(String day) { return LocalDate.parse(day); }
    private static UUID id(int number) { return new UUID(0, number); }
    private static BigDecimal money(String value) { return new BigDecimal(value); }
}
