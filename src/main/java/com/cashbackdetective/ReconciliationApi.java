package com.cashbackdetective;

import static com.cashbackdetective.ReconModels.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.net.URI;
import java.time.LocalDate;
import java.util.*;
import java.util.function.Function;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
class ReconciliationApi {
    private final LedgerRepository ledger;
    private final ReconRepository repository;
    private final ReconciliationService service;
    private final ComplaintService complaints;
    private final WorkspaceAccounts accounts;
    private final RequestBudgets budgets;

    ReconciliationApi(LedgerRepository ledger, ReconRepository repository, ReconciliationService service,
                      ComplaintService complaints, WorkspaceAccounts accounts, RequestBudgets budgets) {
        this.ledger = ledger;
        this.repository = repository;
        this.service = service;
        this.complaints = complaints;
        this.accounts = accounts;
        this.budgets = budgets;
    }

    record NewRule(@NotBlank @Size(max = 40) String productKey) {}
    record NewVersion(@NotNull LocalDate effectiveFrom, @NotNull LocalDate effectiveToExclusive,
                      @NotBlank @Size(max = 300) String source, @NotNull Policy policy) {}
    record Approval(@NotBlank @Size(max = 200) String reviewNote) {}
    record ClassificationInput(@NotNull @Min(1) Integer ledgerRevision, @Size(max = 80) String merchant,
                               @Size(max = 80) String category, boolean excluded, @NotBlank @Size(max = 200) String evidence) {}
    record NewRefund(@NotNull UUID purchaseId, @NotNull BigDecimal expectedAmount, LocalDate dueOn,
                     @NotNull Timing timingBasis, @NotBlank @Size(max = 200) String evidence) {}
    record UpdateRefund(@NotNull @Min(1) Integer revision, @NotNull BigDecimal expectedAmount, LocalDate dueOn,
                        @NotNull Timing timingBasis, @NotBlank @Size(max = 200) String evidence) {}
    record LinkInput(@NotNull @Min(1) Integer ledgerRevision, @NotNull @Min(0) Integer revision,
                     @NotNull LinkType subjectType, @Size(max = 40) String subjectKey, @NotBlank @Size(max = 200) String reason) {}
    record RunInput(@NotNull LocalDate periodStart, @NotNull LocalDate periodEndExclusive, @NotNull LocalDate asOf) {}
    record DraftInput(@NotEmpty @Size(max = 10) List<@NotNull UUID> resultIds) {}
    record RefundView(Refund expectation, Result latestResult) {}
    record Totals(String expectedAmount, String creditedAmount, long unknownExpected, Map<Status, Long> counts) {}
    record Dashboard(String currency, Totals cashback, Totals refunds, List<UUID> currentRunIds) {}

    @GetMapping("/rules")
    List<Rule> rules(Authentication user, @RequestParam(required = false) String productKey) {
        return repository.rules(owner(user), productKey);
    }

    @PostMapping("/rules")
    @ResponseStatus(HttpStatus.CREATED)
    Rule createRule(Authentication user, @RequestBody @Valid NewRule input) {
        requireCurator(user);
        return service.createRule(owner(user), input.productKey());
    }

    @GetMapping("/rules/{id}/versions")
    List<Version> versions(Authentication user, @PathVariable UUID id, @RequestParam(required = false) LocalDate asOf) {
        repository.rule(owner(user), id);
        return repository.versions(id).stream().filter(version -> asOf == null ||
                (!asOf.isBefore(version.effectiveFrom()) && asOf.isBefore(version.effectiveToExclusive()))).toList();
    }

    @PostMapping("/rules/{id}/versions")
    @ResponseStatus(HttpStatus.CREATED)
    Version createVersion(Authentication user, @PathVariable UUID id, @RequestBody @Valid NewVersion input) {
        requireCurator(user);
        return service.createVersion(owner(user), id, input.effectiveFrom(), input.effectiveToExclusive(),
                input.source(), input.policy());
    }

    @PostMapping("/rules/{id}/versions/{version}/approval")
    Version approve(Authentication user, @PathVariable UUID id, @PathVariable UUID version,
                    @RequestBody @Valid Approval approval) {
        requireCurator(user);
        return service.approve(owner(user), id, version, approval.reviewNote());
    }

