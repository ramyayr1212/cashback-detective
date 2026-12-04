# System architecture

## Components and boundaries

| Component | Responsibility |
| --- | --- |
| React + TypeScript + Tailwind | Routes, accessible forms, review queues, filters, status explanations and download actions. Display decimal strings exactly. The browser holds no authoritative reconciliation logic. |
| Spring Boot web and security | Same-origin static UI and JSON API, session authentication, CSRF, ownership checks, input validation and safe errors. |
| Import module | Quarantine and bound uploads. Select PDFBox, Commons CSV or POI adapter for the declared format. Stage normalized rows with provenance, report warnings and commit reviewed rows atomically. |
| Rule and ledger module | Keep a versioned transaction ledger, merchant evidence and immutable approved issuer rules. |
| Reconciliation module | Build immutable input snapshots, compute results in Java decimal arithmetic and publish explanations. Accept manual and monthly triggers through the same service. |
| Reporting module | Query results and generate masked exports and editable complaint text on demand. |
| PostgreSQL + Flyway | Persist data, provenance, job state and audit events. Enforce ownership relationships, uniqueness and transactional consistency. |
| Private temporary storage | Local profile quarantine holds uploads with expiry outside the repository. The synthetic Compose profile uses bounded temporary storage and accepts bundled fixtures only. |

```mermaid
flowchart LR
  U[Cardholder] -->|HTTPS or loopback dev| UI[React browser UI]
  UI -->|Same-origin REST and session| WEB[Spring Boot controllers and security]
  subgraph APP[One Spring Boot application]
    WEB --> I[Import and review]
    WEB --> L[Ledger and rules]
    WEB --> R[Reconciliation]
    WEB --> Q[Queries and reports]
    J[Bounded workers and monthly scheduler] --> I
    J --> R
    I --> L
    R --> L
  end
  I --> V[Private temporary volume]
  I --> DB[(PostgreSQL)]
  L --> DB
  R --> DB
  Q --> DB
```

```mermaid
sequenceDiagram
  actor User
  participant UI as React
  participant API as Spring Boot
  participant Worker as Bounded worker
  participant DB as PostgreSQL
  User->>UI: Upload statement
  UI->>API: Submit supported file
  API->>DB: Persist queued import
  API-->>UI: 202 and statement ID
  Worker->>DB: Claim import and store normalized preview
  UI->>API: Review and confirm preview
  API->>DB: Commit accepted ledger revisions and coverage
  User->>UI: Start reconciliation
  UI->>API: Request run and poll status
  API->>DB: Store immutable run manifest
  Worker->>DB: Claim run and read frozen inputs
  Worker->>DB: Publish results and audit atomically
  API-->>UI: Results with trace and status
  UI-->>User: Review evidence and export draft
```

Import workers claim queued rows with PostgreSQL row locks. Reconciliation uses transactions, card locks and idempotent publication. The monthly scheduler records due slots and execution attempts in PostgreSQL. Each card and reconciliation horizon has one currently published successful run. Dashboard totals consume one compatible result snapshot per card and horizon, never historical revisions together. Scheduled jobs use the same snapshot and publication workflow as manual runs. Local development uses Compose for PostgreSQL. The packaged release serves the UI from Spring Boot. The loopback Compose release gives PostgreSQL a private internal network and gives the app a restricted database role. A hosted release requires a TLS reverse proxy. See the [deployment configuration](07-deployment.md).

## Fit for one developer

Two runtime services are sufficient: the application and PostgreSQL. Keep package boundaries and bounded task execution inside Spring Boot. Fully distributed messaging, a rules DSL, a separate frontend hosting service and an external scheduler would add interfaces, failure modes and deployment milestones. A dedicated parser worker process can be introduced if private deployment requires stronger resource isolation. Keep the public demo synthetic-only with uploads disabled.
