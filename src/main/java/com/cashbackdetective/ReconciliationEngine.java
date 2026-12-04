package com.cashbackdetective;

import static com.cashbackdetective.LedgerModels.Kind;
import static com.cashbackdetective.ReconModels.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

final class ReconciliationEngine {
    static final String VERSION = "synthetic-cycle-v2";
    private static final BigDecimal ZERO = new BigDecimal("0.00");

    private final Snapshot input;
    private final Map<UUID, Fact> facts;
    private final Map<UUID, Link> links;
    private final List<Fact> adjustments;
    private final List<Version> versions;
    private final Map<Period, Optional<Integer>> settlementCache = new HashMap<>();

    ReconciliationEngine(Snapshot input) {
        this.input = input;
        this.facts = input.facts().stream().filter(fact -> !fact.postedOn().isAfter(input.asOf()))
                .collect(Collectors.toUnmodifiableMap(Fact::id, Function.identity()));
        this.links = input.links().stream()
                .filter(link -> facts.containsKey(link.creditId()) && facts.get(link.creditId()).revision() == link.ledgerRevision())
                .collect(Collectors.toUnmodifiableMap(Link::creditId, Function.identity()));
        this.adjustments = facts.values().stream()
                .filter(fact -> fact.kind() == Kind.REFUND_CREDIT || fact.kind() == Kind.REVERSAL)
                .sorted(order()).toList();
        this.versions = input.productKey().equals("SYNTHETIC")
                ? input.policies().stream().filter(Version::approved).toList() : List.of();
    }

    List<Finding> calculate() {
        var findings = new ArrayList<Finding>();
        findings.add(cashback());
        for (var refund : input.refunds()) {
            var purchase = facts.get(refund.purchaseId());
            if (purchase != null && input.period().contains(purchase.postedOn())) {
                findings.add(refund(refund, purchase));
            }
        }
        return List.copyOf(findings);
    }

    private Finding cashback() {
        Period cycle = input.period();
        var applicable = versions.stream().filter(v -> cycle.intersects(v.effectiveFrom(), v.effectiveToExclusive())).toList();
        var days = settlementDays(cycle);
        LocalDate windowStart = cycle.endExclusive();
        LocalDate deadline = days == null ? null : windowStart.plusDays(days - 1L);
        var reasons = new LinkedHashSet<String>();
        if (days == null) {
            reasons.add("MISSING_OR_INCOMPATIBLE_RULE");
        }
        if (!coverage(cycle.start(), min(cycle.endExclusive(), input.asOf().plusDays(1)))) {
            reasons.add("MISSING_EARNING_COVERAGE");
        }

        var allocations = cashbackCredits(windowStart, deadline);
        if (!allocations.candidates().isEmpty()) {
            reasons.add("UNRESOLVED_CASHBACK_CREDIT");
        }
        var purchaseFacts = facts.values().stream()
                .filter(fact -> fact.kind() == Kind.PURCHASE && cycle.contains(fact.postedOn())).sorted(order()).toList();
        var lines = new ArrayList<Line>();
        BigDecimal total = ZERO;
        boolean capKnown = !reasons.contains("MISSING_EARNING_COVERAGE");
        var caps = applicable.stream().map(version -> version.policy().monthlyCap().stripTrailingZeros()).distinct().toList();
        if (caps.size() > 1) {
            reasons.add("CAP_CHANGED_WITHIN_CYCLE");
            capKnown = false;
        }
        for (var purchase : purchaseFacts) {
            var version = versions.stream().filter(v -> v.applies(purchase.postedOn())).findFirst().orElse(null);
            var line = line(purchase, version, total, capKnown);
            lines.add(line);
            if (line.expectedCashback() == null) {
                reasons.add(line.exclusion());
                capKnown = false;
            } else {
                total = total.add(line.expectedCashback());
            }
        }

        boolean expectedKnown = reasons.stream().noneMatch(reason -> !reason.equals("UNRESOLVED_CASHBACK_CREDIT"));
        BigDecimal expected = expectedKnown ? total : null;
        return finding(Subject.CASHBACK, cycle.start().toString(), windowStart, deadline, cycle.start(),
                expected, allocations, reasons, lines, applicable, null, null);
    }

    private Integer settlementDays(Period cycle) {
        return settlementCache.computeIfAbsent(cycle, period -> Optional.ofNullable(configuredSettlementDays(period)))
                .orElse(null);
    }

