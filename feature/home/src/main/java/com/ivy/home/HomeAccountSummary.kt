package com.ivy.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.ivy.design.system.*
import com.ivy.navigation.TransactionsScreen
import com.ivy.navigation.navigation
import com.ivy.ui.R
import com.ivy.ui.money.formatDecimalMoney
import com.ivy.wallet.domain.action.account.CalcAccBalanceAct
import com.ivy.wallet.domain.data.IvyCurrency
import com.ivy.wallet.ui.theme.components.ItemIconSDefaultIcon

@Composable
internal fun HomeAccountSummary(accounts: List<CalcAccBalanceAct.Output>, hidden: Boolean) {
    val nav = navigation()
    var expanded by rememberSaveable { mutableStateOf(false) }
    val visible = if (expanded) accounts else accounts.take(3)
    val surface = MaterialTheme.colorScheme.surfaceVariant
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = JvySpacing.PageGutter),
        shape = JvyShapes.Card,
        color = surface,
    ) {
        Column {
            Text(stringResource(R.string.jvy_home_account_summary),
                Modifier.padding(start = JvySpacing.Group, top = JvySpacing.Group, bottom = JvySpacing.Tight),
                style = JvyWidgetDesign.Title)
            visible.forEachIndexed { index, (account, balance) ->
                if (index > 0) HomeWidgetDivider(Modifier.padding(horizontal = JvySpacing.Group))
                val currency = account.asset.code
                val amount = if (hidden) FinancialVisibility.REDACTED else financialText(
                    formatDecimalMoney(balance, currency, maxOf(2, IvyCurrency.getDecimalPlaces(currency)))
                )
                val assigned = Color(account.color.value)
                val accent = if (assigned.alpha > 0f) assigned else MaterialTheme.colorScheme.onSurfaceVariant
                val badge = accent.copy(alpha = 0.18f * accent.alpha).compositeOver(surface)
                val stacked = LocalDensity.current.fontScale > 1.3f || amount.length > 20
                Row(
                    Modifier.fillMaxWidth().clickable {
                        nav.navigateTo(TransactionsScreen(accountId = account.id.value, categoryId = null))
                    }.heightIn(min = JvySpacing.TouchTarget)
                        .padding(horizontal = JvySpacing.Group, vertical = JvySpacing.Related),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(JvySpacing.Related),
                ) {
                    Box(
                        Modifier.size(JvyWidgetDesign.BadgeSize).background(badge, RoundedCornerShape(9.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        ItemIconSDefaultIcon(iconName = account.icon?.id, defaultIcon = R.drawable.ic_custom_account_s,
                            tint = readableAccent(accent, badge))
                    }
                    Column(Modifier.weight(1f)) {
                        Text(account.name.value, style = JvyTypography.Material.titleSmall)
                        if (stacked) Text(amount, style = JvyWidgetDesign.Value)
                    }
                    if (!stacked) Text(amount, style = JvyWidgetDesign.Value)
                }
            }
            if (accounts.size > 3) {
                JvyTextButton({ expanded = !expanded }, Modifier.padding(horizontal = JvySpacing.Related)) {
                    Text(stringResource(if (expanded) R.string.jvy_home_show_fewer_accounts else R.string.jvy_home_show_all_accounts))
                }
            }
        }
    }
}
