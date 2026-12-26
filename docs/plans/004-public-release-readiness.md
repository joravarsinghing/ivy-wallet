# Public release readiness — execution ledger

## 2026-12-26 signed release 0.9.8 / 260

Official numbered script build completed on explicit owner request:
`.\scripts\build-jvy-apk.ps1 -Variant release` (patch bump 0.9.7/259 → 0.9.8/260)
using the private release keystore without printing or committing credentials.

- Artifact: `artifacts/apk/Jvy_wallet_v0.9.8.apk` (14,592,556 bytes).
- SHA-256: `0F42A7325D70FBB627F04B6801B03ED3AE1136E25FF0B1856DE8674C0FEBC46B`
  (matches `artifacts/apk/Jvy_wallet_v0.9.8.json` and the built source APK).
- Signing: APK Signature Scheme v2 verifies with the same private certificate as
  v0.9.7 (`bff19f0b61d05892d8fc01ba40eaf20623f441ab1ee92a9387e803e42ab99b53`);
  release package `com.ivy.wallet`, minSdk 28 / targetSdk 34, permissions unchanged.
- Update path from 0.9.7: same application ID and signer certificate, higher
  versionCode (259 → 260), and no database/schema/backup-format changes since
  v0.9.7 (`shared/data` unchanged; Room database version remains 136). Static
  in-place update compatibility checks passed.
- Contents: fixed Home widget RemoteViews inflation (`ColorProvider` literal
  color crash causing "Couldn't add widget"); unified Jvy Home cards and Android
  widgets under the shared `HomeWidgetCardId`/`HomeWidgetCatalog` and
  `JvyWidgetDesign` hierarchy; reference-inspired card/widget refresh with hero
  figures, compact metrics, identifier badges, progress/trend visuals and
  dividers; spacing audit for narrow 2×1/2×2 tiles and Saved reports insets;
  link-safe `refreshAll`; widget render regression test across states, layouts
  and tile sizes.
- No Android device was attached (`adb devices` empty), so launcher placement,
  widget rendering, TalkBack, resize and on-device in-place installation remain
  unverified; committed screenshot goldens also remain pending owner approval.

## 2026-12-26 signed release 0.9.7 / 259

Official numbered script build completed on explicit owner request:
`.\scripts\build-jvy-apk.ps1 -Variant release` (patch bump 0.9.6/258 → 0.9.7/259)
using the private release keystore without printing or committing credentials.
The eight Home widget receivers extend `GlanceAppWidgetReceiver` directly
(release lint-vital requirement).

- Artifact: `artifacts/apk/Jvy_wallet_v0.9.7.apk` (14,576,132 bytes).
- SHA-256: `241CFA290E02743ADFC3ADE47F9402B40A1C73100760166B954775A05AA89810`
  (matches `artifacts/apk/Jvy_wallet_v0.9.7.json` and the built source APK).
- Signing: APK Signature Scheme v2 verifies with the same private certificate as
  v0.9.6 (`bff19f0b61d05892d8fc01ba40eaf20623f441ab1ee92a9387e803e42ab99b53`);
  release package `com.ivy.wallet`, minSdk 28 / targetSdk 34, permissions unchanged.
- Update path from 0.9.6: same application ID and signer certificate, higher
  versionCode (258 → 259), and no database/schema/backup-format changes since
  v0.9.6 (`shared/data` unchanged; Room database version remains 136). Static
  in-place update compatibility checks passed.
- Contents: adaptive Home-screen widget suite for all eight Home cards (Balance
  trend, Spending breakdown, Recent activity, Account summary, Safe to spend,
  Money coming up, Saved reports, Wealth score & safety net) with
  Auto/Compact/Chart/Details layouts, chart periods, themes, transparency,
  generated charts, configuration screen and direct Home customization sync;
  responsive Budget widget with progress; trimmed in-app Wealth score card.
- No Android device was attached (`adb devices` empty), so launcher placement,
  resize, widget rendering, TalkBack and on-device in-place installation remain
  unverified; this is a signed release candidate, not hardware-certified.

## 2026-12-26 home-screen widget suite and Home sync

Applied the installed `glance-canonical-layouts` Android Skill guidance: Glance
widgets, `SizeMode.Exact`, manifest receiver registration, provider info XML,
and Exact/resizable tile behavior.

- Added new `widget:home` module with eight widget providers — one for every
  Jvy Home card: Balance trend, Spending breakdown, Recent activity, Account
  summary, Safe to spend, Money coming up, Saved reports, and Wealth score &
  safety net.
- Shared `HomeWidgetSharedPreferences` keys with HomeViewModel:
  dashboard visibility, order and trend metric keys are the same DataStore keys.
  `HomeWidgetRefresh.refreshAll` runs after Home dashboard/trend saves, app
  startup, privacy changes, and database invalidations. Home visibility hides
  matching widgets with a clear state; Home order drives widget card choices;
  trend metric choices change the Balance trend chart series.
- Added configuration screen: card, Auto/Compact/Chart/Details layout, chart
  period (7d–1y), System/Light/Dark/AMOLED theme, and transparency. Widgets show
  adaptive compact/chart/details layouts based on exact Glance size, generated
  trend line, spending donut, score scale and progress graphics, and a settings
  action.
- `HomeWidgetRepository` loads posted transactions/accounts, category spending,
  scheduled cashflow/goal reservations/settlement commitments, saved reports,
  and automatic Wealth score/Safety net using existing domain rules; no ledger
  or schema writes occur. App Lock/Hide balance hides widget data.
- Updated Budget spending widget to use the full tile with adaptive amount size,
  category budget progress, and spent/budget totals instead of a sparse centered
  layout. Trimmed the in-app Wealth score card labels and removed the long
  explanatory paragraph.
- Verification: `:widget:home:compileDebugKotlin`, `:widget:balance:compileDebugKotlin`,
  `:feature:home:testDebugUnitTest` and affected module compilation and
  `:app:compileReleaseKotlin` passed. No APK built; no device attached for
  launcher/widget-render validation.

## 2026-12-26 signed release 0.9.6 / 258

Official numbered script build completed on explicit owner request:
`.\scripts\build-jvy-apk.ps1 -Variant release` (patch bump 0.9.5/257 → 0.9.6/258)
using the private release keystore without printing or committing credentials.

- Artifact: `artifacts/apk/Jvy_wallet_v0.9.6.apk` (14,457,819 bytes).
- SHA-256: `ECE2D273A99AFE95C53BCED07568B433A8A820C0D6423D325C349707E756AE2E`
  (matches `artifacts/apk/Jvy_wallet_v0.9.6.json` and the built source APK).
- Signing: APK Signature Scheme v2 verifies with the same private certificate as
  v0.9.5 (`bff19f0b61d05892d8fc01ba40eaf20623f441ab1ee92a9387e803e42ab99b53`);
  non-debuggable release package `com.ivy.wallet`, permissions unchanged.
- Update path from 0.9.5: same application ID and signer certificate, higher
  versionCode (257 → 258), and no database/schema/backup-format changes since
  v0.9.5 (`shared/data` unchanged; Room database version remains 136). Static
  in-place update compatibility checks passed.
- Contents: reimbursement multi-tag picker with inline new tag creation and
  bulk status/full-reimbursement actions, reimbursed status label fix, automatic
  1-10 Wealth score, automatic one-month/current-month Safety-net baseline with
  essential-category refinement, and Home card visible by default.