    private Integer configuredSettlementDays(Period cycle) {
        Integer days = null;
        for (var day = cycle.start(); day.isBefore(cycle.endExclusive()); day = day.plusDays(1)) {
            LocalDate date = day;
            var governing = versions.stream().filter(version -> version.applies(date)).findFirst();
            if (governing.isEmpty()) {
                return null;
            }
            int value = governing.get().policy().settlementDays();
            if (days != null && days != value) {
                return null;
            }
            days = value;
        }
        return days;
    }

    private record Allocation(List<Credit> credits, List<Credit> candidates) {}

    private Allocation cashbackCredits(LocalDate start, LocalDate deadline) {
        var credits = new ArrayList<Credit>();
        var candidates = new ArrayList<Credit>();
        facts.values().stream().filter(fact -> fact.kind() == Kind.CASHBACK_CREDIT).sorted(order()).forEach(fact -> {
            var approved = links.get(fact.id());
            if (approved != null) {
                if (approved.subjectType() == LinkType.CASHBACK &&
                        input.period().start().toString().equals(approved.subjectKey())) {
                    credits.add(Credit.from(fact));
                }
                return;
            }
            if (fact.postedOn().isBefore(start)) {
                return;
            }
            if (deadline == null || fact.postedOn().isAfter(deadline)) {
                if (!hasOnTimeWindow(fact.postedOn(), false)) {
                    candidates.add(Credit.from(fact));
                }
            } else if (hasOnTimeWindow(fact.postedOn(), true) || unknownCompetingWindow(fact.postedOn())) {
                candidates.add(Credit.from(fact));
            } else {
                credits.add(Credit.from(fact));
            }
        });
        return new Allocation(List.copyOf(credits), List.copyOf(candidates));
    }

    private boolean hasOnTimeWindow(LocalDate posted, boolean skipCurrent) {
        var cycle = cycleContaining(posted, input.period().start().getDayOfMonth());
        for (int count = 0; count < 4; count++) {
            if ((!skipCurrent || !cycle.equals(input.period())) && !posted.isBefore(cycle.endExclusive())) {
                Integer days = settlementDays(cycle);
                if (days != null && posted.isBefore(cycle.endExclusive().plusDays(days))) {
                    return true;
                }
            }
            cycle = new Period(cycle.start().minusMonths(1), cycle.start());
        }
        return false;
    }

    private boolean unknownCompetingWindow(LocalDate date) {
        // Previously verified longer windows can overlap a changed cycle policy.
        // If an earlier configured cycle has an effective-date gap, hold the credit for review.
        int max = versions.stream().mapToInt(v -> v.policy().settlementDays()).max().orElse(0);
        var cycle = cycleContaining(date, input.period().start().getDayOfMonth());
        for (int count = 0; count < 4; count++) {
            Period candidate = cycle;
            if (!cycle.equals(input.period()) && !date.isBefore(cycle.endExclusive())
                    && date.isBefore(cycle.endExclusive().plusDays(max)) && settlementDays(cycle) == null
                    && versions.stream().anyMatch(v -> candidate.intersects(v.effectiveFrom(), v.effectiveToExclusive()))) {
                return true;
            }
            cycle = new Period(cycle.start().minusMonths(1), cycle.start());
        }
        return false;
    }

