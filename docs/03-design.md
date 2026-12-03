# Stage 3 · Design

Cashback Detective · Codex 1-Month Build Challenge

Stage 2 approved. Stage 3 design awaits approval. Submission target January 2, 2027.

## Deliverables and traceability

| Design activity | Deliverable | Stage 1 and Stage 2 alignment |
| --- | --- | --- |
| System architecture | [Architecture and data flow](architecture.md) | F01–F10, N05. Modular monolith with a two-service release. |
| Database | [Entities, relationships and constraints](database-design.md) | F02–F07, F10, N01 and N03. Stable identity, decimal values, immutable evidence and safe retries. |
| API | [REST contracts](api-design.md) | F01–F10. Import, review, rule configuration, reconciliation, filters, refunds, exports and jobs. |
| UI/UX | [Responsive wireframes](ui-ux-design.md) | F01–F03, F06–F09 and N04. All ten requested surfaces and accessible status handling. |
| Reconciliation | [Deterministic engine](reconciliation-engine.md) | F03–F07 and N03. Issuer-mode rules require verified evidence. |
| Security and privacy | [Security design](security-design.md) | N01, N02, N06. Local document handling, validation, isolation, redaction and deletion. |
| Testing | [Test matrix and expected results](test-cases.md) | N03–N06. Golden fixtures, API/integration, browser, security and release cases. |
| Decisions | [Architecture decisions](architecture-decisions.md) | Stage 2 baseline, alternatives and month-one trade-offs. |

Read alongside the [Stage 1 requirements](01-understand.md) and [Stage 2 plan](02-plan.md). Proposed limits, retention periods and design changes are recorded here for review. Test scenarios describe expected future behavior.

## Remaining dependencies and limitations

- JDK 21, Maven Wrapper, Docker and Compose remain build prerequisites. Verify and pin Node/npm and build packages during setup. PostgreSQL is planned in Compose. A native client and public hosting are optional.
- Verify issuer effective dates, merchant identifiers, cap and reversal handling, and settlement anchors before enabling card-specific calculations. If a statement omits evidence needed for a decision, show insufficient information.
- Support one text-PDF layout plus documented CSV and XLSX schemas. OCR, split allocation across unsupported reward groups, live bank feeds and automated complaint submission remain outside the MVP.
- Validate parser resource boundaries, deletion behavior, hosted demo controls, contrast and small-screen usability during Build and release checks. Mermaid diagrams and wireframes are design artifacts. They have no runtime verification.
- The remaining official competition lifecycle definitions are still pending.

## Recommended Build order

1. After approval, provision and pin JDK 21, Maven Wrapper, Node and Compose. Establish CI, Flyway and a clean app startup.
2. Implement one synthetic PDF vertical slice through reviewed import, ledger persistence, deterministic reconciliation and result trace. Run duplicate, cap, deadline and authorization tests before expanding scope.
3. Add verified issuer rule versions only after source review. Add supported CSV/XLSX, refunds, draft/report and scheduler, then rehearse synthetic release and restore.

Stage 4 work and software installation require approval.