- No Android device was attached (`adb devices` empty), so on-device in-place
  installation and post-upgrade financial data verification remain unverified
  and blocked; this is a signed release candidate, not hardware-certified.

## 2026-12-25 automatic wealth score and baseline safety net

Architecture: documented the base/derived data hierarchy in
`docs/design/FINANCIAL-BASELINE-ARCHITECTURE.md`. Posted income and expense
transactions are the standard base layer; categories, tags, budgets, goals,
net worth, reimbursements, reports and profile details are optional management or
refinement layers. Automatic baselines must not wait for optional setup.

- Added `calculateWealthScore`: automatic 1-10 score (1-4 needs attention, 5
  balanced, 6-10 good) from average income vs total outgoings over up to three
  recent complete months, with current-month fallback labelled tentative. Positive
  net worth adds 1; negative net worth subtracts 1. Score, band, income/spending,
  net worth, months used and basis are exposed through the report and Home;
  the Home dashboard card is now visible by default and remains hideable in
  Home customization.
- Replaced the withheld Jvy Health Index headline in Financial health overview
  with the automatic Wealth score card (10-segment semantic-color scale, income,
  spending, net worth, basis and tentative state). Renamed the destination/tool
  to Wealth score; detailed planning screens remain optional below.
- Wallet mapping now exposes the current month-to-date snapshot separately so
  legacy completed-month report history and tests are unchanged while the
  automatic baseline can use current data when no complete month exists.
- Safety-net baseline now starts from recorded expenses automatically: essentials
  refine it when recorded; all spending is the fallback; one/two months and
  current-month spending produce a labelled tentative target; confirmed override
  still wins. Removed the three-reconciled-month and essential-category gates.
- Goals and Home cards show automatic target, source basis, tentative disclaimer,
  coverage/remaining and essential-category count/open controls. SafetyNetUseCase
  now includes the automatic wealth score and reviewed net worth when available.
- Added WealthScore tests and updated safety-net/use-case tests; test suites
  `:shared:domain`, `:feature:home`, `:feature:goals`, `:feature:main`,
  design/navigation contract tests and `:app:compileReleaseKotlin` pass. No APK
  built. Previewed Goals populated and Financial health overview on AMOLED; no
  goldens promoted and physical-device verification remains pending.

## 2026-12-25 reimbursement bulk tags, status actions and label fix

- Replaced the single-choice radio **Add tag** dialog with a searchable
  multi-select tag picker matching the other tag pickers: checkboxes, tag usage
  counts, multi-add/multi-remove, and inline **New tag** creation. New tags use
  the shared `TagRepository`/`TagMapper` contract so other features see them.
- Added a **Status** menu to the claim selection bar: **Mark submitted**,
  **Mark not submitted**, and **Record full reimbursement…** with confirmation.
  Full reimbursement records the remaining incoming claim balance as a payment
  tracked outside accounts (no bank/account balance changes); any separate
  amount owed to the original payer stays open. Completed claims are left alone
  by submitted toggles.
- Fixed claim status text: a fully paid claim now displays **Reimbursed** instead
  of **Settled**; shared bills still display Open/Settled.
- Added unit tests for name normalization, multi-tag add/remove, submitted
  toggles, full-reimbursement payment conservation, and status labels.
- Added adaptive Paparazzi previews for the new tag creation state and updated
  selection-bar preview with Status. Inspected Phone and LargeText previews;
  owner visual approval and physical-device interaction remain pending.

Verification: `:feature:main:testDebugUnitTest`, `:shared:ui:core:testDebugUnitTest`
(DesignUsageContractTest, NavigationLayoutContractTest), and
`:app:compileReleaseKotlin` passed. No APK was built for this follow-up; the
signed v0.9.5 artifact predates these changes.

## 2026-12-25 signed reimbursement-export release 0.9.5 / 257

Official numbered script build completed on explicit owner request:
`.\scripts\build-jvy-apk.ps1 -Variant release` (patch bump 0.9.4/256 → 0.9.5/257)
using the private release keystore without printing or committing credentials.

- Artifact: `artifacts/apk/Jvy_wallet_v0.9.5.apk` (14,414,507 bytes).
- SHA-256: `D66779B12ED110997A50E51AC92B3DE80EDBF05A9D8B522E34C1C156915C71F0`
  (matches `artifacts/apk/Jvy_wallet_v0.9.5.json` and the built source APK).
- Signing: APK Signature Scheme v2 verifies with the same private certificate as
  0.9.4 (`bff19f0b61d05892d8fc01ba40eaf20623f441ab1ee92a9387e803e42ab99b53`);
  non-debuggable release package `com.ivy.wallet`.
- Update path from 0.9.4: same application ID and signer certificate, higher
  versionCode (256 → 257), and no database/schema/backup-format changes in the
  release diff (only reimbursement export UI/export code, receipt export copy
  helper, docs and tests). Static upgrade compatibility checks passed.
- No Android device was attached (`adb devices` empty), so an on-device in-place
  installation and post-upgrade balance check remain unverified and blocked; this
  is a signed release candidate, not hardware-certified.
- Contents: reimbursement export rebuilt to the two-sheet reference workbook and
  dated evidence tree, same-day/Toll/proof ordering and description alignment.

## 2026-12-24 reimbursement export rebuilt to the supplied claim package format

Audited the generated `JvyReimbursements_2026-12-24.zip` against the supplied
`Joravar x Gebal 30 Nov - 23 Dec (1).zip` reference:

- Old export: flat `Reimbursements.xlsx` (16-column Expenses, Proof register,
  By payer and category), `Reimbursements.csv`, and flat UUID-named `evidence/`
  files. It ignored the reference's folder tree, two-sheet expense report,
  human proof IDs, image extension, and stylized workbook layout.
- Reference format: dated root folder, one workbook, and grouped evidence under
  `Evidence <range>/<DD Mon Day>/<Category>/<P## - DD Mon - Category - proof type>`.
  Workbook has only two sheets: `Expenses` (Date, Day, Category, Vendor,
  Description, Amount, Proof IDs; title/header rows, frozen A4, alternating fills,
  reference column widths, `Total claimed =SUM(...)`) and `Proof register`
  (Proof ID, Proof type, Evidence subfolder, File name), with Carlito styling and
  `dd-mmm-yyyy` / `#,##0.00` number formats.
- Rewrote `ReimbursementExport` to that format. ZIP downloads are named from the
  root report folder; Excel/CSV names follow the payer and date range. CSV uses the
  same expense columns. Toll claims with multiple proofs split into separate pass
  rows (amount conserved); Food/Fuel claims retain one row with multiple proof IDs.
  Proof IDs are sequential `P01`… in report order; image evidence is exported as
  JPEG, PDFs keep exact bytes.
- Added owner name from Settings for the report root, report titles/ranges and
  payer label; current claim fields supply category/vendor/description with common
  category/vendor/proof-type inference (for example Toll → DARB, Food & Drinks →
  Food, noon/ENOC/Tabby/Samsung proof labels). Same-day rows are ordered by
  category, multi-pass Toll claims split into morning/evening rows, and documents
  (PDFs) are placed before receipt images within each claim.
