package com.example.data.backup

import org.junit.Assert.*
import org.junit.Test

class DriveBackupLinkTest {
    private val id = "1JiMVK1Wm7HpgD5-AlvXyURXPBs-gGXsU"
    @Test fun acceptsGoogleDriveLinksAndIds() {
        listOf(id, "https://drive.google.com/file/d/$id/view?usp=sharing",
            "https://drive.google.com/drive/folders/$id",
            "https://drive.google.com/drive/u/0/folders/$id",
            "https://drive.google.com/open?id=$id", "https://drive.google.com/uc?id=$id").forEach {
            assertEquals(id, DriveBackupLink.fileId(it))
        }
    }
    @Test fun rejectsExternalOrAmbiguousLinks() {
        listOf("https://example.com/file/d/$id", "https://drive.google.com.evil.test/file/d/$id",
            "http://drive.google.com/file/d/$id", "https://evil@drive.google.com/file/d/$id",
            "https://drive.google.com/open?id=$id&id=anotherID123", "https://drive.google.com/file/d/%2Fetc/view",
            "https://drive.google.com:444/file/d/$id", "").forEach {
            assertTrue(it, runCatching { DriveBackupLink.fileId(it) }.isFailure)
        }
    }
}
