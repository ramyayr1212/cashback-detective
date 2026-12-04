# Stage 6 · Review and feature improvements

Cashback Detective · Milestone 6.1 · December 4, 2026

## Downloadable reconciliation reports

In **Cashback analysis**, select a card and a published billing cycle, then choose **Download PDF report** or **Download CSV report** below the finding. The controls support keyboard activation, display preparation and download-start status, and report stale results or other errors in the view. A cycle without a published result offers no download.

Both formats read the same persisted, current run and apply the same projection. The report contains the selected cycle, UTC generation date, masked card reference, expected and credited amounts, supported potential shortfalls and excesses, refund evidence, pending and insufficient-information findings, rule verification status, calculation lines and internal evidence references. Known and unknown amounts are kept distinct. The PDF uses searchable text, repeated page headers and section titles, and two-column INR summary tables. The CSV uses RFC 4180 section, field and value columns.

In the February synthetic example, a fictional eligible ₹17,680.00 purchase at 10% yields ₹1,768.00 with zero credited. The export shows **INR 1,768.00** as a potential cycle-level discrepancy. The same cycle includes ₹850.00 in refund expectations, ₹200.00 credited and ₹650.00 in potential refund shortfalls. Synthetic approvals do not verify Flipkart Axis Bank terms.

## API and data handling

`GET /api/v1/reports/reconciliation?runId=<UUID>&format=PDF|CSV` returns an attachment. CSV is the default. The report includes all findings in the selected snapshot, including pending and incomplete findings. The previous design's optional status filtering is outside this milestone. The read is session-authenticated and checks ownership before revealing the existence or publication state of a run. Missing and cross-account records return 404. Unauthenticated requests return 401. Withdrawn runs return 409 and an empty current run returns 422.

The lookup uses one repeatable-read transaction and rendering occurs after the transaction. Downloads use `Cache-Control: no-store`. The application builds them in memory and writes no persistent report file. The projection excludes card nicknames, free-text descriptions and reviews, raw issuer references and statement originals. CSV neutralizes formula-like cells before escaping. Credentials are never used as report data.

A run with more than 501 findings is rejected with a clear error, preserving the integrity of totals. Up to five coverage IDs per finding appear with the total count, and ambiguous credit candidates appear as counts. The finding view retains the full evidence. The PDF does not provide PDF/UA tagging. Real issuer policies and private-data hosting remain outside the verified scope. See [Stage 5 release gates](05-testing-completion.md#stage-6-improvement-backlog).

## Verification and evidence

| Final test suite | Passed | Failed | Skipped |
| --- | ---: | ---: | ---: |
| Complete backend with PostgreSQL 17.12 | 72 | 0 | 0 |
| Packaged Chrome | 18 | 0 | 0 |
| Packaged Firefox | 18 | 0 | 0 |
| Packaged WebKit | 18 | 0 | 0 |
| Vite Chrome | 16 | 0 | 0 |
| **Total executions** | **142** | **0** | **0** |

Frontend type checking, lint and the clean production build passed. The build and each browser run used bounded subprocesses under temporary macOS idle-sleep protection. The final run executed build and browser tasks sequentially after an earlier development run overlapped an npm clean install and lost the Playwright executable. Backend assertions cover both attachments, owner isolation, synthetic masking, pending and unknown amounts, stale and empty states, and formula-like CSV inputs. All browsers saved both files, asserted CSV amounts and verified stale error feedback. PostgreSQL independently confirmed the February publication, and the disposable runtime and schema were removed.

The final February PDF was rendered with the packaged PDFBox engine and inspected on all three pages. The first layout had a single-row trailing page. Row spacing was adjusted, and the three-page sample is covered by the PDF test.

Local Git-ignored evidence from the packaged Chrome run:

- `evidence/exports/milestone-6.1-february.pdf` and `evidence/exports/milestone-6.1-february.csv`
- `evidence/screenshots/milestone-6.1-report-download.png` and `evidence/screenshots/milestone-6.1-report-preview.png`

Milestone 6.2 approval is pending.