- Replayed the actual 34 claims/62 proofs from the old generated export through
  the new exporter and compared with the supplied reference workbook: 313 of 315
  data cells (99.4%) match in `Expenses`; only two vendor cells are blank where
  the saved claim/attachment name has no vendor. `Proof register` matches 238 of
  248 cells (96.0%); remaining differences are curated fuel-proof labels/order and
  the Gift vendor/proof label that cannot be derived from stored claim data.
  Payer is still stored as MSBC, so the report root/title uses MSBC unless the
  claim payer is corrected to Gebal.
- Updated export dialog labels, README, and Unreleased changelog. No APK built.

Verification: `:feature:main:testDebugUnitTest` (217 tests including reference-shape
workbook, bundle paths/names, proof register, CSV, formula-safety and mixed-currency
tests), full `:shared:data:core:testDebugUnitTest`, design/navigation contract tests
and `:app:compileReleaseKotlin` passed. An independent openpyxl comparison of the
generated workbook against the reference passed sheet names, freeze panes,
gridlines, widths, heights, header/title styles, alternating fills, number formats,
data styles and total formula/styling.

## 2026-12-22 reimbursement editor unification and Iconoir actions

- New claim and Edit claim now use the same full-page sectioned form. Claims with
  payments, a linked expense or scheduled payment show a read-only financial summary
  (status, amount, payer/recipient and reason) while name, category, date, vendor,
  notes and tags stay editable. Editing from the list returns to the list.
- Tag editing is available after creation through the unified claim form. `ClaimDetails`
  preserves tags when a caller leaves them unspecified and updates only details/tags
  without touching payments, links, submitted state or custom order.
- Added Iconoir (MIT) vectors to `JvyIcons`: Trash, EditPencil, Copy, Repeat, Tag,
  Download, Upload, Attachment, MoreVert, Plus, ArrowUpRight, Check and Close.
- Receipt attachment rows now use icon-only 48dp Download / Rename / Trash buttons with
  spoken labels; claim/list menus, selection actions, attachment header, link expense,
  mark submitted and preview close use Iconoir icons. Text labels remain on primary or
  ambiguous actions.
- Guardrails in `AGENTS.md` and `docs/design/JVY-DESIGN-LANGUAGE.md` now require one
  full-page claim create/edit form, post-creation tag editing, and Iconoir/icon-first
  row actions.

Verification: `:feature:main:testDebugUnitTest` (including detail-edit preservation and
unified edit-form preview tests), design/navigation contract tests and
`:app:compileReleaseKotlin` passed. Candidate renders refreshed under
`feature/main/build/reports/paparazzi/debug/index.html`; no golden promoted. No APK
was built during that pass.

Official numbered release build completed on explicit owner request for **0.9.4 / 256**:
`artifacts/apk/Jvy_wallet_v0.9.4.apk`, package `com.ivy.wallet`, APK Signature Scheme
v2 verified with the existing private release certificate
(`bff19f0b61d05892d8fc01ba40eaf20623f441ab1ee92a9387e803e42ab99b53`).
SHA-256: `D1432ED07CF2312E21083D682111D9B914C77BBEA6031178EF2BBE26E6AA3855`.
Manifest: `artifacts/apk/Jvy_wallet_v0.9.4.json`. Includes repeat day bubbles, compact
selection bar, Home card uniformity, list/detail action parity, unified claim editor,
post-creation tag editing and Iconoir icons. This is a signed QA candidate, not
hardware-certified.

## 2026-12-22 repeat days, UI/UX pass and guardrails

- Repeat claims now use selectable day-of-week bubbles with Every day / Weekdays /
  Weekends shortcuts, custom day sets, an empty-selection error, and the original
  claim date still skipped. Day rules live in the pure repeat helper and tests.
- Reimbursement list overflow now matches the detail menu: Edit details, Edit claim
  when structurally editable, Duplicate, Repeat, Select, Delete. Editing from the
  list returns to the list.
- The contextual selection bar is no longer a nested stack of outlined pills:
  selection count / Select all / Close sit in a compact header row, with compact
  Export, Tags and Delete text actions beneath; large text stacks cleanly without
  breaking words. A candidate render covers Phone, SmallPhone, Fold, DeX, landscape,
  AMOLED and large-text windows.
- Home dashboard cards share `surfaceVariant`, `JvyShapes.Card`, Jvy typography and
  `financialText(formatDecimalMoney(...))`. Safe to spend, Money coming up, Recent
  activity, Saved reports and Safety net were migrated; existing trend, spending,
  account and period-summary cards already matched. A dedicated Home render compares
  Safe to spend and Money coming up together.
- Impeccable native Android audit applied. `impeccable detect` scanned the web CSS
  only and reported the project-mandated Open Sans stack as its sole anti-pattern;
  Compose surfaces were reviewed with the native checklist and previews instead.
- Guardrails added to `AGENTS.md`, `docs/design/JVY-DESIGN-LANGUAGE.md`, and a new
  `DesignUsageContractTest` case that rejects legacy UI colors/type/shape in Home
  dashboard cards and requires the shared surface. Standalone customer-journey promo
  cards and unused legacy card components remain outside the dashboard rule.

Verification: `:feature:main:testDebugUnitTest`, `:feature:home:testDebugUnitTest`,
design/navigation contract tests and `:app:compileReleaseKotlin` passed. No APK was
built in this pass. Physical-device TalkBack/IME/large-text and owner visual approval
remain open.

## 2026-12-21 reimbursement workflow pass

Implemented the approved reimbursement workflow scope without changing the wallet
backup/export contract, app identity, version or signing setup:

- Shared list model now owns effective claim dates, month/status/payer/query
  filtering, expense-date/name/recent sorting, calendar month/week/payer grouping
  and per-currency group totals. The organizing controls apply to bill splits too.
- Claim and bill-split history cards are compact selectable rows; claim rows lazily
  load a first-image thumbnail with PDF/receipt fallbacks, attachment counts and tag
  color dots with labels.
- Claim overflow/detail actions add **Duplicate claim** (prefilled New claim form;
  payments, links and submission state reset; optional attachment copy with rollback)
  and **Repeat claim…** (daily, weekdays, weekly or monthly; range preview, duplicate
  warning, 366-claim cap, atomic creation of independent claims with no attachments).
- Claim multi-select supports select all visible, selected export, bulk add/remove
  existing tags and confirmed bulk delete. Selection exits on workspace/status/filter/
  search changes so hidden claims cannot be changed.
- Claim receipt attachments show thumbnails, image tap opens a fit-to-screen preview
  with Save copy, PDFs stay generic tiles with Save copy, and derived thumbnails stay
  in memory rather than backups.
- Custom order adds an optional, backup-compatible `orderNum` on settlement records,
  a Custom order sort for claims and bill splits, and an accessible arrow-button
  reorder dialog. Reordering a filtered subset keeps all hidden records in place;
  edited claims keep their position, while new duplicates/repeats start unarranged.
- Saved views persist named search/status/filter/group/sort presets locally per
  workspace. Stale tag/category/month references are sanitized on apply; saved views
  are explicitly excluded from wallet backups and can be overwritten by name or
  deleted without changing current filters or records.

Workflow audit follow-up: duplicate, repeat, new-claim and deposit-breakdown saves now
return to the In progress tab so a newly created record is immediately visible;
overwriting a saved view by name is labelled as a replacement; and the full-screen
attachment preview applies safe drawing insets.

Also carried the earlier uncommitted reimbursement fixes from this working pass:
corrected header inset, shared neutral outlined icon controls, grouped filter panel,
export-vs-backup guidance and completed-claim history/delete wording.

