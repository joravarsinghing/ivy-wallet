package com.ivy.data.settlements

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class ReceiptFilenameTest {
    @Test fun `rename preserves the format and stable proof ID`() {
        val receipt = ClaimReceipt("123", "IMG_101.pdf")
        val renamed = receipt.copy(name = renamedReceiptName(" Fuel receipt - March ", receipt.extension))

        assertEquals("Fuel receipt - March.pdf", renamed.name)
        assertEquals(receipt.proofId, renamed.proofId)
        assertEquals("P-123-Fuel receipt - March.pdf", renamed.exportName)
    }

    @Test fun `rejects path separators and empty stems`() {
        listOf("../receipt", "folder\\receipt", "...", " ", "x".repeat(49)).forEach {
            assertFalse(validReceiptStem(it))
        }
    }
}
