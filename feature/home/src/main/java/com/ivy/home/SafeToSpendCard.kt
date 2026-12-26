package com.ivy.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.ivy.design.system.FinancialVisibility
import com.ivy.design.system.JvySectionHelp
import com.ivy.design.system.JvyShapes
import com.ivy.design.system.JvySpacing
import com.ivy.design.system.JvyTypography
import com.ivy.design.system.JvyWidgetDesign
import com.ivy.design.system.LocalFinancialVisibility
import com.ivy.ui.R as HelpStrings
import com.ivy.ui.money.formatDecimalMoney

@Composable
internal fun SafeToSpendCard(
    forecast: MoneyComingUpState,
    currency: String,
    hideBalance: Boolean,
) {
    val concealed = hideBalance || LocalFinancialVisibility.current.hidden
    val details = when {
        concealed -> HelpStrings.string.help_safe_hidden
        forecast.status == MoneyComingUpStatus.LOADING -> HelpStrings.string.jvy_safe_to_spend_loading
        forecast.status == MoneyComingUpStatus.ERROR || !forecast.canEstimateSpendability ->
            HelpStrings.string.jvy_safe_to_spend_unavailable
        else -> HelpStrings.string.jvy_safe_to_spend_recorded
    }
    Column(
        modifier = Modifier.fillMaxWidth()
            .padding(horizontal = JvySpacing.PageGutter)
            .background(MaterialTheme.colorScheme.surfaceVariant, JvyShapes.Card)
            .padding(JvySpacing.Group)
            .testTag("safe_to_spend_card"),
        verticalArrangement = Arrangement.spacedBy(JvySpacing.Related),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(HelpStrings.string.jvy_safe_to_spend),
                modifier = Modifier.weight(1f),
                style = JvyTypography.SectionTitle,
            )
            JvySectionHelp(
                HelpStrings.string.help_safe_title, HelpStrings.string.help_safe_body,
                HelpStrings.string.help_safe_example, HelpStrings.string.help_safe_why, info = true,
            )
        }
        if (concealed || details == HelpStrings.string.jvy_safe_to_spend_recorded) {
            Text(
                if (concealed) FinancialVisibility.REDACTED
                else com.ivy.design.system.financialText(formatDecimalMoney(forecast.safeToSpend, currency)),
                style = JvyWidgetDesign.Hero,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        if (!concealed && forecast.status == MoneyComingUpStatus.CONTENT &&
            forecast.canEstimateSpendability && forecast.currentAvailable.signum() > 0
        ) {
            val fraction = forecast.safeToSpend.divide(
                forecast.currentAvailable, 4, java.math.RoundingMode.HALF_UP,
            ).toFloat().coerceIn(0f, 1f)
            val accent = if (forecast.shortfall.signum() > 0) MaterialTheme.colorScheme.error
                else MaterialTheme.colorScheme.secondary
            LinearProgressIndicator(
                progress = { fraction },
                modifier = Modifier.fillMaxWidth().height(JvyWidgetDesign.ProgressHeight),
                color = accent,
                trackColor = MaterialTheme.colorScheme.surface,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(JvyWidgetDesign.RowGap)) {
                HomeWidgetMetric(
                    label = stringResource(HelpStrings.string.jvy_forecast_available_now),
                    value = formatDecimalMoney(forecast.currentAvailable, currency),
                    valueColor = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                HomeWidgetMetric(
                    label = "Expenses",
                    value = formatDecimalMoney(forecast.upcomingExpenses, currency),
                    valueColor = MaterialTheme.colorScheme.error,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        Text(stringResource(details), style = JvyWidgetDesign.Label, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
