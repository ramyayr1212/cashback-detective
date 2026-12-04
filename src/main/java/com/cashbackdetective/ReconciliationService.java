package com.cashbackdetective;

import static com.cashbackdetective.LedgerModels.Kind;
import static com.cashbackdetective.ReconModels.*;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class ReconciliationService {
    private final ReconRepository repository;
    private final LedgerRepository ledger;

    ReconciliationService(ReconRepository repository, LedgerRepository ledger) {
        this.repository = repository;
        this.ledger = ledger;
    }

    @Transactional
    Rule createRule(UUID owner, String product) {
        if (!List.of("SYNTHETIC", "FLIPKART_AXIS").contains(product)) {
            throw ApiError.invalid("UNKNOWN_PRODUCT");
        }
        repository.lockOwner(owner);
        return repository.createRule(owner, product);
    }

    @Transactional
    Version createVersion(UUID owner, UUID ruleId, LocalDate start, LocalDate end, String source, Policy policy) {
        if (!valid(start) || !valid(end) || !start.isBefore(end)) {
            throw ApiError.invalid("INVALID_RULE_PERIOD");
        }
        repository.lockOwner(owner);
        var rule = repository.rule(owner, ruleId);
        validateSource(rule.productKey(), source);
        var version = repository.createVersion(ruleId, start, end, source, validatePolicy(policy));
        ledger.audit(owner, version.id(), "RULE_VERSION_CREATED");
        return version;
    }

    @Transactional
    Version approve(UUID owner, UUID ruleId, UUID id, String note) {
        repository.lockOwner(owner);
        var rule = repository.rule(owner, ruleId);
        var versions = repository.versions(ruleId);
        var selected = versions.stream().filter(version -> version.id().equals(id)).findFirst().orElseThrow(ApiError::missing);
        if (!rule.productKey().equals("SYNTHETIC")) {
            throw ApiError.conflict("ISSUER_TERMS_NOT_VERIFIED");
        }
        if (selected.approved()) {
            return selected;
        }
        for (var existing : versions) {
            if (existing.approved()) {
                if (new Period(selected.effectiveFrom(), selected.effectiveToExclusive())
                        .intersects(existing.effectiveFrom(), existing.effectiveToExclusive())) {
                    throw ApiError.conflict("OVERLAPPING_RULE_PERIOD");
                }
                if (existing.policy().cycleDay() != selected.policy().cycleDay()) {
                    throw ApiError.conflict("INCOMPATIBLE_CYCLE_ANCHOR");
                }
            }
        }
        var sanitized = evidence(note);
        repository.approve(id, sanitized, owner, rule.productKey());
        ledger.audit(owner, id, "SYNTHETIC_RULE_APPROVED");
        return new Version(selected.id(), selected.ruleId(), selected.version(), selected.effectiveFrom(),
                selected.effectiveToExclusive(), selected.source(), selected.policy(), true, sanitized);
    }

    @Transactional
    Classification classify(UUID owner, UUID card, UUID transaction, int revision, String merchant,
                            String category, boolean excluded, String basis) {
        ledger.requireCard(owner, card, true);
        var value = cardTransaction(owner, card, transaction);
        if (value.revision() != revision) {
            throw ApiError.conflict("STALE_REVISION");
        }
        if (value.entry().kind() != Kind.PURCHASE) {
            throw ApiError.invalid("PURCHASE_REQUIRED");
        }
        var item = new Classification(transaction, revision, merchant == null ? null : identifier(merchant),
                category == null ? null : identifier(category), excluded, evidence(basis));
        repository.classify(card, item);
        ledger.audit(owner, transaction, "MERCHANT_EVIDENCE_RECORDED");
        return item;
    }

    @Transactional
    Refund createRefund(UUID owner, UUID card, UUID purchase, BigDecimal amount, LocalDate due, Timing timing, String basis) {
        ledger.requireCard(owner, card, true);
        var refund = refundInput(owner, card, UUID.randomUUID(), purchase, amount, due, timing, basis, 1);
        repository.saveRefund(card, refund, true);
        ledger.audit(owner, refund.id(), "REFUND_EXPECTED");
        return refund;
    }

    @Transactional
    Refund updateRefund(UUID owner, UUID id, int revision, BigDecimal amount, LocalDate due, Timing timing, String basis) {
        UUID card = repository.refundCard(owner, id);
        ledger.requireCard(owner, card, true);
        var existing = repository.refund(card, id);
        if (existing.revision() != revision) {
            throw ApiError.conflict("STALE_REVISION");
        }
        var refund = refundInput(owner, card, id, existing.purchaseId(), amount, due, timing, basis, revision + 1);
        repository.saveRefund(card, refund, false);
        ledger.audit(owner, id, "REFUND_EXPECTATION_UPDATED");
        return refund;
    }

    private Refund refundInput(UUID owner, UUID card, UUID id, UUID purchase, BigDecimal amount, LocalDate due,
                               Timing timing, String basis, int revision) {
        var entry = cardTransaction(owner, card, purchase).entry();
        amount = money(amount);
        if (entry.kind() != Kind.PURCHASE || amount.signum() <= 0 || amount.compareTo(entry.signedAmount()) > 0) {
            throw ApiError.invalid("INVALID_REFUND_AMOUNT_OR_PURCHASE");
        }
        if (timing == null || (due == null) != (timing == Timing.UNKNOWN)
                || (due != null && (!valid(due) || due.isBefore(entry.postedOn())))) {
            throw ApiError.invalid("INVALID_REFUND_DEADLINE");
        }
        return new Refund(id, purchase, amount, due, timing, evidence(basis), revision);
    }

    @Transactional
    Link link(UUID owner, UUID card, UUID creditId, int ledgerRevision, int revision, LinkType type,
              String subject, String reason) {
        ledger.requireCard(owner, card, true);
        var credit = cardTransaction(owner, card, creditId);
        if (credit.revision() != ledgerRevision) {
            throw ApiError.conflict("STALE_LEDGER_REVISION");
        }
        var previous = repository.link(card, creditId);
        if (previous.map(Link::revision).orElse(0) != revision) {
            throw ApiError.conflict("STALE_REVISION");
        }
        var entry = credit.entry();
        if (entry.signedAmount().signum() >= 0 ||
                !List.of(Kind.CASHBACK_CREDIT, Kind.REFUND_CREDIT, Kind.REVERSAL).contains(entry.kind())) {
            throw ApiError.invalid("CREDIT_REQUIRED");
        }
        if ((subject == null) != (type == LinkType.EXCLUDED)) {
            throw ApiError.invalid("INVALID_LINK_SUBJECT");
        }
        switch (type) {
            case CASHBACK -> {
                LocalDate start = parseDate(subject);
                int day = cycleDay(owner, ledger.card(owner, card).productKey());
                if (entry.kind() != Kind.CASHBACK_CREDIT || start.getDayOfMonth() != day
                        || entry.postedOn().isBefore(start.plusMonths(1))) {
                    throw ApiError.invalid("CREDIT_OUTSIDE_CYCLE");
                }
            }
            case REFUND -> {
                var refund = repository.refund(card, parseId(subject));
                var purchase = cardTransaction(owner, card, refund.purchaseId()).entry();
                if (entry.kind() != Kind.REFUND_CREDIT || entry.postedOn().isBefore(purchase.postedOn())) {
                    throw ApiError.invalid("INVALID_REFUND_CREDIT");
                }
            }
            case PURCHASE_ADJUSTMENT -> {
                var purchase = cardTransaction(owner, card, parseId(subject)).entry();
                if (entry.kind() == Kind.CASHBACK_CREDIT || purchase.kind() != Kind.PURCHASE
                        || entry.postedOn().isBefore(purchase.postedOn())) {
                    throw ApiError.invalid("INVALID_PURCHASE_ADJUSTMENT");
                }
            }
            case EXCLUDED -> { }
        }
        if (type == LinkType.REFUND || type == LinkType.PURCHASE_ADJUSTMENT) {
            subject = parseId(subject).toString();
        }
        var link = new Link(creditId, ledgerRevision, type, subject, revision + 1, evidence(reason));
        repository.saveLink(card, link);
        ledger.audit(owner, creditId, "CREDIT_LINK_REVIEWED");
        return link;
    }

    record Submission(Run run, boolean created) {}

    @Transactional
    Submission reconcile(UUID owner, UUID cardId, LocalDate start, LocalDate end, LocalDate asOf, String key) {
        if (!valid(start) || !valid(end) || !valid(asOf) || !start.plusMonths(1).equals(end) || asOf.isBefore(start)) {
            throw ApiError.invalid("INVALID_CYCLE_OR_AS_OF");
        }
        if (key == null || !key.matches("[A-Za-z0-9_.-]{1,100}")) {
            throw ApiError.invalid("IDEMPOTENCY_KEY_REQUIRED");
        }
        repository.lockOwner(owner);
        ledger.requireCard(owner, cardId, true);
        var requestDigest = digest(start + "|" + end + "|" + asOf);
        var replay = repository.replay(cardId, key);
        if (replay.isPresent()) {
            if (!replay.get().requestDigest().equals(requestDigest)) {
                throw ApiError.conflict("IDEMPOTENCY_KEY_REUSED");
            }
            return new Submission(repository.run(owner, replay.get().runId()), false);
        }
        var card = ledger.card(owner, cardId);
        if (start.getDayOfMonth() != cycleDay(owner, card.productKey())) {
            throw ApiError.invalid("INVALID_CYCLE_ANCHOR");
        }
        var policies = approved(owner, card.productKey()).stream()
                .sorted(Comparator.comparing(Version::effectiveFrom)).toList();
        var input = new Snapshot(ReconciliationEngine.VERSION, new Period(start, end), asOf, card.productKey(),
                policies, repository.coverage(cardId, asOf), repository.facts(cardId, asOf),
                repository.refunds(cardId), repository.links(cardId));
        String digest = digest(repository.json(input));
        var existing = repository.snapshotId(cardId, digest);
        UUID run = existing.orElseGet(UUID::randomUUID);
        if (existing.isEmpty()) {
            repository.store(owner, cardId, run, digest, input, new ReconciliationEngine(input).calculate());
            ledger.audit(owner, run, "RECONCILIATION_PUBLISHED");
        }
        repository.publish(cardId, input, run, key, requestDigest);
        return new Submission(repository.run(owner, run), existing.isEmpty());
    }

    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.NESTED)
    public Run reconcileScheduled(UUID owner, UUID card, Period cycle, LocalDate asOf) {
        return reconcile(owner, card, cycle.start(), cycle.endExclusive(), asOf, "automation-" + UUID.randomUUID()).run();
    }

    Period lastClosedCycle(UUID owner, UUID card, LocalDate scheduledDate) {
        return MonthlySchedule.lastClosedCycle(scheduledDate, cycleDay(owner, ledger.card(owner, card).productKey()));
    }

    private int cycleDay(UUID owner, String product) {
        return approved(owner, product).stream().mapToInt(version -> version.policy().cycleDay()).findFirst().orElse(1);
    }

    private List<Version> approved(UUID owner, String product) {
        if (!product.equals("SYNTHETIC")) {
            return List.of();
        }
        return repository.rules(owner, product).stream().flatMap(rule -> repository.versions(rule.id()).stream())
                .filter(Version::approved).toList();
    }

    private LedgerModels.Transaction cardTransaction(UUID owner, UUID card, UUID transaction) {
        var owned = ledger.transaction(owner, transaction);
        if (!owned.cardId().equals(card)) {
            throw ApiError.missing();
        }
        return owned.value();
    }

    private static Policy validatePolicy(Policy policy) {
        if (policy == null || policy.cycleDay() < 1 || policy.cycleDay() > 28 || policy.settlementDays() < 1
                || policy.settlementDays() > 60 || policy.rounding() == null || policy.rounding() == RoundingMode.UNNECESSARY
                || policy.merchantPercents() == null || policy.merchantPercents().size() > 100) {
            throw ApiError.invalid("INVALID_POLICY");
        }
        var merchants = new TreeMap<String, BigDecimal>();
        policy.merchantPercents().forEach((key, value) -> merchants.put(identifier(key), percent(value)));
        return new Policy(policy.cycleDay(), policy.settlementDays(), policy.rounding(), money(policy.minimumAmount()),
                money(policy.monthlyCap()), percent(policy.defaultPercent()), Map.copyOf(merchants),
                identifiers(policy.eligibleCategories()), identifiers(policy.excludedCategories()),
                identifiers(policy.excludedMerchants()));
    }

    private static List<String> identifiers(List<String> values) {
        if (values == null || values.size() > 100) {
            throw ApiError.invalid("INVALID_POLICY_IDENTIFIERS");
        }
        return values.stream().map(ReconciliationService::identifier).distinct().sorted().toList();
    }

    private static String identifier(String input) {
        if (input == null || !input.matches("[a-zA-Z][a-zA-Z0-9_-]{0,79}") ||
                !StatementParser.mask(input).equals(input)) {
            throw ApiError.invalid("INVALID_POLICY_IDENTIFIER");
        }
        return input;
    }

    private static BigDecimal money(BigDecimal value) {
        if (value == null || value.scale() > 2 || value.scale() < 0 || value.signum() < 0 ||
                value.precision() - value.scale() > 17) {
            throw ApiError.invalid("INVALID_MONEY");
        }
        return value.setScale(2);
    }

    private static BigDecimal percent(BigDecimal value) {
        if (value == null || value.scale() > 4 || value.scale() < 0 || value.signum() < 0 ||
                value.compareTo(new BigDecimal("100")) > 0) {
            throw ApiError.invalid("INVALID_PERCENTAGE");
        }
        return value.stripTrailingZeros().scale() < 0 ? value.setScale(0) : value.stripTrailingZeros();
    }

    private static void validateSource(String product, String source) {
        if (source == null || source.length() > 300 || !StatementParser.mask(source).equals(source)) {
            throw ApiError.invalid("INVALID_RULE_SOURCE");
        }
        if (product.equals("SYNTHETIC")) {
            if (!source.matches("synthetic:[a-zA-Z][a-zA-Z0-9/_-]{0,199}")) {
                throw ApiError.invalid("SYNTHETIC_SOURCE_REQUIRED");
            }
            return;
        }
        try {
            URI uri = URI.create(source);
            if (!"https".equals(uri.getScheme()) || !List.of("www.axisbank.com", "axisbank.com", "cug.axisbank.com")
                    .contains(Objects.requireNonNullElse(uri.getHost(), "")) || uri.getUserInfo() != null
                    || uri.getQuery() != null || uri.getPort() != -1) {
                throw ApiError.invalid("OFFICIAL_ISSUER_SOURCE_REQUIRED");
            }
        } catch (IllegalArgumentException error) {
            throw ApiError.invalid("OFFICIAL_ISSUER_SOURCE_REQUIRED");
        }
    }

    private static String evidence(String value) {
        if (value == null || value.isBlank() || value.length() > 200) {
            throw ApiError.invalid("EVIDENCE_REQUIRED");
        }
        var sanitized = StatementParser.mask(value);
        if (sanitized.isBlank()) {
            throw ApiError.invalid("EVIDENCE_REQUIRED");
        }
        return sanitized;
    }

    private static boolean valid(LocalDate date) {
        return date != null && date.getYear() >= 1900 && date.getYear() < 9999;
    }

    private static LocalDate parseDate(String value) {
        try {
            LocalDate date = LocalDate.parse(value);
            if (!valid(date) || !date.toString().equals(value)) {
                throw ApiError.invalid("INVALID_LINK_SUBJECT");
            }
            return date;
        } catch (java.time.format.DateTimeParseException error) {
            throw ApiError.invalid("INVALID_LINK_SUBJECT");
        }
    }

    private static UUID parseId(String value) {
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException error) {
            throw ApiError.invalid("INVALID_LINK_SUBJECT");
        }
    }

    private static String digest(String input) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(input.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException error) {
            throw new IllegalStateException("SHA-256 unavailable", error);
        }
    }
}
