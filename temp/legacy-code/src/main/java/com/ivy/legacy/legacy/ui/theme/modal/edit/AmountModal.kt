package com.ivy.wallet.ui.theme.modal.edit

import android.annotation.SuppressLint
import androidx.compose.foundation.background
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalTextInputService
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.ivy.ui.money.GroupedLocalizedDecimalInput
import com.ivy.legacy.utils.normalizeAmount
import com.ivy.wallet.domain.data.IvyCurrency
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ivy.design.l0_system.UI
import com.ivy.design.l0_system.style
import com.ivy.domain.di.FeaturesEntryPoint
import com.ivy.legacy.IvyWalletPreview
import com.ivy.legacy.utils.hideKeyboard
import com.ivy.legacy.utils.localDecimalSeparator
import com.ivy.legacy.utils.onScreenStart
import com.ivy.ui.R
import com.ivy.wallet.ui.theme.Red
import com.ivy.wallet.ui.theme.components.IvyIcon
import com.ivy.wallet.ui.theme.modal.IvyModal
import com.ivy.wallet.ui.theme.modal.ModalPositiveButton
import com.ivy.wallet.ui.theme.modal.modalPreviewActionRowHeight
import dagger.hilt.android.EntryPointAccessors
import java.util.UUID

@SuppressLint("ComposeModifierMissing")
@Suppress("ParameterNaming")
@Deprecated("Old design system. Use `:ivy-design` and Material3")
@Composable
fun BoxWithConstraintsScope.AmountModal(
    id: UUID,
    visible: Boolean,
    currency: String,
    initialAmount: Double?,
    dismiss: () -> Unit,
    showPlusMinus: Boolean = false,
    decimalCountMax: Int = 2,
    Header: (@Composable () -> Unit)? = null,
    amountSpacerTop: Dp = 64.dp,
    onAmountChanged: (Double) -> Unit,
) {
    val isCrypto = IvyCurrency.fromCode(currency)?.isCrypto == true
    val precision = if (isCrypto) maxOf(IvyCurrency.getDecimalPlaces(currency), decimalCountMax)
        else decimalCountMax
    val minDecimals = when {
        isCrypto -> 0
        currency.isBlank() -> precision
        else -> minOf(2, precision)
    }
    var draft by rememberSaveable(id.toString(), stateSaver = TextFieldValue.Saver) {
        val text = initialAmount?.takeIf { it != 0.0 && it.isFinite() }
            ?.let { formatAmountDraft(it, precision, minDecimals) }.orEmpty()
        mutableStateOf(TextFieldValue(text, TextRange(0, text.length)))
    }
    val amount = draft.text
    fun replaceAmount(text: String) {
        draft = TextFieldValue(text, TextRange(0, text.length))
    }

    var calculatorModalVisible by rememberSaveable(id.toString()) {
        mutableStateOf(false)
    }

    IvyModal(
        id = id,
        visible = visible,
        dismiss = dismiss,
        PrimaryAction = {
            IvyIcon(
                modifier = circleButtonModifier(
                    size = 52.dp,
                    onClick = {
                        calculatorModalVisible = true
                    }
                )
                    .testTag("btn_calculator")
                    .padding(all = 4.dp),
                icon = R.drawable.ic_custom_calculator_m,
                tint = UI.colors.pureInverse
            )

            Spacer(Modifier.width(16.dp))

            ModalPositiveButton(
                text = stringResource(R.string.enter),
                iconStart = R.drawable.ic_check
            ) {
                val value = parseAmountDraft(amount)
                if (value != null && value.isFinite()) {
                    onAmountChanged(value)
                    dismiss()
                }
            }
        },
        SecondaryActions = {
            if (showPlusMinus) {
                Row {
                    Spacer(modifier = Modifier.width(24.dp))
                    KeypadCircleButton(
                        text = "+/-",
                        testTag = "plus_minus",
                        fontSize = 22.sp,
                        btnSize = 52.dp,
                        onClick = {
                            when {
                                amount.firstOrNull() == '-' -> {
                                    replaceAmount(amount.drop(1))
                                }

                                amount.isNotEmpty() -> {
                                    replaceAmount("-$amount")
                                }
                            }
                        }
                    )
                }
            }
        }
    ) {
        Header?.invoke()

        Spacer(Modifier.height(amountSpacerTop))

        val rootView = LocalView.current
        onScreenStart {
            hideKeyboard(rootView)
        }

        EditableAmountValue(draft, currency) {
            if (isAmountDraft(it.text, localDecimalSeparator().single(), precision,
                    showPlusMinus || amount.startsWith('-'))) draft = it
        }

        Spacer(Modifier.height(10.dp))

        val separator = localDecimalSeparator().single()
        fun applyKey(key: String?) {
            draft = editAmountDraft(draft, key, separator, precision, showPlusMinus || amount.startsWith('-'))
        }
        AmountKeyboard(horizontalPadding = 40.dp, forCalculator = false,
            onNumberPressed = { applyKey(it) },
            onDecimalPoint = { applyKey(separator.toString()) },
            onBackspace = { applyKey(null) })

        Spacer(Modifier.height(24.dp))
    }

    CalculatorModal(
        visible = calculatorModalVisible,
        initialAmount = parseAmountDraft(amount),
        currency = currency,
        dismiss = {
            calculatorModalVisible = false
        },
        onCalculation = {
            if (it.isFinite()) {
                replaceAmount(formatAmountDraft(it, precision, minDecimals))
            }
        }
    )
}

