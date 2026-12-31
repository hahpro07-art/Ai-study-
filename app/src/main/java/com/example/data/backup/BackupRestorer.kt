package com.example.data.backup

import android.content.Context
import android.util.Log
import androidx.room.withTransaction
import com.example.core.PreferencesRepository
import com.example.data.local.StudyLocalDatabase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

/**
 * Pure-Kotlin conflict resolution merge engine for deterministic restore behavior & unit testing.
 */
object RestoreMergeEngine {

    fun mergeDatabaseSnapshots(
        local: BackupDatabaseSnapshot,
        remote: BackupDatabaseSnapshot,
        strategy: ConflictResolutionStrategy
    ): BackupDatabaseSnapshot {
        if (strategy == ConflictResolutionStrategy.REPLACE_LOCAL) {
            return remote
        }
        return BackupDatabaseSnapshot(
            dbSchemaVersion = maxOf(local.dbSchemaVersion, remote.dbSchemaVersion),
            exportedAtMillis = maxOf(local.exportedAtMillis, remote.exportedAtMillis),
            firebaseUid = remote.firebaseUid.ifBlank { local.firebaseUid },
            subjects = mergeByKey(local.subjects, remote.subjects, strategy, { it.id }, { it.updatedAtMillis }),
            pdfFiles = mergeByKey(local.pdfFiles, remote.pdfFiles, strategy, { it.id }, { it.addedAtMillis }),
            pdfPages = mergeByKey(local.pdfPages, remote.pdfPages, strategy, { "${it.pdfFileId}::${it.pageNumber}" }, { 0L }),
            pdfChunks = mergeByKey(local.pdfChunks, remote.pdfChunks, strategy, { "${it.pdfFileId}::${it.pageNumber}::${it.chunkIndex}" }, { 0L }),
            pdfAnnotations = mergeByKey(local.pdfAnnotations, remote.pdfAnnotations, strategy, { it.id }, { it.updatedAtMillis }),
            artifacts = mergeByKey(local.artifacts, remote.artifacts, strategy, { it.id }, { it.updatedAtMillis }),
            flashcards = mergeByKey(local.flashcards, remote.flashcards, strategy, { it.id }, { it.updatedAtMillis }),
            quizResults = mergeByKey(local.quizResults, remote.quizResults, strategy, { it.id }, { it.createdAtMillis }),
            conversations = mergeByKey(local.conversations, remote.conversations, strategy, { it.id }, { it.updatedAtMillis }),
            chatMessages = mergeByKey(local.chatMessages, remote.chatMessages, strategy, { it.id }, { it.createdAtMillis }),
            activities = mergeByKey(local.activities, remote.activities, strategy, { it.id }, { it.createdAtMillis }),
            homeworkSolutions = mergeByKey(local.homeworkSolutions, remote.homeworkSolutions, strategy, { it.id }, { it.createdAtMillis }),
            topicMastery = mergeByKey(local.topicMastery, remote.topicMastery, strategy, { "${it.subjectId}::${it.topicKey}" }, { it.lastTestedAtMillis }),
            courseTopics = mergeByKey(local.courseTopics, remote.courseTopics, strategy, { it.id }, { it.updatedAtMillis }),
            extractionReports = mergeByKey(local.extractionReports, remote.extractionReports, strategy, { it.subjectId }, { it.updatedAtMillis }),
            autonomousSessions = mergeByKey(local.autonomousSessions, remote.autonomousSessions, strategy, { it.subjectId }, { it.updatedAtMillis }),
            subjectMemories = mergeByKey(local.subjectMemories, remote.subjectMemories, strategy, { it.subjectId }, { it.updatedAtMillis }),
            documentAiMemories = mergeByKey(local.documentAiMemories, remote.documentAiMemories, strategy, { it.pdfFileId }, { it.updatedAtMillis }),
            documentBlocks = mergeByKey(local.documentBlocks, remote.documentBlocks, strategy, { it.blockId }, { it.updatedAtMillis }),
            semanticChunks = mergeByKey(local.semanticChunks, remote.semanticChunks, strategy, { it.chunkId }, { it.updatedAtMillis }),
            knowledgeMaps = mergeByKey(local.knowledgeMaps, remote.knowledgeMaps, strategy, { it.documentId }, { it.updatedAtMillis }),
            knowledgeTopics = mergeByKey(local.knowledgeTopics, remote.knowledgeTopics, strategy, { it.topicId }, { it.updatedAtMillis }),
            documentCoverages = mergeByKey(local.documentCoverages, remote.documentCoverages, strategy, { it.documentId }, { it.updatedAtMillis }),
            topicExplanations = mergeByKey(local.topicExplanations, remote.topicExplanations, strategy, { it.explanationId }, { it.updatedAtMillis }),
            topicExplanationVersions = mergeByKey(local.topicExplanationVersions, remote.topicExplanationVersions, strategy, { it.versionId }, { it.createdAtMillis }),
            pageCheckpoints = mergeByKey(local.pageCheckpoints, remote.pageCheckpoints, strategy, { it.checkpointId }, { it.updatedAtMillis }),
            processingJobs = mergeByKey(local.processingJobs, remote.processingJobs, strategy, { it.documentId }, { it.updatedAtMillis }),
            teachingLearningProgress = mergeByKey(local.teachingLearningProgress, remote.teachingLearningProgress, strategy, { it.progressKey }, { it.updatedAtMillis }),
            teachingSectionProgress = mergeByKey(local.teachingSectionProgress, remote.teachingSectionProgress, strategy, { it.id }, { it.updatedAtMillis }),
            teachingDuplicateFindings = mergeByKey(local.teachingDuplicateFindings, remote.teachingDuplicateFindings, strategy, { it.id }, { it.updatedAtMillis })
        )
    }

