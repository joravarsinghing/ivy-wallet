# Android and web security and workflow audit

## Summary

The audit prioritized recoverability and preservation of ledger data, then input handling, account and device boundaries, and responsive performance. Checks used synthetic wallet data, the existing Android backup fixtures, JVM tests, and Chromium. The web dependency audit reported zero known advisories for the installed lockfile. Live Google consent, an Android phone, launcher behavior, and physical foldable or DeX behavior remain outside this verification.

## Findings and fixes

| ID | Priority | Finding and fix |
| --- | --- | --- |
| 1 | High | Browser saves could overwrite a newer wallet from another tab. [Web storage](../../web/src/storage.js) now compares a revision and writes it alongside the wallet in one IndexedDB transaction. The older tab keeps its edit dialog and shows a conflict message. |
| 2 | High | Android backup account/category remapping could rewrite arbitrary text and unrelated record identities. [Reference remapping](../../shared/data/core/src/main/java/com/ivy/data/backup/BackupReferenceMap.kt) uses typed fields and known saved-filter arrays. The merge resolves destination IDs inside its database transaction, and historical snapshots retain the inputs they were recorded with. |
| 3 | High | Transaction CSV fields could be interpreted as spreadsheet formulas. [Spreadsheet text](../../shared/base/src/main/java/com/ivy/base/file/SpreadsheetText.kt) neutralizes formula-like user text. Android reimbursement CSV uses the same rule. Amount columns retain numeric formatting. |
| 4 | Medium | The browser build rendered imported data without a Content Security Policy. [Build policy](../../web/build-policy.mjs) restricts execution and network destinations. The standalone bundle uses a script hash. The Google SDK loads only when the user starts Drive sign-in. Drive tokens remain in memory. |
| 5 | Medium | Web Drive restore accepted a downloaded body without confirming its advertised size. [Drive client](../../web/src/drive.js) enforces the exact length and verifies the SHA-256 checksum when Drive supplies one. Malformed or oversized metadata stops the download before review. Android continues to verify byte count and MD5 for its direct ZIP restore. |
| 6 | Medium | Legacy Android text reads could allocate on the size of a user-selected file, and export could report success when its provider returned no output. [File access](../../shared/data/core/src/main/java/com/ivy/data/file/FileSystem.kt) bounds text reads to 64 MiB, avoids extra BOM copies, and fails explicitly when an output cannot be opened. |
| 7 | Medium | Android allowed third-party broadcasts to the custom transaction widget handlers. The [manifest](../../app/src/main/AndroidManifest.xml) makes those receivers private. Launcher clicks use the app’s immutable pending intents. Explicit [extraction rules](../../app/src/main/res/xml/jvy_data_extraction_rules.xml) also exclude wallet files from platform backup and device transfer. Document results require a content URI. |
| 8 | Medium | Browser totals could lose currency precision when converting large fixed-point amounts to floating point. [Wallet formatting](../../web/src/wallet.js) rounds and formats totals using exact integers. Invalid currencies, malformed IDs, and impossible expense dates are rejected at import. |
| 9 | Medium | Browser attachment handling trusted a filename and media type alone. [Reimbursement evidence](../../web/src/claims.js) checks the signature of new attachments and makes saved evidence filenames match their accepted file type. Older stored evidence retains its bytes. |
| 10 | Low | Repeated web searches scanned accounts and categories for each row and resorted every result. [History rendering](../../web/src/main.js) indexes wallet data once per change, pre-sorts history, and stops after collecting one page plus the pagination marker. |

## Workflow variations and coverage

| Workflow | Variations covered | Verification boundary |
| --- | --- | --- |
| Start, unlock, and navigation | Fresh wallet, imported wallet, reload, resume setup, nested Back, hidden amounts, theme changes, configurable tabs, narrow/desktop widths | Android navigation and root-restoration suites, Android lock-session tests, Chromium responsive flows. Biometrics and device screenshots need a phone. |
| Accounts, transactions, and reports | Multiple currencies, income and expenses, same- and cross-currency transfers, future transactions, missing references, search and filters, large totals, deleted records, concurrent browser edits | Arithmetic and import tests, Chromium create/filter/persist flows, and a synthetic large-history search. Web imported planning records remain read-only. |
| Backups and migration | Android ZIP and UTF-16 JSON, browser backup, stale tab, invalid file, oversized input, cancelled review, account/category merge, currency conflict, database rollback | Android archive, backup and navigation tests. Browser fixtures and stale-tab tests. Actual Android picker and OEM transfer behavior need a device. |
| Google Drive | Connect, account verification, upload, download, bad checksum, failed upload preserving prior status, review, disconnect and reconnect, onboarding continuation | Chromium with simulated Google responses, Android client tests, onboarding and saved-route contracts. Live consent and restore remain to be tested. |
| Reimbursements and splits | Claim creation, filters, dated files, evidence rename/download, CSV, XLSX/ZIP, partial payments, completed items, evidence filename limits | Chromium claim flows, Android settlement and report tests. Native attachment selection in a real file provider is unverified. |
| Other money screens | Budgets, upcoming payments, goals, loans and net worth, empty views, recurring and cross-currency data, planning navigation | Android JVM and snapshot tests where available. Chromium route checks. Physical devices and live exchange-rate retrieval remain unverified. |
| Android home-screen widgets | App lock, excluded amounts, immutable click callback, launcher binding and configuration | Code and merged-manifest review. Real launcher host behavior needs hardware. |
| Web deployment and offline | Standalone using the bundled assets, hosted service worker, offline reload, Chrome layouts, local file and Drive entry states | Chromium. Safari and OS-level file handling need real-device verification. Production hosting headers and invite control depend on the deployment. |

## Measurements and follow-up

A Chromium sample with 18,000 synthetic transactions and 600 accounts reduced median warm search-input handling from 86.3 ms in the previous web artifact to 21.7 ms in the audited build. Timings are specific to this workspace.

Keep release verification focused on the boundaries the automated suites cannot establish. Test Google consent and restore on a phone, verify private widget behavior on supported launchers, run the browser flows in Safari, and check HTTPS headers and invitation enforcement on the eventual host. The browser’s local wallet is protected by the browser profile and origin boundary. ZIP and CSV exports remain user-managed files. No APK was generated in this audit.

## Guidance

- [OpenAI Security Best Practices on GitHub](https://github.com/openai/skills/tree/main/skills/.curated/security-best-practices)
- [Vanilla browser JavaScript security reference](https://github.com/openai/skills/blob/main/skills/.curated/security-best-practices/references/javascript-general-web-frontend-security.md)
