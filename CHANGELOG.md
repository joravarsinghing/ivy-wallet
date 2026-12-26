# Changelog

Notable Jvy Wallet changes are recorded here. APK numbers identify successful
builds; the milestones below were not all published as separate GitHub releases.
The current distribution channel is **prerelease**, not device-certified stable.

## Unreleased

- Fixed home-screen widgets showing Android's "Couldn't add widget" error:
  literal palette colors were passed to Glance as color resource IDs, crashing
  RemoteViews inflation with `Resources.NotFoundException`. Every widget state
  now renders and applies RemoteViews in a Robolectric regression test; widget
  refreshes also preserve each receiver's default card.
- Added real per-card Android widget-picker previews (light/dark aware) and
  removed the generic "Loading…" preview. Widget semantic colors now stay on
  Jvy's fixed income/good/expense roles instead of becoming grey under Material
  You, narrow tiles use shared short titles, the wealth widget removes duplicate
  headings and adds compact metrics on tall tiles, and the in-app Safety net
  heading no longer gets squeezed by its tentative pill. Home and Budget widget
  background transparency now supports the full 0–100% range in 5% steps.

- Refreshed the linked Home/Android widget system with reference-inspired
  hierarchy: each card keeps its existing purpose but leads with one prominent
  figure, muted metadata, compact metric columns, rounded identifier badges,
  thin progress/trend visuals and clean dividers. Home and Android widgets now
  share the `HomeWidgetCardId`/`HomeWidgetCatalog` identity, labels, default
  order and `JvyWidgetDesign` presentation tokens; changing a widget card means
  updating both surfaces. Android trend widgets gained translucent area fills,
  dashed spending series and endpoint markers; spending, activity, account,
  safe-to-spend, upcoming, reports and wealth cards were aligned to the same
  hierarchy. Spacing audit corrected the Saved reports inner inset to the
  16dp card rhythm and protected narrow 2x2 widget tiles from squeezed hero
  amounts, metrics, pills and report names. Candidate Home renders were
  generated for review; committed golden images were not updated.

- Expanded home-screen widgets to cover every Jvy Home card: Balance trend,
  Spending breakdown, Recent activity, Account summary, Safe to spend, Money
  coming up, Saved reports, and Wealth score & safety net. Each uses Glance
  Exact sizing with Auto/Compact/Chart/Details tile styles, selectable chart
  period, theme, transparency, generated trend/donut/score/progress charts, and
  a configuration screen. Home visibility hides matching widgets, Home order
  drives the card picker, and Home trend-metric changes plus transaction/account/
  budget updates refresh Android widgets automatically. The Budget widget now
  uses the available tile space with adaptive amount size and progress bar, and
  the in-app Wealth score card has shorter labels and no explanatory paragraph.

- Added an automatic **Wealth score** (1-10): 1-4 needs attention, 5 balanced, 6-10 good.
  Built from recorded income and spending, with net worth adjusting the baseline by one
  point. It works from one month or current-month activity with a tentative label and is
  shown in the renamed Wealth score screen and the Home dashboard card (visible
  by default and customizable); the old detailed Health Index is no longer the
  headline.
- **Safety net** now starts automatically from recorded expenses without requiring three
  reconciled months or essential categories: essential categories refine the estimate,
  all spending is the fallback, current-month spending is a tentative fallback, and the
  source/coverage is shown in Goals and on Home.

- Reimbursement bulk actions now use a searchable multi-select tag picker with
  inline **New tag** creation, so several tags can be added or removed at once.
  Selecting claims also shows a **Status** menu for **Mark submitted**,
  **Mark not submitted**, and **Record full reimbursement…** (confirm first;
  payments are tracked outside accounts and account balances do not change).
  Fully paid claims now show **Reimbursed** instead of **Settled**.

- Reimbursement exports now match the claim-ready format: a two-sheet expense
  report (Expenses and Proof register), sequential proof IDs, and a ZIP root
  folder with the workbook and `Evidence <range>/<date/day>/<category>` files.
  Images export as JPEG, PDFs stay PDF, and CSV uses the same expense columns.
  Same-day rows, split Toll passes and attachment order follow the reference
  report, with documents first and inferred Food/Fuel/Toll descriptions.

- Wallet ZIP backups now include reimbursement receipt attachments: images are
  optimized to WebP and PDFs are stored unchanged, up to 32 MB in total. Older
  backups remain readable, and a separate reimbursement ZIP is still available
  for claim exports. Existing receipt images are optimized in the background on
  app start, and image attachments restored from backups are optimized on import.

## 0.7.11 — 2026-12-10

Android version code **243**.

- The phone dock and add actions float above scrolling content. The dock
  uses icons with theme-color selection, tooltips, and screen reader labels.

## 0.7.10 — 2026-12-10

Android version code **242**.

- Added a rounded phone dock that labels the selected tab and keeps the add
  action clear of scrolling content. Standardized spacing across key screens.
- Used one funnel icon for filter controls. Saving a backup or CSV now gives
  an in-app confirmation.
- Expanded backup previews with planning and wallet record counts and clearer
  restore behavior. Added planned-payment Undo in account history and Reports.

## 0.7.9 — 2026-12-10

Android version code **241**.

- Added editable navigation for the bottom bar and rail. Home and More can
  move, and More keeps features available when their shortcuts are removed.
