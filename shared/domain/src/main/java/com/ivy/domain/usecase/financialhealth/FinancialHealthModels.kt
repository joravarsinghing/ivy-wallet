package com.ivy.domain.usecase.financialhealth

import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth

/** Shared, language-neutral financial-health vocabulary. Nothing here reads or writes storage. */
enum class FinancialMetricStatus { HEALTHY, NEEDS_ATTENTION, AT_RISK, INSUFFICIENT_DATA, NOT_APPLICABLE }

enum class FinancialPillar(val label: String, val indexWeightPercent: Int) {
    CASH_FLOW("Cash flow", 25),
    RESILIENCE("Financial resilience", 25),
    DEBT("Debt management", 20),
    WEALTH("Wealth building", 10),
    GOALS("Goal readiness", 10),
    PROTECTION("Risk protection", 10),
}

enum class FinancialMetricUnit { CURRENCY, PERCENT, MONTHS, COUNT, RATIO, SCORE, TEXT }

enum class ConfidenceLevel { HIGH, MEDIUM, LOW }

enum class LiquidityClass {
    CASH,
    SAVINGS,
    INVESTMENT,
    RETIREMENT,
    PROPERTY,
    VEHICLE,
    RESTRICTED,
    CREDIT_LINE,
    OTHER_ASSET,
}

/** Raw ledger semantics needed before computing income, spending and wealth movements. */
enum class LedgerFlow {
    INCOME,
    EXPENSE,
    TRANSFER,
    BALANCE_ADJUSTMENT,
    REFUND,
    REIMBURSEMENT,
    SHARED_SETTLEMENT,
    LOAN_PROCEEDS,
    LOAN_REPAYMENT,
    INVESTMENT_CONTRIBUTION,
    INVESTMENT_VALUATION,
    CREDIT_CARD_PURCHASE,
    CREDIT_CARD_REPAYMENT,
    GOAL_ALLOCATION,
    LINKED_ACCOUNT_MOVEMENT,
}

enum class CashflowRole { INCOME, ESSENTIAL_EXPENSE, DISCRETIONARY_EXPENSE, EXCLUDED }

data class ClassifiedLedgerFlow(
    val flow: LedgerFlow,
    val role: CashflowRole,
    val reason: String,
)

/**
 * Classifies edge cases explicitly so transfers, adjustments, financing, saving and debt
 * repayment cannot silently inflate income or spending.
 */
object LedgerFlowClassifier {
    fun classify(flow: LedgerFlow, essential: Boolean = false): ClassifiedLedgerFlow = when (flow) {
        LedgerFlow.INCOME -> ClassifiedLedgerFlow(flow, CashflowRole.INCOME, "Recorded income")
        LedgerFlow.EXPENSE -> ClassifiedLedgerFlow(flow,
            if (essential) CashflowRole.ESSENTIAL_EXPENSE else CashflowRole.DISCRETIONARY_EXPENSE,
            "Consumption expense")
        LedgerFlow.TRANSFER -> ClassifiedLedgerFlow(flow, CashflowRole.EXCLUDED, "Moving money between your own accounts is not income or spending")
        LedgerFlow.BALANCE_ADJUSTMENT -> ClassifiedLedgerFlow(flow, CashflowRole.EXCLUDED, "A balance correction is not income or spending")
        LedgerFlow.REFUND -> ClassifiedLedgerFlow(flow, CashflowRole.DISCRETIONARY_EXPENSE, "Refund reduces spending instead of creating income")
        LedgerFlow.REIMBURSEMENT -> ClassifiedLedgerFlow(flow, CashflowRole.EXCLUDED, "Reimbursement settles a claim and is not income")
        LedgerFlow.SHARED_SETTLEMENT -> ClassifiedLedgerFlow(flow, CashflowRole.EXCLUDED, "Settling a shared bill is not new spending")
        LedgerFlow.LOAN_PROCEEDS -> ClassifiedLedgerFlow(flow, CashflowRole.EXCLUDED, "Borrowing creates a liability, not income")
        LedgerFlow.LOAN_REPAYMENT -> ClassifiedLedgerFlow(flow, CashflowRole.EXCLUDED, "Debt principal repayment is not spending; interest is tracked separately")
        LedgerFlow.INVESTMENT_CONTRIBUTION -> ClassifiedLedgerFlow(flow, CashflowRole.EXCLUDED, "Investing moves savings; it is not consumption")
        LedgerFlow.INVESTMENT_VALUATION -> ClassifiedLedgerFlow(flow, CashflowRole.EXCLUDED, "Market valuation changes are not cash flow")
        LedgerFlow.CREDIT_CARD_PURCHASE -> ClassifiedLedgerFlow(flow,
            if (essential) CashflowRole.ESSENTIAL_EXPENSE else CashflowRole.DISCRETIONARY_EXPENSE,
            "Card purchase is consumption; paying the card later must not double count it")
        LedgerFlow.CREDIT_CARD_REPAYMENT -> ClassifiedLedgerFlow(flow, CashflowRole.EXCLUDED, "Card repayment settles debt already counted at purchase")
        LedgerFlow.GOAL_ALLOCATION -> ClassifiedLedgerFlow(flow, CashflowRole.EXCLUDED, "Reserving money for a goal is not spending")
        LedgerFlow.LINKED_ACCOUNT_MOVEMENT -> ClassifiedLedgerFlow(flow, CashflowRole.EXCLUDED, "Linked account movement is internal and must not be double counted")
    }
}