@Composable
internal fun EditableAmountValue(value: TextFieldValue, currency: String, onChange: (TextFieldValue) -> Unit) {
    val label = stringResource(R.string.jvy_editable_amount)
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CompositionLocalProvider(LocalTextInputService provides null) {
            BasicTextField(
                value = value,
                onValueChange = onChange,
                modifier = Modifier.weight(1f, fill = false).heightIn(min = 48.dp)
                    .testTag("editable_amount").semantics { contentDescription = label },
                singleLine = true,
                textStyle = UI.typo.nH2.style(fontWeight = FontWeight.Bold, color = UI.colors.pureInverse)
                    .copy(textAlign = TextAlign.End),
                cursorBrush = SolidColor(UI.colors.pureInverse),
                visualTransformation = GroupedLocalizedDecimalInput(Locale.getDefault()),
                decorationBox = { inner -> Box(contentAlignment = Alignment.CenterEnd) { inner() } },
            )
        }
        Text(currency, Modifier.padding(start = 4.dp),
            style = UI.typo.nH2.style(color = UI.colors.pureInverse))
    }
}

internal fun formatAmountDraft(amount: Double, precision: Int, minDecimals: Int, locale: Locale = Locale.getDefault()): String =
    DecimalFormat("0", DecimalFormatSymbols.getInstance(locale)).apply {
        isGroupingUsed = false
        maximumFractionDigits = precision
        minimumFractionDigits = minDecimals
    }.format(amount)

private fun parseAmountDraft(amount: String): Double? = amount.normalizeAmount().map { char ->
    if (char.isDigit()) char.digitToInt().digitToChar() else char
}.joinToString("").toDoubleOrNull()?.takeIf { it.isFinite() }

internal fun isAmountDraft(text: String, separator: Char, precision: Int, allowNegative: Boolean): Boolean {
    val unsigned = if (allowNegative) text.removePrefix("-") else text
    val parts = unsigned.split(separator)
    return parts.size <= 2 && parts.all { part -> part.all(Char::isDigit) } &&
        (parts.getOrNull(1)?.length ?: 0) <= precision
}

internal fun editAmountDraft(value: TextFieldValue, key: String?, separator: Char,
    precision: Int, allowNegative: Boolean): TextFieldValue {
    val start = value.selection.min
    val end = value.selection.max
    val from = if (key == null && start == end) (start - 1).coerceAtLeast(0) else start
    val replacement = key.orEmpty()
    var text = value.text.replaceRange(from, end, replacement)
    var cursor = from + replacement.length
    if (text.startsWith(separator)) {
        text = "0$text"
        cursor++
    }
    if (text.startsWith("-$separator")) {
        text = "-0" + text.drop(1)
        if (cursor > 0) cursor++
    }
    if (!isAmountDraft(text, separator, precision, allowNegative)) return value
    return TextFieldValue(text, TextRange(cursor))
}

