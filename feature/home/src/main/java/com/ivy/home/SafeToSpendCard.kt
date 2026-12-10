package com.ivy.home

import com.ivy.design.system.JvySpacing
import androidx.compose.ui.res.stringResource
import com.ivy.ui.R as HelpStrings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ivy.design.l0_system.UI
import com.ivy.design.l0_system.style
import com.ivy.design.system.JvyFinanceColors
import com.ivy.wallet.ui.theme.wallet.AmountCurrencyB1
import java.math.BigDecimal

internal enum class SafeToSpendStatus {
    SAFE,
    ZERO,
    BUFFER_EXCEEDED,
}

internal data class SafeToSpendResult(
    val amount: BigDecimal,
    val status: SafeToSpendStatus,
)

/**
 * Calculates spendable money without dipping into the protected buffer.
 *
 * The result is deliberately kept in the Home feature for now so this card can ship
 * independently. Its BigDecimal inputs and result are compatible with a future domain use case.
 */
internal fun calculateSafeToSpend(
    balance: BigDecimal,
    protectedBuffer: BigDecimal,
): SafeToSpendResult {
    val difference = balance.subtract(protectedBuffer)
    val status = when {
        difference.signum() > 0 -> SafeToSpendStatus.SAFE
        difference.signum() == 0 -> SafeToSpendStatus.ZERO
        else -> SafeToSpendStatus.BUFFER_EXCEEDED
    }

    return SafeToSpendResult(
        amount = difference.max(BigDecimal.ZERO),
        status = status,
    )
}

/**
 * A standalone beginner-friendly explanation of what can be spent while preserving a buffer.
 *
 * It accepts plain financial values instead of a ViewModel or database dependency, so Home can
 * integrate it later without changing the component contract or the Ivy import pipeline.
 */
@Composable
fun SafeToSpendCard(
    balance: BigDecimal,
    protectedBuffer: BigDecimal,
    currency: String,
    modifier: Modifier = Modifier,
    hideBalance: Boolean = false,
) {
    val result = calculateSafeToSpend(balance, protectedBuffer)
    val conceal = hideBalance || com.ivy.design.system.LocalFinancialVisibility.current.hidden
    val visualStyle = (if (conceal) SafeToSpendStatus.ZERO else result.status).visualStyle()

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = JvySpacing.PageGutter)
            .background(visualStyle.background, UI.shapes.r3)
            .testTag("safe_to_spend_card"),
    ) {
        Spacer(Modifier.height(JvySpacing.Group))

        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = JvySpacing.Group),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                modifier = Modifier.weight(1f),
                text = "Safe to spend",
                style = UI.typo.b1.style(
                    color = visualStyle.textColor,
                    fontWeight = FontWeight.ExtraBold,
                ),
            )
            com.ivy.design.system.JvySectionHelp(
                HelpStrings.string.help_safe_title,
                HelpStrings.string.help_safe_body,
                HelpStrings.string.help_safe_example,
                HelpStrings.string.help_safe_why,
                info = true,
            )
        }
        Spacer(Modifier.height(JvySpacing.Tight))

        Row(
            modifier = Modifier.padding(horizontal = JvySpacing.Group),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (conceal) Text(com.ivy.design.system.FinancialVisibility.REDACTED,
                style = com.ivy.design.system.JvyTypography.AmountSmall, color = visualStyle.textColor)
            else AmountCurrencyB1(
                amount = result.amount.toDouble(),
                currency = currency,
                textColor = visualStyle.amountColor,
                amountFontWeight = FontWeight.Bold,
            )
        }

        Spacer(Modifier.height(JvySpacing.Related))

        Text(
            modifier = Modifier.padding(start = JvySpacing.Group, end = JvySpacing.Group, bottom = JvySpacing.Group),
            text = stringResource(if (conceal) HelpStrings.string.help_safe_hidden else result.beginnerMessage()),
            style = UI.typo.b2.style(
                color = visualStyle.messageColor,
                fontWeight = FontWeight.Medium,
            ),
        )
    }
}

private data class SafeToSpendVisualStyle(
    val background: androidx.compose.ui.graphics.Color,
    val textColor: androidx.compose.ui.graphics.Color,
    val amountColor: androidx.compose.ui.graphics.Color,
    val messageColor: androidx.compose.ui.graphics.Color,
)

@Composable
private fun SafeToSpendStatus.visualStyle(): SafeToSpendVisualStyle = when (this) {
    SafeToSpendStatus.SAFE -> SafeToSpendVisualStyle(
        background = UI.colors.medium,
        textColor = UI.colors.pureInverse,
        amountColor = JvyFinanceColors.asset(),
        messageColor = UI.colors.gray,
    )

    SafeToSpendStatus.ZERO -> SafeToSpendVisualStyle(
        background = UI.colors.medium,
        textColor = UI.colors.pureInverse,
        amountColor = UI.colors.gray,
        messageColor = UI.colors.gray,
    )

    SafeToSpendStatus.BUFFER_EXCEEDED -> SafeToSpendVisualStyle(
        background = UI.colors.medium,
        textColor = UI.colors.pureInverse,
        amountColor = MaterialTheme.colorScheme.error,
        messageColor = UI.colors.gray,
    )
}

private fun SafeToSpendResult.beginnerMessage(): Int = when (status) {
    SafeToSpendStatus.SAFE -> HelpStrings.string.help_safe_available
    SafeToSpendStatus.ZERO -> HelpStrings.string.help_safe_zero
    SafeToSpendStatus.BUFFER_EXCEEDED -> HelpStrings.string.help_safe_short
}
