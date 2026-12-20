package com.ivy.data.settlements

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReceiptNameValidationTest {
    @Test fun `accepts names the store can produce`() {
        listOf(
            "Receipt.pdf",
            "IMG_101.jpg",
            "Fuel receipt - March.webp",
            "photo.jpeg",
            "scan.png",
            "animation.gif",
            "camera.heic",
            "modern.avif",
            "legacy.bmp",
            "my_receipt.v2.png",
            "x".repeat(48) + ".pdf",
        ).forEach { assertTrue(it, validReceiptName(it)) }
    }

    @Test fun `rejects names the store cannot produce`() {
        listOf(
            "",
            "   ",
            "Receipt",
            ".pdf",
            "Receipt.",
            "Receipt.PDF",
            "Receipt.Jpg",
            "Receipt.exe",
            "../Receipt.pdf",
            "folder/Receipt.pdf",
            "folder\\Receipt.pdf",
            " Receipt.pdf",
            "Receipt.pdf ",
            "Receipt\u0000.pdf",
            "Receipt.pdf\u0001",
            "x".repeat(49) + ".pdf",
        ).forEach { assertFalse(it, validReceiptName(it)) }
    }

    @Test fun `every supported extension has a MIME type`() {
        listOf("pdf", "jpg", "jpeg", "png", "webp", "gif", "heic", "avif", "bmp").forEach {
            assertTrue(it, receiptExtensionMimeTypes(it).isNotEmpty())
            assertTrue(it, validReceiptName("Receipt.$it"))
        }
        assertTrue(receiptExtensionMimeTypes("txt").isEmpty())
    }

    @Test fun `jpg and jpeg share the stored jpeg type`() {
        assertEquals(setOf("image/jpeg"), receiptExtensionMimeTypes("jpg"))
        assertEquals(receiptExtensionMimeTypes("jpg"), receiptExtensionMimeTypes("jpeg"))
        assertEquals(setOf("image/jpeg"), receiptExtensionMimeTypes("JPG"))
    }

    @Test fun `only canonical UUIDs are accepted`() {
        val uuid = "123e4567-e89b-12d3-a456-426614174000"
        assertTrue(canonicalUuid(uuid))
        assertFalse(canonicalUuid(uuid.uppercase()))
        assertFalse(canonicalUuid(""))
        assertFalse(canonicalUuid("not-a-uuid"))
        assertFalse(canonicalUuid("1-1-1-1-1"))
        assertFalse(canonicalUuid(uuid.dropLast(1)))
    }
}
