package com.ivy.domain.usecase.financialhealth

import com.ivy.data.datastore.IvyDataStore
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.math.BigDecimal
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Local-only user choices for Financial Health. Records are optional and never touch wallet
 * transactions. Values are stored as canonical decimal strings to avoid binary float rounding.
 */
@Serializable
data class FinancialHealthUserData(
    val version: Int = 1,
    val emergencyMonthsTarget: Int = 6,
    val monthlyEmergencyContribution: String = "0",
    val expectedAnnualReturnPercent: String = "7",
    val inflationPercent: String = "2.5",
    val withdrawalRatePercent: String = "4",
    val monthlyInvestmentContribution: String = "0",
    val monthlyGoalContribution: String = "0",
    val baselineOverride: String? = null,
    val baselineConfirmed: Boolean = false,
    val hideHealthIndex: Boolean = false,
    val annualRetirementSpending: String? = null,
    val reliableAnnualRetirementIncome: String = "0",
    val essentialCategoryIds: List<String> = emptyList(),
    val protectionRecords: List<ProtectionEntry> = emptyList(),
    val creditProfile: CreditEntry? = null,
    val checkIns: List<CheckInEntry> = emptyList(),
)

@Serializable
data class ProtectionEntry(
    val id: String,
    val type: String,
    val coverageAmount: String = "0",
    val deductibleAmount: String = "0",
    val expiresOn: String? = null,
    val adequacy: String = "UNKNOWN",
)

@Serializable
data class CreditEntry(
    val score: Int? = null,
    val scaleMax: Int = 850,
    val bureau: String? = null,
    val country: String? = null,
    val reportDate: String? = null,
    val utilizationPercent: String? = null,
)

@Serializable
data class CheckInEntry(
    val date: String,
    val confidenceManagingMoney: Int,
    val handleUnexpectedExpense: Int,
    val confidenceAchievingGoals: Int,
    val financialStress: Int,
    val freedomToMakeChoices: Int,
)

/** One derived health snapshot. Stores methodology version and confidence with the values. */
@Serializable
data class HealthHistoryEntry(
    val date: String,
    val methodologyVersion: String,
    val confidenceLevel: String,
    val confidenceScore: Int,
    val metricValues: Map<String, String> = emptyMap(),
    val indexScore: Int? = null,
)

private val ZERO = BigDecimal.ZERO

private fun String?.decimalOr(fallback: BigDecimal): BigDecimal =
    this?.toBigDecimalOrNull() ?: fallback

private fun String?.nonNegativeOr(fallback: BigDecimal): BigDecimal =
    decimalOr(fallback).takeIf { it.signum() >= 0 } ?: fallback

private fun parseDate(raw: String?): LocalDate? =
    raw?.let { runCatching { LocalDate.parse(it) }.getOrNull() }

fun FinancialHealthUserData.toPreferences(): UserFinancialPreferences = UserFinancialPreferences(
    emergencyMonthsTarget = emergencyMonthsTarget.takeIf { it in 1..24 } ?: 6,
    withdrawalRatePercent = decimalOrPercent(withdrawalRatePercent, "4", strictlyPositive = true),
    expectedAnnualReturnPercent = decimalOrPercent(expectedAnnualReturnPercent, "7"),
    inflationPercent = decimalOrPercent(inflationPercent, "2.5"),
    monthlyInvestmentContribution = monthlyInvestmentContribution.nonNegativeOr(ZERO),
    monthlyGoalContribution = monthlyGoalContribution.nonNegativeOr(ZERO),
    baselineOverride = baselineOverride?.toBigDecimalOrNull()?.takeIf { it.signum() > 0 },
    baselineConfirmed = baselineConfirmed && baselineOverride?.toBigDecimalOrNull()?.signum() == 1,
    hideHealthIndex = hideHealthIndex,
    annualRetirementSpending = annualRetirementSpending?.toBigDecimalOrNull()?.takeIf { it.signum() >= 0 },
    reliableAnnualRetirementIncome = reliableAnnualRetirementIncome.nonNegativeOr(ZERO),
    monthlyEmergencyContribution = monthlyEmergencyContribution.nonNegativeOr(ZERO),
)

private fun decimalOrPercent(raw: String?, fallback: String, strictlyPositive: Boolean = false): BigDecimal {
    val base = raw.decimalOr(BigDecimal(fallback))
    return when {
        strictlyPositive && base.signum() <= 0 -> BigDecimal(fallback)
        base <= BigDecimal("-100") || base > BigDecimal("100") -> BigDecimal(fallback)
        else -> base
    }
}

fun FinancialHealthUserData.toProtectionRecords(): List<ProtectionRecord> = protectionRecords.mapNotNull { entry ->
    val type = ProtectionType.entries.firstOrNull { it.name == entry.type } ?: return@mapNotNull null
    val adequacy = ProtectionAdequacy.entries.firstOrNull { it.name == entry.adequacy }
        ?: ProtectionAdequacy.UNKNOWN
    ProtectionRecord(
        id = entry.id,
        type = type,
        coverageAmount = entry.coverageAmount.nonNegativeOr(ZERO),
        deductibleAmount = entry.deductibleAmount.nonNegativeOr(ZERO),
        expiresOn = parseDate(entry.expiresOn),
        adequacy = adequacy,
    )
}

