# REST API design

Base path `/api/v1`. Send JSON except uploads and downloads. UUIDs are opaque. Dates are ISO calendar dates and timestamps include an offset. INR amounts use decimal strings with exactly two fractional digits; rates use decimal strings. Errors use `application/problem+json` with stable codes and safe field messages. Resource responses contain `id`, status and pertinent fields. Lists use `{items,nextCursor}`, stable sort by date and ID, default size 25 and maximum 100. Only return masked or sanitized data.

| Method and path | Request | Success and response |
| --- | --- | --- |
| GET /session | None | 200 with authentication state, available actions and CSRF token. |
| POST /session | login, password; CSRF token | 200 with user summary and rotated session cookie. |
| DELETE /session | CSRF token | 204, invalidate session. |
| GET /cards; POST /cards | POST takes productKey, nickname and optional lastFour | 200 list; 201 card with currency INR. |
| DELETE /cards/{cardId} | Confirm intent in UI; reauthentication required | 202 deletion job. Immediately hide data. |
| POST /cards/{cardId}/statements | Multipart file; optional asserted period is reviewed | 202 statement ID, state and Location. Identical retained import returns 200 with existing record. |
| GET /cards/{cardId}/statements; GET /statements/{id} | Optional status filter for list | 200 list or statement state, dates, row counts, safe warnings and expiry. |
| GET /statements/{id}/rows; PATCH /statements/{id}/rows/{rowId} | Review filter; PATCH takes field corrections or a duplicate decision and row revision | 200 preview rows or new revision with review flags and provenance. |
| POST /statements/{id}/confirm | Preview revision and coverage confirmation | 200 confirmation, committed row counts and new ledger revision. Retry returns existing confirmation. Conflicts return 409. |
| DELETE /statements/{id} | Reauthentication for confirmed statement | 202 deletion job; 204 for a discarded draft already removed. |
| GET /cards/{cardId}/transactions; PATCH /transactions/{id} | Date/status filters; PATCH takes revision, corrections and reason | 200 ledger records or new revision. Affected results become stale. |
| GET /rules; GET /rules/{id}/versions | Product and optional asOf | 200 list with effective periods, policy source and review state. |
| POST /rules; POST /rules/{id}/versions | POST rule scope/product; version takes effectiveFrom, effectiveToExclusive, source and typed policy | 201 rule or draft version. Curator only. |
| POST /rules/{id}/versions/{versionId}/approval | Reviewed source and review note | 200 immutable approved version. 409 for overlapping approved periods. |
| POST /cards/{cardId}/refunds; PATCH /refunds/{id} | Purchase ID, expectedAmount, optional dueOn and timingBasis, sanitized evidence note; revision on PATCH | 201 or 200 case summary and outstanding amount when calculable. |
| GET /cards/{cardId}/refunds | status and cycle | 200 cases with eligibility to review and linked result IDs. |
| PUT /cards/{cardId}/credit-links/{sourceRevisionId} | Subject type/key, accept or exclude, revision and reason | 200 saved decision. Reject inconsistent amounts, currency or competing active link. |
| POST /cards/{cardId}/runs | periodStart, periodEndExclusive, asOf and Idempotency-Key; period must match a canonical reporting cycle for the card | 202 run ID, state and poll URL; 200 for an identical run already completed. Same key with different input returns 409. |
| GET /runs/{id}; GET /runs/{id}/results; GET /results/{id} | Status and subject filters on results | 200 run summary, page or trace. Include source row references, rule version, coverage and reason codes. |
| GET /dashboard; GET /discrepancies | cardId, cycle and status filters | 200 totals, counts and current-run references or discrepancy page. Unknown totals are labeled separately. |
| PUT /cards/{cardId}/schedule | enabled, IANA time zone, monthly day 1–28 | 200 schedule and nextRunAt. |
| POST /complaint-drafts | Result IDs belonging to one owner and card | 200 editable subject/body and masked evidence preview, with no server-side mail action. |
| GET /reports/reconciliation | runId and optional status | 200 attachment, masked CSV with safe cells. |
| GET /deletion-jobs/{id}; DELETE /account | Completion status, or reauthenticated account deletion | 200 job summary or 202 deletion accepted. Account deletion revokes the session; return a one-time high-entropy status receipt scoped to completion only, sent in an authorization header. |

Example run prompt and result shape, with fictitious values:

```json
{"periodStart":"2026-11-01","periodEndExclusive":"2026-12-01","asOf":"2026-12-03"}
```

```json
{"id":"<uuid>","subjectType":"CASHBACK","expectedAmount":"12.00","creditedAmount":"0.00","currency":"INR","status":"PENDING","reasonCodes":["WINDOW_OPEN"],"window":{"from":"2026-12-01","through":"2026-12-05"},"trace":{"ruleVersionId":"<uuid>","sourceRows":["<uuid>"]}}
```

```json
{"type":"about:blank","title":"Review conflict","status":409,"code":"STALE_REVISION","requestId":"<opaque-id>","errors":[{"field":"revision","code":"REFRESH_REQUIRED"}]}
```

Validate ownership on every private route, route hierarchy, allowed fields, date order, currency, text length, positive refund amount and type-specific input. Require CSRF for mutations. Use 400 for invalid JSON or parameters, 401 for missing session, 403 for role or CSRF failure, 404 for absent or inaccessible private IDs, 409 for state/revision conflict, 413 for upload limit, 415 for unsupported format, 422 for semantic validation, 429 for limits and 503 for temporary capacity exhaustion. A corrupt file discovered after acceptance appears as a failed import with an actionable reason. No response includes stack traces, raw input or private storage paths.
