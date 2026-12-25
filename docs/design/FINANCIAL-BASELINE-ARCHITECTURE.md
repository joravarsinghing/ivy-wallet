# Financial baseline data architecture

Jvy Wallet has one base financial input and several optional layers that refine or manage it.

## Base layer

**Posted income and expense transactions** are the standard starting point. They come from the
wallet's accounts and transaction ledger. A user can start recording money immediately without
configuring goals, budgets, protection policies, credit profiles, tags or wealth items.

Rules:

- Transfers between the user's own accounts are excluded from income and spending.
- Loan proceeds, repayments, goal reservations and settlement links keep their existing
  exclusions in the relevant calculators so moving or reserving money is not counted as income
  or spending again.
- Derived features never write back to the base ledger and never require a schema migration.

## Optional management and refinement layers

| Layer | What it adds | Required for baseline? |
| --- | --- | --- |
| Categories | Groups spending; marking essential categories refines the safety-net baseline | No |
| Tags | User organization and filtering | No |
| Budgets | Limits and progress for categories/periods | No |
| Goals / reservations | Reserves existing account money for targets; emergency reservations count toward safety-net progress | No |
| Net worth workspace | Assets, liabilities, valuations and exchange rates | No |
| Safety net | Emergency target derived from recorded spending and emergency-goal reservations | No |
| Wealth score | Automatic 1-10 summary from income vs spending, adjusted by net worth | No |
| Shared bills / reimbursements | Settlement tracking and receipt evidence for money owed between people | No |
| Reports / analytics | Views derived from the same ledger and optional workspaces | No |

## Automatic baselines

### Wealth score (1-10)

- Score bands: **1-4 Needs attention**, **5 Balanced**, **6-10 Good**.
- Base cash-flow score compares average monthly income with total outgoings (essential,
  optional, fixed obligations and debt payments):
  - `>= 50%` surplus / income at least 2x spending: **10**
  - `35-50%`: **9**, `20-35%`: **8**, `10-20%`: **7**, `5-10%`: **6**
  - `< 5%` surplus or breaking even: **5**
  - Spending above income: **4** (up to 1.25x), **3** (1.25-1.5x), **2** (1.5-2x), **1** (2x+)
- Uses up to three recent complete months with activity. If none exist, the current month to
  date is used and the score is labelled **Tentative baseline**.
- Net worth adds **+1 when positive** or **-1 when negative** when available.
- Missing data returns the neutral **5/10** baseline with a tentative label, not an error and not
  an invented strength.
- The detailed Financial Health metrics and optional Scenario Lab/Guide/Profile remain available,
  but they are not gates to seeing the baseline score.

### Safety net

- Baseline is recorded monthly spending multiplied by the selected coverage months (default 6).
- Uses essential spending when essential categories have recorded spending; otherwise it starts
  from total recorded spending and asks the user to refine with essential categories.
- Uses up to six recent complete months (up to twelve when income varies), accepts one or two
  months as a tentative estimate, and falls back to current-month spending if no complete month
  exists yet.
- Emergency-fund goal reservations are the progress toward the target; ordinary account
  balances are not double-counted.
- The same automatic target is shown in **Goals** and on the Home dashboard card
  (visible by default and hideable in Home customization), with the basis and
  essential-category controls next to it.

## Guardrail for future features

A new feature built on the wallet must produce a useful baseline from the existing base
income/expense records. Extra inputs can refine or unlock advanced options, but must not make the
baseline appear "unavailable" just because optional setup has not been completed.
