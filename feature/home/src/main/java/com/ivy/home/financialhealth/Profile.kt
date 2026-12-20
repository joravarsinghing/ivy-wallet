package com.ivy.home.financialhealth

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.ivy.design.system.JvySpacing
import com.ivy.design.system.JvyTypography
import com.ivy.domain.usecase.financialhealth.CreditEntry
import com.ivy.domain.usecase.financialhealth.FinancialHealthUserData
import com.ivy.domain.usecase.financialhealth.ProtectionAdequacy
import com.ivy.domain.usecase.financialhealth.ProtectionEntry
import com.ivy.domain.usecase.financialhealth.ProtectionType
import com.ivy.home.R
import com.ivy.ui.time.JvyDateField
import java.time.LocalDate
import java.util.UUID

@Composable
internal fun FinancialHealthProfile(
    state: FinancialHealthState.Ready,
    saveData: (FinancialHealthUserData) -> Unit,
    checkIn: (List<Int>) -> Unit,
) {
    // Keying on the date keeps unsaved profile edits when a check-in saves and reloads userData.
    var draft by remember(state.date) { mutableStateOf(state.userData) }
    val today = state.date
    HealthSection {
        Text(stringResource(R.string.financial_health_profile_intro))
    }
    HealthSection {
        Text(stringResource(R.string.financial_health_categories_title), style = JvyTypography.SectionTitle)
        Text(stringResource(R.string.financial_health_categories_explainer), style = JvyTypography.Supporting)
        if (state.categories.isEmpty()) {
            Text(stringResource(R.string.financial_health_categories_empty), style = JvyTypography.Supporting)
        } else {
            val essential = draft.essentialCategoryIds.toSet()
            @OptIn(ExperimentalLayoutApi::class)
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(JvySpacing.Related),
                verticalArrangement = Arrangement.spacedBy(JvySpacing.Related),
            ) {
                state.categories.forEach { category ->
                    val selected = category.id in essential
                    FilterChip(
                        selected = selected,
                        onClick = {
                            draft = draft.copy(
                                essentialCategoryIds = if (selected) draft.essentialCategoryIds - category.id
                                else draft.essentialCategoryIds + category.id,
                            )
                        },
                        label = { Text(category.name) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        ),
                    )
                }
            }
        }
    }
    ProtectionRecords(draft, today) { draft = it }
    CreditProfile(draft) { draft = it }
    HealthAction(stringResource(R.string.financial_health_save)) {
        // A check-in saved from the same screen reloads state.userData; keep that latest check-in
        // instead of overwriting it with the draft's older copy.
        saveData(draft.copy(checkIns = state.userData.checkIns))
    }
    WellBeingCheckIn(state, checkIn)
}

@Composable
private fun ProtectionRecords(
    draft: FinancialHealthUserData,
    today: LocalDate,
    change: (FinancialHealthUserData) -> Unit,
) {
    HealthSection {
        Text(stringResource(R.string.financial_health_protection_title), style = JvyTypography.SectionTitle)
        Text(stringResource(R.string.financial_health_protection_explainer), style = JvyTypography.Supporting)
    }
    draft.protectionRecords.forEachIndexed { index, record ->
        val type = ProtectionType.entries.firstOrNull { it.name == record.type }
        HealthSection {
            Text(
                stringResource(protectionTypeLabel(type ?: ProtectionType.HEALTH)),
                style = JvyTypography.SectionTitle,
            )
            HealthDecimal(R.string.financial_health_protection_coverage, record.coverageAmount) { value ->
                updateRecord(draft, change, index) { it.copy(coverageAmount = value) }
            }
            HealthDecimal(R.string.financial_health_protection_deductible, record.deductibleAmount) { value ->
                updateRecord(draft, change, index) { it.copy(deductibleAmount = value) }
            }
            val expiry = record.expiresOn?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            JvyDateField(
                stringResource(R.string.financial_health_protection_expiry),
                expiry,
                { date ->
                    updateRecord(draft, change, index) { it.copy(expiresOn = date?.toString()) }
                },
                optional = true,
                initialDate = today,
                earliestDate = today.minusYears(100),
                latestDate = today.plusYears(100),
            )
            Text(stringResource(R.string.financial_health_protection_adequacy))
            @OptIn(ExperimentalLayoutApi::class)
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(JvySpacing.Related),
                verticalArrangement = Arrangement.spacedBy(JvySpacing.Related),
            ) {
                ProtectionAdequacy.entries.forEach { adequacy ->
                    val selected = record.adequacy == adequacy.name
                    FilterChip(
                        selected = selected,
                        onClick = { updateRecord(draft, change, index) { it.copy(adequacy = adequacy.name) } },
                        label = { Text(stringResource(adequacyLabel(adequacy))) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        ),
                    )
                }
            }
            HealthAction(stringResource(
                R.string.financial_health_protection_remove,
                stringResource(protectionTypeLabel(type ?: ProtectionType.HEALTH)),
            )) {
                change(draft.copy(protectionRecords = draft.protectionRecords.filterIndexed { i, _ -> i != index }))
            }
        }
    }
    val missing = ProtectionType.entries.filter { type -> draft.protectionRecords.none { it.type == type.name } }
    if (missing.isNotEmpty()) HealthSection {
        missing.forEach { type ->
            HealthAction(stringResource(
                R.string.financial_health_protection_add,
                stringResource(protectionTypeLabel(type)),
            )) {
                change(draft.copy(protectionRecords = draft.protectionRecords + ProtectionEntry(
                    id = UUID.randomUUID().toString(), type = type.name,
                )))
            }
        }
    }
}