Verification: `:feature:main:testDebugUnitTest` (including list-model, repeat/clone,
saved-view/custom-order, semantics-driven selection interaction and adaptive preview
tests), settlement/backup tests in `:shared:data:core`, design usage and navigation
contract tests, app release Kotlin compilation, and `git diff --check` passed.
Candidate renders refreshed under `feature/main/build/reports/paparazzi/debug/index.html`
including the reorder dialog body; no screenshot golden was promoted. Claim templates,
automatic recurring claims and a calendar grid remain rejected as planned. No APK was
built during the feature pass, and no version or signing identity changed then.
Real-device TalkBack/IME, image memory, hardware long-press and owner visual approval
remain open; no device or emulator is attached in this environment.

Official numbered release build completed on explicit owner request for **0.9.3 / 255**:
`artifacts/apk/Jvy_wallet_v0.9.3.apk`, package `com.ivy.wallet`, APK Signature Scheme
v2 verified with the existing private release certificate
(`bff19f0b61d05892d8fc01ba40eaf20623f441ab1ee92a9387e803e42ab99b53`).
SHA-256: `55408C5FBAF589D2D27A01085DB3592F9D9749EBEDC12CC93F2A8B41D77B702B`.
Manifest: `artifacts/apk/Jvy_wallet_v0.9.3.json`. This is a signed QA candidate, not
hardware-certified.

## 2026-12-20 wealth-building product pass

Implemented the audit follow-up across existing surfaces rather than adding another
root tab:

- Shared safety-net target calculation and wallet use case, with Goals progress,
  inline essential-category selection, explicit create/update actions and a Home
  safety-net card.
- Financial Health overview now leads with the honest index state, key indicators,
  at most two prioritized actions, contextual help, collapsible indicators and
  coverage. Scenario Lab starts from recorded values with focused presets, and
  Financial Guide worksheets show the prefilled estimate before assumptions.
- Debt payoff comparison now opens from an outstanding borrowed loan in Loans.
  Existing loan records provide only the outstanding balance and repayments, so
  APR/payment/due-date fields remain explicitly manual; Financial Guide no longer
  duplicates the standalone debt worksheet.
- Protection & check-in hides empty credit fields and uses 1–5 rating chips for
  the well-being check-in. Net worth editor collapses ownership, investment and
  loan-term groups without changing saved values or calculations.
- Financial Health is now an optional `MainTab` destination that can be added,
  replaced, removed and reordered in Edit navigation. Its Iconoir `health-shield`
  icon (MIT) replaces the duplicate bar chart.

Verification: affected shared-domain, Goals, Home, Loans, Net worth, main and
design/navigation/chart contract suites passed; app release Kotlin compilation
passed. Candidate render reports refreshed at `feature/home/build/reports/paparazzi/debug/index.html`,
`feature/goals/build/reports/paparazzi/debug/index.html`,
`feature/loans/build/reports/paparazzi/debug/index.html`,
`feature/networth/build/reports/paparazzi/debug/index.html` and
`feature/main/build/reports/paparazzi/debug/index.html`. No screenshot golden was
promoted.

Official numbered release build completed for **0.9.2 / 254**:
`artifacts/apk/Jvy_wallet_v0.9.2.apk`, package `com.ivy.wallet`, APK Signature
Scheme v2 verified with the existing private release certificate
(`bff19f0b61d05892d8fc01ba40eaf20623f441ab1ee92a9387e803e42ab99b53`).
SHA-256: `4691890BD532E7E494116FA6FC0BA56E3D07515C9EB324E6C661284E6569EA09`.
Real-device TalkBack/IME/large-text, in-place upgrade and owner visual approval
remain open; this is a signed QA candidate, not hardware-certified.

## 2026-12-05 signed build

The owner-requested v0.7.6 build (238) passed release lint and APK signature
verification. It has the same package ID and signing certificate as v0.7.5
(237). The affected unit suites passed, including reimbursement export and
receipt cleanup checks. This records the signed build only. GitHub publication,
on-device upgrade testing, and Samsung receipt-picker testing remain pending.
See the [changelog](../../CHANGELOG.md).

Approved direction: owner-signed GitHub APK; English-first; no automatic crash
diagnostics; guard implicit-currency records instead of migrating their schema.
Premium means reliable, accessible and understandable, not a paid tier.

Owner authorized commit, push and release on **8 November 2026**, explicitly
reserving the README for their own changes. Prepared the accumulated changelog,
v0.7.0 prerelease notes, public artifact metadata and Fastlane build-232 notes.
The existing privately signed APK is reused, not rebuilt. Current environment
allows Git transport but denies `api.github.com` and `uploads.github.com`;
publication is blocked pending approved network access, not claimed complete.
See [publishing instructions](../releases/PUBLISHING.md). Device/cohort and legal
acceptance remain separate gates; do not promote this to certified stable.

Source and release preparation are now pushed to `joravar/wave-0-control-plane`.
The remote annotated `v0.7.0` tag resolves to preparation commit `8ad55eb9`.
Read-back confirmed `main` unchanged and the README untouched. GitHub release
creation/asset upload remain blocked by proxy HTTP 403; a pushed tag is not
reported as a published release. The publishing handoff records exact refs.

November public-release candidate: **0.7.0 / 232**, signed release built in **12m 12s**.
Signature continuity with 0.6.0, package/version, non-debuggable flag, alignment,
checksum, privacy manifest flags and temporary-key cleanup verified. See
[candidate evidence](../releases/0.7.0-candidate.md). This supersedes historical
no-APK statements in the implementation records. Local source/version commit
only; no push, tag or publication. Physical-device and owner acceptance remain
pending, not implied by artifact verification.

Latest owner correction: [UI coherence review](../design/UI-COHERENCE-REVIEW.md).
This supersedes earlier chart-after-list placement and fixed Home grouping.
Compact visuals lead their relevant lists; Home ordering is user-configurable,
with explicit current/future captions retained. Account transfer visuals/day
totals honor their setting; wallet-wide transfer exclusion is unchanged. Rate
freshness and offline legal documents are included. Validation and owner/device
acceptance are tracked separately in that review; no new APK is requested.

Owner-requested APK handoff: **0.6.0 / 231**. The official minor-release build
completed in 10m 43s. Signature, owner-certificate continuity, package/version,
non-debuggable manifest, alignment, checksum and temporary-key cleanup verified.
See [candidate evidence](../releases/0.6.0-candidate.md). This supersedes the
historical no-APK/version statements below; hardware acceptance and publication
remain pending. No push, tag or public release is included.

Latest contextual distribution (2026-11-07): [charts throughout the app](../design/CONTEXTUAL-CHARTS-2026-11-07.md).
Accounts, budgets, goals, loans, planned payments, balance, activity/search and
wealth subviews now consume shared native charts. Existing Home, pie and
goal-detail progress visuals remain; task-only omissions are explicitly audited.
Management comparisons follow operational cards and scheduled-payment controls.
The old dotted wealth history now uses the shared, gap-preserving renderer.
Models/geometry live in shared base, pure reducers in shared domain and drawing
in shared UI; other features do not depend on Reports. Current positions,
scoped cash flow, reservation ratios and projections remain distinct. No new
ledger query/FX fetch is required for contextual transaction or loan charts.

