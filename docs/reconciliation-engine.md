# Deterministic reconciliation engine

## Inputs and source verification

Freeze card, selected horizon, as-of calendar date, engine version, statement coverage, ledger revisions, accepted credit links, expected refund revisions and approved rule versions. Include earlier cycle or cap-period inputs needed to decide the selected horizon. Use an explicit date basis per rule and record the source URL, applicable interval, credit grouping basis, inclusivity, settlement adjustment, cap/reset scope, exclusions, reversal handling and rounding step. Curator review must establish each value from issuer documentation. Missing values block the decisions that depend on them. Fictional fixtures use a separate product key and cannot be selected for the Flipkart Axis Bank card.

## Processing order

1. Normalize signed ledger rows and tag each with origin. Repeated file digests reuse the reviewed import. Merge rows only with a verified shared transaction reference or confirmed duplicate decision. Preserve real identical purchases. Unresolved overlap and ambiguous rows reduce evidence coverage for the affected calculation.
2. Select the approved rule version whose half-open effective interval contains the configured transaction date. If the required date or version is missing, mark affected results insufficient. Derive statement cycles from verified dates, and derive cap periods from the rule's anchored boundaries. Do not extrapolate missing opening cap usage.
3. Classify each purchase from the exact evidence required by the rule, such as issuer merchant identity or category. Merchant-name suggestions may be reviewed. Apply verified exclusions and ordered eligibility clauses. If unknown data could change eligibility or rate, withhold the affected expectation.
4. Process source-described reversals and adjustments on their applicable dates. A linked partial refund reduces the base or posts a reward adjustment only according to verified policy. Unmatched returns or undefined cap reinstatement create an evidence gap. Sort by policy sequence; use stable IDs for deterministic ties only when the choice cannot change a result. If policy ordering is material and unresolved, flag uncertainty.
5. Calculate the base times exact decimal rate, then apply eligible caps and explicit rounding in the verified order. Track consumed and remaining cap by cap scope and period. A positive cap bounds the eligible award; trace unrounded, rounded and capped values. Unknown cap state propagates to later purchases whose amount it can affect.
6. Build expected credit groups and derive due dates from approved rules and verified statement anchors. Include a window's final day; an unmatched credit becomes potentially overdue only after that day with complete coverage. If working-day rules apply, require the documented calendar. Keep original expectation and adjustment amounts visible.
7. Match verified credit references and confirmed links first. For the remaining credits apply documented account, currency, date and group constraints. Accept only unambiguous placement in a source-supported group. Sum multiple distinct credits within a group. Do not guess a matching subset from amount alone. An excess credit can be attributed only with adequate evidence; late matched credits remain traceable with a lateness reason. No credit entry can be assigned to two results in a run.
8. Track each explicitly expected refund independently. Match refund-credit entries to linked purchases or owner-reviewed links across cycles. Sum distinct credited amounts and compute expected minus credited. A missing due date or coverage blocks an overdue claim, but a fully linked credit still establishes a match. Cashback reversals and merchant refunds use distinct transaction kinds.
9. Publish results and allocations atomically. Record expected and credited amounts, signed difference, trigger, rule/ledger revisions, dates, rounding, coverage gaps and reason codes. Retries reuse the same input digest. Reconciliation of later statements publishes a new snapshot; the prior run stays auditable until deletion.

## Status precedence

| Status | Decision |
| --- | --- |
| MATCHED | Reliable expectation and unambiguous credits reconcile exactly, including a deterministically ineligible zero-reward case with no attributable credit. A linked fully credited refund can match without a due date. |
| INSUFFICIENT_INFORMATION | Missing terms, amount, ambiguous match, missing due date for unresolved balance, or incomplete elapsed coverage prevents a conclusion. Store unknown amounts as null. |
| PENDING | Reliable expectation remains partly or wholly outstanding, the deadline is known and still open, and the evidence through the as-of date supports the observed balance. |
| POTENTIAL_DISCREPANCY | Reliable outstanding amount after an evidenced deadline and complete coverage, or a reliably attributable excess credit. This status signals evidence for review. |

For refunds confirmed after the deadline, show matched and retain the actual posting date. Surface aging, shortfall, reversal and late settlement separately from the four status labels. Reconcile only the current card and authorized source scope.

## Milestone 4.3 implementation

- A curator can create immutable approved synthetic versions. Each version supplies a labeled source reference, half-open effective dates, the monthly anchor day (1–28), settlement days, rounding, minimum purchase amount, cap, rates and eligibility/exclusion lists. The curator reviews synthetic provenance. An official Axis Bank domain URL can be recorded on an issuer draft. It does not verify the terms, and issuer approval and application are blocked in this milestone.
- The supported synthetic policy uses the posted date to select a version and cycle. Before settlement, an open cycle shows a running expectation. Monthly caps apply to the entire anchored cycle even across a rate change. Round each known eligible award to two decimals, then consume the remaining cap. Ordering in the trace is posted date followed by stable ledger ID. The cycle total is the reconciliation subject. A changed cap within the cycle or a missing applicable period prevents a definitive result.
- Settlement opens at the first day after the last day of the cycle. A five-day window beginning March 1 ends March 5 inclusive. Sufficient reviewed coverage is required for an overdue result. Overlapping windows, potentially late unassigned credits and evidence gaps route to review. Posted dates establish an aggregate credit candidate; they cannot establish that any specific purchase was rewarded.
- Merchant identity and category are explicitly reviewed per ledger revision. Unlinked refunds or reversals that could change the eligible base block the affected calculation. For synthetic policy, a linked refund or negative reversal reduces the purchase base through the selected as-of date and cap usage is recomputed in that snapshot. Issuer-specific date bases, cap restoration rules and working-day calendars need source review and implementation before enablement.
- Create at most one editable refund expectation per purchase. A credit needs a reviewed link to settle the case. The engine shows possible credits without allocating by amount. A missing date blocks an overdue claim. Full or partial credits can arrive in later cycles, and results belong to the original purchase cycle. Rerun that cycle after later imports. A reviewed link applies to one subject and current credit revision and can be revised explicitly.
- Runs are computed synchronously inside one transaction and published as immutable snapshots with relational result and allocation keys. Row locks serialize same-card input changes. Identical inputs reuse a run, and incompatible use of an idempotency key fails. Current publishing cannot move backward to an earlier as-of date while a newer snapshot is published. Input changes invalidate the current view; historical results remain readable until relevant financial data is deleted.
- Complaint drafts accept currently published overdue shortfalls only. They include dates, masked card reference, trace amounts and IDs for supporting statement rows. No mail sender exists.

### Synthetic examples

| Case | Calculation | Result |
| --- | --- | --- |
| February cycle | 17,680.00 × 10% = 1,768.00; 0.00 observed after March 5 with reviewed coverage | POTENTIAL_DISCREPANCY, 1,768.00 INR short |
| March cycle | 9,600.00 × 12.5% = 1,200.00; bill payment excluded; 600.00 observed | POTENTIAL_DISCREPANCY, 600.00 INR short |
| May cycle | 25,000.00 × 10% = 2,500.00, capped at 2,000.00; 2,000.00 observed | MATCHED |
| Partial refund | 500.00 expected; 200.00 linked by review; deadline elapsed and coverage complete | POTENTIAL_DISCREPANCY, 300.00 INR short |

See the [synthetic fixture instructions](../fixtures/synthetic/reconciliation/README.md) and [observed verification](04-build.md#milestone-43--cashback-and-refund-reconciliation).
