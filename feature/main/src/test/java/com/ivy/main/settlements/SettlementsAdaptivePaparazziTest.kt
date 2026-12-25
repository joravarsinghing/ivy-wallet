package com.ivy.main.settlements

import android.graphics.Bitmap
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.ivy.design.system.JvySpacing
import androidx.core.app.ActivityOptionsCompat
import com.google.testing.junit.testparameterinjector.TestParameter
import com.google.testing.junit.testparameterinjector.TestParameterInjector
import com.ivy.data.db.entity.TagEntity
import com.ivy.data.settlements.SettlementKind
import com.ivy.data.settlements.SettlementPayment
import com.ivy.design.system.JvySubsectionScaffold
import com.ivy.navigation.SettlementWorkspace
import com.ivy.ui.testing.JvyAdaptivePreviewTest
import com.ivy.ui.testing.JvyPreviewWindow
import java.time.Instant
import java.time.LocalDate
import java.util.UUID
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(TestParameterInjector::class)
class SettlementsAdaptivePaparazziTest(@TestParameter window: JvyPreviewWindow) : JvyAdaptivePreviewTest(window) {
    private val context = SettlementContext("AED", emptyList<TagEntity>(), null, emptySet(), false, emptyList())
    private val claim = createSettlement(
        SettlementKind.REIMBURSEMENT, "Work supplies", "AED", "600", "Dad", emptyList(),
        null, "Company", false, "For the team workshop.", emptySet(), null,
    ).let { record ->
        record.copy(submitted = true, expenseDate = "2026-12-14", balances = record.balances.mapIndexed { i, balance ->
            if (i == 0) balance.copy(payments = listOf(SettlementPayment(60_000))) else balance
        })
    }

    private val bill = createSettlement(SettlementKind.SHARED_BILL, "Dinner", "AED", "250", "Jalaj",
        listOf("Jyoti", "Jalaj"), null, "", false, "", emptySet(), null, selfName = "Joravar")

    private val multiPaidBill = createSettlement(SettlementKind.SHARED_BILL, "Hatta outing", "AED", "", null,
        listOf("Jyoti", "Jalaj"), listOf("85", "85", "77"), "", false, "", emptySet(), null,
        selfName = "JV", paidAmounts = listOf("67", "", "180"))

    @Test fun multiPayerDetails() = render {
        JvySubsectionScaffold(multiPaidBill.title, {}, subtitle = "Shared bill") {
            SettlementDetails(multiPaidBill, context, false, null, {}, {}, { _, _ -> emptyList() },
                onPay = { _, _, _, _ -> }, onSchedule = { _, _ -> }, onDelete = {}, onOpenTransaction = {})
        }
    }

    @Test fun editMultiPayerSplit() = render {
        JvySubsectionScaffold("Edit split", {}) {
            SettlementForm(SettlementKind.SHARED_BILL, context, listOf("Jyoti", "Jalaj"), false,
                null, { _, _ -> emptyList() }, editing = multiPaidBill) {}
        }
    }

    @Test fun openSplits() = render {
        JvySubsectionScaffold("Bill splits", {}) {
            SettlementList(listOf(claim, bill, multiPaidBill), context, false, {}, null, {}, false, {}, {},
                workspace = SettlementWorkspace.SPLITS)
        }
    }

    @Test fun openRecords() = render {
        val registry = object : ActivityResultRegistryOwner {
            override val activityResultRegistry = object : ActivityResultRegistry() {
                override fun <I, O> onLaunch(
                    requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?,
                ) = Unit
            }
        }
        CompositionLocalProvider(LocalActivityResultRegistryOwner provides registry) {
            JvySubsectionScaffold("Reimbursements", {}) {
                SettlementList(listOf(claim, bill), context, false, {}, null, {}, false, {}, {},
                    onExport = { _, _, _ -> }, workspace = SettlementWorkspace.REIMBURSEMENTS)
            }
        }
    }

    @Test fun claimCardWithAttachments() = render {
        Box(Modifier.padding(JvySpacing.PageGutter)) {
            SettlementHistoryCard(claim, context, linkedExpenseDate = null, attachmentCount = 2) {}
        }
    }

    @Test fun compactClaimRowWithThumbnailAndTagColor() = render {
        val tag = TagEntity(UUID.randomUUID(), "Toll", null, 0xFF00695C.toInt(), null, 0.0,
            Instant.EPOCH, false, Instant.EPOCH)
        val bitmap = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply {
            eraseColor(0xFFB0BEC5.toInt())
        }
        Box(Modifier.padding(JvySpacing.PageGutter)) {
            SettlementHistoryCard(
                record = claim.copy(title = "Toll — Sheikh Zayed Road", tagIds = setOf(tag.id.toString())),
                context = context.copy(tags = listOf(tag)),
                linkedExpenseDate = null,
                attachmentCount = 2,
                thumbnail = bitmap,
                hasPreviewImage = true,
            ) {}
        }
    }

