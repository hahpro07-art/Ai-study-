package com.example.data.backup

import java.io.File
import org.junit.Assert.*
import org.junit.Test

class ArchiveCipherTest {
    @Test fun roundTripAcrossDevicesAndRejectWrongAccountOrIncompleteArchive() {
        val dir = kotlin.io.path.createTempDirectory().toFile()
        try {
            val src = File(dir, "src").apply { writeBytes(ByteArray(1200000) { it.toByte() }) }
            val sealedFile = File(dir, "sealed")
            val restored = File(dir, "out")
            val key = ByteArray(32) { it.toByte() }
            ArchiveCipher(key, "alice", "s1").seal(src, sealedFile)
            val reader = ArchiveCipher(key.copyOf(), "alice", "s1")
            reader.open(sealedFile, restored)
            assertArrayEquals(src.readBytes(), restored.readBytes())
            restored.delete()
            for (wrong in listOf(ArchiveCipher(key,"bob","s1"), ArchiveCipher(key,"alice","s2"))) {
                assertTrue(runCatching { wrong.open(sealedFile, restored) }.isFailure)
                assertFalse(restored.exists())
            }
            java.io.RandomAccessFile(sealedFile,"rw").use { it.setLength(it.length()-1) }
            assertTrue(runCatching { reader.open(sealedFile, restored) }.isFailure)
            assertFalse(restored.exists())
        } finally { dir.deleteRecursively() }
    }
}
