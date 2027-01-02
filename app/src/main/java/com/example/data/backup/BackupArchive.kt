package com.example.data.backup

import android.util.Base64
import com.example.core.prepareFirebaseAppCheckForRequest
import com.google.crypto.tink.subtle.AesGcmHkdfStreaming
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.functions.FirebaseFunctions
import java.io.File
import kotlinx.coroutines.tasks.await

internal object BackupArchive {
    suspend fun forAccount(uid: String, snapshot: String, create: Boolean): ArchiveCipher {
        val auth = FirebaseAuth.getInstance()
        check(uid.isNotBlank() && uid == auth.currentUser?.uid)
        prepareFirebaseAppCheckForRequest()
        val result = FirebaseFunctions.getInstance().getHttpsCallable("knowraBackupKey")
            .call(mapOf("create" to create)).await().data as Map<*, *>
        check(uid == auth.currentUser?.uid)
        val key = Base64.decode(result["key"] as String, Base64.NO_WRAP)
        return try {
            ArchiveCipher(key, uid, snapshot)
        } finally {
            key.fill(0)
        }
    }
}

internal class ArchiveCipher(key: ByteArray, uid: String, snapshot: String) {
    init { require(key.size == 32 && uid.isNotBlank() && snapshot.isNotBlank()) }
    private val stream = AesGcmHkdfStreaming(key, "HmacSha256", 32, 1024 * 1024, 0)
    private val binding = "knowra-v2:${uid.length}:$uid:$snapshot".toByteArray()

    fun seal(source: File, target: File) {
        source.inputStream().use { input ->
            target.outputStream().use { output ->
                stream.newEncryptingStream(output, binding).use { input.copyTo(it) }
            }
        }
    }

    fun open(source: File, target: File) {
        var complete = false
        try {
            source.inputStream().use { input ->
                stream.newDecryptingStream(input, binding).use { plain ->
                    target.outputStream().use { plain.copyTo(it) }
                }
            }
            complete = true
        } finally {
            if (!complete) target.delete()
        }
    }
}