    private fun <T> mergeByKey(
        localList: List<T>,
        remoteList: List<T>,
        strategy: ConflictResolutionStrategy,
        keyOf: (T) -> String,
        timestampOf: (T) -> Long
    ): List<T> {
        val merged = LinkedHashMap<String, T>()
        localList.forEach { merged[keyOf(it)] = it }
        for (remoteItem in remoteList) {
            val key = keyOf(remoteItem)
            val existing = merged[key]
            if (existing == null) {
                merged[key] = remoteItem
            } else {
                when (strategy) {
                    ConflictResolutionStrategy.REPLACE_LOCAL -> merged[key] = remoteItem
                    ConflictResolutionStrategy.SKIP_EXISTING -> { /* keep local */ }
                    ConflictResolutionStrategy.KEEP_NEWER -> {
                        if (timestampOf(remoteItem) >= timestampOf(existing)) {
                            merged[key] = remoteItem
                        }
                    }
                }
            }
        }
        return merged.values.toList()
    }
}

/**
 * Safe, verified, transactional backup restorer with automatic rollback on failure:
 * 1. Downloads snapshot archive into a temporary staging directory.
 * 2. Verifies SHA-256 checksum & schema compatibility BEFORE extracting.
 * 3. Extracts with strict Zip Slip / path-traversal protection.
 * 4. Downloads missing/modified binary files and verifies every asset SHA-256.
 * 5. Copies binary files into app storage with rollback backups for overwritten files.
 * 6. Executes transactional Room restoration (`withTransaction`) in foreign-key parent-first order.
 * 7. Restores safe preferences (NEVER overwriting API keys or auth tokens).
 * 8. On ANY failure, Room rolls back its transaction and overwritten files are restored automatically.
 */
