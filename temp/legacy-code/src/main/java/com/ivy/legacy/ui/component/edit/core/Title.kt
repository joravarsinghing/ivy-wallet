package com.ivy.wallet.ui.edit.core

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.ivy.base.model.TransactionType
import com.ivy.design.system.JvyOutlinedButton
import com.ivy.design.system.JvySpacing
import com.ivy.legacy.IvyWalletComponentPreview
import com.ivy.legacy.utils.selectEndTextFieldValue
import com.ivy.ui.R
import com.ivy.wallet.domain.deprecated.logic.SUGGESTIONS_LIMIT
import com.ivy.wallet.ui.theme.components.IvyTitleTextField
import kotlinx.coroutines.launch
import java.util.UUID

@Deprecated("Old design system. Use `:ivy-design` and Material3")
@Suppress("ParameterNaming")
@Composable
fun ColumnScope.Title(
    type: TransactionType,
    titleFocus: FocusRequester,
    initialTransactionId: UUID?,
    titleTextFieldValue: TextFieldValue,
    setTitleTextFieldValue: (TextFieldValue) -> Unit,
    suggestions: Set<String>,
    onTitleChanged: (String?) -> Unit,
    scrollState: ScrollState? = null,
    onNext: () -> Unit,
) {
    var titleFocused by remember { mutableStateOf(false) }
    var typing by remember { mutableStateOf(false) }
    var keyboardWasVisible by remember { mutableStateOf(false) }
    val keyboardVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    LaunchedEffect(keyboardVisible) {
        if (keyboardWasVisible && !keyboardVisible) typing = false
        keyboardWasVisible = keyboardVisible
    }
    IvyTitleTextField(
        modifier = Modifier
            .padding(horizontal = JvySpacing.PageGutter)
            .focusRequester(titleFocus)
            .onFocusChanged {
                titleFocused = it.isFocused
                if (!it.isFocused) typing = false
            },
        dividerModifier = Modifier
            .padding(horizontal = 24.dp),
        value = titleTextFieldValue,
        hint = when (type) {
            TransactionType.INCOME -> stringResource(R.string.income_title)
            TransactionType.EXPENSE -> stringResource(R.string.expense_title)
            TransactionType.TRANSFER -> stringResource(R.string.transfer_title)
        },
        keyboardOptions = KeyboardOptions(
            autoCorrect = true,
            keyboardType = KeyboardType.Text,
            imeAction = ImeAction.Next,
            capitalization = KeyboardCapitalization.Sentences
        ),
        keyboardActions = KeyboardActions(
            onNext = {
                typing = false
                onNext()
            }
        )
    ) {
        val changed = it.text != titleTextFieldValue.text
        setTitleTextFieldValue(it)
        if (changed) {
            typing = it.text.isNotBlank()
            onTitleChanged(it.text)
        }
    }

    val coroutineScope = rememberCoroutineScope()
    Suggestions(
        suggestions = if (titleFocused && typing) suggestions else emptySet(),
    ) { suggestion ->
        typing = false
        setTitleTextFieldValue(selectEndTextFieldValue(suggestion))
        onTitleChanged(suggestion)

        coroutineScope.launch {
            // scroll to top for better UX
            scrollState?.animateScrollTo(0)
        }
    }
}

@Composable
private fun Suggestions(
    suggestions: Set<String>,
    onClick: (String) -> Unit
) {
    if (suggestions.isEmpty()) return
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = JvySpacing.PageGutter, vertical = JvySpacing.Related),
        verticalArrangement = Arrangement.spacedBy(JvySpacing.Related),
    ) {
        for (suggestion in suggestions.take(SUGGESTIONS_LIMIT)) {
            JvyOutlinedButton(onClick = { onClick(suggestion) }, modifier = Modifier.fillMaxWidth()) {
                Text(suggestion)
            }
        }
    }
}

@Preview
@Composable
private fun PreviewTitleWithSuggestions() {
    IvyWalletComponentPreview {
        Column {
            Title(
                type = TransactionType.EXPENSE,
                titleFocus = FocusRequester(),
                initialTransactionId = null,
                titleTextFieldValue = selectEndTextFieldValue(""),
                setTitleTextFieldValue = {},
                suggestions = setOf(
                    "Tabu",
                    "Harem",
                    "Club 35"
                ),
                onTitleChanged = {}
            ) {
            }
        }
    }
}
