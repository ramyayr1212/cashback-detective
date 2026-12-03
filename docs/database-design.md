# Database design

UUID primary keys unless stated otherwise. Every private row carries owner_id; card-scoped rows carry card_id. Refer to private parents using composite foreign keys with owner_id and, where applicable, card_id. Parents expose the corresponding unique key. IDs in this table are foreign keys where they reference another entity. All timestamps are timestamptz, statement and business dates are date, and date ranges use inclusive start and exclusive end. Use Flyway for migrations.

| Entity | Fields and relationships | Constraints and indexes |
| --- | --- | --- |
| account | id, login, password_hash, role, state | Unique normalized login. Issuer configuration approval requires curator role. |
| credit_card | id, owner_id, product_key, nickname, last_four optional, currency | MVP currency INR. Optional last_four exactly four digits; never use it for identity. Index owner_id. |
| statement | id, owner_id, card_id, keyed_digest, start_date, end_exclusive, issued_on, format, parser_version, state, temp_key, expires_at, coverage_state | Unique card+digest. Nonempty period when present. Index card+start_date and state+lease expiry for imports. Coverage counts only reviewed complete statements. |
| statement_row | id, statement_id, row_locator, sanitized fields, review_state, transaction_id optional | Unique statement+locator. Index transaction_id. Identity may link rows from overlapping statements. |
| transaction | id, card_id, issuer_reference optional | Unique card+verified issuer reference where present. Conservative candidate fingerprint indexed on current revisions, never unique. |
| transaction_revision | id, transaction_id, revision, merchant_id optional, merchant evidence, purchase_on, posted_on, signed_amount, currency, kind, masked description, source_row_id, supersedes_id | Unique transaction+revision. Nonzero amount. Debit positive and credit negative. Index card+posted_on and card+purchase_on. Original imported revision remains immutable after edits. |
| merchant | id, owner_id, normalized_name, optional issuer identifier and category evidence | Index owner+normalized_name. Identity confirmation needs provenance; alias text alone is advisory. |
| cashback_rule | id, product_key, policy_scope_key, mode | Unique product+scope+mode. One complete rule set per scope and date, with ordered clauses inside the version. Synthetic mode uses a dedicated fictitious product. |
| cashback_rule_version | id, rule_id, version_no, effective_range, publication_state, typed policy document, source URL/reference, source effective date and reviewed_at | Unique rule+version. Exclude overlapping effective ranges for approved versions of the same rule via GiST exclusion on rule UUID and daterange (btree_gist); if extension provisioning is unavailable, serialize approval on the parent row and check overlap in that transaction. Preserve referenced versions. |
| cashback_credit | id, transaction_id, source_revision_id, positive_amount, posted_on, currency, optional reward reference | Unique source_revision_id; run manifest chooses one revision per transaction. Eligible source kind CASHBACK_CREDIT only. |
| refund | id, card_id, purchase_transaction_id, expected_amount, currency, expected_on nullable, timing_basis, evidence_summary, revision | Positive expectation; supplied due date requires basis. Index card+expected_on and purchase_transaction_id. Serialize review of overlapping expectations for one purchase. |
| reconciliation_schedule | id, card_id, enabled, timezone, day_of_month, next_run_at | Unique card. Day 1–28. Index enabled+next_run_at. |
| reconciliation_run | id, card_id, horizon, as_of_date, mode, input_digest, manifest, state, lease_until | Unique card+input_digest. Index state+lease_until. Manifest freezes rule/revision IDs, cap context, coverage, refund snapshots, accepted links and engine version. Publish one current run per card and canonical nonoverlapping reporting horizon in one transaction; historical runs remain accessible. Cross-cycle credits and earlier cap usage can be included as inputs without publishing those earlier results twice. |
| published_run | card_id, canonical_horizon, run_id | Composite PK card+horizon; FK to run for the same card and horizon. |
| reconciliation_result | id, run_id, subject_type, subject_key, window_start, window_end, expected_amount nullable, credited_amount, status, reason_codes, trace | Unique run+subject_type+subject_key. Index run+status. Subjects are reward groups or expected refunds. Unknown expected amount stays null. |
| credit_allocation | id, run_id, result_id, credit_type, source_revision_id, positive_amount | Unique run+credit_type+source_revision_id for MVP whole-credit allocation. Result and allocation share run FK; validate eligible source kind and same currency. Multiple credits may apply to one result. |
| review_link | id, card_id, subject_type, subject_key, source_revision_id, decision, revision | Unique active link for a credit source. Owner-confirmed links resolve candidates subject to validation; changes create a new run digest. |
| discrepancy | id, result_id, reason_code, signed_delta, reviewed_at optional | Unique result_id. Create only for potential discrepancy; delta is expected minus observed. |
| audit_event | id, owner_id, actor_id nullable, action, entity_type, entity_id, run_id nullable, occurred_at, minimal redacted metadata | Index owner+occurred_at and run_id. Append-only for normal application roles. Account purge deletes owner-scoped audit and ledger data. |

Amounts persisted as NUMERIC(19,2) for INR after validated rounding; rate fractions and required intermediate values use exact BigDecimal with an explicit scale and rounding step in the policy. Reject amounts outside supported bounds and cross-currency links. Review links and allocations use whole credit entries; if a single credit genuinely spans unsupported groups, combine into a source-supported aggregate group or hold for review. Derived record and deletion dependencies are explicit: purge affected results and run snapshots before removing source rows, then recompute remaining scope. Do not cascade unrelated card or account records.

## Relationship map

```mermaid
erDiagram
  ACCOUNT ||--o{ CREDIT_CARD : owns
  CREDIT_CARD ||--o{ STATEMENT : receives
  STATEMENT ||--o{ STATEMENT_ROW : contains
  TRANSACTION o|--o{ STATEMENT_ROW : reconciles
  CREDIT_CARD ||--o{ TRANSACTION : records
  TRANSACTION ||--|{ TRANSACTION_REVISION : versions
  MERCHANT o|--o{ TRANSACTION_REVISION : classifies
  CASHBACK_RULE ||--|{ CASHBACK_RULE_VERSION : versions
  TRANSACTION_REVISION ||--o| CASHBACK_CREDIT : identifies
  TRANSACTION ||--o{ REFUND : expects
  CREDIT_CARD ||--o{ RECONCILIATION_RUN : runs
  RECONCILIATION_RUN ||--o{ RECONCILIATION_RESULT : produces
  RECONCILIATION_RESULT ||--o{ CREDIT_ALLOCATION : cites
  TRANSACTION_REVISION ||--o{ CREDIT_ALLOCATION : provides
  RECONCILIATION_RESULT ||--o| DISCREPANCY : flags
  ACCOUNT ||--o{ AUDIT_EVENT : owns
```
