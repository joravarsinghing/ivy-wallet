package com.ivy.base.file

import org.junit.Assert.assertEquals
import org.junit.Test

class SpreadsheetTextTest {
    @Test fun `formula-like user text is neutralized and ordinary text is preserved`() {
        listOf("=100", "  +123", "\uFEFF-20", "＠example", "\nNote", "\tText").forEach {
            assertEquals("'$it", spreadsheetSafeText(it))
        }
        listOf("", "  Travel", "Payer, Inc.", "900.00").forEach {
            assertEquals(it, spreadsheetSafeText(it))
        }
    }
}
