package com.ivy.data.settlements

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.max

class ReceiptImageSizingTest {
    @Test fun `sample size stays at one within twice the target`() {
        assertEquals(1, receiptSampleSize(2560, 1440, 2560))
        assertEquals(1, receiptSampleSize(5120, 2880, 2560))
        assertEquals(2, receiptSampleSize(5121, 2880, 2560))
    }

    @Test fun `sample size is a power of two that bounds the decoded longest edge`() {
        listOf(10_000 to 8_000, 20_000 to 100, 6_000 to 4_000).forEach { (width, height) ->
            val sample = receiptSampleSize(width, height, 2560)
            assertEquals(0, sample and (sample - 1))
            assertTrue(max(width, height) / sample <= 2 * 2560)
        }
    }

    @Test fun `scale never enlarges and fits the longest edge`() {
        assertEquals(1f, receiptScale(2560, 1440, 2560), 0f)
        assertEquals(1f, receiptScale(100, 50, 2560), 0f)
        assertEquals(0.5f, receiptScale(5120, 2880, 2560), 0f)
    }

    @Test fun `invalid dimensions are left alone`() {
        assertEquals(1, receiptSampleSize(0, 100, 2560))
        assertEquals(1f, receiptScale(100, -1, 2560), 0f)
        assertEquals(1, receiptSampleSize(100, 100, 0))
    }
}