Final gate passed in **11m 2s**: **512 tests / 36 suites**, zero failures,
errors or skips; affected native adaptive candidates, financial/query/lifecycle
and route-coverage guards, app compilation and app lint against the unchanged
baseline. Log: `artifacts/verification/contextual-charts-handoff-2026-11-07.log`.
An earlier gate caught two new public composables lacking modifier parameters;
both now expose/apply them at their roots. Baselines were not weakened. Render
review also moved comparisons below management cards and removed blank plot
frames for isolated observations. Account phone, fold/large-text principal,
large-text percentages, planned-payment ordering and AMOLED forecast candidates
were inspected; no goldens promoted. Physical scrolling, keyboard/TalkBack,
phone/fold/DeX, rollover and large-wallet timing remain pending, not certified
by LayoutLib. No database/backup schema or version change, APK, commit, push,
tag or publication.

Latest analytics implementation (2026-11-07): [Reports → Explore](../design/REPORTS-EXPLORE-2026-11-07.md).
Twenty conditional chart views across Spending, Cash flow, Wealth, Debt and
Goals use seven native chart families, advanced disclosure and exact-value
fallbacks. Existing report filters feed historical flows; current workspaces
are explicitly separate. Read-only wealth access cannot trigger migration or
quote/snapshot writes. Hidden mode removes chart geometry and monetary readouts.
Missing conversion rates block partial ratios; portfolio holdings are not
double-counted. No financial formula, database/backup schema or root route change.

Verification: **154 focused tests / 14 suites**, zero failures/errors/skips:
121 report/query/analytics cases (including 80 adaptive native candidates) and
33 unchanged wealth regression cases. App compilation and lint against the
unchanged baseline passed. Full guard log:
`artifacts/verification/explore-verified-2026-11-07.log` (**2m 4s**);
final layout/legend handoff reran all 121 report cases, app compilation and lint:
`artifacts/verification/explore-handoff-2026-11-07.log` (**1m 39s**).
The first gate caught a decimal-scale-only test expectation, corrected to numeric
comparison; the reducer value was correct. Native Light/AMOLED, large-text and
plot candidates inspected; no goldens promoted. Physical device, keyboard,
TalkBack, performance and owner acceptance remain pending. Forecast assumptions,
runway liquidity selection and true contribution history remain explicit
follow-ups, not invented or claimed shipped. No APK, version change, commit,
push, tag or publication.

Latest visual follow-up (2026-11-07): [native chart facelift](../design/HOME-CHART-FACELIFT-2026-11-07.md).
Owner chose TradingView-inspired native styling rather than adding a chart
library/WebView. Right-hand compact axes, finer line/grid styling and peak-to-zero
flow gradients preserve the single Home timeline and all financial values.
**82 focused tests / seven suites**, app compilation and lint passed; Light and
AMOLED candidates inspected. Hardware/owner acceptance remains separate. No new
dependency, APK/version change, commit or publication.

Resumed verification and cross-session integration review: 2026-11-04.

Latest implementation: [one timeline for Home](004-v2-single-home-timeline-2026-11-04.md).
The owner approved one exact period for summaries, plot, spending and activity,
defaulting to the current budgeting cycle through today. Shared controls are
independent of card visibility; current balance/outlook and saved-report queries
remain separate. **74 targeted tests / seven suites** passed, along with app
compilation and lint against the unchanged baseline. The final preference-write
ownership guard also passed incremental source-contract/compile/lint checks.
Light/AMOLED candidates inspected; adaptive control actions are not hardware
acceptance. No APK/version increment, commit, push or publication.

Post-0.5.1 navigation correction: removed the inherited full-page horizontal
swipe listeners from Home and Accounts. Both directions previously selected the
other legacy tab, bypassing the five-destination model. All five roots now use
the existing visible bottom bar/rail; the Home month control retains its local
previous/next gesture. Added source guards for root ownership, five destinations
and period-control preservation. Verification passed in **6m 8s**, 1,761 tasks:
**495 tests / 43 suites**, zero failures/errors, covering Main/Home/Accounts and
shared UI, plus app compilation and app lint against the unchanged baseline.
Fresh phone/DeX account-shell candidates inspected; no goldens changed. Log:
`artifacts/verification/root-tab-gesture-fix-2026-11-04.log`. These source/render
checks do not certify physical touch/Back behavior. No APK/version change; the
existing 0.5.1 APK predates this correction.

Subsequent owner-requested packaging: [private release 0.5.1 / 230](../releases/0.5.1-candidate.md)
now includes the four corrections below. Official release build succeeded;
actual signature, matching owner identity, non-debuggable manifest, alignment
and checksum checks passed. Temporary private-key copy removed. Source/version
committed locally before handoff; no push, tag or publication. Hardware upgrade
and full public-release acceptance remain unverified.

Latest verified continuation: [four owner-reported corrections after 0.5.0](004-v2-four-fixes-checkpoint-2026-11-04.md).
Thirty real trend buckets now cover 30d and longer ranges, expanded account
actions use readable identifier ink, the native period dialog pins Apply above
root chrome and uses shared calendars, and all app-UI logo backings use the
shared proportional rounded token. An explicit relative-option chip preserves
selection of the unchanged one-week default. Final gate passed in **12m 25s**:
**2,185 tests / 205 suites**, zero failures/errors/skips, app and Android-test
compilation plus lint against the unchanged baseline. Eighty-two added cases
include actual control actions and adaptive candidates, not hardware acceptance.
No new APK/version, commit or publication; the installed 0.5.0 candidate predates
this batch. Device/owner and remaining full-v2 release gates stay separate.

Previous verified continuation: [shared Home date window and requested signed candidate](004-v2-home-window-checkpoint-2026-11-04.md).
The owner approved chart-selected dates for all three Home cards. Their results
now share a date window and latest-request publication; spending drill-down
retains it, and upcoming payment actions stay separate. Large-text Home headings
and amount/action groups reflow without squeezing account labels. Final gate
passed: **2,103 tests / 200 suites**, zero failures/errors/skips, app and
Android-test compilation plus app lint against the unchanged baseline. Official
private release **0.5.0 / 229** built and passed actual signature/identity,
non-debuggable, alignment, manifest and checksum checks. Its certificate matches
0.4.4; the temporary private-key copy was removed. Device/owner and other open
v2 gates remain separate. No push, tag or publication.

Previous verified continuation: [read-only privacy and quiet-history coverage](004-v2-privacy-coverage-checkpoint-2026-11-03.md).
Header/day/section/category/transfer-equivalent leaks are masked through the
reactive policy; hidden net-flow hue and zero-row presence no longer disclose
values. Transfer account labels are bounded/adaptive, native section controls
announce expansion, and tiny crypto equivalents retain significant precision.
Home quiet windows use recorded coverage from settled, nondeleted live-account
entries without loading the full wallet; all dated financial calculations remain
unchanged. Empty-period activity copy no longer implies no transaction ever
existed. The Home date-scope decision was subsequently approved and implemented
in the 4 November continuation above.
Final gate passed in 17m 55s: **2,076 tests / 196 suites**, zero failures/errors/
skips, app compilation, Android-test compilation and app lint against the
unchanged baseline. Ninety new unit/render cases include actual composed text/
semantics across eight windows, quiet/zero-balance coverage and currency display.
Selected candidates were inspected, not approved as goldens. Full v2 still needs
the remaining child-control/privacy review and real-export/device/owner gates.
No APK or publication.

