# Synthetic INR reconciliation scenarios

All merchants, transactions, rules, settlement periods and timing evidence in this folder are fictional. `policy.json` is for the SYNTHETIC product only.

Import the statement with an asserted period from January 1 through June 6, 2026 inclusive (`endDateExclusive=2026-06-07`). Confirm complete coverage for this generated fixture. Import the same file again to exercise file deduplication. Confirm `overlap.csv` with coverage false to exercise transaction-reference deduplication. Find ledger IDs by the references below.

Classify the Harbor rows as merchant `harbor` and category `retail`. Classify DEMO_MAR_PART as `nova` and `retail`, DEMO_EXCLUDED as `bills` and `bills`, and the three refund purchases as `returns` and `refund-desk`. Use fictional evidence for the review. A curator creates a SYNTHETIC rule, posts the policy and approves the synthetic version.

| Subject | Fixture and date | Expected result |
| --- | --- | --- |
| January cashback | Run January as of Feb 6 | 200.00 expected and credited, MATCHED. |
| February cashback | Run February as of Mar 6 | 1,768.00 expected and 0.00 credited, POTENTIAL_DISCREPANCY. |
| March cashback | Run March as of Apr 6 | Nova earns 9600.00 × 12.5% = 1200.00. Bills are excluded. Credit 600.00 leaves a 600.00 potential shortfall. |
| April cashback | Run April as of May 3 | 300.00 expected and 0.00 credited, PENDING through May 5 inclusive. |
| May cashback | Run May as of Jun 6 | 25000.00 × 10% = 2500.00, limited to 2000.00. Credit 2000.00, MATCHED. |
| Full refund | DEMO_REFUND_FULL, 800.00 due Jan 25, link DEMO_CREDIT_FULL to the case | Run January as of Feb 6. MATCHED with zero difference. |
| Partial refund | DEMO_REFUND_PARTIAL, 500.00 due Feb 20, link DEMO_CREDIT_PART to the case | Run February as of Mar 6. 200.00 credited, a potential 300.00 shortfall. |
| Delayed refund | DEMO_REFUND_DELAY, 350.00 due Feb 22 | Run February as of Mar 6 after linking the other refund credit. Potential shortfall of 350.00. |
| Unverified terms | Use the synthetic statement on a separate FLIPKART_AXIS test card without an approved issuer policy | Run February as of Mar 6. Expected cashback is unknown and status is INSUFFICIENT_INFORMATION. The statement remains fictional. |

Supply `timingBasis: "USER_ENTERED"` for the fictional dates. Before credit review, the unlinked refund credits appear as candidates. When using the API, set each case's UUID as the subject key of a REFUND credit link. The integration suite exercises these fixtures through the API and the PostgreSQL ledger.
