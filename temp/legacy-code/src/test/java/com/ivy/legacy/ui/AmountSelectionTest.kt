package com.ivy.wallet.ui.theme.modal.edit

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import org.junit.Assert.assertEquals
import org.junit.Test

class AmountSelectionTest {
    @Test fun reopeningAmountUsesTheConfiguredPrecision() {
        assertEquals("0.000000123456", formatAmountDraft(0.000000123456, 12, 12, java.util.Locale.US))
        assertEquals("623,00", formatAmountDraft(623.0, 2, 2, java.util.Locale.GERMANY))
        assertEquals("0.0000000000123", formatAmountDraft(0.0000000000123, 18, 0, java.util.Locale.US))
    }

    @Test fun replaceFirstDigitWithoutChangingRest() {
        val input = TextFieldValue("600", TextRange(0, 1))
        assertEquals(TextFieldValue("700", TextRange(1)), editAmountDraft(input, "7", '.', 2, false))
        val deleted = editAmountDraft(input, null, '.', 2, false)
        assertEquals("00", deleted.text)
        assertEquals("700", editAmountDraft(deleted, "7", '.', 2, false).text)
    }

    @Test fun quickOverwriteStillWorks() {
        val input = TextFieldValue("623.00", TextRange(0, 6))
        assertEquals("7", editAmountDraft(input, "7", '.', 2, false).text)
        assertEquals("", editAmountDraft(input, null, '.', 2, false).text)
        assertEquals("0.", editAmountDraft(input, ".", '.', 2, false).text)
    }

    @Test fun backspaceRemovesOnlyTheDigitBeforeTheCursor() {
        assertEquals(TextFieldValue("103.52", TextRange(2)), editAmountDraft(
            TextFieldValue("1003.52", TextRange(3)), null, '.', 2, false))
    }

    @Test fun validatesLocalizedPrecisionAndKeepsNegativeSign() {
        val signed = TextFieldValue("-0,12", TextRange(3, 5))
        assertEquals("-0,8", editAmountDraft(signed, "8", ',', 2, true).text)
        val rate = TextFieldValue("1,234567890", TextRange(11))
        assertEquals(rate, editAmountDraft(rate, "1", ',', 9, false))
        assertEquals("1,23456789", editAmountDraft(rate, null, ',', 9, false).text)
    }
}