    private Line line(Fact purchase, Version version, BigDecimal used, boolean capKnown) {
        if (version == null) {
            return unknown(purchase, null, "MISSING_OR_INCOMPATIBLE_RULE", List.of());
        }
        var policy = version.policy();
        var evidence = purchase.classification();
        String merchant = evidence == null ? null : evidence.merchant();
        String category = evidence == null ? null : evidence.category();
        if (evidence != null && evidence.excluded()) {
            return excluded(purchase, version, "REVIEWED_EXCLUSION", ZERO, List.of(), used);
        }
        if (merchant != null && policy.excludedMerchants().contains(merchant) ||
                category != null && (policy.excludedCategories().contains(category) ||
                        (!policy.eligibleCategories().isEmpty() && !policy.eligibleCategories().contains(category)))) {
            return excluded(purchase, version, "POLICY_EXCLUSION", ZERO, List.of(), used);
        }
        if (purchase.amount().compareTo(policy.minimumAmount()) < 0) {
            return excluded(purchase, version, "BELOW_MINIMUM", ZERO, List.of(), used);
        }
        if ((merchant == null && (!policy.merchantPercents().isEmpty() || !policy.excludedMerchants().isEmpty())) ||
                (category == null && (!policy.eligibleCategories().isEmpty() || !policy.excludedCategories().isEmpty()))) {
            return unknown(purchase, version, "MISSING_MERCHANT_EVIDENCE", List.of());
        }
        var matched = new ArrayList<Credit>();
        boolean unresolved = false;
        for (var adjustment : adjustments) {
            if (adjustment.postedOn().isBefore(purchase.postedOn())) {
                continue;
            }
            Link link = links.get(adjustment.id());
            if (link == null) {
                unresolved = true;
            } else if (appliesToPurchase(link, purchase.id())) {
                matched.add(Credit.from(adjustment));
            }
        }
        var adjustmentAmount = sum(matched);
        if (unresolved || adjustmentAmount.compareTo(purchase.amount()) > 0) {
            return unknown(purchase, version, "UNRESOLVED_PURCHASE_ADJUSTMENT", matched);
        }
        BigDecimal base = purchase.amount().subtract(adjustmentAmount);
        if (base.signum() == 0 || base.compareTo(policy.minimumAmount()) < 0) {
            return excluded(purchase, version, base.signum() == 0 ? "FULLY_REVERSED" : "BELOW_MINIMUM",
                    adjustmentAmount, matched, used);
        }
        if (!capKnown) {
            return unknown(purchase, version, "UNKNOWN_CAP_USAGE", matched);
        }
        BigDecimal percent = merchant == null ? policy.defaultPercent()
                : policy.merchantPercents().getOrDefault(merchant, policy.defaultPercent());
        BigDecimal raw = base.multiply(percent).movePointLeft(2);
        BigDecimal rounded = raw.setScale(2, policy.rounding());
        BigDecimal remaining = policy.monthlyCap().subtract(used).max(ZERO);
        return new Line(purchase.id(), purchase.revision(), purchase.sourceRowId(), purchase.postedOn(), version.id(),
                version.source(), null, purchase.amount(), adjustmentAmount, base, percent, raw, rounded,
                policy.monthlyCap(), remaining, rounded.min(remaining), List.copyOf(matched));
    }

    private boolean appliesToPurchase(Link link, UUID purchaseId) {
        return switch (link.subjectType()) {
            case PURCHASE_ADJUSTMENT -> purchaseId.toString().equals(link.subjectKey());
            case REFUND -> input.refunds().stream().anyMatch(refund -> refund.purchaseId().equals(purchaseId)
                    && refund.id().toString().equals(link.subjectKey()));
            default -> false;
        };
    }

    private static Line unknown(Fact purchase, Version version, String reason, List<Credit> adjustments) {
        return new Line(purchase.id(), purchase.revision(), purchase.sourceRowId(), purchase.postedOn(),
                version == null ? null : version.id(), version == null ? null : version.source(), reason,
                purchase.amount(), sum(adjustments), null, null, null, null,
                version == null ? null : version.policy().monthlyCap(), null, null, List.copyOf(adjustments));
    }

    private static Line excluded(Fact purchase, Version version, String code, BigDecimal adjustment,
                                 List<Credit> adjustments, BigDecimal used) {
        return new Line(purchase.id(), purchase.revision(), purchase.sourceRowId(), purchase.postedOn(), version.id(),
                version.source(), code, purchase.amount(), adjustment, ZERO, null, ZERO, ZERO,
                version.policy().monthlyCap(), version.policy().monthlyCap().subtract(used).max(ZERO), ZERO,
                List.copyOf(adjustments));
    }

    private Finding refund(Refund refund, Fact purchase) {
        var credits = new ArrayList<Credit>();
        var candidates = new ArrayList<Credit>();
        for (var credit : adjustments) {
            if (credit.kind() != Kind.REFUND_CREDIT || credit.postedOn().isBefore(purchase.postedOn())) {
                continue;
            }
            var link = links.get(credit.id());
            if (link == null) {
                candidates.add(Credit.from(credit));
            } else if (link.subjectType() == LinkType.REFUND && refund.id().toString().equals(link.subjectKey())) {
                credits.add(Credit.from(credit));
            }
        }
        var reasons = new LinkedHashSet<String>();
        boolean deadlineBeforePurchase = refund.dueOn() != null && refund.dueOn().isBefore(purchase.postedOn());
        if (purchase.kind() != Kind.PURCHASE || purchase.amount().compareTo(refund.expectedAmount()) < 0
                || deadlineBeforePurchase) {
            reasons.add("PURCHASE_CHANGED_SINCE_REVIEW");
        }
        if (sum(credits).compareTo(refund.expectedAmount()) < 0 && !candidates.isEmpty()) {
            reasons.add("UNRESOLVED_REFUND_CREDIT");
        }
        return finding(Subject.REFUND, refund.id().toString(), purchase.postedOn(), refund.dueOn(),
                purchase.postedOn(), refund.expectedAmount(), new Allocation(List.copyOf(credits), List.copyOf(candidates)),
                reasons, List.of(), List.of(), refund, purchase);
    }

