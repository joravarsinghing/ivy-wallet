
# Jvy Wallet — Financial Health & Intelligence Roadmap

Implementation progress and validation are tracked in the [roadmap checklist](docs/plans/financial-health-roadmap-checklist.md). A working calculator or a rendered candidate does not by itself satisfy the corresponding product or release milestone.

## 1. Mission

Transform Jvy Wallet from a personal finance manager into a comprehensive, privacy-first financial health companion.

Product evolution:

**Record → Understand → Diagnose → Anticipate → Improve**

Jvy must help users answer:

- What is my current financial position?
- Am I financially healthy?
- Where am I financially vulnerable?
- How much should I ideally save?
- How much should I invest to achieve my goals?
- Can I withstand an unexpected financial event?
- What should I prioritize improving?
- Am I progressing towards financial independence?

The application must combine financial tracking, diagnosis, education, personalized guidance, forecasting and interactive simulations.

## 2. Agent Execution Instructions

Act as a senior software engineer and financial application developer implementing this architectural roadmap.

Before implementation:

1. Inspect the latest repository, AGENTS.md, existing architecture, documentation, database schema and tests.
2. Audit existing features against this roadmap. Do not assume everything listed requires new development.
3. Identify reusable components, calculators, financial models and charting infrastructure.
4. Establish a regression-testing baseline.
5. Maintain a concise development checklist containing completed work, pending work, test results and known limitations.

The preceding audit examined Android v0.9.0 (252) on `main`. Verify the current repository state before proceeding.

### Non-negotiable principles

- Preserve the existing Jvy design language.
- Preserve local-first, offline-first and privacy-first architecture.
- Do not require bank connections, cloud accounts or AI services.
- Extend existing financial models rather than duplicating them.
- Preserve all existing user data.
- Maintain backward-compatible backups where feasible.
- Ensure safe database migrations and linked-wallet synchronization.
- Do not regress existing functionality.
- Maintain Android/web calculation consistency.
- Use deterministic financial calculations, not LLM-generated arithmetic.
- Do not publish releases or alter signing configurations without authorization.

Complete and validate each phase before proceeding.

## 3. Product Architecture

Introduce three interconnected capabilities.

### A. Financial Health

A dedicated destination accessible from More, optionally selectable in customizable navigation.

Displays:

- Financial health overview.
- Financial strengths and vulnerabilities.
- Individual financial indicators.
- Historical improvement or deterioration.
- Data completeness and confidence.
- Prioritized improvement recommendations.

### B. Financial Guide

A personalized financial planning and educational section within Financial Health.

Every applicable financial indicator should answer:

- Where am I currently?
- What is a reasonable target?
- Why does that target matter?
- What is my shortfall?
- How much progress is possible?
- What action can I take?

Targets must be editable and accompanied by assumptions.

### C. Financial Scenario Lab

An interactive environment for simulating financial decisions and unexpected events without modifying real financial records.

### Home integration

Add an optional compact Financial Health summary card to the existing customizable dashboard.

Do not overcrowd Home with dozens of individual indicators. Detailed analysis belongs in Financial Health.

## 4. Shared Financial Intelligence Engine

Build or extend a central financial calculation layer consumed by all relevant screens.

Each metric must return:

- Metric identifier.
- Calculated value.
- Unit and currency.
- Applicable period.
- Source records.
- Calculation explanation.
- Target or benchmark.
- Current status.
- Data confidence.
- Historical comparison, where available.
- Recommended action, where applicable.

Supported states:

- Healthy/stable.
- Needs attention.
- At risk.
- Insufficient data.
- Not applicable.

Never interpret missing data as zero or as evidence of good financial health.

Use shared calculation definitions and language-neutral test fixtures across Android and web.

Use exact decimal or fixed-point monetary calculations. Apply rounding at the display boundary. Explicitly handle missing exchange rates and stale valuations.

## 5. Phase 0 — Financial Calculation Integrity

**Priority: Critical**

Resolve these issues before building new financial-health indicators.

### 5.1 Available Now vs Safe to Spend

Distinguish two metrics:

Available Now = Accessible balance − Valid protected funds and commitments