Previous continuation: [CSV import reliability](004-v2-import-checkpoint-2026-11-02.md).
Both CSV paths use the atomic write coordinator; strict shared amount parsing,
currency preflight, independent transfer amounts, conservative signed transfer
pairing, single historical timezone conversion and canonical retry fingerprints
are implemented. Unmappable rows are reported, planned due dates remain distinct,
and onboarding import exits once. Final gate passed in 16m 58s: **1,986 tests /
193 suites**, zero failures/errors/skips, app compilation, Android-test compilation
and app lint against the unchanged baseline. No APK or publication. Remaining
child-control/privacy review and genuine-export/device/owner acceptance stay open;
do not certify full v2 from this scoped batch.

Previous continuation: [report/search recovery](004-v2-report-search-checkpoint-2026-11-01.md).
Applied/draft report filters, Clear/invalid draft distinction, strict saved-query
decoding, all-time periods, latest-request publication and retained search/return
refresh are implemented and verified. Full gate passed in 2m 43s: **1,960 tests /
187 suites**, zero failures/errors/skips, app compilation, Android-test compilation
and app lint against the unchanged baseline. Actual VM lifecycle regressions and
eight-window search error/loading candidates supplement codec/source checks.
Selected candidates are in the linked review gallery, not approved goldens.
Stopped at this verified boundary with headroom; ancillary child-control review,
real-export/device/owner acceptance remain open. No APK or Git publication.

Previous continuation: [restoration checkpoint](004-v2-restoration-checkpoint-2026-11-01.md).
The interrupted navigation/editor/modal recovery and planned-write/export batch
now passes its full local verification gate: **1,930 tests / 182 suites**, zero
failures/errors/skips, app compilation, Android-test compilation and lint against
the unchanged baseline. Log: `artifacts/verification/v2-restoration-lint-fixed.log`
(16m 6s). A missing Modifier API was corrected without suppressing lint or changing
the baseline. Full v2 remains open; use the checkpoint's outstanding review findings
and device/owner acceptance gates. No APK or Git publication was produced.

This ledger separates implementation from evidence. A source change or passing
compile is not device acceptance. Existing navigation work is preserved.
The [per-surface acceptance matrix](../releases/UI-ACCEPTANCE-MATRIX.md) lists
individual pages, nested editors and Android surfaces; review child controls too.

## Work packages

| Package | Implementation | Evidence / acceptance |
| --- | --- | --- |
| Route and nested-flow inventory | Existing navigation inventory; extend below | Device journeys pending |
| Reactive financial visibility | Shared reactive policy, common amounts, planning/loan/report/chart presenters and private widget cache implemented | Full leak/semantics and device sweep remains |
| Read-only privacy and transfer layout | Header/day/section/category/receiving-equivalent masking, hidden hue/zero-presence guards; bounded account labels, native expansion semantics and precision-preserving crypto display | 80 actual-content adaptive/semantics cases plus three format regressions pass; reviewed candidates are not whole-page/device/owner acceptance |
| Home quiet-history coverage and shared scope | Account-filtered coverage retains dated balances through quiet windows; the approved chart window now controls plot/spending/activity together, with fixed-date drill-down and separate upcoming actions | Coverage/query and date-window regressions plus sixteen adaptive scope cases pass; actual Room execution, device interaction and owner acceptance remain pending; final gate/build status in the 4 November checkpoint |
| Reports filter draft and hit testing | Hidden/exiting content removed, Cancel discards, Clear changes draft, Apply commits once | Source checked; real hit-testing/Back/keyboard acceptance pending |
| Base-currency safety in settings/import | DAO write guard and pre-merge checks implemented; no schema migration | Policy and import refusal regressions added; final run below |
| Form restoration, validation, save acknowledgement | Acknowledged Budget/manual-rate/category/account/loan/repayment/tag writes; stable creation IDs; atomic linked-loan writes/tag deletion; retained nested hosts, keypad and recurrence drafts | Priority compilation/unit/render/lint gate passed below; full process-death, device and owner acceptance remain open |
| Account validation and form feedback | Nonfinite targets rejected; real result callbacks, pending/error/review states, stable creation/opening IDs, missing-account guards and safe creation replay implemented | Feedback/startup regressions pass; nested hosts are VM-owned; device journeys, full process-death restoration and broader concurrent-edit semantics remain pending |
| Account transactional storage | Creation/edit commit metadata and balance adjustment in one Room transaction; isolated transaction read cache, publication after commit, invalidation and late-read generations; shared atomic coordinator | Coordinator/memo/replay regressions pass; seven account Room cases plus three loan/tag atomic cases compile, connected execution pending; latest full gate below |
| Shared shapes, bounded/scrollable layouts, accessibility | Legacy bounded host, outlined inputs, control shapes, native checkbox state, reorder alternatives; transaction/planned 600dp hacks removed; onboarding uses shared in-flow shells | Actual management, planned, transaction and onboarding candidates added; owner/device acceptance pending |
| Shared spacing follow-up | One title/Close row for 17 legacy adapters and modern forms; aligned search/name fields, grouped loan controls, growing filters and obsolete footer spacers removed; loan-detail label/metrics wrap | Integrated compilation, 1,842 unit/render tests and lint passed; selected final candidates reviewed; hardware/owner acceptance pending |
| Remove inherited diagnostics/cloud/poll behavior; permissions | Firebase runtime/plugin removed, survey closed, unused permissions/cleartext removed; capture focus policy unified | Actual release dependency graph and merged release manifest checked; network/device acceptance remains |
| Failed deletion and nested Back cleanup | Cache removal follows acknowledged delete; modal registrations unregister only their owned handler, including out-of-order disposal and same-ID replacement | New failure/cancellation and Back ownership regressions pass; hardware lifecycle acceptance remains |
| Account-selector alignment | Real content padding replaces spacer items; stable account keys/ID selection; actual account indices on initial load and refresh, including in previews | Index/identity/reorder/missing-account regressions pass; production-form candidates reviewed below; hardware acceptance pending |
| CSV import reliability | Both paths share atomic storage, strict amounts and currency preflight; separate transfer amounts, signed pairing, exact timezone conversion, canonical retries, failed-row reporting and single onboarding exit; no schema change | 26 added regressions pass within the latest full gate; synthetic source fixtures and reversible stores are not genuine-export or SQLite/device acceptance |
| Documentation, CI and release gates | Checklist/update paths/privacy policy/Java 17/blocking app lint updated; official script retained without obsolete Firebase task | Numbered workflow contracts pass; owner-requested 0.5.0 / 229 private candidate built and APK-verified in the 4 November checkpoint; no publication or device-upgrade certification |

Visual-review follow-up: actual onboarding candidates exposed a large-text amount
clipping defect; the account row now stacks grouped money on a neutral card.
Suggestions use shared outlined controls, currency selection uses one native
search/radio list, and welcome no longer positions content using global screen
pixels. Actual editor candidates exposed wrapped destructive header buttons;
shared headers now own a contextual Actions menu. Legacy identifier foregrounds
use measured AA contrast instead of the old 0.5-luminance heuristic. The root also
refreshes widget privacy after security settings change, not only after opening
the legacy settings toggle. Final regression results are recorded below.