    private Finding finding(Subject subject, String key, LocalDate windowStart, LocalDate deadline, LocalDate coverageStart,
                            BigDecimal expected, Allocation allocation, LinkedHashSet<String> reasons, List<Line> lines,
                            List<Version> applicable, Refund refund, Fact purchase) {
        BigDecimal credited = sum(allocation.credits());
        BigDecimal difference = expected == null ? null : expected.subtract(credited);
        Status status;
        if (expected == null || !reasons.isEmpty()) {
            status = Status.INSUFFICIENT_INFORMATION;
            difference = null;
        } else if (difference.signum() == 0 && subject == Subject.CASHBACK &&
                input.asOf().isBefore(input.period().endExclusive().minusDays(1))) {
            status = Status.PENDING;
            reasons.add("EARNING_CYCLE_OPEN");
        } else if (difference.signum() == 0) {
            status = Status.MATCHED;
            reasons.add("RECONCILED");
        } else if (difference.signum() < 0) {
            status = Status.POTENTIAL_DISCREPANCY;
            reasons.add("EXCESS_CREDIT");
        } else if (deadline == null) {
            status = Status.INSUFFICIENT_INFORMATION;
            reasons.add("DEADLINE_UNKNOWN");
            difference = null;
        } else if (!coverage(coverageStart, input.asOf().plusDays(1))) {
            status = Status.INSUFFICIENT_INFORMATION;
            reasons.add("MISSING_SETTLEMENT_COVERAGE");
            difference = null;
        } else if (!input.asOf().isAfter(deadline)) {
            status = Status.PENDING;
            reasons.add("WINDOW_OPEN");
        } else {
            status = Status.POTENTIAL_DISCREPANCY;
            reasons.add(credited.signum() == 0 ? "OVERDUE_MISSING_CREDIT" : "OVERDUE_PARTIAL_CREDIT");
        }
        if (deadline != null && allocation.credits().stream().anyMatch(credit -> credit.postedOn().isAfter(deadline))) {
            reasons.add("LATE_CREDIT_OBSERVED");
        }
        var evidence = input.coverage().stream().filter(c -> c.period().intersects(coverageStart, input.asOf().plusDays(1)))
                .map(Coverage::statementId).toList();
        return new Finding(subject, key, status, List.copyOf(reasons), windowStart, deadline, "INR", expected,
                credited, difference, List.copyOf(lines), allocation.credits(), allocation.candidates(), evidence,
                List.copyOf(applicable), refund, purchase == null ? null : purchase.sourceRowId(),
                purchase == null ? null : purchase.postedOn());
    }

    private boolean coverage(LocalDate from, LocalDate to) {
        var cursor = from;
        for (var evidence : input.coverage().stream().sorted(Comparator.comparing(c -> c.period().start())).toList()) {
            if (!cursor.isBefore(to) || evidence.period().start().isAfter(cursor)) {
                break;
            }
            if (evidence.period().endExclusive().isAfter(cursor)) {
                cursor = evidence.period().endExclusive();
            }
        }
        return !cursor.isBefore(to);
    }

    static Period cycleContaining(LocalDate date, int day) {
        var start = date.withDayOfMonth(day);
        if (date.isBefore(start)) {
            start = start.minusMonths(1);
        }
        return new Period(start, start.plusMonths(1));
    }

    private static LocalDate min(LocalDate left, LocalDate right) { return left.isBefore(right) ? left : right; }
    private static BigDecimal sum(List<Credit> credits) {
        return credits.stream().map(Credit::amount).reduce(ZERO, BigDecimal::add);
    }
    private static Comparator<Fact> order() { return Comparator.comparing(Fact::postedOn).thenComparing(Fact::id); }
}