Safe to Spend = Lowest projected available balance over the chosen future period, floored at zero.

The forecast-aware metric must account for:

- Upcoming mandatory expenses.
- Outstanding overdue payments.
- Confirmed future income.
- Estimated essential expenditure.
- Protected savings.
- Existing financial commitments.
- Individual account liquidity.

Never double-count commitments already reserved.

Show the first projected shortfall date, amount and affected account. Clearly disclose incomplete forecasts.

Review and reuse existing:

- SafeToSpendCalculator.
- CashflowForecast.
- MoneyComingUpAdapter.
- HomeViewModel.
- EmergencyFundCoverageCalculator.
- SavingsRateCalculator.
- GoalFundingGuidance.
- WealthCalculator.
- Existing analytics engine.

### 5.2 Financial Data Classification

Introduce optional metadata where not already supported:

- Essential vs discretionary spending.
- Mandatory recurring obligations.
- Recurring vs irregular vs one-off income.
- Account liquidity and accessibility.
- Investment assets vs non-investable assets.
- Account reconciliation dates.
- Linked debt payment schedules.

Allow users to edit classifications and review uncategorized records.

### 5.3 Prevent Calculation Errors

Explicitly handle:

- Internal transfers.
- Balance adjustments.
- Refunds.
- Reimbursements.
- Shared expenses.
- Loan proceeds and repayments.
- Investment contributions.
- Credit card purchases and repayments.
- Goal reservations.
- Linked accounts, assets and liabilities.
- Multi-currency transactions.

Distinguish actual spending, consumption, cash movements, debt reduction and investment growth.

### Exit Criteria

All core financial calculations pass regression tests. Existing records, financial totals, backups and synchronization remain intact.

## 6. Phase 1 — Financial Health Indicators

**Priority: High**

Organize Financial Health into six pillars.

### 6.1 Cash Flow

Implement:

- Monthly income and expenses.
- Cash-flow surplus or deficit.
- Savings rate.
- Rolling 3, 6 and 12-month savings rates.
- Essential expense ratio.
- Discretionary expense ratio.
- Fixed obligation ratio.
- Income stability.
- Budget adherence.
- Frequency of monthly cash-flow surpluses.
- Payment reliability.

Core formulas:

- Cash flow = Income − Net expenses.
- Savings rate = Cash-flow surplus ÷ Income × 100.
- Essential expense ratio = Essential expenses ÷ Net income × 100.
- Fixed obligation ratio = Mandatory recurring obligations ÷ Net income × 100.

Handle zero or unavailable income appropriately.

### 6.2 Financial Resilience

Implement:

- Accessible liquid assets.
- Emergency reserves.
- Emergency fund coverage.
- Emergency fund target.
- Emergency fund shortfall.
- Liquid financial runway.
- Short-term obligation coverage.
- Upcoming liquidity shortfalls.

Do not classify property, vehicles, restricted assets, unused credit or outstanding reimbursements as immediately available emergency cash.

### 6.3 Debt Management

Implement:

- Total outstanding debt.
- Monthly required debt repayments.
- Debt-to-income ratio.
- Repayment burden relative to take-home income.
- Debt-to-assets ratio.
- Credit utilization where relevant.
- Interest burden.
- High-cost debt exposure.
- Repayment reliability.
- Projected debt-free date when sufficient information exists.

DTI = Monthly contractual debt repayments ÷ Gross monthly income × 100.

Keep gross-income DTI separate from net-income affordability.

Extend loan entities to support contractual details only where necessary.

### 6.4 Wealth Building

Implement:

- Total net worth.
- Liquid net worth.
- Investable net worth.
- Net-worth growth.
- Investment contributions.
- Asset allocation.
- Asset concentration.
- Valuation freshness.
- Inflation-adjusted growth where sufficient information exists.

Separate wealth growth from contributions, investment appreciation and currency movements where source data permits.

### 6.5 Goal Readiness

Implement:

- Goal funding progress.
- Monthly contributions required.
- Actual funding velocity.
- Estimated goal completion.
- Target shortfall.
- Combined funding requirements.
- Affordability of competing goals.
- Financial independence readiness.