fun FinancialHealthUserData.toCreditProfile(): CreditProfileSnapshot? = creditProfile?.let { entry ->
    val scale = entry.scaleMax.coerceIn(100, 1000)
    val score = entry.score?.takeIf { it in 1..scale }
    val utilization = entry.utilizationPercent?.toBigDecimalOrNull()?.takeIf { it.signum() >= 0 }
    val reportDate = parseDate(entry.reportDate)
    val hasAny = score != null || entry.bureau?.isNotBlank() == true || entry.country?.isNotBlank() == true ||
        utilization != null || reportDate != null
    if (!hasAny) null else CreditProfileSnapshot(
        score = score,
        scaleMax = scale,
        bureau = entry.bureau?.trim()?.takeIf { it.isNotEmpty() },
        country = entry.country?.trim()?.takeIf { it.isNotEmpty() },
        reportDate = reportDate,
        utilizationPercent = utilization,
    )
}

fun FinancialHealthUserData.toCheckIns(): List<WellBeingCheckIn> = checkIns.mapNotNull { entry ->
    runCatching {
        WellBeingCheckIn(
            date = LocalDate.parse(entry.date),
            confidenceManagingMoney = entry.confidenceManagingMoney,
            handleUnexpectedExpense = entry.handleUnexpectedExpense,
            confidenceAchievingGoals = entry.confidenceAchievingGoals,
            financialStress = entry.financialStress,
            freedomToMakeChoices = entry.freedomToMakeChoices,
        )
    }.getOrNull()
}

fun FinancialHealthUserData.withCheckIn(date: LocalDate, answers: List<Int>): FinancialHealthUserData {
    require(answers.size == 5) { "A check-in needs five answers" }
    require(answers.all { it in 1..5 }) { "Well-being answers use the 1-5 Jvy check-in scale" }
    val entry = CheckInEntry(date.toString(), answers[0], answers[1], answers[2], answers[3], answers[4])
    return copy(checkIns = (checkIns.filterNot { it.date == entry.date } + entry).takeLast(24))
}

fun historyEntry(report: FinancialHealthReport): HealthHistoryEntry = HealthHistoryEntry(
    date = report.asOfDate.toString(),
    methodologyVersion = report.methodologyVersion,
    confidenceLevel = report.confidence.level.name,
    confidenceScore = report.confidence.scorePercent,
    metricValues = report.metrics.mapNotNull { metric ->
        metric.value?.let { metric.id to it.stripTrailingZeros().toPlainString() }
    }.toMap(),
    indexScore = report.index.score,
)

/** Keeps one entry per day and caps retained history so the store stays small. */
fun mergeHistory(existing: List<HealthHistoryEntry>, entry: HealthHistoryEntry, limit: Int = 24): List<HealthHistoryEntry> =
    (existing.filterNot { it.date == entry.date } + entry).sortedBy { it.date }.takeLast(limit)

object FinancialHealthCodec {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun encodeUserData(data: FinancialHealthUserData): String = json.encodeToString(data)

    fun decodeUserData(raw: String?): FinancialHealthUserData {
        if (raw.isNullOrBlank()) return FinancialHealthUserData()
        return runCatching { json.decodeFromString<FinancialHealthUserData>(raw) }.getOrElse { FinancialHealthUserData() }
    }

    fun encodeHistory(entries: List<HealthHistoryEntry>): String = json.encodeToString(entries)

    fun decodeHistory(raw: String?): List<HealthHistoryEntry> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching { json.decodeFromString<List<HealthHistoryEntry>>(raw) }.getOrElse { emptyList() }
    }
}

@Singleton
class FinancialHealthStore @Inject constructor(private val dataStore: IvyDataStore) {
    suspend fun readUserData(): FinancialHealthUserData = FinancialHealthCodec.decodeUserData(
        dataStore.data.first()[USER_DATA_KEY],
    )

    suspend fun saveUserData(data: FinancialHealthUserData) {
        dataStore.edit { it[USER_DATA_KEY] = FinancialHealthCodec.encodeUserData(data) }
    }

    suspend fun readHistory(): List<HealthHistoryEntry> = FinancialHealthCodec.decodeHistory(
        dataStore.data.first()[HISTORY_KEY],
    )

    suspend fun recordSnapshot(report: FinancialHealthReport): List<HealthHistoryEntry> {
        val entry = historyEntry(report)
        var merged = emptyList<HealthHistoryEntry>()
        dataStore.edit { preferences ->
            merged = mergeHistory(FinancialHealthCodec.decodeHistory(preferences[HISTORY_KEY]), entry)
            preferences[HISTORY_KEY] = FinancialHealthCodec.encodeHistory(merged)
        }
        return merged
    }

    private companion object {
        val USER_DATA_KEY = stringPreferencesKey("financial_health_user_data_v1")
        val HISTORY_KEY = stringPreferencesKey("financial_health_history_v1")
    }
}