    @Test fun reorderClaimsDialogContent() = render {
        val entries = listOf(
            SettlementEntry(claim.copy(title = "Toll — Sheikh Zayed Road"), LocalDate.of(2026, 12, 14)),
            SettlementEntry(claim.copy(id = UUID.randomUUID().toString(), title = "Lunch — client meeting"),
                LocalDate.of(2026, 12, 13)),
            SettlementEntry(claim.copy(id = UUID.randomUUID().toString(), title = "Fuel"), LocalDate.of(2026, 12, 12)),
        )
        ReorderSettlementContent(
            claim = true,
            entries = entries,
            context = context,
            busy = false,
            error = null,
            onDismiss = {},
            onSave = {},
            onMove = { _, _ -> },
        )
    }

    @Test fun editPaidClaimUsesUnifiedFormWithEditableTags() = render {
        val toll = TagEntity(UUID.randomUUID(), "Reimbursement", null, 0xFF00695C.toInt(), null, 0.0,
            Instant.EPOCH, false, Instant.EPOCH)
        JvySubsectionScaffold("Edit claim", {}) {
            SettlementForm(
                kind = SettlementKind.REIMBURSEMENT,
                context = context.copy(tags = listOf(toll)),
                people = listOf("Dad", "Company"),
                busy = false,
                error = null,
                search = { _, _ -> emptyList() },
                editing = claim.copy(tagIds = setOf(toll.id.toString())),
                savedPayers = listOf("Company"),
            ) {}
        }
    }

    @Test fun compactClaimSelectionBar() = render {
        val registry = object : ActivityResultRegistryOwner {
            override val activityResultRegistry = object : ActivityResultRegistry() {
                override fun <I, O> onLaunch(
                    requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?,
                ) = Unit
            }
        }
        CompositionLocalProvider(LocalActivityResultRegistryOwner provides registry) {
            Box(Modifier.padding(JvySpacing.PageGutter)) {
                ClaimSelectionBar(
                    selectedRecords = listOf(claim),
                    visibleIds = listOf(claim.id, bill.id),
                    matchingIds = listOf(claim.id, bill.id),
                    allSelected = false,
                    tags = context.tags,
                    error = null,
                    busy = false,
                    showSettled = false,
                    onToggleAll = {},
                    onClose = {},
                    onExport = { _, _, _ -> },
                    onBulkTags = { _, _, _, _ -> },
                    onBulkDelete = { _, _ -> },
                    onClearError = {},
                    onBulkStatus = { _, _, _ -> },
                    onCreateTag = { _, _ -> },
                )
            }
        }
    }

    @Test fun bulkTagDialogCanCreateNewTagAndSelectSeveral() = render {
        val reimbursement = TagEntity(UUID.randomUUID(), "Reimbursement", null, 0xFF00695C.toInt(), null, 0.0,
            Instant.EPOCH, false, Instant.EPOCH)
        val travel = TagEntity(UUID.randomUUID(), "Travel", null, 0xFF1E88E5.toInt(), null, 0.0,
            Instant.EPOCH, false, Instant.EPOCH)
        BulkTagDialogContent(
            add = true,
            tags = listOf(travel, reimbursement),
            claimCount = 2,
            busy = false,
            error = null,
            onDismiss = {},
            onConfirm = {},
            onCreateTag = { _, _ -> },
            tagUsage = mapOf(travel.id.toString() to 1, reimbursement.id.toString() to 2),
            initialCreating = true,
        )
    }

    @Test fun attachmentTilesForImagePdfAndFallback() = render {
        Box(Modifier.padding(JvySpacing.PageGutter)) {
            Row(horizontalArrangement = Arrangement.spacedBy(JvySpacing.Related)) {
                ClaimThumbnailTile(bitmap = null, isImage = true, isPdf = false, size = 64.dp,
                    description = "Receipt image")
                ClaimThumbnailTile(bitmap = null, isImage = false, isPdf = true, size = 64.dp,
                    description = "Receipt.pdf")
                ClaimThumbnailTile(bitmap = null, isImage = false, isPdf = false, size = 64.dp)
            }
        }
    }

    @Test fun passThroughClaim() = render {
        JvySubsectionScaffold(claim.title, {}, subtitle = "Reimbursement") {
            SettlementDetails(claim, context, false, null, {}, {}, { _, _ -> emptyList() },
                onPay = { _, _, _, _ -> }, onSchedule = { _, _ -> }, onDelete = {}, onOpenTransaction = {})
        }
    }

    @Test fun editAnExistingSplitWithNamedSelf() = render {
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
