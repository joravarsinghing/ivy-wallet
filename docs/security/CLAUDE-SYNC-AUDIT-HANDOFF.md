# Jvy Wallet audit handoff for Claude

**Scope** · Audit the Android and web linked-wallet sync and the web backup reminders before preparing the next Android APK. Review the branch containing this document against the last published baseline, `origin/main` at `74e6f688` when the handoff was prepared. The signed Android **v0.8.0 / 251** and web **v0.3.2** builds were produced at `a45cab20`, before the sync and reminder changes. The branch also publishes that previously local bill-split commit for context.

**Release disposition** · Hold a signed APK that contains linked-device sync while the two data-integrity findings below remain open. The web app can create, edit, back up, and restore a wallet independently. Linked sync needs the hosted web app and relay on a shared HTTPS origin. A real Android upgrade and Safari on iPhone remain unverified.

## Copy into Claude Chat

> Review this branch as a pre-release financial data and security audit. Start with the repository's `AGENTS.md` and this handoff. Check the implementation against the two known findings, then inspect nearby client, relay, and restore behavior for other release blockers. Use synthetic data and a local relay for any checks. Rank findings by severity, describe user impact and affected platforms, cite file and line, and identify the smallest regression test that would prove each fix. Record separately what you confirmed from source, with automated tests, and on a real device. End with a recommendation on whether to prepare a signed candidate. The requested deliverable is an audit report.

## Known release blockers

| Finding | Evidence and desired verification |
| --- | --- |
| **Interrupted Android sync can resurrect a deleted transaction.** | `WalletSync.synchronizeLocked` commits incoming ledger writes in a Room transaction, then emits an update and persists the acknowledged relay revision in a separate encrypted file. With the old checkpoint, an intervening local deletion of a newly received transaction can look like an unchanged absence and the next merge can restore the row. The merge result was reproduced with synthetic data. The actual process interruption was inferred from the two durable writes and has not been exercised on a phone. Evaluate an atomic commit or a durable recovery protocol. Cover cancellation, process death and immediate offline edits in a regression test. |
| **A merged transaction can reference an account deleted on another device.** | The web merge resolves rows independently. An offline web expense and a phone-side account deletion can merge without a row conflict. The web can publish a transaction whose account is now missing, while Android rejects the incoming write. The orphaned merge was reproduced with synthetic data. Require referential checks before publishing and a recovery path that preserves the user's pending expense. Cover the source and destination of transfers, category deletion, and legacy transactions that already need review. |

Primary code for these findings is [WalletSync.kt](../../shared/data/core/src/main/java/com/ivy/data/sync/WalletSync.kt), [web merge helpers](../../web/src/sync.js), and [the web sync controller](../../web/src/main.js).

## What to inspect

- **Android ledger and upgrade.** Review Android apply validation, Room write boundaries, the acknowledged revision, cancellation while the app locks or backgrounds, commit failure on either device, and safety when restoring a different wallet. Verify that old account currency defaults, scheduled entries, transfer destination amounts, and linked claims or splits retain their meaning. Review [Android sync sources](../../shared/data/core/src/main/java/com/ivy/data/sync/) and the [release checklist](../releases/PUBLIC-RELEASE-CHECKLIST.md).
- **Relay and device ownership.** Review one-time enrollment and link expiry, owner-only operations, revocation during a write, conditional updates, wallet isolation, SQLite lifecycle, deployment trust, and what happens when an owner device is unavailable. Check how client keys and snapshots are stored and how retries behave. Start at [relay](../../sync/server.mjs) and [deployment guide](../../sync/README.md).
- **Browser persistence and backup.** Review IndexedDB consistency across tabs, restored and linked wallets, revision guards, backup receipts captured before an upload, account-scoped automatic Drive uploads, unavailable storage, interrupted downloads, and restoring into a fresh profile. Browser-side evidence and Android-only metadata need explicit coverage. Start at [storage](../../web/src/storage.js), [backup conditions](../../web/src/backup-reminder.js), [Drive client](../../web/src/drive.js), and [web guide](../../web/README.md).
- **Compatibility checks.** Compare package and signer with the existing v0.8.0 APK for any later release candidate. Use an isolated Android install with a synthetic ledger, perform the in-place update and reconcile balances and record counts. On iPhone, check Safari and Home Screen web app flows, including storage eviction and backup restore. Browser close prompts can be skipped during mobile suspension.

