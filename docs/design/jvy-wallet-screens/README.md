# Jvy Wallet all-screens board

Editable FigCraft companion to the Jvy Wallet Android app. It is a design reference for the current app routes and component states, not a live screenshot or device certification.

## Files

- [`jvy-wallet-screens.figcraft`](jvy-wallet-screens.figcraft) — native editable FigCraft source with Light and Dark boards.
- [`jvy-wallet-screens.fig`](jvy-wallet-screens.fig) — Figma-compatible export of both boards.
- [`jvy-wallet-screens-light.png`](jvy-wallet-screens-light.png) — light board, 2464 × 7784.
- [`jvy-wallet-screens-dark.png`](jvy-wallet-screens-dark.png) — dark board, 2464 × 7784.

Each board contains 42 phone frames in a 6 × 7 grid (380 × 820 each), kept in matching light and dark pairs, followed by the Jvy homepage-widget gallery and the Android home-screen-widget gallery.

## Screen coverage

### Root destinations and hubs

- Home, Accounts, Make a plan, More, Net worth
- Home – more dashboard cards (Money coming up, Recent activity, Saved reports, Spending breakdown, Wealth score)
- More – planning & settings

### Activity, search and reports

- Activity, Search, Reports & insights, Spending breakdown

### Planning and money tools

- Budgets, Upcoming payments, Add upcoming payment, Savings goals, Loans & money owed, Loan details
- Bill splits, Reimbursements
- Categories, Wealth score, Financial guide, Scenario lab, Protection & check-in
- Balance trend, Net worth

### Transaction editor and data

- Add transaction
- Wallet data & backups, Import data, Import CSV / Excel, Other app / AI import, Exchange rates

Wallet data & backups shows the official Google Drive logo on the Drive backup tile and the four-colour Google G on the connected Google account row, matching the `ic_google_sign_in` sign-in mark used in the app.

### Onboarding, security and legal

- Onboarding, Onboarding – Set currency, Onboarding – Set up accounts, Onboarding – Set up categories
- App locked, Security & screen capture, Important User Agreement, Features
- Settings, Settings – support, links & data, Releases

### Homepage widgets

The **Jvy homepage widgets** band is the source widget design; it applies the in-app Home card visual language (shared Home typography, account squircles with colored icons, category circles, three-series Money trends chart (Balance, Income and Expenses) with selected point, Home financial-summary hierarchy) to the eight `HomeWidgetCatalog` cards in default Home order:

- Money trends
- Spending breakdown
- Recent activity
- Account summary
- Safe to spend
- Money coming up
- Saved reports
- Wealth score & safety net

The **Android home-screen widgets** band is derived from those redesigned homepage widgets, not from the older letter-badge/plain-sparkline style. Each widget is rendered in three sizes (maximum 3): Small compact, Medium details and Wide details. Layout follows `JvyHomeWidget.kt` size thresholds and the `HomeWidgetCatalog` titles/order, while the visual language matches the Home cards above.

## Source inventory notes

- Route inventory comes from `shared/ui/navigation/src/main/java/com/ivy/navigation/Screens.kt` and `app/src/main/java/com/ivy/IvyNavGraph.kt`.
- Hub destinations come from `MainBottomBar.kt` and `MainToolsHub.kt`.
- Feature content comes from the current feature composables under `feature/` (Settlements, FinancialHealth, Import, Planned payments, Loan details, Settings, etc.).
- The transaction editor is shown once as Add transaction; the same editor also handles edit/duplicate modes.
- Multi-step flows are represented by their distinct states: onboarding setup steps, CSV mapping, AI-assisted conversion, and the locked-app screen.
- `PollScreen` is intentionally excluded: its entry card expired in July 2025, so it is not part of the current reachable release navigation.
- Long lists such as More and Settings are split into root and scrolled companion frames so no destinations are omitted by the single-viewport format.

## Maintenance

Keep this board and [`jvy-wallet-ui-elements`](../jvy-wallet-ui-elements/README.md) in the same change whenever navigation, a shared component, financial-state language, icons or available app screens change. Render and inspect both themes before updating the published PNGs.
