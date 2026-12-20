# Financial Health roadmap checklist

Scope: [Financial Health & Intelligence Roadmap](../../ROADMAP.md). Calculator coverage and product readiness are tracked separately.

| Milestone | Domain evidence | Remaining product work |
| --- | --- | --- |
| 1. Financial foundations | Home now shares a 30-day forecast across Available now and Safe to spend: stored scheduled occurrences, overdue bills, existing reservations, account-level shortfalls, and missing/stale-rate disclosures. Essential-category classification and the wallet-to-health mapper are wired into the report. | Full treatment of scheduled transfers and linked commitments, later-month reconciliation, backup/sync verification |
| 2. Financial Health MVP | More → Financial health and opt-in Home card; local wallet accounts, posted income/expenses, foreign-currency conversions, goals and reviewed wealth debts feed the report. Monthly ratios, rolling savings and net-worth changes are calculated from classified wallet months, with confidence and missing-data disclosures. | Connect emergency and goal progress to full eligible holding classification, additional historical comparisons, full interaction/accessibility walkthroughs |
| 3. Financial guidance | Interactive emergency, investment and financial independence worksheets; ranked recommendations and links; chosen assumptions persist locally in DataStore | Connect funding and investment capacity to actual eligible holdings and competing goals |
| 4. Financial intelligence | Interactive Scenario Lab with multiple shocks, baseline comparison and exact daily chart values; fixed-monthly payoff worksheet with three strategies and a principal/interest plot | Saved scenario assumptions, contractual loan fields in existing loan flows, additional contract structures and advanced wealth analysis |
| 5. Comprehensive health | Protection assessment, manual credit snapshot, custom well-being check-in and provisional withheld index; entry page and local persistence for profile records, essential categories and one snapshot per day (24 retained) with a savings-rate history chart | Validated pillar metrics, credit score history, backup/sync coverage for the local store, longitudinal presentation across all pillars |
| 6. Final validation | 144 domain tests (including mapper, store codec and health-report regression tests); 50 focused backup/import, settlement and sync unit tests; 16 route-layout, 29 navigation and 10 directory tests; 18 web tests and a Vite build. Includes a shared posted-surplus fixture. | Remaining Android/web parity, on-device migration/backup/sync checks, full accessible UI walkthroughs, performance and release validation |

## Calculation boundaries

- The report still accepts prepared snapshots. `mapWalletToFinancialHealth` provides the wallet path: transfers and loan-linked records are excluded, uncategorized expenses are treated as optional and flagged, essential spending requires chosen categories, and foreign units convert through the stored base-currency rate table. A month is complete only when wallet history covers its first day and the month has posted activity, and reconciled only when every expense has a category, rates exist and essential categories are chosen. Missing FX (including account, goal-allocation and transaction currencies), uncategorized counts and unconfirmed debt records are disclosed. The report consumes an optional existing forecast. A missing input is disclosed; it is not treated as evidence of a healthy score.
- The wallet adapter scopes accounts, posted transactions and goal allocations to accounts included in the total balance, matching the Home forecast. Excluded or deleted accounts are left out rather than assuming base currency. Wallet accounts carry no liquidity/type metadata here, so every included account maps as accessible cash: negative balances reduce liquid and emergency reserves rather than becoming contractual debt, and debt totals and contracts come from reviewed wealth liabilities.
- Financial-health preferences, protection/credit/well-being records and snapshot history live in a versioned local DataStore JSON record. They are not part of Room, backups or linked-wallet sync, and corrupt or out-of-range values fall back or are sanitized rather than trusted. Snapshot history keeps one entry per day up to 24 entries.
- Wallet loans (`LoanEntity`) are not extended with contractual fields in this pass; the debt payoff worksheet remains an explicit manual estimate.
- Debt schedules are illustrative fixed-rate monthly schedules. They require verified contract data and a common next payment date when comparing multiple debts. Fees, prepayment penalties, variable rates and irregular schedules are outside this model.
- Scenario runs do not write wallet data. They use 30-day salary and expense cycles and simple accrued interest for hypothetical borrowing. The existing debt balance is held constant when the split between principal and interest is unavailable.
- The app has no validated indicator set enabled for the index. Unknown coverage and subjective well-being do not become objective risk scores.

## Android/web availability

| Feature | Android | Web |
| --- | --- | --- |
| Posted transactions and per-account balances | Live local records | Local wallet records. [Shared fixture](../../artifacts/fixtures/financial-health-posted-surplus.tsv) verifies single-currency posted surplus; it does not test full ledger or forecast parity. |
| Planned payments, goals, loan and wealth records | Managed in the app | Read-only imported snapshots where present; snapshots are not treated as complete inputs for health metrics |
| Available now, Safe to spend and forecast shortfalls | Derived from local wallet records | Unavailable; does not infer spendable cash from snapshot balances |
| Financial Health, Guide and Scenario Lab | Available through More, using local wallet records | Android-only; availability stated in Plan |
| Debt payoff | Fixed-monthly estimate in the Financial Guide; not connected to saved contracts | Unavailable |
| Protection, credit profile, check-ins and trend history | Available on the Protection & check-in page; stored locally on device | Unavailable |

## Using the Android tools

- Open **More → Financial health** to view forecast risks and what to review next. To add the shortcut to Home, enable **Financial health** in Home customization.
- Open **Financial guide** to estimate an emergency target, investment growth, financial independence or fixed-rate debt payoff. Use **Save these assumptions** to keep chosen inputs on this device. These worksheets take assumptions and do not edit wallet records.
- Open **Protection & check-in** to choose essential spending categories, add optional insurance records, record an official credit score, or save today's private check-in. Records stay on this device and are not wallet transactions. The overview's savings-rate chart appears after snapshots are saved on at least two days with calculated savings rates.
- Open **Scenario Lab**, enter the starting cash and monthly figures, add shocks, and choose **Compare scenarios**. The baseline and what-if chart use the same currency. Use the day control to inspect exact amounts, or **Reset assumptions** to clear the scenario.

## Release gates

Candidate renders cover a 320dp phone, 2× text on a dark fold, DeX and AMOLED, including hidden balances, the overview, guide, scenario results and profile page. A Paparazzi interaction test opened Scenario Lab from the overview and returned through the shared Back button. The local [candidate report](../../feature/home/build/reports/paparazzi/release/index.html) is pending visual approval. Device walkthroughs, an interaction test of saving profile/guide data, and signed release verification remain open; no APK was produced.
