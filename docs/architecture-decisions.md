# Architecture decisions

Proposed decisions for Stage 3 approval.

| ID | Decision | Alternatives considered and trade-off |
| --- | --- | --- |
| ADR-01 | One Spring Boot deployable serving a React SPA and API | Separate frontend hosting increases cross-origin and deployment work. A server-rendered UI is simpler operationally but would depart from the approved React stack. One deployable couples release timing and simplifies sessions and rollout. |
| ADR-02 | PostgreSQL with Flyway and relational constraints | SQLite reduces setup but would change the approved stack and leave PostgreSQL concurrency untested. Managing Postgres requires Compose and backup rehearsals. |
| ADR-03 | Typed versioned policy records and deterministic BigDecimal calculation | Hardcoded issuer conditions hinder review. A general rule language increases ambiguity and implementation time. Typed records impose a review step when a new rule concept is needed. |
| ADR-04 | Immutable ledger revisions and reproducible run snapshots | Overwriting normalized values saves space but loses evidence behind earlier outputs. Full event sourcing adds reconstruction complexity. Targeted immutable revisions and manifests preserve traceability with manageable retention. |
| ADR-05 | Whole-credit allocation inside source-supported groups | Heuristic amount matching can produce false results. Optimizing arbitrary splits introduces ambiguous outcomes. Unresolved cross-group credits remain reviewable. |
| ADR-06 | PostgreSQL-backed tasks and scheduling inside the application | Synchronous parsing or reconciliation would tie work to request lifetimes. An external queue adds another service. Bounded workers and leases require testing cancellation and retries. |
| ADR-07 | Same-origin server sessions and local/private document handling | External identity or storage would add integration and privacy work. Built-in sessions need password security and CSRF controls. Scope data using owner and card checks through browser, API and worker flows. |
| ADR-08 | Reproducible local release plus an optional seeded demo | A public private-data upload service would require stronger infrastructure. A seeded demo sacrifices upload interactivity online while demonstrating end-to-end results. Local synthetic runs exercise all supported imports. |
