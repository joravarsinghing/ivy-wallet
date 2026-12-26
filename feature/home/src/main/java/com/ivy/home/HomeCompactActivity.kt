package com.ivy.home

import com.ivy.design.system.JvyTypography
import com.ivy.design.system.JvySpacing
import com.ivy.design.system.JvyWidgetDesign
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.History
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ivy.base.legacy.Transaction
import com.ivy.base.legacy.TransactionHistoryItem
import com.ivy.base.model.TransactionType
import com.ivy.legacy.data.AppBaseData
import com.ivy.legacy.data.LegacyDueSection
import com.ivy.navigation.EditTransactionScreen
import com.ivy.navigation.TransactionsScreen
import com.ivy.navigation.navigation
import com.ivy.ui.R
import com.ivy.wallet.domain.data.TransactionHistoryDateDivider
import com.ivy.wallet.ui.theme.components.ItemIconSDefaultIcon
import com.ivy.wallet.ui.theme.findContrastTextColor
import com.ivy.wallet.ui.theme.toComposeColor
import java.math.BigDecimal
import java.util.Locale

@Composable
fun HomeCompactActivity(
    baseData: AppBaseData,
    upcoming: LegacyDueSection,
    overdue: LegacyDueSection,
    history: List<TransactionHistoryItem>,
    hideBalance: Boolean,
    onPayOrGet: (Transaction) -> Unit,
    onSkipTransaction: (Transaction) -> Unit,
    onSkipAllTransactions: (List<Transaction>) -> Unit,
    modifier: Modifier = Modifier,
    dateWindow: HomeDateWindow? = null,
    showPlanned: Boolean = true,
    showRecent: Boolean = true,
) {
    val nav = navigation()
    val converter = com.ivy.design.api.LocalTimeConverter.current
    val recent = compactHistory(history, 7)
    val planned = overdue.trns + upcoming.trns
    Column(modifier = modifier.fillMaxWidth()) {
        if (showPlanned && planned.isNotEmpty()) {
            Column(Modifier.fillMaxWidth().padding(horizontal = JvySpacing.PageGutter)
                .clip(com.ivy.design.system.JvyShapes.Card)
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .padding(vertical = JvySpacing.Group)) {
                Text(stringResource(R.string.planned_payments_inline), Modifier.padding(horizontal = JvySpacing.Group),
                    style = JvyTypography.SectionTitle)
                Spacer(Modifier.height(JvySpacing.Related))
                planned.take(3).forEach { transaction ->
                    CompactActivityRow(transaction = transaction, baseData = baseData, hideBalance = hideBalance,
                        actionLabel = when (transaction.type) {
                            TransactionType.INCOME -> stringResource(com.ivy.ui.R.string.help_mark_received)
                            TransactionType.EXPENSE -> stringResource(com.ivy.ui.R.string.help_mark_paid)
                            TransactionType.TRANSFER -> stringResource(com.ivy.ui.R.string.help_mark_transferred)
                        },
                        onClick = { nav.navigateTo(EditTransactionScreen(transaction.id, transaction.type)) },
                        onAction = { onPayOrGet(transaction) },
                        onSkip = { onSkipTransaction(transaction) })
                }
                if (overdue.trns.isNotEmpty()) Text("Skip all overdue",
                    Modifier.padding(horizontal = JvySpacing.Group, vertical = JvySpacing.Related).clickable { onSkipAllTransactions(overdue.trns) },
                    style = JvyTypography.Supporting, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (showRecent) Spacer(Modifier.height(JvySpacing.Group))
        }
        if (showRecent) Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = JvySpacing.PageGutter)
                .clip(com.ivy.design.system.JvyShapes.Card)
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .padding(vertical = JvySpacing.Group),
        ) {
            HomeCardHeading(
                modifier = Modifier.fillMaxWidth().padding(horizontal = JvySpacing.Group),
                heading = {
                    Text(com.ivy.widget.home.HomeWidgetCardId.RECENT_ACTIVITY.title, style = JvyWidgetDesign.Title)
                    Text(dateWindow?.let { stringResource(R.string.home_chart_range_caption, it.displayLabel()) }
                        ?: stringResource(R.string.home_chart_range_loading),
                        style = JvyTypography.Supporting, color = MaterialTheme.colorScheme.onSurfaceVariant)
                },
                action = {
                    IconButton(onClick = {
                        nav.navigateTo(TransactionsScreen(allTransactions = true, browserRange = dateWindow?.navigationRange(converter)))
                    }, modifier = Modifier.size(JvySpacing.TouchTarget)) {
                        Icon(Icons.Outlined.History, "View transaction history", tint = MaterialTheme.colorScheme.primary)
                    }
                },
            )
            if (recent.isNotEmpty()) {
                Spacer(Modifier.size(8.dp))
                recent.forEach { item ->
                    when (item) {
                        is TransactionHistoryDateDivider -> {
                            Text(
                                text = "${item.date.month.name.lowercase().replaceFirstChar { it.uppercase() }} ${item.date.dayOfMonth}",
                                modifier = Modifier.padding(horizontal = JvySpacing.Group, vertical = JvySpacing.Related),
                                style = JvyTypography.Label, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        is Transaction -> CompactActivityRow(
                            transaction = item,
                            baseData = baseData,
                            hideBalance = hideBalance,
                            onClick = { nav.navigateTo(EditTransactionScreen(item.id, item.type)) },
                        )
                    }
                }
            }
            if (recent.isEmpty()) {
                Text(
                    text = stringResource(R.string.home_activity_period_empty),
                    modifier = Modifier.padding(horizontal = JvySpacing.Group, vertical = JvySpacing.Group),
                    style = JvyTypography.Supporting, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private fun compactHistory(history: List<TransactionHistoryItem>, maxTransactions: Int): List<TransactionHistoryItem> {
    val result = mutableListOf<TransactionHistoryItem>()
    var count = 0
    history.forEach { item ->
        if (count >= maxTransactions) return@forEach
        result += item
        if (item is Transaction) count++
    }
    return result
}

@Composable
internal fun CompactActivityRow(
    transaction: Transaction,
    baseData: AppBaseData,
    hideBalance: Boolean,
    onClick: () -> Unit,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    onSkip: (() -> Unit)? = null,
) {
    val category = baseData.categories.firstOrNull { it.id.value == transaction.categoryId }
    val account = baseData.accounts.firstOrNull { it.id == transaction.accountId }
    val surface = MaterialTheme.colorScheme.surfaceVariant
    val assignedColor = category?.color?.value ?: account?.color
    val color = assignedColor?.toComposeColor()?.takeIf { it.alpha > 0f }
        ?.compositeOver(surface) ?: MaterialTheme.colorScheme.onSurfaceVariant
    val amountColor = com.ivy.design.system.readableAccent(
        when (transaction.type) {
            TransactionType.INCOME -> com.ivy.design.system.JvyFinanceColors.asset()
            TransactionType.EXPENSE -> com.ivy.design.system.JvyFinanceColors.debt()
            TransactionType.TRANSFER -> MaterialTheme.colorScheme.onSurface
        }, surface, minimumContrast = 4.5f,
    )
    val sign = when (transaction.type) {
        TransactionType.EXPENSE -> "-"
        TransactionType.INCOME -> "+"
        TransactionType.TRANSFER -> ""
    }
    val amount = if (hideBalance) "••••" else com.ivy.design.system.financialText(
        "$sign${groupedCompactAmount(transaction.amount)} ${account?.currency ?: baseData.baseCurrency}")
    val time = com.ivy.design.api.LocalTimeProvider.current
    val isOverdue = transaction.dueDate?.atZone(time.getZoneId())?.toLocalDate()
        ?.isBefore(time.localDateNow()) == true
    val stacked = LocalDensity.current.fontScale > 1.3f || amount.length > 20
    Column(
        modifier = Modifier
            .fillMaxWidth(),
    ) {
        Row(
            Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = JvySpacing.Group, vertical = JvySpacing.Related),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(JvySpacing.Related),
        ) {
            androidx.compose.foundation.layout.Box(
                modifier = Modifier.size(JvyWidgetDesign.BadgeSize).background(color, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                ItemIconSDefaultIcon(
                    modifier = Modifier.size(JvyWidgetDesign.BadgeGlyphSize),
                    iconName = if (category == null) account?.icon else category.icon?.id,
                    defaultIcon = if (category == null && account != null) R.drawable.ic_custom_account_s else R.drawable.ic_custom_category_s,
                    tint = findContrastTextColor(color),
                )
            }
            Column(Modifier.weight(1f)) {
                Text(
                    text = transaction.title?.takeIf { it.isNotBlank() } ?: "Transaction",
                    maxLines = if (stacked || actionLabel != null) 2 else 1,
                    overflow = TextOverflow.Ellipsis,
                    style = com.ivy.design.system.JvyTypography.Material.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = account?.name ?: "Account",
                    maxLines = if (stacked || actionLabel != null) 2 else 1,
                    overflow = TextOverflow.Ellipsis,
                    style = JvyWidgetDesign.Meta, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (stacked) Text(amount, Modifier.padding(top = JvySpacing.Tight),
                    style = JvyWidgetDesign.Value, color = amountColor)
                if (isOverdue) HomeWidgetPill(
                    text = stringResource(R.string.overdue),
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(top = JvySpacing.Tight),
                )
            }
            if (!stacked) Text(amount, style = com.ivy.design.system.JvyTypography.AmountSmall, color = amountColor)
        }
        if (actionLabel != null && onAction != null) {
            com.ivy.design.system.JvyTextButton(
                onClick = onAction,
                modifier = Modifier.align(Alignment.End).padding(end = JvySpacing.Related),
            ) { Text(actionLabel) }
        }
        if (actionLabel == null) HomeWidgetDivider(Modifier.padding(horizontal = JvySpacing.Group))
    }
}

private fun groupedCompactAmount(amount: BigDecimal): String =
    String.format(Locale.US, "%,.2f", amount.abs().toDouble())
