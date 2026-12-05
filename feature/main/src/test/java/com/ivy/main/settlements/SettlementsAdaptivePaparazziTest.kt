package com.ivy.main.settlements

import com.google.testing.junit.testparameterinjector.TestParameter
import com.google.testing.junit.testparameterinjector.TestParameterInjector
import com.ivy.data.db.entity.TagEntity
import com.ivy.data.settlements.SettlementKind
import com.ivy.data.settlements.SettlementPayment
import com.ivy.design.system.JvySubsectionScaffold
import com.ivy.ui.testing.JvyAdaptivePreviewTest
import com.ivy.ui.testing.JvyPreviewWindow
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(TestParameterInjector::class)
class SettlementsAdaptivePaparazziTest(@TestParameter window: JvyPreviewWindow) : JvyAdaptivePreviewTest(window) {
    private val context = SettlementContext("AED", emptyList<TagEntity>(), null, emptySet(), false, emptyList())
    private val claim = createSettlement(
        SettlementKind.REIMBURSEMENT, "Work supplies", "AED", "600", "Dad", emptyList(),
        null, "Company", false, "For the team workshop.", emptySet(), null,
    ).let { record ->
        record.copy(submitted = true, balances = record.balances.mapIndexed { i, balance ->
            if (i == 0) balance.copy(payments = listOf(SettlementPayment(60_000))) else balance
        })
    }

    @Test fun openRecords() = render {
        JvySubsectionScaffold("Shared costs", {}) {
            SettlementList(listOf(claim), context, false, {}, null, {}, null, false, {}, {})
        }
    }

    @Test fun passThroughClaim() = render {
        JvySubsectionScaffold(claim.title, {}, subtitle = "Reimbursement") {
            SettlementDetails(claim, context, false, null, {}, {}, { _, _ -> emptyList() },
                onPay = { _, _, _, _ -> }, onSchedule = { _, _ -> }, onDelete = {}, onOpenTransaction = {})
        }
    }

    @Test fun editAnExistingSplitWithNamedSelf() = render {
        val bill = createSettlement(SettlementKind.SHARED_BILL, "Dinner", "AED", "250", "Jalaj",
            listOf("Jyoti", "Jalaj"), null, "", false, "", emptySet(), null, selfName = "Joravar")
        JvySubsectionScaffold("Edit split", {}) {
            SettlementForm(SettlementKind.SHARED_BILL, context, listOf("Jyoti", "Jalaj"), false,
                null, { _, _ -> emptyList() }, editing = bill) {}
        }
    }

    @Test fun addClaim() = render {
        JvySubsectionScaffold("Add reimbursement", {}) {
            SettlementForm(SettlementKind.REIMBURSEMENT, context, listOf("Dad", "Company"), false,
                null, { _, _ -> emptyList() }) {}
        }
    }
}