class BackupRestorer(
    private val context: Context,
    private val database: StudyLocalDatabase,
    private val preferencesRepository: PreferencesRepository
) {
    companion object {
        private const val TAG = "ScholarAI_Restorer"
    }

    suspend fun restoreSnapshot(
        provider: CloudStorageProvider,
        manifest: BackupManifest,
        snapshot: BackupSnapshotEntry,
        strategy: ConflictResolutionStrategy,
        onProgress: (BackupProgress) -> Unit,
        folderIds: RemoteFolderIds = RemoteFolderIds(),
        localDeletedSubjectIds: Set<String> = emptySet(),
        localDeletedPdfIds: Set<String> = emptySet(),
        isAuthorized: () -> Boolean = { true },
        legacyTargetUid: String? = null,
        verifyLegacyAsset: (suspend (BackupFileAsset) -> Unit)? = null
    ): RestoreResult = withContext(Dispatchers.IO) {
        val stagingDir = File(context.cacheDir, "backup_restore_${UUID.randomUUID().toString().take(8)}")
        val rollbackFilesDir = File(stagingDir, "rollback_files")
        var databaseCommitted = false
        val overwrittenTargets = mutableListOf<Pair<File, File?>>() // target -> backupCopy (null if newly created)
        stagingDir.mkdirs()
        rollbackFilesDir.mkdirs()

        try {
            check(isAuthorized()) { "Account changed during restore" }
            BackupVerifier.validateManifestCompatibility(manifest).getOrThrow()
            BackupVerifier.validateSnapshotSchema(snapshot).getOrThrow()
            if (legacyTargetUid != null) {
                check(verifyLegacyAsset != null) { "Legacy ownership verification is required" }
                LegacyBackupPolicy.validateSnapshot(manifest, snapshot)
            }

            // Step 1: Download metadata archive into staging
            onProgress(
                BackupProgress(
                    state = BackupState.RESTORING,
                    fraction = 0.12f,
                    messageAr = "جارٍ تنزيل أرشيف النسخة الاحتياطية...",
                    messageEn = "Downloading backup archive..."
                )
            )
            val archiveFile = File(stagingDir, "downloaded_snapshot.zip")
            provider.downloadFileStreaming(
                remoteFileId = snapshot.archiveRemoteFileId,
                destinationFile = archiveFile
            ).getOrThrow()

            // Step 2: Verify archive SHA-256 integrity BEFORE extracting
            onProgress(
                BackupProgress(
                    state = BackupState.VERIFYING,
                    fraction = 0.25f,
                    messageAr = "جارٍ التحقق من سلامة الأرشيف (SHA-256)...",
                    messageEn = "Verifying archive integrity (SHA-256)..."
                )
            )
            if (legacyTargetUid != null) check(archiveFile.length() == snapshot.archiveSizeBytes) { "Backup archive size does not match manifest" }
            val verification = BackupVerifier.verifyFileChecksum(archiveFile, snapshot.archiveSha256)
            if (!verification.isValid) {
                throw SecurityException("Backup verification failed: ${verification.errorReason}")
            }

            // Step 3: Safe extraction with strict path-traversal protection
            val extractedDir = File(stagingDir, "extracted")
            BackupCompressor.extractZipArchiveSafely(archiveFile, extractedDir)
            val dbExportFile = File(extractedDir, "database_export.json")
            if (!dbExportFile.exists()) {
                throw IllegalStateException("Corrupted backup archive: database_export.json missing.")
            }
            val decodedSnapshot = BackupSerializer.readDatabaseSnapshotFromFile(dbExportFile)
            check(decodedSnapshot.firebaseUid == manifest.firebaseUid) { "Backup belongs to a different account" }
            check(decodedSnapshot.dbSchemaVersion == snapshot.dbSchemaVersion &&
                decodedSnapshot.dbSchemaVersion in 1..BackupManifest.CURRENT_DB_SCHEMA_VERSION) { "Database schema mismatch" }
            val remoteDbSnapshot = if (legacyTargetUid != null)
                LegacyBackupPolicy.rebind(decodedSnapshot, manifest.firebaseUid, legacyTargetUid) else decodedSnapshot
            val prefsExportFile = File(extractedDir, "preferences_export.json")
            val safePrefsMap = if (prefsExportFile.exists()) {
                BackupJsonCodec.decodeStringMap(prefsExportFile.readText(Charsets.UTF_8))
            } else {
                emptyMap()
            }

            // Combined tombstones: deleted items stay deleted across devices & restores!
            val combinedDeletedSubjects = localDeletedSubjectIds + manifest.deletedSubjectIds
            val combinedDeletedPdfs = localDeletedPdfIds + manifest.deletedPdfIds
            val filesRoot = context.applicationContext.filesDir
            val activeRemotePdfRelativePaths = remoteDbSnapshot.pdfFiles
                .filter { it.id !in combinedDeletedPdfs && it.subjectId !in combinedDeletedSubjects }
                .mapNotNull { it.localPath.takeIf(String::isNotBlank) }
                .toSet()
            val activeRemoteTargets = remoteDbSnapshot.pdfFiles
                .filter { it.id !in combinedDeletedPdfs && it.subjectId !in combinedDeletedSubjects }
                .map { File(BackupCollector.resolveRestoredLocalPath(it.localPath, filesRoot, it.id, it.displayName)).canonicalPath }
                .toSet()

            // Step 4: Download & verify required binary assets (skip orphaned/deleted documents)
            val stagedAssetsDir = File(stagingDir, "staged_assets").apply { mkdirs() }
            val snapshotAssets = manifest.assetsFor(snapshot.snapshotId)
            val assetsToRestore = snapshotAssets.values.filter { asset ->
                if (asset.remoteFileId.isBlank()) return@filter false
                if (asset.category.equals("documents", ignoreCase = true) && legacyTargetUid != null) {
                    BackupVerifier.resolveConfinedTarget(filesRoot, asset.relativePath).canonicalPath in activeRemoteTargets
                } else if (asset.category.equals("documents", ignoreCase = true) && activeRemotePdfRelativePaths.isNotEmpty()) {
                    val fileName = asset.fileName
                    activeRemotePdfRelativePaths.any { rel ->
                        rel == asset.relativePath || rel.endsWith("/$fileName", ignoreCase = true)
                    }
                } else {
                    true
                }
            }
            val downloadedAssetPairs = mutableListOf<Pair<BackupFileAsset, File>>()

            assetsToRestore.forEachIndexed { idx, asset ->
                val targetFile = BackupVerifier.resolveConfinedTarget(filesRoot, asset.relativePath)
                val alreadyIdenticalLocally = targetFile.exists() &&
                    targetFile.length() == asset.sizeBytes &&
                    asset.sha256.isNotBlank() &&
                    BackupVerifier.computeSha256(targetFile).equals(asset.sha256, ignoreCase = true)

                if (!alreadyIdenticalLocally) {
                    check(isAuthorized()) { "Account changed during restore" }
                    val frac = 0.30f + (0.40f * (idx.toFloat() / assetsToRestore.size.coerceAtLeast(1)))
                    onProgress(
                        BackupProgress(
                            state = BackupState.RESTORING,
                            fraction = frac,
                            messageAr = "جارٍ استعادة الملف (${idx + 1}/${assetsToRestore.size}): ${asset.fileName}",
                            messageEn = "${com.example.core.uiLabel("Restoring file")} (${idx + 1}/${assetsToRestore.size}): ${asset.fileName}"
                        )
                    )
                    val stagedFile = File(stagedAssetsDir, "${idx}_${asset.fileName.replace(Regex("[^a-zA-Z0-9._-]"), "_")}")
                    if (legacyTargetUid != null) requireNotNull(verifyLegacyAsset).invoke(asset)
                    check(isAuthorized()) { "Account changed during restore" }
                    provider.downloadFileStreaming(asset.remoteFileId, stagedFile) { downloaded, total ->
                        if (total > 0L) {
                            val assetFraction = (downloaded.toDouble() / total).coerceIn(0.0, 1.0)
                            onProgress(BackupProgress(BackupState.RESTORING,
                                frac + (0.40f / assetsToRestore.size.coerceAtLeast(1)) * assetFraction.toFloat(),
                                "جارٍ تنزيل الملف (${idx + 1}/${assetsToRestore.size}): ${asset.fileName}",
                                "Downloading file (${idx + 1}/${assetsToRestore.size}): ${asset.fileName}"))
                        }
                    }.getOrThrow()
                    if (legacyTargetUid != null) check(stagedFile.length() == asset.sizeBytes) { "File size mismatch: ${asset.fileName}" }
                    val assetCheck = BackupVerifier.verifyFileChecksum(stagedFile, asset.sha256)
                    if (!assetCheck.isValid) {
                        throw SecurityException("Restored asset checksum mismatch for ${asset.fileName}: ${assetCheck.errorReason}")
                    }
                    if (asset.category.equals("documents", ignoreCase = true) &&
                        !BackupVerifier.isValidBinaryDocumentHeader(stagedFile, asset.fileName)
                    ) {
                        throw SecurityException("Restored document ${asset.fileName} failed binary header verification (corrupted or non-original file).")
                    }
                    downloadedAssetPairs.add(asset to stagedFile)
                }
            }

            // Step 5: Compute final merged DB snapshot (respecting ConflictResolutionStrategy)
            val currentLocalSnapshot = if (strategy == ConflictResolutionStrategy.REPLACE_LOCAL) {
                BackupDatabaseSnapshot()
            } else {
                BackupCollector(context, database, preferencesRepository)
                    .collectAll(remoteDbSnapshot.firebaseUid)
                    .databaseSnapshot
            }
            val rawMergedSnapshot = RestoreMergeEngine.mergeDatabaseSnapshots(
                local = currentLocalSnapshot,
                remote = remoteDbSnapshot,
                strategy = strategy
            )
            // Enforce deletion tombstones so deleted subjects/PDFs never resurrect from older snapshots
            val filteredSubjects = rawMergedSnapshot.subjects.filter { it.id !in combinedDeletedSubjects }
            val filteredPdfFiles = rawMergedSnapshot.pdfFiles.filter {
                it.id !in combinedDeletedPdfs && it.subjectId !in combinedDeletedSubjects
            }
            val mergedSnapshot = rawMergedSnapshot.copy(
                subjects = filteredSubjects,
                pdfFiles = filteredPdfFiles
            )

            // Remap portable relative paths to current device's filesDir preserving original extensions
            val remappedPdfFiles = mergedSnapshot.pdfFiles.map { f ->
                f.copy(
                    localPath = BackupCollector.resolveRestoredLocalPath(
                        storedPath = f.localPath,
                        filesRoot = filesRoot,
                        fallbackFileId = f.id,
                        fallbackDisplayName = f.displayName
                    )
                )
            }
            val remappedHomeworks = mergedSnapshot.homeworkSolutions.map { hw ->
                hw.copy(imagePath = BackupCollector.resolveRestoredLocalPath(hw.imagePath, filesRoot))
            }

            // Step 6: Restore binary files first (saving rollback copies of any overwritten files)
            onProgress(
                BackupProgress(
                    state = BackupState.RESTORING,
                    fraction = 0.78f,
                    messageAr = "جارٍ حفظ المستندات والملفات المستعادة...",
                    messageEn = "Installing restored study files..."
                )
            )
            var restoredFileCount = 0
            for ((asset, stagedFile) in downloadedAssetPairs) {
                val targetFile = BackupVerifier.resolveConfinedTarget(filesRoot, asset.relativePath)
                if (targetFile.exists() && strategy == ConflictResolutionStrategy.SKIP_EXISTING) {
                    continue
                }
                val backupCopy = if (targetFile.exists()) {
                    File(rollbackFilesDir, "bak_${overwrittenTargets.size}_${targetFile.name}").also { bak ->
                        targetFile.copyTo(bak, overwrite = true)
                    }
                } else {
                    null
                }
                overwrittenTargets.add(targetFile to backupCopy)
                targetFile.parentFile?.mkdirs()
                stagedFile.copyTo(targetFile, overwrite = true)
                restoredFileCount++
            }

            // Step 6b: Fallback recovery for any restored PDF whose binary wasn't listed in manifest.assetIndex
            // (e.g. when restoring a previousSnapshot/history snapshot after an empty-device backup ran).
            // Scans the remote `documents/` folder directly and matches by `<hash>_<fileName>` or `<pdfId>`.
            val missingPdfEntities = remappedPdfFiles.filter { pdf ->
                val target = File(pdf.localPath)
                !target.exists() || target.length() <= 0L
            }
            if (legacyTargetUid == null && missingPdfEntities.isNotEmpty() && folderIds.documentsFolderId.isNotBlank()) {
                val remoteDocs = provider.listFilesInFolder(folderIds.documentsFolderId).getOrDefault(emptyList())
                if (remoteDocs.isNotEmpty()) {
                    for (pdf in missingPdfEntities) {
                        val targetFile = File(pdf.localPath)
                        val expectedName = targetFile.name
                        val matchedRemote = remoteDocs.firstOrNull { rf ->
                            rf.name.equals(expectedName, ignoreCase = true) ||
                                rf.name.endsWith("_$expectedName", ignoreCase = true) ||
                                rf.name.contains(pdf.id, ignoreCase = true) ||
                                (pdf.displayName.isNotBlank() && rf.name.endsWith("_${pdf.displayName}", ignoreCase = true))
                        } ?: snapshotAssets.values.firstOrNull { a ->
                            a.remoteFileId.isNotBlank() && (
                                a.fileName.equals(expectedName, ignoreCase = true) ||
                                    a.relativePath.contains(pdf.id, ignoreCase = true)
                                )
                        }?.let { a ->
                            RemoteFileInfo(id = a.remoteFileId, name = a.fileName, sizeBytes = a.sizeBytes)
                        }

                        if (matchedRemote != null && matchedRemote.id.isNotBlank()) {
                            runCatching {
                                val tempRecovery = File(stagedAssetsDir, "fallback_${pdf.id}_${targetFile.name.replace(Regex("[^a-zA-Z0-9._-]"), "_")}")
                                provider.downloadFileStreaming(matchedRemote.id, tempRecovery).getOrThrow()
                                val expectedSha = snapshotAssets.values.firstOrNull {
                                    it.remoteFileId == matchedRemote.id
                                }?.sha256.orEmpty()
                                val shaOk = expectedSha.isBlank() ||
                                    BackupVerifier.verifyFileChecksum(tempRecovery, expectedSha).isValid
                                val headerOk = BackupVerifier.isValidBinaryDocumentHeader(
                                    tempRecovery,
                                    targetFile.name.ifBlank { pdf.displayName }
                                )
                                if (shaOk && headerOk && tempRecovery.exists() && tempRecovery.length() > 0L) {
                                    val backupCopy = if (targetFile.exists()) {
                                        File(rollbackFilesDir, "bak_fb_${overwrittenTargets.size}_${targetFile.name}").also { bak ->
                                            targetFile.copyTo(bak, overwrite = true)
                                        }
                                    } else {
                                        null
                                    }
                                    overwrittenTargets.add(targetFile to backupCopy)
                                    targetFile.parentFile?.mkdirs()
                                    tempRecovery.copyTo(targetFile, overwrite = true)
                                    restoredFileCount++
                                } else {
                                    Log.w(TAG, "Rejected fallback download for ${pdf.id}: shaOk=$shaOk headerOk=$headerOk")
                                }
                            }.onFailure {
                                Log.w(TAG, "Fallback Drive PDF download warning for ${pdf.id}: ${it.javaClass.simpleName}")
                            }
                        }
                    }
                }
            }

            if (legacyTargetUid != null) {
                val expectedByPath = assetsToRestore.associateBy {
                    BackupVerifier.resolveConfinedTarget(filesRoot, it.relativePath).canonicalPath
                }
                for (pdf in remoteDbSnapshot.pdfFiles.filter {
                    it.id !in combinedDeletedPdfs && it.subjectId !in combinedDeletedSubjects
                }) {
                    val target = File(BackupCollector.resolveRestoredLocalPath(
                        pdf.localPath, filesRoot, pdf.id, pdf.displayName))
                    val asset = requireNotNull(expectedByPath[target.canonicalPath]) { "Missing legacy document checksum: ${pdf.displayName}" }
                    check(target.length() == asset.sizeBytes &&
                        BackupVerifier.verifyFileChecksum(target, asset.sha256).isValid &&
                        BackupVerifier.isValidBinaryDocumentHeader(target, target.name)) { "Legacy document failed verification: ${pdf.displayName}" }
                }
                check(remappedPdfFiles.all { pdf ->
                    val file = File(pdf.localPath)
                    BackupVerifier.isValidBinaryDocumentHeader(file, file.name)
                }) { "Restore would leave missing or corrupted documents" }
            }

            // Step 7: Transactional Room DB restoration (parent-before-child foreign key order!)
            onProgress(
                BackupProgress(
                    state = BackupState.RESTORING,
                    fraction = 0.88f,
                    messageAr = "جارٍ استعادة قاعدة البيانات والمحادثات بشكل آمن...",
                    messageEn = "Restoring database and conversations transactionally..."
                )
            )
            val localDao = database.studyLocalDao()
            val workspaceDao = database.workspaceLocalDao()
            val docIntelDao = database.documentIntelligenceDao()

            database.withTransaction {
                check(isAuthorized()) { "Account changed during restore" }
                if (strategy == ConflictResolutionStrategy.REPLACE_LOCAL) {
                    // Delete child tables before parent tables (pdf_files has FK children)
                    docIntelDao.deleteAllBlocks()
                    docIntelDao.deleteAllSemanticChunks()
                    docIntelDao.deleteAllKnowledgeTopics()
                    docIntelDao.deleteAllKnowledgeMaps()
                    docIntelDao.deleteAllDocumentCoverages()
                    docIntelDao.deleteAllTopicExplanations()
                    docIntelDao.deleteAllPageCheckpoints()
                    docIntelDao.deleteAllProcessingJobs()
                    docIntelDao.deleteAllTeachingLearningProgress()
                    docIntelDao.deleteAllTeachingSectionProgress()
                    docIntelDao.deleteAllTeachingDuplicateFindings()

                    localDao.deleteAllPdfAnnotations()
                    localDao.deleteAllPdfChunks()
                    localDao.deleteAllPdfPages()
                    localDao.deleteAllPdfFiles()

                    workspaceDao.deleteAllChatMessages()
                    workspaceDao.deleteAllConversations()
                    workspaceDao.deleteAllArtifacts()
                    workspaceDao.deleteAllFlashcards()
                    workspaceDao.deleteAllQuizResults()
                    workspaceDao.deleteAllActivities()
                    workspaceDao.deleteAllHomeworkSolutions()
                    workspaceDao.deleteAllTopicMastery()
                    workspaceDao.deleteAllCourseTopics()
                    workspaceDao.deleteAllExtractionReports()
                    workspaceDao.deleteAllAutonomousSessions()
                    workspaceDao.deleteAllSubjectMemories()
                    workspaceDao.deleteAllDocumentAiMemories()
                    workspaceDao.deleteAllSubjects()
                }

                // Insert parent tables first!
                if (mergedSnapshot.subjects.isNotEmpty()) {
                    workspaceDao.upsertSubjectsForRestore(mergedSnapshot.subjects)
                }
                if (remappedPdfFiles.isNotEmpty()) {
                    localDao.insertPdfFilesForRestore(remappedPdfFiles)
                }
                val validPdfIds = remappedPdfFiles.map { it.id }.toHashSet()

                // Child tables referencing pdf_files(id)
                val safePages = mergedSnapshot.pdfPages.filter { it.pdfFileId in validPdfIds }
                if (safePages.isNotEmpty()) localDao.insertPages(safePages)

                val safeChunks = mergedSnapshot.pdfChunks.filter { it.pdfFileId in validPdfIds }
                if (safeChunks.isNotEmpty()) localDao.insertChunks(safeChunks)

                val safeAnnotations = mergedSnapshot.pdfAnnotations.filter { it.pdfFileId in validPdfIds }
                if (safeAnnotations.isNotEmpty()) localDao.upsertAnnotations(safeAnnotations)

                val safeBlocks = mergedSnapshot.documentBlocks.filter { it.documentId in validPdfIds }
                if (safeBlocks.isNotEmpty()) docIntelDao.upsertBlocks(safeBlocks)

                val safeSemChunks = mergedSnapshot.semanticChunks.filter { it.documentId in validPdfIds }
                if (safeSemChunks.isNotEmpty()) docIntelDao.upsertSemanticChunks(safeSemChunks)

                // Workspace & study progress tables
                if (mergedSnapshot.artifacts.isNotEmpty()) workspaceDao.upsertArtifactsForRestore(mergedSnapshot.artifacts)
                if (mergedSnapshot.flashcards.isNotEmpty()) workspaceDao.insertFlashcards(mergedSnapshot.flashcards)
                if (mergedSnapshot.quizResults.isNotEmpty()) workspaceDao.upsertQuizResultsForRestore(mergedSnapshot.quizResults)
                if (mergedSnapshot.conversations.isNotEmpty()) workspaceDao.upsertConversationsForRestore(mergedSnapshot.conversations)
                if (mergedSnapshot.chatMessages.isNotEmpty()) workspaceDao.upsertChatMessagesForRestore(mergedSnapshot.chatMessages)
                if (mergedSnapshot.activities.isNotEmpty()) workspaceDao.upsertActivitiesForRestore(mergedSnapshot.activities)
                if (remappedHomeworks.isNotEmpty()) workspaceDao.upsertHomeworkSolutionsForRestore(remappedHomeworks)
                if (mergedSnapshot.topicMastery.isNotEmpty()) workspaceDao.upsertTopicMasteryForRestore(mergedSnapshot.topicMastery)
                if (mergedSnapshot.courseTopics.isNotEmpty()) workspaceDao.upsertCourseTopics(mergedSnapshot.courseTopics)
                if (mergedSnapshot.extractionReports.isNotEmpty()) workspaceDao.upsertExtractionReportsForRestore(mergedSnapshot.extractionReports)
                if (mergedSnapshot.autonomousSessions.isNotEmpty()) workspaceDao.upsertAutonomousSessionsForRestore(mergedSnapshot.autonomousSessions)
                if (mergedSnapshot.subjectMemories.isNotEmpty()) workspaceDao.upsertSubjectMemoriesForRestore(mergedSnapshot.subjectMemories)
                if (mergedSnapshot.documentAiMemories.isNotEmpty()) workspaceDao.upsertDocumentAiMemoriesForRestore(mergedSnapshot.documentAiMemories)

                // Knowledge maps, topics, coverage, explanations, checkpoints, jobs
                if (mergedSnapshot.knowledgeMaps.isNotEmpty()) docIntelDao.upsertKnowledgeMapsForRestore(mergedSnapshot.knowledgeMaps)
                if (mergedSnapshot.knowledgeTopics.isNotEmpty()) docIntelDao.upsertTopics(mergedSnapshot.knowledgeTopics)
                if (mergedSnapshot.documentCoverages.isNotEmpty()) docIntelDao.upsertDocumentCoveragesForRestore(mergedSnapshot.documentCoverages)
                if (mergedSnapshot.topicExplanations.isNotEmpty()) docIntelDao.upsertTopicExplanationsForRestore(mergedSnapshot.topicExplanations)
                if (mergedSnapshot.topicExplanationVersions.isNotEmpty()) docIntelDao.upsertExplanationVersionsForRestore(mergedSnapshot.topicExplanationVersions)
                if (mergedSnapshot.pageCheckpoints.isNotEmpty()) docIntelDao.upsertPageCheckpoints(mergedSnapshot.pageCheckpoints)
                if (mergedSnapshot.processingJobs.isNotEmpty()) docIntelDao.upsertProcessingJobsForRestore(mergedSnapshot.processingJobs)
                if (mergedSnapshot.teachingLearningProgress.isNotEmpty()) docIntelDao.upsertLearningProgressList(mergedSnapshot.teachingLearningProgress)
                if (mergedSnapshot.teachingSectionProgress.isNotEmpty()) docIntelDao.upsertSectionProgressList(mergedSnapshot.teachingSectionProgress)
                if (mergedSnapshot.teachingDuplicateFindings.isNotEmpty()) docIntelDao.upsertDuplicateFindings(mergedSnapshot.teachingDuplicateFindings)
                check(isAuthorized()) { "Account changed during restore" }
            }

            databaseCommitted = true
            check(isAuthorized()) { "Account changed during restore" }
            // Step 8: Restore safe user preferences & persist merged deletion tombstones
            if (safePrefsMap.isNotEmpty()) {
                preferencesRepository.applyRestoredSafePreferences(safePrefsMap)
            }
            if (combinedDeletedSubjects.isNotEmpty() || combinedDeletedPdfs.isNotEmpty()) {
                preferencesRepository.mergeDeletedTombstones(combinedDeletedSubjects, combinedDeletedPdfs)
            }

            // Post-restore binary document integrity audit (never reconstructs PDFs from extracted text)
            var verifiedBinaryFiles = 0
            var missingBinaryFiles = 0
            var corruptedBinaryFiles = 0
            for (pdf in remappedPdfFiles) {
                val target = File(pdf.localPath)
                when {
                    !target.exists() || target.length() <= 0L -> missingBinaryFiles++
                    !BackupVerifier.isValidBinaryDocumentHeader(target, target.name.ifBlank { pdf.displayName }) -> corruptedBinaryFiles++
                    else -> verifiedBinaryFiles++
                }
            }

            onProgress(
                BackupProgress(
                    state = BackupState.SUCCESS,
                    fraction = 1f,
                    messageAr = if (missingBinaryFiles == 0 && corruptedBinaryFiles == 0) {
                        "اكتملت الاستعادة بنجاح — تم التحقق من جميع الملفات الأصلية ($verifiedBinaryFiles)."
                    } else {
                        "اكتملت الاستعادة: $verifiedBinaryFiles ملف سليم، $missingBinaryFiles مفقود، $corruptedBinaryFiles تالف."
                    },
                    messageEn = if (missingBinaryFiles == 0 && corruptedBinaryFiles == 0) {
                        "Restore completed — all $verifiedBinaryFiles original binary documents verified."
                    } else {
                        "Restore completed: $verifiedBinaryFiles verified, $missingBinaryFiles missing, $corruptedBinaryFiles corrupted."
                    }
                )
            )
            Log.i(
                TAG,
                "Restore succeeded: subjects=${mergedSnapshot.subjects.size}, docs=${remappedPdfFiles.size}, verified=$verifiedBinaryFiles, missing=$missingBinaryFiles, corrupted=$corruptedBinaryFiles, files=$restoredFileCount"
            )
            RestoreResult(
                success = true,
                restoredSubjects = mergedSnapshot.subjects.size,
                restoredDocuments = remappedPdfFiles.size,
                restoredConversations = mergedSnapshot.conversations.size,
                restoredMessages = mergedSnapshot.chatMessages.size,
                restoredFiles = restoredFileCount,
                verifiedBinaryFiles = verifiedBinaryFiles,
                missingBinaryFiles = missingBinaryFiles,
                corruptedBinaryFiles = corruptedBinaryFiles
            )
        } catch (e: CancellationException) {
            if (!databaseCommitted) rollbackOverwrittenFiles(overwrittenTargets)
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Restore failed — rolling back restored files & Room transaction: ${e.javaClass.simpleName}: ${e.message}")
            if (!databaseCommitted) rollbackOverwrittenFiles(overwrittenTargets)
            val detail = e.localizedMessage?.take(160)?.takeIf { it.isNotBlank() } ?: e.javaClass.simpleName
            RestoreResult(
                success = false,
                rolledBackOnFailure = !databaseCommitted,
                errorMessageAr = if (databaseCommitted) "لم تكتمل الاستعادة ($detail). البيانات المستعادة محفوظة والنسخ الاحتياطي متوقف." else "تعذّرت الاستعادة ($detail). تم التراجع للحفاظ على بياناتك المحلية.",
                errorMessageEn = if (databaseCommitted) "Restore incomplete ($detail). Restored data is retained and backup remains paused." else "Restore failed ($detail). Rolled back to protect existing local data."
            )
        } finally {
            stagingDir.deleteRecursively()
        }
    }

    private fun rollbackOverwrittenFiles(entries: List<Pair<File, File?>>) {
        entries.asReversed().forEach { (target, backupCopy) ->
            runCatching {
                if (backupCopy != null && backupCopy.exists()) {
                    backupCopy.copyTo(target, overwrite = true)
                } else if (target.exists()) {
                    target.delete()
                }
            }
        }
    }
}
