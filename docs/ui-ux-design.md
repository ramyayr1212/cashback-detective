# UI and UX design

## Visual system and navigation

Use a white and slate layout with ink text (#0F172A), muted text (#475569), slate surfaces (#F8FAFC) and teal actions (#0F766E with white text). Use dark green, amber, red and slate status text on light tinted surfaces with icons and labels. Verify 4.5:1 text contrast and 3:1 focus/non-text contrast during Build. Use tabular figures and consistent Indian currency formatting. Left navigation groups Overview, Statements, Cashback, Refunds and Reports; Settings contains rules and privacy. Complaint drafting is a contextual action from a result.

Desktop uses a persistent rail, 12-column content grid and optional side detail pane. At tablet widths collapse the rail into a labeled menu. On mobile use Overview, Statements and Refunds shortcuts plus a More menu. Stack panels, replace tables with labeled rows/cards, and open details in a full-page route. Preserve search, filters and scroll on back navigation. Forms use persistent labels, inline errors and an accessible summary. Background job status is announced politely, progress survives navigation, and destructive dialogs return focus on dismissal. No raw uploads are displayed or linked.

## Responsive low-fidelity wireframes

Each pair shows reading order and placement. Brackets denote controls. The desktop app shell is shared except on the public landing page.

```text
LANDING · /                             MOBILE
Logo             [Sign in]              Logo           [Sign in]
Understand your cashback                Understand your cashback
Short description    Result preview     Short description
[Open synthetic demo]                   [Open synthetic demo]
How it works: Import > Review > Act     Result preview
Data handling                           How it works + data handling

DASHBOARD · /dashboard                  MOBILE
Rail | Overview           [Import]      Overview       [Import]
     | [Card] [Cycle] [Status]          [Filters] Active filter summary
     | Expected | Credited | Review     Expected / Credited / Review
     | Credit trend  | Open refunds     Credit trend
     | Recent results                   Open refunds + recent results

STATEMENT UPLOAD · /statements/new      MOBILE
Rail | Import statement                 Import statement
     | [Select card] [Choose file]      [Select card]
     | Supported formats and limits     [Choose file] formats and limits
     | [Upload]   Status and warnings   [Upload] Status and warnings
     | [Review imported rows]           [Review imported rows]

TRANSACTION REVIEW · /statements/:id    MOBILE
Rail | Review statement [Confirm]       Review statement
     | [All] [Needs review] [Search]    [Filters] [Search]
     | Rows and selection | Details     Row cards [Open row]
     | Coverage and unresolved counts   Full-page details [Save correction]
     | [Confirm ledger and coverage]     Coverage [Confirm ledger and coverage]

CASHBACK ANALYSIS · /cashback            MOBILE
Rail | Cashback [Card] [Cycle] [Run]    Cashback [Run] [Filters]
     | Expected | Credited | Pending    Expected / Credited / Pending
     | Results table  | Trace panel     Result cards [Open]
     | Rule / window / coverage         Trace page: Rule / window / coverage

MISSING CASHBACK · /cashback/flags       MOBILE
Rail | Potential discrepancies          Potential discrepancies [Filters]
     | [Card] [Cycle] [Reason]          List: difference, status and due date
     | Flag list  | Evidence and delta  Detail: window, source and reason
     |            | [Prepare draft]     [Prepare draft]

REFUND TRACKER · /refunds                MOBILE
Rail | Refunds [Record expectation]     Refunds [Record expectation]
     | Outstanding | Potentially late   Outstanding / Potentially late
     | Case list | Purchase and credits Case cards [Open case]
     |           | [Review credit]      Full-page timeline [Review credit]

COMPLAINT GENERATOR · /complaints/new    MOBILE
Rail | Prepare complaint draft          Prepare complaint draft
     | [Subject]     | Masked evidence  Masked evidence summary [Expand]
     | [Body editor] | Unresolved facts [Subject] [Body editor]
     | [Copy draft] [Download report]   [Copy draft] [Download report]

RULE CONFIGURATION · /settings/rules    MOBILE
Rail | Rules [Product] [New version]    Rules [Product] [New version]
     | Versions | Source and dates      Version cards [Open]
     |          | Clauses and validation Source / dates / clauses / validation
     |          | [Submit approval]     [Submit approval] for authorized users

REPORTS AND SETTINGS · /reports, /settings
Rail | Reports [Card] [Cycle]            Mobile Reports: [Filters] > [Export]
     | Summary preview [Export]          Mobile Settings: Cards > Monthly run
     | Settings: Cards | Monthly run       > Privacy and deletion
     | Privacy and deletion              Accessible confirmation for deletions
```

## Result and empty-state behavior

Show Matched, Pending, Potential discrepancy or Insufficient information in text. A result detail explains what was observed, what rule or user-supplied due date applies and which evidence is missing. Unknown totals render as “Unknown” and are excluded from known sums with a count. Empty dashboards link to import. Missing later statements link to the relevant period. Publish draft-generation actions only when the data supports the wording shown, and identify any unresolved facts in the preview. Mobile charts have a tabular equivalent. Rules show public source citations and effective dates; only authorized curators can publish.

## Milestone 4.4 implementation

The workspace uses emerald actions, neutral surfaces, system fonts, consistent Lucide icons and a persistent desktop rail. Mobile uses a labeled navigation menu and stacks metrics and record details. Financial status uses text and icons. The chart has a text disclosure with exact values. Focus moves into the workspace on route changes, and an explicit skip link is available.

The frontend displays actual cycle-level cashback credits separately from per-purchase expected calculations. It provides editable masked drafts for supported overdue findings. Manual review requires evidence before linking a credit. The local demo uses the approved synthetic fixtures, and the unverified issuer example remains labeled as synthetic data. Settings uses the backend's reauthenticated card and statement deletion contracts. Account deletion, password changes, scheduler and downloadable reports remain unavailable.

Observed browser sizes, accessibility results and screenshot paths are recorded in the [Build guide](04-build.md#milestone-44--frontend-development).