data class FinancialAccountSnapshot(
    val id: String,
    val name: String,
    val currency: String = "USD",
    val balance: BigDecimal = BigDecimal.ZERO,
    val liquidity: LiquidityClass = LiquidityClass.CASH,
    val includedInBalance: Boolean = true,
    val accessible: Boolean = true,
    val emergencyEligible: Boolean = true,
    val investable: Boolean = false,
    val reconciledAt: LocalDate? = null,
    val linked: Boolean = true,
    val isLiability: Boolean = false,
) {
    val isAsset: Boolean get() = !isLiability && liquidity != LiquidityClass.CREDIT_LINE
    val isLiquid: Boolean get() = accessible && liquidity in setOf(LiquidityClass.CASH, LiquidityClass.SAVINGS)
}

data class DebtSnapshot(
    val id: String,
    val name: String,
    val outstandingPrincipal: BigDecimal,
    val annualRatePercent: BigDecimal? = null,
    val requiredMonthlyPayment: BigDecimal = BigDecimal.ZERO,
    val creditLimit: BigDecimal? = null,
    val overdueAmount: BigDecimal = BigDecimal.ZERO,
    val paymentReliabilityPercent: BigDecimal? = null,
    val contractualDataComplete: Boolean = false,
    val rateType: DebtRateType? = null,
    val repaymentFrequency: DebtRepaymentFrequency? = null,
    val nextPaymentDate: LocalDate? = null,
    val maturityDate: LocalDate? = null,
    val linkedPaymentIds: Set<String> = emptySet(),
)

enum class DebtRateType { FIXED, VARIABLE }

enum class DebtRepaymentFrequency { MONTHLY, WEEKLY, FORTNIGHTLY, OTHER }

data class GoalSnapshot(
    val id: String,
    val name: String,
    val targetAmount: BigDecimal,
    val reservedAmount: BigDecimal = BigDecimal.ZERO,
    val plannedMonthlyContribution: BigDecimal? = null,
    val actualMonthlyContribution: BigDecimal? = null,
    val deadline: LocalDate? = null,
    val isEmergencyFund: Boolean = false,
    val active: Boolean = true,
)

/** One complete or partial calendar month. Incomplete months are never used for reassurance. */
data class MonthlyFinancialSnapshot(
    val month: YearMonth,
    val income: BigDecimal = BigDecimal.ZERO,
    val grossIncome: BigDecimal? = null,
    val essentialExpenses: BigDecimal = BigDecimal.ZERO,
    val discretionaryExpenses: BigDecimal = BigDecimal.ZERO,
    val fixedObligations: BigDecimal = BigDecimal.ZERO,
    val debtPayments: BigDecimal = BigDecimal.ZERO,
    val budgetLimit: BigDecimal? = null,
    val budgetSpent: BigDecimal? = null,
    val obligationsDue: Int = 0,
    val obligationsPaidOnTime: Int = 0,
    val complete: Boolean = true,
    val reconciled: Boolean = false,
    val netWorth: BigDecimal? = null,
    val investmentContributions: BigDecimal? = null,
    val goalContributions: BigDecimal? = null,
)

data class ProtectionRecord(
    val id: String,
    val type: ProtectionType,
    val coverageAmount: BigDecimal = BigDecimal.ZERO,
    val deductibleAmount: BigDecimal = BigDecimal.ZERO,
    val expiresOn: LocalDate? = null,
    val adequacy: ProtectionAdequacy = ProtectionAdequacy.UNKNOWN,
)

enum class ProtectionType { HEALTH, LIFE, DISABILITY, MOTOR, PROPERTY, INCOME_LOSS }
enum class ProtectionAdequacy { ADEQUATE, NEEDS_REVIEW, NOT_APPLICABLE, UNKNOWN }