Reuse existing Goals infrastructure.

### 6.6 Risk Protection

Implement progressively:

- Insurance coverage awareness.
- Income-loss preparedness.
- Creditworthiness records.
- Financial risk exposure.
- Subjective financial well-being.

Unknown or irrelevant coverage must not automatically lower financial health.

## 7. Phase 2 — Personalized Financial Guide

**Priority: High**

Go beyond displaying financial metrics. Help users understand what their numbers mean and what they could work towards.

### 7.1 Financial Baseline

Calculate a realistic monthly essential expense baseline using:

- Essential living expenses.
- Mandatory recurring obligations.
- Required debt payments.
- Normalized annual essential expenses.

Use a user-confirmed baseline or an average from at least three complete, reasonably reconciled months.

Support longer observation periods for irregular incomes.

Never use incomplete monthly expense data to provide misleading reassurance.

### 7.2 Emergency Fund Planner

Present:

- Current emergency reserves.
- Current months of coverage.
- First savings milestone.
- Suggested target range.
- User-selected target.
- Amount still required.
- Planned monthly contribution.
- Estimated completion date.

Use common educational benchmarks of 3–6 months of essential outgoings, while allowing higher or lower personalized targets based on circumstances.

Formulas:

- Coverage = Eligible emergency reserves ÷ Monthly essential outgoings.
- Target = Essential monthly outgoings × Selected coverage months.
- Gap = Maximum of zero or Target − Current reserves.
- Estimated completion = Gap ÷ Planned monthly contribution.

Example:

- Essential monthly expenses: AED 2,500.
- Current emergency savings: AED 6,000.
- Current coverage: 2.4 months.
- Three-month target: AED 7,500.
- Six-month target: AED 15,000.
- Six-month shortfall: AED 9,000.
- At AED 750/month: approximately 12 months to reach target without interest.

Provide interactive target and contribution controls.

Never treat an unfunded emergency savings goal as real savings.

### 7.3 Investment Growth Planner

Develop an interactive investment calculator connected to the user's financial position.

Inputs:

- Current eligible investments.
- Investment goal.
- Monthly contribution.
- Investment duration.
- Assumed annual return.
- Inflation assumption.
- Fees and tax assumptions, where applicable.

Outputs:

- Projected portfolio value.
- Total contributions.
- Illustrative investment growth or loss.
- Inflation-adjusted value.
- Required starting capital.
- Required monthly contribution.
- Estimated target date.
- Funding shortfall.
- Comparison of alternative scenarios.

Calculation contract:

For end-of-month contributions:

m = (1 + Annual effective return)^(1/12) − 1

FV = P(1 + m)^N + C[((1 + m)^N − 1) ÷ m]

Where:

- P = Initial investment.
- C = Monthly contribution.
- N = Number of months.
- m = Effective monthly return.

For zero return:

FV = P + C × N

For required monthly contributions, rearrange the formula using the desired future portfolio value.

Support zero and negative returns. Validate unrealistic or invalid inputs. Show nominal and real-value assumptions clearly.

Provide adjustable lower, base and higher return scenarios. These are scenarios, not guaranteed investment outcomes or statistical confidence intervals.

Exclude emergency reserves and non-investable assets from available investment capital.

Compare required contributions with the user's realistic residual financial capacity after essentials, debt obligations and existing financial goals.

Do not assume all disposable income should be invested.

### 7.4 Financial Independence Planner

Allow users to explore:

- Financial independence targets.
- Retirement spending requirements.
- Current investable assets.
- Passive income.
- Progress toward financial independence.
- Required monthly investment contributions.
- Estimated time to reach target.

Illustrative target:

FI target = Annual retirement expenses not covered by reliable retirement income ÷ User-selected withdrawal rate.

Allow adjustment of withdrawal rate, inflation, expected returns, horizon and expected future income.

Explain uncertainty, longevity risk and other assumptions. Never present the target as a guaranteed sustainable retirement outcome.

### 7.5 Financial Priorities Engine

Create a deterministic recommendation engine.

Suggested priority sequence, adapted to the user's circumstances:

