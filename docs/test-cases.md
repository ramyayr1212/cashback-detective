# Testing design

All cases are planned and unexecuted. Use synthetic documents and independently authored financial expectations. Fictional policy P belongs to a test product with an eligible rate of 5%, a 12.00 INR cycle cap, full and partial adjustments before settlement on linked reversals, and a settlement window ending December 5, 2026 inclusive. P rounds each purchase with HALF_UP at two decimals before applying its cap. Verified bank rules will have separate source-backed cases. Unless stated, coverage is complete through the as-of date.

| ID / layer | Input or action | Expected result |
| --- | --- | --- |
| U01 unit | P eligible 100.10 | Raw 5.005, rounded award 5.01. |
| U02 unit | P eligible 200.00 then 100.00 in the same cycle | 10.00 then 2.00; total 12.00. A new verified cycle resets the cap. |
| U03 unit | P eligible purchase 200.00, fully reversed before settlement; separate case with partial reversal of 50.00 | Eligible base is 0.00 and expected 0.00 for full reversal; base 150.00 and expected 7.50 for partial reversal. |
| U04 unit | Purchase falls on an effective range end date, P2 begins on that date; missing required category or opening cap usage in separate cases | Only P2 applies on the boundary. Missing category or prior usage yields insufficient information where it could change the calculation. |
| U05 unit | P excludes a synthetic category, supported purchase 100.00 in that category | Expected 0.00; trace records exclusion. |
| F01 financial | P expected 12.00, observed 7.00, as-of Dec 5 then Dec 6 | Pending on Dec 5, potential discrepancy of 5.00 on Dec 6. If coverage through the deadline is missing, insufficient information. |
| F02 financial | Expected 12.00, two source-linked credits of 7.00 and 5.00, then repeat with 7.00 and 6.00 | Matched in the first run, excess potential discrepancy with delta -1.00 in the second. |
| F03 financial | One reward credit equally plausible for two distinct groups | No allocation guessed; both affected results explain insufficient information. |
| F04 financial | Expected refund 500.00 due Dec 10, linked 200.00 posted Dec 7 and 300.00 posted Dec 12; complete coverage | Pending on Dec 10 with 300.00 outstanding; potential discrepancy on Dec 11; matched on Dec 12 with late evidence. With no due date and only 200.00 present, insufficient information. |
| I01 integration | Synthetic PDF, CSV and XLSX fixtures with known rows and locators | Each documented schema yields the expected ledger rows and provenance. |
| I02 integration | Same file twice, overlapping file with reliable IDs, then two same-amount purchases with distinct trusted IDs | Repeat file is reused; confirmed overlap maps to existing transactions; distinct purchases both remain. Ambiguous overlap stays in review. |
| I03 integration | Concurrent manual/scheduled run of same snapshot; worker failure before publication | One logical run and one published allocation set. Retry from manifest after lease expiry. |
| I04 integration | Concurrent curator approvals with overlapping rule dates | Exactly one applicable approval commits; other returns conflict. |
| A01 API | Upload wrong format then oversized file; corrupt supported shell accepted for background parse | 415, 413, then safe failed import state after 202. No raw input in errors. |
| A02 API | Retry the same run key, then reuse key with changed period; stale transaction edit | Same run returned first; changed key payload and stale revision receive 409. |
| A03 API | Negative expected refund, unsupported currency or invalid date shape | Semantic failures receive 422; malformed date syntax receives 400. |
| E01 browser | Import, review, reconcile, filter missing cashback, draft and export | Synthetic totals and trace agree across screens. Draft is editable and no email is sent. |
| E02 browser | Mobile navigation and keyboard-only import and refund flows | Controls retain labels, focus order, readable statuses and no viewport overflow. |
| S01 security | Account A requests Account B's card, review row, report or run; missing CSRF on mutation | Private IDs return 404, CSRF failure returns 403. No private detail is disclosed. |
| S02 security | Safe oversize and parser limit fixtures, formula cell or formula-looking text in export | Input limit enforced with no lingering temporary data; spreadsheet formulas are not executed and export is safe to open. |
| S03 security | Delete account with queued import, then restore an earlier backup | Session revoked; queued work cannot publish; restore reapplies deletion before serving requests. |
| S04 security | Hosted demo attempt to upload a private file | Upload route is disabled in demo profile. Use a synthetic fixture for this test. |

Run JUnit for decimal and rule decisions, Spring API tests with PostgreSQL/Testcontainers for constraints and session boundaries, and Playwright for primary flows. Set release gates to all financial golden cases passing, zero duplicate outcomes on retry, no known high-severity unresolved findings and a verified clean-start/restore exercise. Capture fixture identifiers, commands, sample size, expected and actual output, environment and release revision. Time the 10 MB/1,000-row import and filtered dashboard against Stage 1 targets on a documented machine; record accessibility and usability checks independently.