Continuation review caught a regression risk in the initial retained-editor
startup guard: separate new-editor visits can have equal route arguments. Each
navigation visit now has its own identity, restored on Back and unchanged by
configuration changes. Saveable page state and editor initialization use that
identity; pending saves consume system Back, and late completions cannot pop an
unrelated page. Regression cases cover equal destinations, re-entering Add,
discarded entries, pending Back and stale handler disposal. The interrupted
intermediate verification is not counted as a final pass.

## Open implementation work — do not certify the full plan yet

- Execute the compiled Room rollback/replay cases and actual UI interruption
  journeys, including transaction-side linked-loan edits and rate reuse. Local
  coordinator/creator tests pass; mocks and saveable text are not real-database
  or device persistence acceptance.
- Complete modal-host restoration and dirty-dismiss behavior across nested and
  process-recreated flows, including recurrence and selection drafts. Never save
  credentials, imported payloads or full database object graphs into Bundles.
- Finish page-by-page accessibility, localization and adaptive review, including
  short windows, large text, keyboard focus/error announcement and source-specific
  import instructions. Existing shared-token adoption is not whole-app acceptance.
- Complete real-export import verification, including transfer-join edge cases,
  timestamp/timezone round trips, explicit currency reconciliation and interrupted
  storage writes. Sanitized parser examples are not acceptance of every source
  version or locale; do not silently convert unsupported decimal/currency formats.
- Complete actual transaction-editor and onboarding device journeys. Real
  production-form candidates now cover the eight preview windows, including
  transfers, failed saves and seven onboarding states; candidates are not
  interaction tests or owner acceptance.
- Prove all financial display branches respect privacy; current shared redaction
  is intentionally not described as a finished exhaustive security audit.

## Verification record

Spacing follow-up after the verified priority batch:
[spacing review](../design/SPACING-REVIEW-2026-10-31.md). The new shared header
retains existing dismissal/save ownership and the established fonts/theme.
Final verification log: `artifacts/verification/v2-integrated-reviewed-2026-11-01.log`
(1m 56s), following `v2-integrated-final-2026-11-01.log` (14m 15s). Both passed
app compilation, root unit/render tests, Room-test compilation and app lint
against the unchanged inherited baseline. Final aggregate **1,842 tests / 169
suites**, zero failures/errors/skips. Real Room/device execution remains pending.
The [cross-session integration audit](004-v2-integration-audit-2026-11-01.md)
also records recurrence/report-count validation and loan-detail inset follow-ups.
The [review gallery](../../artifacts/ui-review/spacing-2026-10-31/README.md) contains
selected inspected final candidates and clearly labelled before-images. No APK,
version/schema/baseline/golden change or Git publication occurred. This closes the
local priority/spacing verification batch, not the open full-v2 gates above.

Priority continuation on 2026-10-31: onboarding starts once per live navigation
entry and uses the stored currency, with a retryable settings-read failure.
Default categories are written before setup completes. Actual startup tests pass
for repeated starts, Currency/Accounts/Categories recreation, pending suggestion
ownership, failure/retry and a fresh route visit. Nested account/category hosts
now belong to the onboarding, transaction and history ViewModels. Loan/repayment
data copies retain nested account hosts and their live submission controllers.
No credential, import payload or complete database graph is added to saved state.

Loan/repayment writes now acknowledge actual storage and include their linked
wallet transaction in the same Room transaction. Creates reuse their intent IDs;
replays don't repeat a linked payment or reprice a committed repayment. Invalid
nonfinite/conversion values and missing/deleted parents are rejected. Deleting
a loan includes its records and linked transactions. Tag create/edit/delete and
selection have acknowledged error recovery; deletion includes tag associations
atomically without deleting transactions. Native disabled controls, shared
footers, explicit tag Edit, date/time wrapping and politely announced errors
follow the existing design language. Keypad and recurrence drafts use primitive
savers. These source changes are not connected-device or process-death proof.

Logs: `onboarding-lifecycle-2026-10-31.log` passed. Intermediate
`loan-tag-focused-2026-10-31.log` caught a test-only MockK inline-value argument
cast (corrected); the atomic coordinator's seven and loan creator's twelve cases
passed there. `priority-reliability-full-2026-10-31.log` was deliberately stopped
for the tag-selection acknowledgement follow-up, not counted as a complete gate.
The later full gate passed: app compilation, root unit/render tests, Room-test
compilation and app lint against the unchanged inherited baseline. **1,745 tests /
165 suites**, zero failures/errors/skips. Log:
`artifacts/verification/priority-reliability-complete-2026-10-31.log` (3m 7s).
After a test-fixture-only correction aligning loan currencies/paid balances, the
same command passed again in 1m 9s:
`artifacts/verification/priority-final-reviewed-2026-10-31.log`. Ten targeted Room
cases compiled only; `adb devices -l` was empty. No APK, version allocation,
schema/baseline change or golden promotion occurred.

This gate also covers missing-FX recovery, current linked-principal lookup inside
the atomic boundary, preserved metadata-only timestamps, frozen transaction
drafts and route/revision-scoped feedback. Selected final fictional large-text,
AMOLED and short-window candidates are in the
[review gallery](../../artifacts/ui-review/priority-reliability-2026-10-31/README.md).
These are not whole-app interaction or owner acceptance.

Latest continuation:
[priority reliability checkpoint](004-v2-priority-reliability-checkpoint-2026-10-31.md).
Priority verification is complete; the open implementation and device gates
above mean full v2 is not certified.

Previous continuation:
[account feedback checkpoint](004-v2-account-feedback-checkpoint-2026-10-31.md).
This advances account acknowledgement/replay, not full v2 or device acceptance.

- Account-feedback final gate on 2026-10-31 passed: app compilation, root
  unit/render tests, Room-test compilation and app lint; **1,569 tests / 153
  suites**, zero failures, errors or skips. Seven Room tests compiled, not
  device-executed. Log:
  `artifacts/verification/account-feedback-verified-2026-10-31.log` (9m 43s).
  The earlier attempt passed tests but failed a composable parameter-order lint
  check; the helper/call were corrected and rerun without baseline growth.
  Pending/error/review form candidates were inspected at AMOLED, 200% text and
  short landscape. Baselines, schemas, goldens, version and old APKs are unchanged.
  The onboarding startup/recreation gap recorded there is addressed by the later
  VM lifecycle tests above; full process-death restoration remains unverified.

Latest storage continuation:
[31 October account transaction checkpoint](004-v2-account-transaction-checkpoint-2026-10-31.md).
This does not close account UI acknowledgement, stable retry or device acceptance.

- Final account-transaction gate on 2026-10-31 passed: app compilation, root
  unit/render tests, data-core instrumented-test compilation and app lint;
  **1,522 tests / 150 suites**, zero failures, errors or skips. Four real Room
  tests compiled but were not device-executed or included in that test count.
  Log: `artifacts/verification/account-atomic-final-2026-10-31.log` (14m 31s).
  The earlier integrated attempt was deliberately stopped to address repeated
  metadata queries; its partial output is not counted as a final pass. The added
  1,000-iteration mapping regression verifies transaction-local cache reuse, not
  hardware performance. Baselines, schemas, goldens, version and old APKs remain
  unchanged. No APK or Git distribution action was performed.

Latest bounded continuation:
[account-safety checkpoint](004-v2-account-safety-checkpoint-2026-10-30.md).
This adds financial validation only; it does not close the open account-save
acknowledgement or partial-write recovery work package.