    @PutMapping("/cards/{card}/transactions/{transaction}/classification")
    Classification classify(Authentication user, @PathVariable UUID card, @PathVariable UUID transaction,
                            @RequestBody @Valid ClassificationInput input) {
        return service.classify(owner(user), card, transaction, input.ledgerRevision(), input.merchant(),
                input.category(), input.excluded(), input.evidence());
    }

    @PostMapping("/cards/{card}/refunds")
    @ResponseStatus(HttpStatus.CREATED)
    Refund createRefund(Authentication user, @PathVariable UUID card, @RequestBody @Valid NewRefund input) {
        return service.createRefund(owner(user), card, input.purchaseId(), input.expectedAmount(), input.dueOn(),
                input.timingBasis(), input.evidence());
    }

    @PatchMapping("/refunds/{id}")
    Refund updateRefund(Authentication user, @PathVariable UUID id, @RequestBody @Valid UpdateRefund input) {
        return service.updateRefund(owner(user), id, input.revision(), input.expectedAmount(),
                input.dueOn(), input.timingBasis(), input.evidence());
    }

    @GetMapping("/cards/{card}/refunds")
    LedgerModels.Page<RefundView> refunds(Authentication user, @PathVariable UUID card,
            @RequestParam(required = false) Status status, @RequestParam(required = false) LocalDate cycle,
            @RequestParam(required = false) UUID cursor, @RequestParam(defaultValue = "25") int size) {
        int limit = size(size);
        UUID owner = owner(user);
        ledger.requireCard(owner, card, false);
        var current = published(owner, card, cycle, null);
        var byRefund = new HashMap<String, Result>();
        for (var result : current) {
            if (result.finding().subjectType() == Subject.REFUND) {
                byRefund.put(result.finding().subjectKey(), result);
            }
        }
        var views = repository.refunds(card).stream()
                .sorted(Comparator.comparing(refund -> refund.id().toString()))
                .filter(refund -> cursor == null || refund.id().toString().compareTo(cursor.toString()) > 0)
                .map(refund -> new RefundView(refund, byRefund.get(refund.id().toString())))
                .filter(view -> (cycle == null && status == null) || (view.latestResult() != null &&
                        (status == null || view.latestResult().finding().status() == status)))
                .limit(limit + 1L).toList();
        return page(views, limit, view -> view.expectation().id());
    }

    @GetMapping("/cards/{card}/credit-links")
    List<Link> links(Authentication user, @PathVariable UUID card) {
        ledger.requireCard(owner(user), card, false);
        return repository.links(card);
    }

    @PutMapping("/cards/{card}/credit-links/{credit}")
    Link link(Authentication user, @PathVariable UUID card, @PathVariable UUID credit, @RequestBody @Valid LinkInput input) {
        return service.link(owner(user), card, credit, input.ledgerRevision(), input.revision(),
                input.subjectType(), input.subjectKey(), input.reason());
    }

    @PostMapping("/cards/{card}/runs")
    ResponseEntity<Run> run(Authentication user, @PathVariable UUID card,
            @RequestHeader(value = "Idempotency-Key", required = false) String key, @RequestBody @Valid RunInput input) {
        String requestKey = key;
        if (accounts.syntheticDemo()) {
            budgets.demoReconciliation(user.getName());
            requestKey = "demo-manual-" + UUID.randomUUID();
        }
        var submission = service.reconcile(owner(user), card, input.periodStart(), input.periodEndExclusive(), input.asOf(), requestKey);
        return submission.created() ? ResponseEntity.accepted()
                .location(URI.create("/api/v1/runs/" + submission.run().id())).body(submission.run())
                : ResponseEntity.ok(submission.run());
    }

    @GetMapping("/runs/{id}")
    Run run(Authentication user, @PathVariable UUID id) {
        return repository.run(owner(user), id);
    }

    @GetMapping("/runs/{id}/results")
    LedgerModels.Page<Result> results(Authentication user, @PathVariable UUID id,
            @RequestParam(required = false) Status status, @RequestParam(required = false) Subject subjectType,
            @RequestParam(required = false) UUID cursor, @RequestParam(defaultValue = "25") int size) {
        UUID owner = owner(user);
        int limit = size(size);
        repository.run(owner, id);
        return page(repository.results(owner, id, status, subjectType, cursor, limit + 1), limit, Result::id);
    }