- Used assigned account colors and distinct income and expense accents on Home.
- Moved the Home date picker alongside the range presets.
- Unified the sliders filter icon and spaced removable transaction filter chips.

## 0.7.8 — 2026-12-09

Android version code **240**.

- Gave Bill splits and Reimbursements separate Plan entries and clearer forms,
  payment actions, and histories.
- Rechecked linked transactions when saving and improved recovery for missing
  records, interrupted receipt copies, and incomplete exports.
- Added export status scope, matching counts, and reimbursement recipient
  information.

## 0.7.7 — 2026-12-07

Android version code **239**.

- Reimbursement claims now accept PDFs alongside images. Use **Attach files**
  on a saved claim. PDFs keep their proof IDs in the Excel proof register and
  are included in ZIP exports. **Save copy** exports individual PDFs.

## 0.7.6 — 2026-12-05

Android version code **238**.

- Added an optional account summary card to Home and a configurable Android
  Budget spending widget with light, dark, and AMOLED styles.
- Limited transaction title suggestions to three while editing. Made
  transaction rows more compact and gave expenses a red direction icon.
- Standardized reorder controls across screens. Improved planned payment
  action layout and bottom spacing in help dialogs.
- Redesigned shared bill entry and history, with clearer person controls,
  a **Me** marker, and separate settlement actions.
- Added a reimbursement ledger with payer grouping and filters. Claims can
  store multiple receipt images with individual proof IDs and a **Save copy**
  action. Excel and CSV exports support filtered claims. ZIP includes both
  formats and the original receipt images.
- Existing claims require no database migration. Receipt images are stored
  locally and are excluded from regular wallet backups.
- Signed APK, release lint, affected unit tests, and upgrade identity checks
  against v0.7.5 passed. An on-device upgrade and receipt-picker test are pending.

## 0.7.0 — 2026-11-08

Android version code: **232**. Includes the earlier unpublished milestones below.

### Added

- Saved Home card ordering, accessible Move up/down controls, visibility options
  and Restore defaults. Recent activity is configurable too.
- Exchange-rate Refresh, provider date, last successful refresh and explicit
  stale/unknown/offline states. Manual overrides survive automatic updates.
- Bundled, offline-readable Terms of Use and Privacy Policy, with inherited
  source notices and the full GPL available from Terms.

### Improved

- Restored Home's green/silver financial-card identity and compact date controls.
- Shared Home-style shaded time-series rendering across contextual charts,
  preserving saturated outlines, gaps, signs and hidden-balance protection.
- Compact visual summaries above account, budget, goal, loan and payment lists.
- Branded wallet-balance summary and left-aligned, outlined account Add actions.
- Persistent activity cards for empty and sparse periods, without invented lines.
- Large-text Customize toolbar now reflows without splitting its action label.
- Contact section names Joravar, with one LinkedIn destination. Removed redundant
  contributor/attribution pages and modules; required notices remain available.

### Fixed

- Account graphs and day totals honor Transfers as income/expense, using the
  sending and receiving account's stored native amounts. Wallet-wide cash-flow
  charts still exclude internal transfers.
- Account day totals display their actual currency instead of a misleading
  wallet-currency label.

### Compatibility and verification

- Unchanged package, owner signing key, financial database and backup schema.
- 336 focused cases across 24 suites passed; final Home/layout follow-up reran
  86 cases. Compilation, release safety lint and lint against the existing
  baseline passed. Signature, alignment and artifact checksum verified.
- Physical upgrades, accessibility/performance acceptance, legal-copy review
  and cohort testing remain pending. See [release notes](docs/releases/0.7.0.md).

## 0.6.0 — 2026-11-07

- Added Reports → Explore and contextual analytics throughout the app.
- Added shared native chart models/rendering and exact-value disclosures.
- Preserved missing-value gaps, native-currency separation and hidden balances.
- Restyled Home's chart with a native TradingView-inspired appearance; no
  TradingView library, WebView or remote chart code was added.

## 0.5.1 — 2026-11-04

- Updated long-range trend sampling to retain thirty bounded intervals.
- Fixed period-chooser confirmation/reachability, account-action contrast and
  rounded app-logo usage.

## 0.5.0 — 2026-11-04

- Unified Home's historical totals, trend, spending and activity under one
  persisted date window, independently of optional-card visibility.
- Kept current balances and upcoming forecasts explicitly separate.
- Removed the obsolete two-tab Home/Accounts root swipe shortcut.

## 0.4.4 — 2026-10-26

- Consolidated date/time picking and corrected Goals dark-mode presentation,
  real calendar deadlines and planning-flow consistency.

## 0.4.3 — 2026-10-25

- Added a public AI-conversion schema/guide and local import review workflow.
- Improved Home trends and recent-activity icon contrast.

## 0.4.2 — 2026-10-25

- Unified planning-page navigation, actions, empty states and adaptive layouts.
- Improved budget progress, wealth review dialogs and truthful chart rendering.

## 0.4.1 — 2026-10-24

- Established shared typography, shapes, branding and design-language guidance.
- Hardened financial editing, decimal inputs, backup restoration and signing.

## 0.4.0 — 2026-10-23

- Introduced beginner-focused navigation and clearer financial explanations.

## 0.3.0 — 2026-10-22

- Expanded app security, dated wealth tracking and complete financial backups.

## 0.2.15 — 2026-10-17

Previous remote release/build baseline. Inherited Ivy Wallet history remains
in Git; it is not rewritten by this changelog.