data class CreditProfileSnapshot(
    val score: Int? = null,
    val scaleMax: Int = 850,
    val bureau: String? = null,
    val country: String? = null,
    val reportDate: LocalDate? = null,
    val utilizationPercent: BigDecimal? = null,
)

enum class WellBeingMethodology { CUSTOM_JVY_CHECK_IN, CFPB_FINANCIAL_WELL_BEING }

data class WellBeingCheckIn(
    val date: LocalDate,
    val confidenceManagingMoney: Int,
    val handleUnexpectedExpense: Int,
    val confidenceAchievingGoals: Int,
    val financialStress: Int,
    val freedomToMakeChoices: Int,
    val methodology: WellBeingMethodology = WellBeingMethodology.CUSTOM_JVY_CHECK_IN,
) {
    init {
        listOf(confidenceManagingMoney, handleUnexpectedExpense, confidenceAchievingGoals,
            financialStress, freedomToMakeChoices).forEach {
            require(it in 1..5) { "Well-being answers use the 1-5 Jvy check-in scale" }
        }
    }
    /** For the custom questions, 5 means greater confidence, freedom, or stress respectively. */
    val averageScore: BigDecimal? get() {
        if (methodology != WellBeingMethodology.CUSTOM_JVY_CHECK_IN) return null
        val total = confidenceManagingMoney + handleUnexpectedExpense +
            confidenceAchievingGoals + (6 - financialStress) + freedomToMakeChoices
        return BigDecimal.valueOf(total.toLong()).divide(BigDecimal.valueOf(5))
    }
}

data class FinancialDataQuality(
    val missingFxCurrencies: Set<String> = emptySet(),
    val staleFxCurrencies: Set<String> = emptySet(),
    val uncategorizedTransactions: Int = 0,
    val missingLiabilityRecords: Boolean = false,
    val incompleteDebtContracts: Int = 0,
    val importedSnapshotAgeDays: Int? = null,
    val now: LocalDate? = null,
)

data class UserFinancialPreferences(
    val emergencyMonthsTarget: Int = 6,
    val withdrawalRatePercent: BigDecimal = BigDecimal("4"),
    val expectedAnnualReturnPercent: BigDecimal = BigDecimal("7"),
    val inflationPercent: BigDecimal = BigDecimal("2.5"),
    val monthlyInvestmentContribution: BigDecimal = BigDecimal.ZERO,
    val monthlyGoalContribution: BigDecimal = BigDecimal.ZERO,
    val baselineOverride: BigDecimal? = null,
    val baselineConfirmed: Boolean = false,
    val hideHealthIndex: Boolean = false,
    val annualRetirementSpending: BigDecimal? = null,
    val reliableAnnualRetirementIncome: BigDecimal = BigDecimal.ZERO,
    val monthlyEmergencyContribution: BigDecimal = BigDecimal.ZERO,
) {
    init {
        require(emergencyMonthsTarget in 1..24) { "Emergency target must be between 1 and 24 months" }
        require(withdrawalRatePercent > BigDecimal.ZERO) { "Withdrawal rate must be positive" }
        require(monthlyInvestmentContribution.signum() >= 0) { "Monthly investment contribution cannot be negative" }
        require(monthlyGoalContribution.signum() >= 0) { "Monthly goal contribution cannot be negative" }
        require(monthlyEmergencyContribution.signum() >= 0) { "Monthly emergency contribution cannot be negative" }
    }
}