@SuppressLint(
    "ComposeContentEmitterReturningValues",
    "ComposeMultipleContentEmitters",
    "ComposeModifierMissing",
)
@Suppress("ParameterNaming")
@Composable
fun AmountKeyboard(
    forCalculator: Boolean,
    onNumberPressed: (String) -> Unit,
    onDecimalPoint: () -> Unit,
    horizontalPadding: Dp = 0.dp,
    ZeroRow: (@Composable RowScope.() -> Unit)? = null,
    FirstRowExtra: (@Composable RowScope.() -> Unit)? = null,
    SecondRowExtra: (@Composable RowScope.() -> Unit)? = null,
    ThirdRowExtra: (@Composable RowScope.() -> Unit)? = null,
    FourthRowExtra: (@Composable RowScope.() -> Unit)? = null,
    onBackspace: () -> Unit,
) {
    /**
     * Retrieve `features` via EntryPointAccessors. `isStandardLayout` is stable and
     * only changes via settings, so there isn't unnecessary recompositions.
     * `isStandardLayout` doesn't change while the keyboard is shown.
     * `AmountKeyboard` is self-contained, making it easy to reuse without passing parameters.
     * Layout changes are rare, so recomposition has minimal impact on performance.
     **/

    val context = LocalContext.current
    val features = remember {
        EntryPointAccessors.fromApplication(
            context.applicationContext,
            FeaturesEntryPoint::class.java
        ).getFeatures()
    }
    val isStandardLayout = features.standardKeypadLayout.asEnabledState()

    // Decide the order of the numbers based on the keypad layout
    val countButtonValues = if (isStandardLayout) {
        listOf(
            listOf("1", "2", "3"),
            listOf("4", "5", "6"),
            listOf("7", "8", "9"),
        )
    } else { // Calculator like numeric keypad layout
        listOf(
            listOf("7", "8", "9"),
            listOf("4", "5", "6"),
            listOf("1", "2", "3"),
        )
    }

    if (ZeroRow != null) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = horizontalPadding),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            ZeroRow.invoke(this)
        }

        Spacer(Modifier.height(8.dp))
    }

    // Loop through the rows to create CircleNumberButtons
    countButtonValues.forEachIndexed { rowIndex, rowNumbers ->
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = horizontalPadding),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            rowNumbers.forEach { num ->
                CircleNumberButton(
                    forCalculator = forCalculator,
                    value = num,
                    onNumberPressed = onNumberPressed
                )
            }

            when (rowIndex) {
                0 -> FirstRowExtra?.invoke(this)
                1 -> SecondRowExtra?.invoke(this)
                2 -> ThirdRowExtra?.invoke(this)
            }
        }

        Spacer(Modifier.height(8.dp))
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalPadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceEvenly
    ) {
        KeypadCircleButton(
            text = localDecimalSeparator(),
            testTag = if (forCalculator) {
                "calc_key_decimal_separator"
            } else {
                "key_decimal_separator"
            }
        ) {
            onDecimalPoint()
        }

        CircleNumberButton(
            forCalculator = forCalculator,
            value = "0",
            onNumberPressed = onNumberPressed
        )

        IvyIcon(
            modifier = circleButtonModifier(onClick = onBackspace)
                .padding(all = 24.dp)
                .testTag("key_del"),
            icon = R.drawable.ic_backspace,
            tint = Red
        )

        FourthRowExtra?.invoke(this)
    }
}

@Composable
@Suppress("ParameterNaming")
fun CircleNumberButton(
    forCalculator: Boolean,
    value: String,
    onNumberPressed: (String) -> Unit,
) {
    KeypadCircleButton(
        text = value,
        testTag = if (forCalculator) {
            "calc_key_$value"
        } else {
            "key_$value"
        },
        onClick = {
            onNumberPressed(value)
        }
    )
}

@SuppressLint("ComposeModifierMissing")
@Composable
fun KeypadCircleButton(
    text: String,
    testTag: String,
    textColor: Color = UI.colors.pureInverse,
    fontSize: TextUnit = 32.sp,
    btnSize: Dp = 80.dp,
    onClick: () -> Unit,
) {
    Text(
        modifier = circleButtonModifier(size = btnSize, onClick = onClick)
            .testTag(testTag),
        text = text,
        fontSize = fontSize,
        style = UI.typo.nH2.style(
            color = textColor,
            fontWeight = FontWeight.Bold
        ).copy(
            textAlign = TextAlign.Center
        )
    )
}

@SuppressLint("ComposableModifierFactory", "ModifierFactoryExtensionFunction")
@Composable
private fun circleButtonModifier(
    size: Dp = 80.dp,
    onClick: () -> Unit,
): Modifier {
    return Modifier
        .size(size)
        .clip(CircleShape)
        .clickable(
            onClick = onClick
        )
        .background(UI.colors.pure, UI.shapes.rFull)
        .border(2.dp, UI.colors.medium, UI.shapes.rFull)
        .wrapContentHeight()
}

@Preview
@Composable
private fun Preview() {
    IvyWalletPreview {
        BoxWithConstraints(
            modifier = Modifier.padding(bottom = modalPreviewActionRowHeight())
        ) {
            AmountModal(
                id = UUID.randomUUID(),
                visible = true,
                currency = "BGN",
                initialAmount = null,
                dismiss = { }
            ) {
            }
        }
    }
}
