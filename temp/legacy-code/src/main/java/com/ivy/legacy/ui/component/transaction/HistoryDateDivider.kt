package com.ivy.legacy.ui.component.transaction

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ivy.design.l0_system.UI
import com.ivy.design.l0_system.style
import com.ivy.legacy.IvyWalletComponentPreview
import com.ivy.legacy.utils.dateNowLocal
import com.ivy.legacy.utils.dateNowUTC
import com.ivy.legacy.utils.format
import com.ivy.legacy.utils.formatLocal
import com.ivy.ui.R
import com.ivy.wallet.ui.theme.Gray
import com.ivy.wallet.ui.theme.Green
import java.time.LocalDate

@Deprecated("Old design system. Use `:ivy-design` and Material3")
@Composable
fun HistoryDateDivider(
    date: LocalDate,
    spacerTop: Dp,
    baseCurrency: String,
    income: Double,
    expenses: Double,
    showAmount: Boolean = true,
) {
    Spacer(Modifier.height(spacerTop))

    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 24.dp)) {
        val stacked = maxWidth < 300.dp || LocalDensity.current.fontScale > 1.3f
        val dateLabel: @Composable () -> Unit = {
            val today = dateNowLocal()
            Column {
                Text(
                    text = date.formatLocal(
                        if (today.year == date.year) "MMMM dd." else "MMM dd. yyy"
                    ),
                    style = UI.typo.b1.style(fontWeight = FontWeight.ExtraBold)
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = when (date) {
                        today -> stringResource(R.string.today)
                        today.minusDays(1) -> stringResource(R.string.yesterday)
                        today.plusDays(1) -> stringResource(R.string.tomorrow)
                        else -> date.formatLocal("EEEE")
                    },
                    style = UI.typo.c.style(fontWeight = FontWeight.Bold)
                )
            }
        }
        val cashflow = income - expenses
        val amountLabel: @Composable () -> Unit = {
            Text(
                text = com.ivy.design.system.financialText("${cashflow.format(baseCurrency)} $baseCurrency"),
                style = UI.typo.nB2.style(
                    fontWeight = FontWeight.Bold,
                    color = if (!com.ivy.design.system.LocalFinancialVisibility.current.hidden && cashflow > 0) Green else Gray
                )
            )
        }
        if (stacked) {
            Column { dateLabel(); if (showAmount) { Spacer(Modifier.height(8.dp)); amountLabel() } }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { dateLabel() }
                if (showAmount) { Spacer(Modifier.width(16.dp)); amountLabel() }
            }
        }
    }

    Spacer(Modifier.height(4.dp))
}

@Preview
@Composable
private fun Preview_Today() {
    IvyWalletComponentPreview {
        HistoryDateDivider(
            date = dateNowUTC(),
            spacerTop = 32.dp,
            baseCurrency = "BGN",
            income = 13.50,
            expenses = 256.13
        )
    }
}

@Preview
@Composable
private fun Preview_Yesterday() {
    IvyWalletComponentPreview {
        HistoryDateDivider(
            date = dateNowUTC().minusDays(1),
            spacerTop = 32.dp,
            baseCurrency = "BGN",
            income = 13.50,
            expenses = 256.13
        )
    }
}

@Preview
@Composable
private fun Preview_OneYear_Ago() {
    IvyWalletComponentPreview {
        HistoryDateDivider(
            date = dateNowUTC().minusYears(1),
            spacerTop = 32.dp,
            baseCurrency = "BGN",
            income = 13.50,
            expenses = 256.13
        )
    }
}
