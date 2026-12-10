package com.ivy.design.system

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.ivy.ui.R

@Composable
fun JvyExportIcon(modifier: Modifier = Modifier) {
    Icon(painterResource(R.drawable.ic_jvy_export), contentDescription = null, modifier = modifier)
}

@Composable
fun JvyExportLabel(label: String) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(JvySpacing.Related),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        JvyExportIcon(Modifier.size(18.dp))
        Text(label, Modifier.weight(1f, fill = false))
    }
}