- Account-safety integrated gate on 2026-10-30 passed: app compilation, root
  unit/render tests and app lint; **1,508 tests / 148 suites**, zero failures,
  errors or skips. Log:
  `artifacts/verification/account-safety-integrated-2026-10-30.log` (10m 22s).
  Valid adjustment amounts, directions, currency/account/time and existing fiat
  tolerance remain covered. No UI source, schema, version, baseline or golden
  changed in this nonvisual continuation. No device or public-release acceptance
  is inferred from the gate.

Category continuation checkpoint: see
[the resume note](004-v2-checkpoint-2026-10-30.md). Category create/edit now
returns storage acknowledgement through management, transactions, planned
payments and onboarding. The modal retains generic errors, disables editing and
Close during writes, and retries creation with the same intent UUID. The writer
serializes category operations and preserves existing order on retry. Refresh
errors after commit are not reported as storage failure. Retained modal data
and onboarding suggestion state share their live submission controller; nested
local modal-host restoration and process-death behavior are still open.
Transaction/planned refreshes check the originating entry **after** the
suspending fetch and only auto-select if the selection revision is unchanged.
Final integrated category verification is recorded in the checkpoint, not
inferred from earlier passes below.

- Category-integrated gate on 2026-10-30 passed: app compilation, root unit/render
  tests and app lint, **1,495 tests / 146 suites, zero failures, errors or skips**.
  Log: `artifacts/verification/category-integrated-2026-10-30.log`.
  The added category candidates were reviewed at 200% text, short landscape and
  AMOLED; they do not replace device/owner acceptance. Existing lint baseline,
  screenshot goldens, schemas, version and old APK timestamps remain unchanged.

- On resumption, compilation, app lint and 1,454 tests across 139 suites passed
  with no failures, errors or skips. The subsequent selector change also passed
  the integrated compile/unit/lint command. Final CSV-integrated verification
  and candidate refinements are recorded after completion below, not inferred
  from these earlier passes. The existing lint baseline is unchanged.
- The focused CSV suite passed after catching previously unsupported dotted
  1Money dates and minute-resolution ISO input in the supplied fixtures. This
  covers strict parsing and actual invalid-row retention/no-write cases, not
  every real export or the complete manual CSV importer.
- Final integrated follow-up on 2026-10-30: `:app:compileDebugKotlin
  testDebugUnitTest :app:lintDebug` passed after strict RFC parsing and raw-row
  privacy were included. **1,469 tests / 143 suites, zero failures, errors or
  skips**. App lint passed against its unchanged baseline; this does not mean
  pre-existing baselined warnings/errors were all remediated.
- Numbered-build contract tests passed again. Their fake Gradle fixtures are not
  installable APKs. Version remains 0.4.4 / 228, and existing APK timestamps are
  unchanged. No screenshot golden, database schema or signing identity changed.
- Reviewed production-content candidates show the selected transfer destination
  at 200% text, grouped onboarding money without clipping, and reachable
  landscape failure/Save controls. A local review index is available at
  `artifacts/ui-review/readiness-2026-10-30/README.md`; these fictional-data
  candidates are not owner approval, device interaction tests or marketing shots.
- Offline verification initially exposed a missing annotation artifact after
  Firebase removal. Proxy-aware resolution populated the normal Gradle cache;
  subsequent verification runs offline, without restoring the diagnostics SDK.
- Actual `releaseRuntimeClasspath` and merged release manifest tasks passed:
  no Firebase runtime/initializer or removed broad permissions; cleartext false.
- The real Gradle release-signing verification task refused the repository's
  public test certificate. No owner credentials were requested or used.
- Rechecked on 2026-10-30 after the final source changes: the actual release
  runtime graph still contains no Firebase SDK, the merged release manifest has
  cleartext disabled and none of the removed broad permissions/initializer, and
  the real signing gate rejects the known public test key. That expected task
  refusal is a successful security assertion, not an owner-signed APK build.
- Official numbered-build contract suite passed in an isolated fake-Gradle
  fixture. Its synthetic files are not installable APKs.
- No Android device is attached. No physical-device acceptance is claimed.
- `version.properties` remains 0.4.4 / 228. No APK version was allocated,
  signing identity changed, or external distribution performed.

## Surface inventory

The registered-route inventory is maintained by `NavigationLayoutContractTest`
and [the navigation audit](../design/NAVIGATION-COHERENCE-2026-10-27.md).
Review every child flow, not only its page heading:

- Home: activity, insight visibility/order, trend ranges/series/value list,
  periods, search and transaction shortcuts.
- Accounts: account create/edit/delete/reorder, balances and reservations,
  currencies, icons and inclusion switches.
- Plan: budgets (category selection is inline; no account-selector launch claim),
  planned payments and recurrence, goals/edit/deadline/reservations, loans and
  repayments, empty/populated/error states and their nested confirmations.
- Net worth: overview/items/history, guide, accounts/loans review, item editor,
  dated replacement, valuation/ownership, rates, historical date and export.
- More: reports/filter/saved reports/CSV, all-transactions/statistics,
  search/query/results, category create/edit/reorder/rules.
- Settings: theme, currency, month start, language, hiding, notifications,
  security, backup/export/import, destructive reset and app information.
- Import/onboarding: source chooser, instructions, file chooser, manual CSV,
  AI guide/schema/preview/confirm, progress/results/failure details, currency,
  initial accounts/categories and completion.
- Security: unlock, existing-method proof, PIN/either/biometric setup,
  recovery generation/replacement/reset and protected capture.
- System surfaces: balance/add-transaction widgets, shortcuts, notification
  actions, scheduled reminders, Quick Settings tile, recents and external intents.
- Information: features, license/attributions, contributors, releases,
  disclaimer. Retire dormant upstream payment polling rather than reviving it.

## Release gates (not implementation claims)

1. Compile, financial/import/security unit regressions and relevant lint pass.
2. Fresh candidate renders cover Light/Dark/AMOLED, 320×640, 360×800,
   720-square, 1280×800, 640×360, 2× text, long values and failures.
   Owner approval is required before promoting goldens.
3. Real phone/fold/DeX: IME, resize/rotate, Back, keyboard, TalkBack, reduced
   motion, authentication/capture, system surfaces, offline/network observation,
   large-wallet responsiveness and owner-signed in-place upgrade.
4. Build only when explicitly requested, through the numbered private-release
   script. No debug/public-test-key distribution. No credential logging.
5. Commit/push/publish only when requested. Publish an approved prerelease,
   validate with a small cohort for at least 72 hours, then promote the identical
   verified artifact. Stop distribution for serious defects; recover with a
   higher-version fix, not an uninstall/downgrade instruction.

App ID, signing identity, database/backup schemas, ledger formulas and historical
semantics must not change. Backups contain private financial data and are not
automatically encrypted. A private signature does not prevent Play Protect checks.

## Linked-wallet workflow audit follow-up

The workflow audit changes are tracked in the [sync audit handoff](../security/CLAUDE-SYNC-AUDIT-HANDOFF.md#workflow-audit-follow-up). The linked relay needs its receipt-aware deployment before client rollout. The signed build is a private QA candidate. Hardware verification of migration, interruption and upgrade and iPhone Safari recovery remain open.

The private Android QA APK is v0.9.0 (252). The numbered release build and
release lint passed. The artifact passed signature and ZIP alignment checks,
and its application ID and signing certificate match v0.8.0 (251). The build
manifest checksum matches the APK. Device acceptance remains open.
