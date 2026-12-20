package com.ivy.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.ivy.design.system.JvyShapes
import com.ivy.design.system.JvySpacing
import com.ivy.design.system.JvyTypography
import com.ivy.design.system.LocalFinancialVisibility

@Composable
internal fun FinancialHealthHomeCard(state: MoneyComingUpState, hideBalance: Boolean, open: () -> Unit) {
    val concealed = hideBalance || LocalFinancialVisibility.current.hidden
    val message = when {
        !concealed && state.firstShortfallDate != null -> R.string.financial_health_home_shortfall
        else -> R.string.financial_health_home_review
    }
    OutlinedCard(
        onClick = open,
        modifier = Modifier.fillMaxWidth().padding(
            start = JvySpacing.PageGutter, end = JvySpacing.PageGutter, top = JvySpacing.Group,
        ),
        shape = JvyShapes.Card,
    ) {
        Column(Modifier.padding(JvySpacing.Group), verticalArrangement = Arrangement.spacedBy(JvySpacing.Tight)) {
            Text(stringResource(R.string.financial_health_title), style = JvyTypography.SectionTitle)
            Text(stringResource(message), style = JvyTypography.Supporting)
        }
    }
}