Use the prior [Android and web audit](ANDROID-WEB-AUDIT-2026-12-15.md) as historical evidence. It predates the linked-device work.

## Verification already completed

- Android debug compilation and focused sync protocol, backup import and bill-split test suites passed. The tests cover merge choices, independent changes and AES-GCM binding to the wallet and revision. They do not cover the interrupted native commit window.
- The web unit suite and relay tests passed. A Chromium browser completed a round trip with a simulated Android client. Two browsers also tested web-owned enrollment, offline reopen, transaction sync and revocation. No real Android client participated in those browser tests.
- Brave with uBlock Origin active passed local wallet storage, backup download and reminder persistence. Google script blocking, denied pop-ups, fresh-profile restore and automatic upload verification were checked with simulated Drive responses. A live Drive account and an iPhone remain untested.
- The web build passed. No signed APK has been built from the pending sync implementation.

## Commands

From the repository root with the Android SDK, JDK and Node configured:

```sh
./gradlew :app:compileDebugKotlin \
  :shared:data:core:testDebugUnitTest --tests '*SyncProtocolTest' --tests '*BackupDataUseCaseTest' \
  :feature:main:testDebugUnitTest --tests '*CreateSettlementTest'
npm --prefix web ci
npm --prefix web test
npm --prefix web run build
node --test sync/server.test.mjs
```

Use a temporary relay database, synthetic wallet backups, and test credentials. Follow [APK signing and versioning](../standards/APK-GENERATION.md) for a later signed candidate.

## Follow-up after Claude's audit

Claude's review identified two more release concerns. A restore into a linked Android wallet could join the outgoing sync stream, and a lost upload response could leave either device with an obsolete merge base. The follow-up changes add:

- A Room 135 → 136 migration for an encrypted sync checkpoint. Incoming ledger changes, acknowledgements and queued uploads share a Room transaction. Restores into an actively linked Android wallet are blocked inside the import transaction, even when the backup contains no settings.
- Browser review for pending records whose references disappeared. A changed expense can be moved to an active account in the same currency. Transfer source and destination can be reviewed separately. A removed category can be cleared. An unchanged legacy transaction already present in the remote snapshot does not block another edit.
- Durable pending uploads and relay receipts. Retrying a committed upload returns its original revision, even after a different device has advanced the wallet. The clients use that revision and snapshot as their common base.
- Pilot recovery limits in the deployment guide. Loss of the owner profile still requires a backup and fresh enrollment. Management of surviving credentials on the old wallet remains an operator responsibility.

The follow-up passed Android debug compilation, Android instrumentation test compilation, the focused JVM tests, and the web and relay suites. Browser integration checks held an orphaned expense until reassignment and preserved a newer edit after a lost response and concurrent peer advance. The native migration, rollback and linked-restore instrumentation tests still need execution on Android. A physical in-place upgrade and owner recovery rehearsal remain release checks.

## Workflow audit follow-up

- Reset serializes with native sync and removes the encrypted checkpoint in the ledger reset transaction. Reset affects this installation. Relay device revocation is a separate operation.
- Android owns currency and protected-transaction compatibility for Android-linked wallets. Browser clients wait for the updated Android snapshot before writing. A claim-linked transaction keeps the native ledger value and a pending browser edit can be downloaded. Other compatible edits can still sync.
- The transaction editor and account-removal flow check settlement links within their write transactions. Existing links must be handled in the bill or claim before changing protected ledger entries.
- The web keeps cash-flow classification separate from balances, validates new account currencies, expands supported exponent notation, and uses a known backup base currency for legacy blank account currencies. Linked restore shows a separate-profile recovery path. Dirty editors warn before close and conflicting saves offer draft download.
- Deploy the relay first. Clients require its upload-receipt capability. Operator retirement has a separate key and invalidates old relay credentials after owner recovery. Existing local copies remain on peer devices.
- A signed APK from this work is a private QA candidate pending real Android migration, interrupted-write and upgrade checks. Safari/Home Screen, live Drive, and a deployed relay still need their device or service checks.
