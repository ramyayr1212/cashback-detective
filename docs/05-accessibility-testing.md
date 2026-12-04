# Stage 5 · Accessibility, cross-browser and responsive UI testing

Cashback Detective · Milestone 5.3 · December 4, 2026

Reviewed the [UI designs](ui-ux-design.md), [integration verification](04-build.md#milestone-45--production-integration) and [security findings](05-security-testing.md). The tests used synthetic statements, a disposable PostgreSQL schema and an owner-only synthetic test credential file. Browser runs used the executable JAR on loopback. The development regression suite used Vite with the same backend.

## What the tests cover

- Authentication and session expiry, protected route reload, network and server errors, and the existing packaged security headers and same-origin policy.
- Statement upload validation, extracted-row correction, duplicate detection and reauthenticated deletion.
- The synthetic demo's actual backend reconciliation results, including the ₹1,768 February potential shortfall, all four text-based findings, the calculation cap, and full, partial and delayed refund examples.
- Backend-generated complaint text and the copy confirmation after a user gesture. Chrome additionally reads the clipboard through its programmable permission and verifies the copied content. The draft has no send action.
- Five CSS viewport widths: 320, 390, 768, 1024 and 1440 pixels. Each matrix case checks document width on the dashboard, discrepancy table, complaint form and statement upload. It also checks the expected navigation, table headers, textual status, chart values and upload control.
- Scoped axe rules for WCAG 2.0 and 2.1 A and AA on the landing page, populated desktop and mobile dashboard, and the main statement-upload region with a validation error.
- Keyboard focus visibility and sequence in mobile navigation and the inline deletion form. The confirmation is inline, so modal focus trapping does not apply. No actual screen reader or physical mobile device was used. WebKit coverage uses the Playwright engine on macOS, with native Safari outside the scope of the run.

## Defects and fixes

| Finding | Reproduction and regression |
| --- | --- |
| Mobile navigation stayed open after Escape. Selecting the already-active link removed the focused link without returning focus. | Open the menu by keyboard, tab to its first link, press Escape and assert focus returns to the opener. Repeat by activating the already-selected link. When navigating to another page the workspace still moves focus into the main content. |
| The inline card deletion disclosure had no programmatic expanded state and focus was lost when keyboard users cancelled from the form. | Expand the deletion form and verify its expanded state. Tab from the opener through the password, delete and cancel controls. Cancel with Enter and verify focus returns to the opener without deleting any records. |
| An empty packaged URL broke relative navigation in a Vite test run. | Treat an empty optional URL as unset and rerun the Vite suite. |

The four status badge text/background pairs have calculated contrast ratios of 7.93:1 (Matched), 7.73:1 (Pending), 7.52:1 (Potential discrepancy) and 7.30:1 (Insufficient information). Each also has a text label. The green focus outline against white calculates to 5.97:1. These calculations apply to the specified CSS colours, and axe applies the rules available for the tested states. They do not establish full WCAG compliance.

## Reproduce the checks

From the project root with the local database running, run the PostgreSQL-backed build under temporary idle-sleep protection:

```sh
CASHBACK_RUN_DB_TESTS=1 caffeinate -i scripts/with-java21 ./mvnw -B -ntp -Pproduction clean verify
```

Start the JAR with a disposable schema and a synthetic curator as described in the [build guide](04-build.md#milestone-45--production-integration). From `frontend`, run lint and provision Firefox and WebKit if missing. Set `CASHBACK_TEST_CREDENTIAL_FILE` to an owner-only JSON file outside Git and use the browser matrix below. Omit the packaged URL to run against Vite.

```sh
npm run lint
npx playwright install firefox webkit
CASHBACK_PACKAGED_URL=http://127.0.0.1:8080 CASHBACK_BROWSER_CHANNEL=chrome caffeinate -i npm test
CASHBACK_PACKAGED_URL=http://127.0.0.1:8080 CASHBACK_BROWSER_ENGINE=firefox caffeinate -i npm test
CASHBACK_PACKAGED_URL=http://127.0.0.1:8080 CASHBACK_BROWSER_ENGINE=webkit caffeinate -i npm test
```

The recorded runs imposed a 240-second outer build limit and a 150-second outer limit per browser suite, with Playwright retaining its existing 45-second per-test limit. Set `CASHBACK_CAPTURE_MATRIX=1 CASHBACK_EVIDENCE_PREFIX=milestone-5.3` to save screenshots. The first Firefox launch reproduced a macOS profile startup error. An owner-only disposable Firefox app-data directory, selected via `CFFIXED_USER_HOME` for the Firefox run, restored launch without changing OS permissions. WebKit on macOS used Option+Tab for full keyboard traversal on the test host. [Firefox launch issue](https://github.com/microsoft/playwright/issues/42768) · [Playwright WebKit keyboard discussion](https://github.com/microsoft/playwright/issues/5609)

## Final browser and responsive results

| Suite | Passed | Failed | Skipped | Runtime |
| --- | ---: | ---: | ---: | --- |
| Backend with PostgreSQL 17.12 | 60 | 0 | 0 | Clean production verification |
| Packaged Google Chrome 158.0.8127.108 | 17 | 0 | 0 | 13.3 s |
| Packaged Playwright Firefox 159.0 | 17 | 0 | 0 | 14.2 s |
| Packaged Playwright WebKit 27.2 | 17 | 0 | 0 | 11.2 s |
| Vite with Google Chrome | 15 | 0 | 0 | 12.3 s |
| **Total executions** | **126** | **0** | **0** | Includes repeated cases across engines |

Frontend type checking, lint and production packaging passed. The five viewport cases passed in each packaged engine. At 320 and 390 CSS px, the menu disclosure and stacked table were usable. At 768, 1024 and 1440 CSS px, the rail and table remained available. Tested pages showed no document-level horizontal overflow. The scoped axe checks found zero violations, and the keyboard sequences passed in all three engines.

Fifteen local dashboard screenshots are under `evidence/screenshots/milestone-5.3-{chromium,firefox,webkit}-{320,390,768,1024,1440}.png`. Filenames describe CSS viewport width. WebKit's desktop profile produces two device pixels per CSS pixel. Screenshots remain Git-ignored as required by the evidence policy.

The test process shut down after the run. Testing remains limited to synthetic data, the selected application states, and the listed desktop browser engines. Native Safari, VoiceOver or another screen reader, physical mobile devices, and a complete WCAG conformance audit remain unverified. [Milestone 5.2 hosting restrictions](05-security-testing.md) continue to apply.