private fun updateRecord(
    draft: FinancialHealthUserData,
    change: (FinancialHealthUserData) -> Unit,
    index: Int,
    transform: (ProtectionEntry) -> ProtectionEntry,
) {
    change(draft.copy(protectionRecords = draft.protectionRecords.mapIndexed { i, entry ->
        if (i == index) transform(entry) else entry
    }))
}

private fun protectionTypeLabel(type: ProtectionType): Int = when (type) {
    ProtectionType.HEALTH -> R.string.financial_health_protection_type_health
    ProtectionType.LIFE -> R.string.financial_health_protection_type_life
    ProtectionType.DISABILITY -> R.string.financial_health_protection_type_disability
    ProtectionType.MOTOR -> R.string.financial_health_protection_type_motor
    ProtectionType.PROPERTY -> R.string.financial_health_protection_type_property
    ProtectionType.INCOME_LOSS -> R.string.financial_health_protection_type_income_loss
}

private fun adequacyLabel(adequacy: ProtectionAdequacy): Int = when (adequacy) {
    ProtectionAdequacy.ADEQUATE -> R.string.financial_health_adequacy_adequate
    ProtectionAdequacy.NEEDS_REVIEW -> R.string.financial_health_adequacy_needs_review
    ProtectionAdequacy.NOT_APPLICABLE -> R.string.financial_health_adequacy_not_applicable
    ProtectionAdequacy.UNKNOWN -> R.string.financial_health_adequacy_unknown
}

@Composable
private fun CreditProfile(draft: FinancialHealthUserData, change: (FinancialHealthUserData) -> Unit) {
    val credit = draft.creditProfile ?: CreditEntry()
    fun update(entry: CreditEntry) = change(draft.copy(creditProfile = entry))
    // Keep partial digits editable while only committing a valid 100..1000 scale to stored data.
    var scaleText by remember(credit.scaleMax) {
        mutableStateOf(credit.scaleMax.coerceIn(100, 1000).toString())
    }
    HealthSection {
        Text(stringResource(R.string.financial_health_credit_title), style = JvyTypography.SectionTitle)
        Text(stringResource(R.string.financial_health_credit_explainer), style = JvyTypography.Supporting)
        HealthDecimal(R.string.financial_health_credit_score, credit.score?.toString().orEmpty(), precision = 0) {
            update(credit.copy(score = it.toIntOrNull()?.takeIf { value -> value > 0 }))
        }
        HealthDecimal(R.string.financial_health_credit_scale, scaleText, precision = 0) { value ->
            scaleText = value
            value.toIntOrNull()?.takeIf { it in 100..1000 }?.let { scale ->
                update(credit.copy(scaleMax = scale))
            }
        }
        HealthText(R.string.financial_health_credit_bureau, credit.bureau.orEmpty()) {
            update(credit.copy(bureau = it))
        }
        HealthText(R.string.financial_health_credit_country, credit.country.orEmpty()) {
            update(credit.copy(country = it))
        }
        HealthDecimal(R.string.financial_health_credit_utilization, credit.utilizationPercent.orEmpty()) {
            update(credit.copy(utilizationPercent = it))
        }
        val reportDate = credit.reportDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        JvyDateField(
            stringResource(R.string.financial_health_credit_date), reportDate,
            { update(credit.copy(reportDate = it?.toString())) },
            optional = true, latestDate = LocalDate.now(),
        )
        HealthAction(stringResource(R.string.financial_health_credit_clear)) {
            scaleText = "850"
            change(draft.copy(creditProfile = null))
        }
    }
}

@Composable
private fun HealthText(label: Int, value: String, change: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = { if (it.length <= 60) change(it) },
        label = { Text(stringResource(label), style = JvyTypography.Supporting) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun WellBeingCheckIn(state: FinancialHealthState.Ready, checkIn: (List<Int>) -> Unit) {
    var money by remember(state.date) { mutableStateOf("3") }
    var unexpected by remember(state.date) { mutableStateOf("3") }
    var goals by remember(state.date) { mutableStateOf("3") }
    var stress by remember(state.date) { mutableStateOf("3") }
    var freedom by remember(state.date) { mutableStateOf("3") }
    var invalid by remember(state.date) { mutableStateOf(false) }
    HealthSection {
        Text(stringResource(R.string.financial_health_wellbeing_title), style = JvyTypography.SectionTitle)
        Text(stringResource(R.string.financial_health_wellbeing_explainer), style = JvyTypography.Supporting)
        val latest = state.userData.checkIns.lastOrNull()
        if (latest != null) {
            Text(stringResource(R.string.financial_health_wellbeing_latest, latest.date))
        }
        HealthDecimal(R.string.financial_health_wellbeing_money, money, precision = 0) { money = it; invalid = false }
        HealthDecimal(R.string.financial_health_wellbeing_unexpected, unexpected, precision = 0) { unexpected = it; invalid = false }
        HealthDecimal(R.string.financial_health_wellbeing_goals, goals, precision = 0) { goals = it; invalid = false }
        HealthDecimal(R.string.financial_health_wellbeing_stress, stress, precision = 0) { stress = it; invalid = false }
        HealthDecimal(R.string.financial_health_wellbeing_choice, freedom, precision = 0) { freedom = it; invalid = false }
        HealthAction(stringResource(R.string.financial_health_wellbeing_save)) {
            val answers = listOf(money, unexpected, goals, stress, freedom).map { it.toIntOrNull() }
            if (answers.any { it == null || it !in 1..5 }) {
                invalid = true
            } else {
                checkIn(answers.map { requireNotNull(it) })
            }
        }
        if (invalid) Text(stringResource(R.string.financial_health_wellbeing_invalid), style = JvyTypography.Supporting)
    }
}