    @GetMapping("/results/{id}")
    Result result(Authentication user, @PathVariable UUID id) {
        return repository.result(owner(user), id);
    }

    @GetMapping("/discrepancies/{id}")
    Result discrepancy(Authentication user, @PathVariable UUID id) {
        var result = repository.result(owner(user), id);
        if (result.finding().status() != Status.POTENTIAL_DISCREPANCY) {
            throw ApiError.missing();
        }
        return result;
    }

    @GetMapping("/discrepancies")
    LedgerModels.Page<Result> discrepancies(Authentication user, @RequestParam(required = false) UUID cardId,
            @RequestParam(required = false) LocalDate cycle, @RequestParam(required = false) UUID cursor,
            @RequestParam(defaultValue = "25") int size) {
        int limit = size(size);
        UUID owner = owner(user);
        if (cardId != null) {
            ledger.requireCard(owner, cardId, false);
        }
        return page(repository.published(owner, cardId, cycle, Status.POTENTIAL_DISCREPANCY, cursor, limit + 1),
                limit, Result::id);
    }

    @GetMapping("/dashboard")
    Dashboard dashboard(Authentication user, @RequestParam(required = false) UUID cardId,
            @RequestParam(required = false) LocalDate cycle, @RequestParam(required = false) Status status) {
        var results = published(owner(user), cardId, cycle, status);
        return new Dashboard("INR", totals(results, Subject.CASHBACK), totals(results, Subject.REFUND),
                results.stream().map(Result::runId).distinct().toList());
    }

    @GetMapping("/dashboard/merchant-matches")
    List<UUID> merchantMatches(Authentication user, @RequestParam(required = false) UUID cardId,
                               @RequestParam String merchant) {
        var owner = owner(user);
        if (cardId != null) {
            ledger.requireCard(owner, cardId, false);
        }
        var term = merchant.strip().toLowerCase(Locale.ROOT);
        if (term.isBlank() || term.length() > 80) {
            throw ApiError.invalid("INVALID_MERCHANT_SEARCH");
        }
        var matches = repository.merchantMatches(owner, cardId, term);
        if (matches.size() > 5000) {
            throw ApiError.invalid("FILTER_REQUIRED");
        }
        return matches;
    }

    @PostMapping("/complaint-drafts")
    ComplaintService.Draft complaint(Authentication user, @RequestBody @Valid DraftInput input) {
        return complaints.draft(owner(user), input.resultIds());
    }

    private List<Result> published(UUID owner, UUID card, LocalDate cycle, Status status) {
        if (card != null) {
            ledger.requireCard(owner, card, false);
        }
        var results = repository.published(owner, card, cycle, status, null, 5001);
        if (results.size() > 5000) {
            throw ApiError.invalid("FILTER_REQUIRED");
        }
        return results;
    }

    private static Totals totals(List<Result> results, Subject subject) {
        BigDecimal expected = new BigDecimal("0.00");
        BigDecimal credited = new BigDecimal("0.00");
        long unknown = 0;
        var counts = new EnumMap<Status, Long>(Status.class);
        for (var result : results) {
            var item = result.finding();
            if (item.subjectType() != subject) {
                continue;
            }
            if (item.expectedAmount() == null) {
                unknown++;
            } else {
                expected = expected.add(item.expectedAmount());
            }
            credited = credited.add(item.creditedAmount());
            counts.merge(item.status(), 1L, Long::sum);
        }
        return new Totals(expected.toPlainString(), credited.toPlainString(), unknown, counts);
    }

    private UUID owner(Authentication user) {
        return ledger.owner(user.getName());
    }

    private static void requireCurator(Authentication user) {
        if (user.getAuthorities().stream().noneMatch(authority -> authority.getAuthority().equals("ROLE_CURATOR"))) {
            throw new ApiError(HttpStatus.FORBIDDEN, "CURATOR_REQUIRED");
        }
    }

    private static int size(int size) {
        if (size < 1 || size > 100) {
            throw ApiError.invalid("INVALID_PAGE_SIZE");
        }
        return size;
    }

    private static <T> LedgerModels.Page<T> page(List<T> items, int size, Function<T, UUID> id) {
        return items.size() > size ? new LedgerModels.Page<>(items.subList(0, size), id.apply(items.get(size - 1)).toString())
                : new LedgerModels.Page<>(items, null);
    }
}