1. Resolve urgent cash-flow shortfalls.
2. Address overdue essential obligations.
3. Establish emergency savings.
4. Review expensive debt.
5. Fund important financial goals.
6. Explore long-term investment contributions.
7. Review financial protection.

Each recommendation must contain:

- The observed financial condition.
- Why it matters.
- Current value.
- Suggested target.
- Shortfall.
- Practical next action.
- Link to the relevant existing feature.

Example:

"Your emergency reserves cover 2.4 months. Your selected target is six months. You need another AED 9,000. At AED 750/month, you could reach your target in approximately 12 months."

Limit Home recommendations to the highest-priority actionable insights.

Avoid generic advice, unnecessary notifications, guilt-inducing language and financial product advertisements.

## 8. Phase 3 — Financial Scenario Lab

**Priority: High**

Develop an interactive simulation engine supporting:

- Complete income loss.
- Partial income reduction.
- Delayed salary.
- Unexpected emergency expenses.
- Rent increases.
- Investment market declines.
- New borrowing.
- Major purchases.
- Delayed reimbursements.
- Increased living costs.

Allow:

- Multiple simultaneous variables.
- Baseline vs alternative comparisons.
- 30, 90 and 365-day horizons.
- Custom scenario durations.
- Adjustable inputs.
- Scenario reset.
- Optional saved assumptions.
- Exact calculated results.

Outputs:

- Revised monthly surplus or deficit.
- Remaining reserves.
- Projected cash-flow trajectory.
- Earliest financial shortfall.
- Estimated survival runway.
- Impact on financial goals.
- Changes in debt burden and net worth.

Simulation states must never modify actual wallet data.

A scenario can become a real goal or payment only through explicit user confirmation.

## 9. Phase 4 — Advanced Debt Intelligence

**Priority: Medium**

Extend existing loan management to support:

- Contractual interest rate/APR.
- Fixed or variable interest.
- Required repayments.
- Repayment frequency.
- Maturity date.
- Remaining tenure.
- Revolving credit limits.
- Linked payment records.
- Principal and interest separation.

Provide:

- Amortization visualizations.
- Interest cost breakdown.
- Extra repayment simulations.
- Debt payoff comparisons.
- Avalanche and snowball strategy exploration.
- Estimated total remaining interest.
- Estimated debt-free date.

Only perform calculations supported by the available contractual data.

Do not present simplified amortization as accurate for unsupported loan structures.

## 10. Phase 5 — Protection and Well-Being

**Priority: Medium**

### Financial protection register

Allow optional tracking of:

- Health insurance.
- Life insurance.
- Disability protection.
- Motor insurance.
- Property insurance.
- Employment or income-loss protection.

Capture relevant coverage, deductibles, expiration and user-confirmed adequacy.

Distinguish:

- Adequate.
- Needs review.
- Not applicable.
- Unknown.

Do not infer adequate protection solely from the existence of insurance.

### Creditworthiness

Support optional manually recorded:

- Official credit score.
- Credit bureau and country.
- Report date.
- Credit utilization.
- Credit score history.

Do not invent official credit scores from wallet data.

### Subjective financial well-being

Introduce optional periodic check-ins measuring:

- Confidence in managing money.
- Ability to handle unexpected expenses.
- Confidence in achieving goals.
- Financial stress.
- Freedom to make financial choices.

Keep subjective well-being separate from objective financial metrics.

If using the CFPB questionnaire, follow its official methodology and scoring requirements. Otherwise identify the questionnaire as a custom Jvy check-in.

## 11. Interactive Data Visualization System

**Applies to every development phase.**

Jvy should communicate financial information visually wherever a chart improves understanding.

Do not simply display more numerical tables.

Extend and reuse the existing charting infrastructure.

### Required Visualization Mapping

| Financial information | Preferred visualization |
|---|---|
| Income vs expenditure | Grouped bar chart |
| Income allocation | Stacked bar |
| Where income went | Waterfall chart |
| Savings rate history | Line chart |
| Emergency fund readiness | Progress bar with target markers |
| Monthly financial runway | Projected area or line chart |
| Asset allocation | Stacked bar or donut |
| Net-worth progression | Historical line chart |
| Assets vs liabilities | Diverging or comparative bars |
| Debt repayment | Principal and interest timeline |
| Loan portfolio | Comparative balance bars |
| Investment growth | Interactive scenario lines |
| Contributions vs appreciation | Stacked or diverging chart |
| Financial independence | Progress and projected trajectory |
| Scenario analysis | Comparative projection lines |
| Financial health history | Pillar trends and historical comparison |

