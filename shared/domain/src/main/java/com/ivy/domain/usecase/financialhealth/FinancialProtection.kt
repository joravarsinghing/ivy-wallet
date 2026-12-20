package com.ivy.domain.usecase.financialhealth

import java.time.LocalDate

data class ProtectionAssessment(
    val byType: Map<ProtectionType, ProtectionAdequacy>,
    val recordsToReview: List<ProtectionRecord>,
    val latestCreditReport: CreditProfileSnapshot?,
    val latestCheckIn: WellBeingCheckIn?,
)

fun assessFinancialProtection(
    records: List<ProtectionRecord>,
    creditReports: List<CreditProfileSnapshot>,
    checkIns: List<WellBeingCheckIn>,
    asOfDate: LocalDate,
): ProtectionAssessment {
    fun status(record: ProtectionRecord): ProtectionAdequacy = when {
        record.adequacy == ProtectionAdequacy.NOT_APPLICABLE -> ProtectionAdequacy.NOT_APPLICABLE
        record.expiresOn?.isBefore(asOfDate) == true -> ProtectionAdequacy.NEEDS_REVIEW
        else -> record.adequacy
    }
    val byType = ProtectionType.entries.associateWith { type ->
        val statuses = records.filter { it.type == type }.map(::status)
        val applicable = statuses.filter { it != ProtectionAdequacy.NOT_APPLICABLE }
        when {
            ProtectionAdequacy.NEEDS_REVIEW in statuses -> ProtectionAdequacy.NEEDS_REVIEW
            statuses.isNotEmpty() && applicable.isEmpty() -> ProtectionAdequacy.NOT_APPLICABLE
            applicable.isNotEmpty() && applicable.all { it == ProtectionAdequacy.ADEQUATE } ->
                ProtectionAdequacy.ADEQUATE
            else -> ProtectionAdequacy.UNKNOWN
        }
    }
    return ProtectionAssessment(
        byType = byType,
        recordsToReview = records.filter { status(it) == ProtectionAdequacy.NEEDS_REVIEW }.sortedBy { it.id },
        latestCreditReport = creditReports.filter { it.reportDate?.isAfter(asOfDate) != true }
            .maxWithOrNull(compareBy { it.reportDate ?: LocalDate.MIN }),
        latestCheckIn = checkIns.filter { !it.date.isAfter(asOfDate) }.maxByOrNull { it.date },
    )
}