data class FinancialHealthInput(
    val asOfDate: LocalDate,
    val currency: String = "USD",
    val accounts: List<FinancialAccountSnapshot> = emptyList(),
    val debts: List<DebtSnapshot> = emptyList(),
    val goals: List<GoalSnapshot> = emptyList(),
    val months: List<MonthlyFinancialSnapshot> = emptyList(),
    /** Current month-to-date snapshot used only for tentative automatic baselines. */
    val currentMonth: MonthlyFinancialSnapshot? = null,
    val plannedEntries: List<com.ivy.domain.usecase.cashflow.PlannedCashflowEntry> = emptyList(),
    val upcomingObligations30Days: BigDecimal? = null,
    /** Additional protected funds not already represented by goal reservations. */
    val protectiveCommitments: BigDecimal = BigDecimal.ZERO,
    /** Optional essential spending estimate for the forecast window, kept separate from explicit bills. */
    val estimatedEssentialForecastSpending: BigDecimal? = null,
    val overdueEssentialAmount: BigDecimal = BigDecimal.ZERO,
    val protectionRecords: List<ProtectionRecord> = emptyList(),
    val creditProfile: CreditProfileSnapshot? = null,
    val wellBeingCheckIns: List<WellBeingCheckIn> = emptyList(),
    val dataQuality: FinancialDataQuality = FinancialDataQuality(),
    val preferences: UserFinancialPreferences = UserFinancialPreferences(),
    val debtRecordsConfirmed: Boolean = false,
    val goalRecordsConfirmed: Boolean = false,
) {
    /** Accounts that can actually fund today's needs. Receivables, property and credit are excluded. */
    val accessibleLiquidAssets: BigDecimal get() = accounts
        .filter { it.isAsset && it.includedInBalance && it.isLiquid }
        .fold(BigDecimal.ZERO) { total, account -> total.add(account.balance) }

    val emergencyReserves: BigDecimal get() = accounts
        .filter { it.isAsset && it.includedInBalance && it.accessible && it.emergencyEligible &&
            it.liquidity in setOf(LiquidityClass.CASH, LiquidityClass.SAVINGS) }
        .fold(BigDecimal.ZERO) { total, account -> total.add(account.balance) }

    val investableAssets: BigDecimal get() = accounts
        .filter { it.isAsset && it.includedInBalance && it.investable && it.accessible &&
            !(it.emergencyEligible && it.isLiquid) &&
            it.liquidity in setOf(LiquidityClass.INVESTMENT, LiquidityClass.RETIREMENT, LiquidityClass.SAVINGS, LiquidityClass.CASH) }
        .fold(BigDecimal.ZERO) { total, account -> total.add(account.balance) }

    val totalAssets: BigDecimal get() = accounts
        .filter { it.isAsset && it.includedInBalance }
        .fold(BigDecimal.ZERO) { total, account -> total.add(account.balance) }

    val totalDebt: BigDecimal get() = debts.fold(BigDecimal.ZERO) { total, debt -> total.add(debt.outstandingPrincipal) }
}

data class MetricConfidence(
    val level: ConfidenceLevel,
    val scorePercent: Int,
    val reasons: List<String>,
)

data class FinancialMetric(
    val id: String,
    val pillar: FinancialPillar,
    val title: String,
    val value: BigDecimal?,
    val unit: FinancialMetricUnit,
    val currency: String? = null,
    val period: String = "Latest complete month",
    val sources: List<String> = emptyList(),
    val explanation: String,
    val targetValue: BigDecimal? = null,
    val targetDescription: String? = null,
    val status: FinancialMetricStatus,
    val confidence: MetricConfidence,
    val historicalComparison: String? = null,
    val recommendedAction: String? = null,
)

data class FinancialPillarSummary(
    val pillar: FinancialPillar,
    val score: Int?,
    val status: FinancialMetricStatus,
    val metricIds: List<String>,
)

data class FinancialHealthIndex(
    val score: Int?,
    val withheldReason: String?,
    val pillarScores: Map<FinancialPillar, Int?>,
    val provisional: Boolean = true,
    val explanation: String,
)

data class PriorityRecommendation(
    val priority: Int,
    val id: String,
    val title: String,
    val observedCondition: String,
    val whyItMatters: String,
    val currentValue: BigDecimal?,
    val targetValue: BigDecimal?,
    val shortfall: BigDecimal?,
    val nextAction: String,
    val destination: String,
)

data class FinancialHealthReport(
    val asOfDate: LocalDate,
    val currency: String,
    val methodologyVersion: String = "jvy-financial-health-1",
    val metrics: List<FinancialMetric>,
    val pillars: List<FinancialPillarSummary>,
    val index: FinancialHealthIndex,
    val priorities: List<PriorityRecommendation>,
    val strengths: List<String>,
    val vulnerabilities: List<String>,
    val confidence: MetricConfidence,
    val wealthScore: WealthScore = WealthScore(),
)

data class EmergencyBaselineResult(
    val monthlyBaseline: BigDecimal?,
    val monthsUsed: Int,
    val usedConfirmedOverride: Boolean,
    val explanation: String,
    val usedAllSpendingFallback: Boolean = false,
    val includesCurrentMonth: Boolean = false,
    val tentative: Boolean = false,
)

data class EmergencyPlannerResult(
    val currentReserves: BigDecimal,
    val currentCoverageMonths: BigDecimal?,
    val firstMilestoneAmount: BigDecimal,
    val firstMilestoneMet: Boolean,
    val suggestedLow: BigDecimal?,
    val suggestedHigh: BigDecimal?,
    val selectedTargetMonths: Int,
    val selectedTarget: BigDecimal?,
    val gap: BigDecimal?,
    val plannedMonthlyContribution: BigDecimal,
    val estimatedMonthsToTarget: BigDecimal?,
    val explanation: String,
)
