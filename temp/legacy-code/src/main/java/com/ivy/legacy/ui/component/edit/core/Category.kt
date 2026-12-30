package com.ivy.wallet.ui.edit.core

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.ivy.data.model.Category
import com.ivy.design.system.JvyShapes
import com.ivy.design.system.JvyTypography
import com.ivy.design.system.JvySpacing
import com.ivy.ui.R
import com.ivy.wallet.ui.theme.components.ItemIconSDefaultIcon
import com.ivy.wallet.ui.theme.findContrastTextColor
import com.ivy.wallet.ui.theme.toComposeColor

@Deprecated("Old design system. Use `:ivy-design` and Material3")
@Composable
fun Category(
    category: Category?,
    onChooseCategory: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = JvySpacing.PageGutter)
            .clip(JvyShapes.Control).background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable(role = Role.Button, onClick = onChooseCategory)
            .heightIn(min = JvySpacing.TouchTarget).padding(JvySpacing.ActionInset),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (category == null) {
            Icon(Icons.Filled.Add, contentDescription = null)
        } else {
            val background = category.color.value.toComposeColor()
            Box(Modifier.size(24.dp).background(background, CircleShape), contentAlignment = Alignment.Center) {
                ItemIconSDefaultIcon(
                    modifier = Modifier.size(16.dp),
                    iconName = category.icon?.id,
                    defaultIcon = R.drawable.ic_custom_category_s,
                    tint = findContrastTextColor(background),
                )
            }
        }
        Spacer(Modifier.width(JvySpacing.Related))
        Text(category?.name?.value ?: stringResource(R.string.add_category), style = JvyTypography.Body)
    }
}
