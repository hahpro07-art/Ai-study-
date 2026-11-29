package com.example.experimental.memory

import com.example.experimental.documents.ExperimentalDocumentChunk
import com.example.experimental.providers.ExperimentalChatMessage
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Isolated Experimental Storage & Memory Manager (Section 8).
 *
 * Strict Non-Interference Guarantees:
 * 1. NEVER writes to production Room tables (`study_local_db`) or Firebase Firestore collections.
 * 2. Enforces strict per-user (`userId`) and per-document (`documentId`) isolation: User A cannot
 *    read or search User B's document chunks or conversation history.
 * 3. If [storageRootDir] is provided, persists records only inside a dedicated subdirectory
 *    `experimental_ai_storage_<namespace>/`.
 * 4. Supports explicit one-call deletion of experimental data (`clearUserExperimentalData`,
 *    `clearAllExperimentalData`).
 */
class ExperimentalMemory(
    private val storageRootDir: File? = null,
    private val namespaceProvider: () -> String = { "exp_v1" }
) {
    // Key: "userId::sessionId"
    private val conversationStore = ConcurrentHashMap<String, MutableList<ExperimentalChatMessage>>()

    // Key: "userId::documentId"
    private val documentChunkStore = ConcurrentHashMap<String, List<ExperimentalDocumentChunk>>()

    fun saveDocumentChunks(
        userId: String,
        documentId: String,
        chunks: List<ExperimentalDocumentChunk>
    ) {
        val safeUser = sanitizeId(userId)
        val safeDoc = sanitizeId(documentId)
        val key = "$safeUser::$safeDoc"
        documentChunkStore[key] = chunks.toList()
        persistChunksToDiskIfConfigured(safeUser, safeDoc, chunks)
    }

    fun getDocumentChunks(userId: String, documentId: String): List<ExperimentalDocumentChunk> {
        val safeUser = sanitizeId(userId)
        val safeDoc = sanitizeId(documentId)
        val key = "$safeUser::$safeDoc"
        documentChunkStore[key]?.let { return it }

        val loaded = loadChunksFromDiskIfConfigured(safeUser, safeDoc)
        if (loaded.isNotEmpty()) {
            documentChunkStore[key] = loaded
        }
        return loaded
    }

    fun getAllUserChunks(userId: String): List<ExperimentalDocumentChunk> {
        val safeUser = sanitizeId(userId)
        val prefix = "$safeUser::"
        return documentChunkStore.entries
            .filter { it.key.startsWith(prefix) }
            .flatMap { it.value }
    }

    fun appendConversationTurn(
        userId: String,
        sessionId: String,
        userMessage: ExperimentalChatMessage,
        assistantMessage: ExperimentalChatMessage
    ) {
        val safeUser = sanitizeId(userId)
        val safeSession = sanitizeId(sessionId)
        val key = "$safeUser::$safeSession"
        val list = conversationStore.getOrPut(key) { mutableListOf() }
        synchronized(list) {
            list.add(userMessage)
            list.add(assistantMessage)
        }
    }

    fun getConversationHistory(userId: String, sessionId: String): List<ExperimentalChatMessage> {
        val safeUser = sanitizeId(userId)
        val safeSession = sanitizeId(sessionId)
        val key = "$safeUser::$safeSession"
        val list = conversationStore[key] ?: return emptyList()
        return synchronized(list) { list.toList() }
    }

    fun clearUserExperimentalData(userId: String) {
        val safeUser = sanitizeId(userId)
        val prefix = "$safeUser::"
        conversationStore.keys.removeIf { it.startsWith(prefix) }
        documentChunkStore.keys.removeIf { it.startsWith(prefix) }
        resolveNamespaceDir()?.resolve(safeUser)?.deleteRecursively()
    }

    fun clearDocumentIndex(userId: String, documentId: String) {
        val safeUser = sanitizeId(userId)
        val safeDoc = sanitizeId(documentId)
        documentChunkStore.remove("$safeUser::$safeDoc")
        resolveNamespaceDir()?.resolve(safeUser)?.resolve("doc_$safeDoc.tsv")?.delete()
    }

    fun clearAllExperimentalData() {
        conversationStore.clear()
        documentChunkStore.clear()
        resolveNamespaceDir()?.deleteRecursively()
    }

    private fun resolveNamespaceDir(): File? {
        val root = storageRootDir ?: return null
        val ns = sanitizeId(namespaceProvider())
        return File(root, "experimental_ai_storage_$ns")
    }

    private fun persistChunksToDiskIfConfigured(
        safeUser: String,
        safeDoc: String,
        chunks: List<ExperimentalDocumentChunk>
    ) {
        val userDir = resolveNamespaceDir()?.resolve(safeUser) ?: return
        runCatching {
            if (!userDir.exists()) userDir.mkdirs()
            val lines = chunks.map { c ->
                val escapedText = c.text.replace("\\", "\\\\").replace("\n", "\\n").replace("\t", "\\t")
                val escapedHeading = c.sectionHeading.replace("\n", " ").replace("\t", " ")
                listOf(
                    c.chunkId,
                    c.documentId,
                    c.documentName,
                    c.pageNumber.toString(),
                    escapedHeading,
                    c.startCharOffsetInPage.toString(),
                    c.endCharOffsetInPage.toString(),
                    c.containsTable.toString(),
                    escapedText
                ).joinToString("\t")
            }
            File(userDir, "doc_$safeDoc.tsv").writeText(lines.joinToString("\n"))
        }
    }

    private fun loadChunksFromDiskIfConfigured(
        safeUser: String,
        safeDoc: String
    ): List<ExperimentalDocumentChunk> {
        val file = resolveNamespaceDir()?.resolve(safeUser)?.resolve("doc_$safeDoc.tsv")
            ?: return emptyList()
        if (!file.exists()) return emptyList()
        return runCatching {
            file.readLines().mapNotNull { line ->
                if (line.isBlank()) return@mapNotNull null
                val parts = line.split('\t', limit = 9)
                if (parts.size < 9) return@mapNotNull null
                val unescapedText = parts[8].replace("\\n", "\n").replace("\\t", "\t").replace("\\\\", "\\")
                ExperimentalDocumentChunk(
                    chunkId = parts[0],
                    documentId = parts[1],
                    documentName = parts[2],
                    pageNumber = parts[3].toIntOrNull() ?: 1,
                    sectionHeading = parts[4],
                    startCharOffsetInPage = parts[5].toIntOrNull() ?: 0,
                    endCharOffsetInPage = parts[6].toIntOrNull() ?: 0,
                    containsTable = parts[7].toBooleanStrictOrNull() ?: false,
                    text = unescapedText
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun sanitizeId(raw: String): String {
        val cleaned = raw.replace(Regex("""[^a-zA-Z0-9_\-]"""), "_")
        return cleaned.ifBlank { "anonymous" }
    }
}

