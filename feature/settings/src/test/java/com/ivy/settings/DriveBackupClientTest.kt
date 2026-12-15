package com.ivy.settings

import java.io.ByteArrayOutputStream
import java.net.URL
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DriveBackupClientTest {
    @Test fun `only the expected HTTPS upload endpoint can receive the bearer token`() {
        assertTrue(isDriveUploadSession(URL("https://www.googleapis.com/upload/drive/v3/files?upload_id=example")))
        listOf(
            "https://www.googleapis.com.example.com/upload/drive/v3/files",
            "http://www.googleapis.com/upload/drive/v3/files",
            "https://www.googleapis.com:8080/upload/drive/v3/files",
            "https://www.googleapis.com/drive/v3/about",
        ).forEach { assertFalse(isDriveUploadSession(URL(it))) }
    }

    @Test fun `verification requires matching file identity size and content checksum`() {
        fun matches(id: String = "file", name: String = "backup.zip", size: Long? = 100, checksum: String = "AABB") =
            matchesDriveBackup(id, name, size, checksum, "backup.zip", 100, "aabb")

        assertTrue(matches())
        assertFalse(matches(id = ""))
        assertFalse(matches(name = "other.zip"))
        assertFalse(matches(size = null))
        assertFalse(matches(size = 101))
        assertFalse(matches(checksum = ""))
    }
    @Test fun `Android restore ignores browser backups and unrelated files`() {
        assertTrue(isAndroidDriveBackup("JvyWallet_Backup_2026-12-15_06-21-04.zip", "application/zip"))
        assertFalse(isAndroidDriveBackup("Jvy_Web_Backup_2026-12-15.json", "application/json"))
        assertFalse(isAndroidDriveBackup("Other.zip", "application/zip"))
    }

    @Test fun `restore accepts only bytes matching the selected Drive metadata`() {
        val bytes = "abc".toByteArray()
        val file = DriveBackupFile("id", "backup.zip", 3, "900150983cd24fb0d6963f7d28e17f72")
        val output = ByteArrayOutputStream()
        copyVerifiedDriveBackup(file, bytes.inputStream(), output)
        assertArrayEquals(bytes, output.toByteArray())
        for (invalid in listOf("ab", "abcd", "bad")) {
            assertThrows(DriveBackupException::class.java) {
                copyVerifiedDriveBackup(file, invalid.byteInputStream(), ByteArrayOutputStream())
            }
        }
        assertThrows(DriveBackupInvalidSize::class.java) {
            copyVerifiedDriveBackup(file.copy(size = 65L * 1024 * 1024), bytes.inputStream(), ByteArrayOutputStream())
        }
    }
}