### Interaction Requirements

Where appropriate, charts must support:

- Date-range selection.
- Historical period comparison.
- Tap or hover for exact values.
- Scrubbing through historical or projected dates.
- Filtering by relevant account or category.
- Drilldown into contributing transactions.
- Target markers.
- Adjustable simulation parameters.
- Resetting to the original assumptions.
- Accessible exact-value tables.

Use sliders and editable numerical inputs for simulations. Avoid forcing users to repeatedly navigate through forms.

### Visual Design Rules

- Preserve existing Jvy visual identity and native components.
- Prioritize readability and meaningful data.
- Use consistent semantic colors.
- Never communicate status exclusively through color.
- Clearly distinguish actual, projected and hypothetical data.
- Label currency, units, dates and assumptions.
- Do not fabricate missing historical data.
- Avoid misleading scales and unnecessary chart decorations.
- Support dark, light and AMOLED themes.
- Support phone, tablet and desktop layouts.
- Respect privacy settings across all visualizations and tooltips.
- Support screen readers and enlarged text.

Every chart must answer a specific financial question.

## 12. Financial Health Index

**Implement only after individual metrics have been validated.**

Introduce an optional proprietary Jvy Health Index.

Proposed initial weighting:

| Pillar | Weight |
|---|---:|
| Cash flow | 25% |
| Financial resilience | 25% |
| Debt management | 20% |
| Wealth building | 10% |
| Goal readiness | 10% |
| Risk protection | 10% |

These weights are provisional architectural choices, not scientifically validated scores.

Requirements:

- Explain every score.
- Provide individual pillar scores.
- Display contributing financial indicators.
- Track changes across comparable periods.
- Explain improvement or deterioration.
- Display data completeness and confidence.
- Allow users to hide the composite score.

Never:

- Reward high income alone.
- Penalize users for irrelevant financial products.
- Interpret unknown values as healthy.
- Hide imminent financial risks behind strong overall scores.
- Silently redistribute missing pillar weights.
- Misrepresent the index as an official credit score or FinHealth Score.

If essential inputs are missing, suppress the overall score and explain what information is required.

Critical financial risks must remain visible regardless of the composite score.

## 13. Financial Data Confidence

Every financial diagnosis should consider the quality of its input data.

Evaluate:

- Account reconciliation freshness.
- Transaction history completeness.
- Essential expense classification.
- Missing or uncertain liabilities.
- Loan contractual information.
- Goal funding information.
- Outstanding payment records.
- Exchange-rate availability.
- Investment valuation freshness.
- Imported snapshot age.

Display confidence separately from financial health.

Missing data should generate a helpful action to improve the assessment, not an arbitrary positive or negative score.

## 14. Architecture and Data Integrity

### Android

Reuse existing shared/domain financial reducers, Room persistence models, Home customization infrastructure and native visualization components.

Add new models only where needed.

### Web

Maintain equivalent financial calculations using shared test fixtures.

Where Android has functionality that web cannot yet support:

- Clearly label unavailable functionality.
- Identify read-only imported snapshots.
- Do not fabricate equivalent metrics from incomplete records.
- Maintain an explicit feature-parity matrix.

### Data preservation

Validate:

- Existing backup restoration.
- New backup fields.
- Database migrations.
- Linked-wallet synchronization.
- Conflict resolution.
- Multi-currency record handling.
- Historical valuation preservation.

Health calculations should be derived whenever possible rather than stored as independently editable financial records.

Historical health snapshots must retain calculation methodology version, date and data confidence.

## 15. Mandatory Testing

Test these representative financial profiles:

- High income with no savings.
- Low income with consistent savings.
- High net worth but very low liquidity.
- Freelancer with irregular income.
- Retiree living off investments.
- User with expensive outstanding debt.
- User with no debt and no credit history.
- Multi-currency expatriate.
- User with significant pending reimbursements.
- New user with insufficient financial data.
- User with multiple competing financial goals.
- User experiencing sudden income loss.

Technical edge cases:

- Zero and negative income.
- Zero expenditure or incomplete records.
- Missing or stale FX rates.
- Duplicate commitments.
- Fully funded and overdue goals.
- Invalid or negative investment return assumptions.
- Negative investment growth.
- Partial months.
- Overdue, paid and cancelled obligations.
- Account-specific cash shortfalls.
- Negative amortization.
- Invalid denominators.
- Old backup imports.
- Synchronization conflicts.
- Hidden financial information.

Validate calculation consistency between Home, Financial Health, Reports, Goals, Loans, Net Worth and Web.

Scenario simulations must leave underlying wallet data unchanged.

Conduct actual UI walkthroughs with fictional datasets and inspect screenshots at relevant viewport sizes.

Do not claim physical-device verification unless it has actually occurred.

## 16. Implementation Sequence

### Milestone 1 — Financial Foundations

- Resolve calculation integrity issues.
- Introduce necessary financial classifications.
- Establish realistic expense baselines.
- Introduce data confidence.
- Complete regression tests.

### Milestone 2 — Financial Health MVP

- Financial Health destination.
- Individual financial-health indicators.
- Emergency fund coverage.
- Liquidity and runway analysis.
- Debt affordability metrics.
- Financial trend visualization.
- Actionable Home summary.

### Milestone 3 — Financial Guidance

- Emergency fund planner.
- Investment growth planner.
- Required monthly investment calculator.
- Goal affordability analysis.
- Financial independence planner.
- Prioritized recommendations.

### Milestone 4 — Financial Intelligence

- Scenario Lab.
- Interactive stress testing.
- Debt payoff simulations.
- Advanced wealth analysis.
- Historical metric comparisons.

### Milestone 5 — Comprehensive Financial Health

- Insurance and protection.
- Optional credit profile.
- Well-being check-ins.
- Validated health index.
- Longitudinal financial-health monitoring.

### Milestone 6 — Final Validation

- Android/web calculation parity.
- Accessibility.
- Performance.
- Regression testing.
- Backup and migration validation.
- User documentation.
- Release-readiness report.

Milestones 1–3 define the first major product release. Do not delay useful, validated features while attempting to implement every advanced capability simultaneously.

## 17. Research References

Use these as authoritative starting points for financial definitions and educational content.

- Financial Health Network — https://finhealthnetwork.org/about/what-is-financial-health/
- CFPB Financial Well-Being — https://www.consumerfinance.gov/consumer-tools/financial-well-being/about/
- CFPB Emergency Fund Guide — https://www.consumerfinance.gov/an-essential-guide-to-building-an-emergency-fund/
- FINRA Emergency Fund Guidance — https://syndication.finra.org/content/start-your-financial-road-trip-emergency-fund
- Investor.gov Compound Interest Calculator — https://www.investor.gov/financial-tools-calculators/calculators/compound-interest-calculator
- CFPB Debt-to-Income Ratio — https://www.consumerfinance.gov/ask-cfpb/what-is-a-debt-to-income-ratio-en-1791/
- Central Bank of UAE Lending Ratios — https://rulebook.centralbank.ae/node/2856
- CFPB Financial Well-Being Scale — https://www.consumerfinance.gov/data-research/research-reports/financial-well-being-scale/

Do not treat regulatory lending limits as recommended healthy financial targets. Localize country-specific guidance and distinguish educational rules of thumb from validated assessments.

## 18. Definition of Success

A Jvy user should be able to open the application and, within seconds:

1. Understand their current financial condition.
2. Identify their biggest financial vulnerability.
3. Understand how much they ideally need to save.
4. Understand how much they may need to invest for their goals.
5. Identify their next practical financial action.
6. Explore how unexpected events could affect them.
7. Visually track whether their financial health is improving.

Jvy must not simply collect more financial information.

It must transform existing financial information into accurate, understandable, personalized and actionable financial intelligence while preserving privacy, user autonomy and trust.
