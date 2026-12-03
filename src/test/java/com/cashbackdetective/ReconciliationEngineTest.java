package com.cashbackdetective;

import static com.cashbackdetective.LedgerModels.Kind;
import static com.cashbackdetective.ReconModels.*;
import static org.assertj.core.api.Assertions.assertThat;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ReconciliationEngineTest {
    private static final Period NOV = new Period(date("2026-11-01"), date("2026-12-01"));
    private static final String SOURCE = "synthetic:test-policy";

    @Test
    void decimalRoundingAndCapAreAppliedInPolicyOrder() {
        var first = purchase(1, "2026-11-02", "100.10");
        var second = purchase(2, "2026-11-03", "200.00");
        var result = run("2026-12-03", List.of(first, second), List.of(), List.of(), version());
        assertThat(result.expectedAmount()).isEqualByComparingTo("12.00");
        assertThat(result.calculations().getFirst().rawCashback()).isEqualByComparingTo("5.005");
        assertThat(result.calculations().getFirst().roundedCashback()).isEqualByComparingTo("5.01");
        assertThat(result.calculations().getLast().expectedCashback()).isEqualByComparingTo("6.99");
    }

    @Test
    void alternateRoundingDropsHalfCentWithHalfEven() {
        var p = new Policy(1, 5, RoundingMode.HALF_EVEN, decimal("1.00"), decimal("12.00"),
                decimal("5"), Map.of(), List.of(), List.of(), List.of());
        var result = run("2026-12-03", List.of(purchase(1,"2026-11-02","100.10")), List.of(),List.of(),
                version(id(100),"2026-01-01","2027-01-01",p));
        assertThat(result.expectedAmount()).isEqualByComparingTo("5.00");
    }

    @Test
    void merchantRatesCategoryExclusionsAndMinimumAreExplained() {
        var p = new Policy(1, 5, RoundingMode.HALF_UP, decimal("10.00"), decimal("30.00"),
                decimal("5"), Map.of("market", decimal("7.5")), List.of("retail","utilities"),
                List.of("utilities"), List.of());
        var result = run("2026-12-06", List.of(
                classified(1, "100.10", "market", "retail"),
                classified(2, "50.00", "market", "utilities"),
                classified(3, "5.00", "market", "retail")), List.of(), List.of(),
                version(id(100), "2026-01-01", "2027-01-01", p));
        assertThat(result.expectedAmount()).isEqualByComparingTo("7.51");
        assertThat(result.calculations()).extracting(Line::exclusion).containsExactly(null, "POLICY_EXCLUSION", "BELOW_MINIMUM");
    }

    @Test
    void dateBoundarySelectsDifferentVersionsWithoutResettingCap() {
        var p = new Policy(1, 5, RoundingMode.HALF_UP, decimal("1.00"), decimal("12.00"),
                decimal("10"), Map.of(), List.of(), List.of(), List.of());
        var v1 = version(id(100), "2026-01-01","2026-11-15", version().policy());
        var v2 = version(id(101), "2026-11-15","2027-01-01", p);
        var result = run("2026-12-06", List.of(purchase(1,"2026-11-14","100"),
                purchase(2,"2026-11-15","100")), List.of(),List.of(),v1,v2);
        assertThat(result.calculations()).extracting(Line::ruleVersionId).containsExactly(v1.id(),v2.id());
        assertThat(result.calculations().getLast().expectedCashback()).isEqualByComparingTo("7.00");
    }

    @Test
    void deadlineIsInclusiveAndPartialCreditReturnsSignedShortfall() {
        var facts = List.of(purchase(1,"2026-11-10","200"), credit(2,"2026-12-02","-7.00",Kind.CASHBACK_CREDIT));
        assertThat(run("2026-12-05",facts,List.of(),List.of(),version()).status()).isEqualTo(Status.PENDING);
        var overdue = run("2026-12-06",facts,List.of(),List.of(),version());
        assertThat(overdue.status()).isEqualTo(Status.POTENTIAL_DISCREPANCY);
        assertThat(overdue.difference()).isEqualByComparingTo("3.00");
    }

    @Test
    void exactAndExcessCreditsAreComparedAtCycleLevel() {
        var purchase = purchase(1,"2026-11-10","200");
        var first = credit(2,"2026-12-02","-7.00",Kind.CASHBACK_CREDIT);
        var second = credit(3,"2026-12-03","-3.00",Kind.CASHBACK_CREDIT);
        var excess = credit(4,"2026-12-03","-4.00",Kind.CASHBACK_CREDIT);
        var matched = run("2026-12-06",List.of(purchase,first,second),List.of(),List.of(),version());
        assertThat(matched.status()).isEqualTo(Status.MATCHED);
        assertThat(matched.subjectKey()).isEqualTo("2026-11-01");
        assertThat(matched.credits()).hasSize(2);
        assertThat(run("2026-12-06",List.of(purchase,first,excess),List.of(),List.of(),version()).difference())
                .isEqualByComparingTo("-1.00");
    }

    @Test
    void noCoverageBlocksOverdueAndNoPolicyBlocksExpectedAmount() {
        LocalDate asOf = date("2026-12-06");
        var fact = purchase(1,"2026-11-10","200");
        var snapshot = new Snapshot("test", NOV, asOf, "SYNTHETIC", List.of(version()),
                List.of(new Coverage(id(90), NOV)),List.of(fact),List.of(),List.of());
        assertThat(new ReconciliationEngine(snapshot).calculate().getFirst().reasonCodes())
                .contains("MISSING_SETTLEMENT_COVERAGE");
        assertThat(run(asOf.toString(),List.of(fact),List.of(),List.of()).expectedAmount()).isNull();
        var issuer = new Snapshot("test",NOV,asOf,"FLIPKART_AXIS",List.of(version()),coverage(asOf),List.of(fact),List.of(),List.of());
        assertThat(new ReconciliationEngine(issuer).calculate().getFirst().status())
                .isEqualTo(Status.INSUFFICIENT_INFORMATION);
    }

    @Test
    void linkedFullReversalAndPartialRefundReduceEarningBase() {
        var p1 = purchase(1,"2026-11-02","200");
        var p2 = purchase(2,"2026-11-03","100");
        var reversal = credit(3,"2026-11-11","-200",Kind.REVERSAL);
        var partial = credit(4,"2026-11-12","-50",Kind.REFUND_CREDIT);
        var refund = new Refund(id(30),p2.id(),decimal("70"),date("2026-11-15"),Timing.DOCUMENTED,"Test receipt",1);
        var results = engine("2026-12-06", List.of(p1,p2,reversal,partial),List.of(refund),
                List.of(link(reversal,LinkType.PURCHASE_ADJUSTMENT,p1.id().toString()),
                        link(partial,LinkType.REFUND,refund.id().toString())),version()).calculate();
        assertThat(results.getFirst().expectedAmount()).isEqualByComparingTo("2.50");
        assertThat(results.getFirst().calculations().getFirst().exclusion()).isEqualTo("FULLY_REVERSED");
        assertThat(results.getLast().creditedAmount()).isEqualByComparingTo("50");
        assertThat(results.getLast().difference()).isEqualByComparingTo("20");
    }

    @Test
    void unknownRefundTimingAndAmbiguousCreditsRequireReview() {
        var purchase = purchase(1,"2026-11-10","500");
        var refund = new Refund(id(30),purchase.id(),decimal("500.00"),null,Timing.UNKNOWN,"Test case",1);
        var credit = credit(2,"2026-12-04","-200",Kind.REFUND_CREDIT);
        var candidates = engine("2026-12-06", List.of(purchase,credit),List.of(refund),List.of(),version()).calculate().getLast();
        assertThat(candidates.reviewCandidates()).hasSize(1);
        assertThat(candidates.status()).isEqualTo(Status.INSUFFICIENT_INFORMATION);
        var linked = engine("2026-12-06", List.of(purchase,credit),List.of(refund),
                List.of(link(credit,LinkType.REFUND,refund.id().toString())),version()).calculate().getLast();
        assertThat(linked.reasonCodes()).contains("DEADLINE_UNKNOWN");
        assertThat(linked.status()).isEqualTo(Status.INSUFFICIENT_INFORMATION);
    }

    @Test
    void refundDueDayIsInclusiveAndPartialDiscrepancyStartsNextDay() {
        var purchase = purchase(1,"2026-11-10","500");
        var refund = new Refund(id(30),purchase.id(),decimal("500.00"),date("2026-12-03"),Timing.DOCUMENTED,"Synthetic return",1);
        var credit = credit(2,"2026-12-01","-200",Kind.REFUND_CREDIT);
        var link = link(credit,LinkType.REFUND,refund.id().toString());
        var pending = engine("2026-12-03",List.of(purchase,credit),List.of(refund),List.of(link),version()).calculate().getLast();
        assertThat(pending.status()).isEqualTo(Status.PENDING);
        var late = engine("2026-12-04",List.of(purchase,credit),List.of(refund),List.of(link),version()).calculate().getLast();
        assertThat(late.status()).isEqualTo(Status.POTENTIAL_DISCREPANCY);
        assertThat(late.difference()).isEqualByComparingTo("300.00");
    }

    @Test
    void fullLinkedCrossCycleRefundRetainsLateEvidence() {
        var purchase = purchase(1,"2026-11-10","500");
        var refund = new Refund(id(30),purchase.id(),decimal("500.00"),date("2026-12-02"),Timing.USER_ENTERED,"Test case",1);
        var first = credit(2,"2026-11-25","-200",Kind.REFUND_CREDIT);
        var last = credit(3,"2026-12-04","-300",Kind.REFUND_CREDIT);
        var result = engine("2026-12-06", List.of(purchase,first,last),List.of(refund),
                List.of(link(first,LinkType.REFUND,refund.id().toString()),link(last,LinkType.REFUND,refund.id().toString())),
                version()).calculate().getLast();
        assertThat(result.status()).isEqualTo(Status.MATCHED);
        assertThat(result.reasonCodes()).contains("LATE_CREDIT_OBSERVED");
    }

    @Test
    void overlappingSettlementWindowsRequireExplicitCreditPlacement() {
        var policy = new Policy(1,40,RoundingMode.HALF_UP,decimal("0"),decimal("12"),
                decimal("5"),Map.of(),List.of(),List.of(),List.of());
        var version = version(id(100),"2026-01-01","2027-01-01",policy);
        var purchase = purchase(1,"2026-11-10","200");
        var credit = credit(2,"2026-12-04","-10",Kind.CASHBACK_CREDIT);
        var unresolved = run("2026-12-06",List.of(purchase,credit),List.of(),List.of(),version);
        assertThat(unresolved.status()).isEqualTo(Status.INSUFFICIENT_INFORMATION);
        assertThat(unresolved.reviewCandidates()).hasSize(1);
        var reviewed = run("2026-12-06",List.of(purchase,credit),List.of(),
                List.of(link(credit,LinkType.CASHBACK,NOV.start().toString())),version);
        assertThat(reviewed.status()).isEqualTo(Status.MATCHED);
    }

    @Test
    void missingClassificationDoesNotAssumeDefaultReward() {
        var policy = new Policy(1,5,RoundingMode.HALF_UP,decimal("0"),decimal("12"),decimal("5"),
                Map.of("preferred",decimal("8")),List.of(),List.of(),List.of());
        var result = run("2026-12-06",List.of(purchase(1,"2026-11-10","200")),List.of(),List.of(),
                version(id(100),"2026-01-01","2027-01-01",policy));
        assertThat(result.status()).isEqualTo(Status.INSUFFICIENT_INFORMATION);
        assertThat(result.reasonCodes()).contains("MISSING_MERCHANT_EVIDENCE");
    }

    private static Finding run(String asOf,List<Fact> facts,List<Refund> refunds,List<Link> links,Version... versions) {
        return engine(asOf,facts,refunds,links,versions).calculate().getFirst();
    }

    private static ReconciliationEngine engine(String asOf,List<Fact> facts,List<Refund> refunds,List<Link> links,Version... versions) {
        return new ReconciliationEngine(new Snapshot("test",NOV,date(asOf),"SYNTHETIC",List.of(versions),
                coverage(date(asOf)),facts,refunds,links));
    }

    private static List<Coverage> coverage(LocalDate asOf) {
        return List.of(new Coverage(id(90),new Period(NOV.start(),asOf.plusDays(1))));
    }

    private static Fact classified(int id,String amount,String merchant,String category) {
        var fact = purchase(id,"2026-11-10",amount);
        return new Fact(fact.id(),1,fact.sourceRowId(),fact.postedOn(),fact.kind(),fact.amount(),
                new Classification(fact.id(),1,merchant,category,false,"Synthetic evidence"));
    }

    private static Fact purchase(int number,String posted,String amount) { return credit(number,posted,amount,Kind.PURCHASE); }

    private static Fact credit(int number,String posted,String amount,Kind kind) {
        return new Fact(id(number),1,id(number+1000),date(posted),kind,decimal(amount).setScale(2),null);
    }

    private static Link link(Fact fact,LinkType type,String target) { return new Link(fact.id(),1,type,target,1,"Reviewed"); }

    private static Version version() {
        return version(id(100),"2026-01-01","2027-01-01",
                new Policy(1,5,RoundingMode.HALF_UP,decimal("1.00"),decimal("12.00"),
                        decimal("5"),Map.of(),List.of(),List.of(),List.of()));
    }

    private static Version version(UUID uuid,String from,String to,Policy policy) {
        return new Version(uuid,id(99),1,date(from),date(to),SOURCE,policy,true,"Synthetic review");
    }

    private static BigDecimal decimal(String amount) { return new BigDecimal(amount); }
    private static UUID id(int number) { return new UUID(0,number); }
    private static LocalDate date(String value) { return LocalDate.parse(value); }
}
