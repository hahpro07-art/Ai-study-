package com.example.data.backup

import android.content.Context
import com.example.core.PreferencesRepository
import com.example.data.local.StudyLocalDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

data class CollectedAssetFile(
    val metadata: BackupFileAsset,
    val localFile: File
)

data class CollectedBackupData(
    val databaseSnapshot: BackupDatabaseSnapshot,
    val safePreferences: Map<String, String>,
    val assets: List<CollectedAssetFile>
)

/**
 * Collects all user-owned ScholarAI records (Room tables + safe preferences + binary study files)
 * while strictly excluding secrets, OAuth tokens, custom API keys, and disposable caches.
 */
class BackupCollector(
    private val context: Context,
    private val database: StudyLocalDatabase,
    private val preferencesRepository: PreferencesRepository
) {
    suspend fun collectAll(firebaseUid: String): CollectedBackupData = withContext(Dispatchers.IO) {
        val localDao = database.studyLocalDao()
        val workspaceDao = database.workspaceLocalDao()
        val docIntelDao = database.documentIntelligenceDao()

        val filesRoot = context.applicationContext.filesDir
        val filesRootCanonical = filesRoot.canonicalPath

        // Read all 26 user-owned Room tables (disposable caches excluded)
        val rawPdfFiles = localDao.getAllPdfFilesForBackup()
        val normalizedPdfFiles = rawPdfFiles.map { file ->
            file.copy(localPath = toPortableRelativePath(file.localPath, filesRootCanonical))
        }
        val rawHomeworks = workspaceDao.getAllHomeworkSolutionsForBackup()
        val normalizedHomeworks = rawHomeworks.map { hw ->
            hw.copy(imagePath = toPortableRelativePath(hw.imagePath, filesRootCanonical))
        }

        val dbSnapshot = BackupDatabaseSnapshot(
            dbSchemaVersion = BackupManifest.CURRENT_DB_SCHEMA_VERSION,
            exportedAtMillis = System.currentTimeMillis(),
            firebaseUid = firebaseUid,
            subjects = workspaceDao.getAllSubjectsForBackup(),
            pdfFiles = normalizedPdfFiles,
            pdfPages = localDao.getAllPdfPagesForBackup(),
            pdfChunks = localDao.getAllPdfChunksForBackup(),
            pdfAnnotations = localDao.getAllPdfAnnotationsForBackup(),
            artifacts = workspaceDao.getAllArtifactsForBackup(),
            flashcards = workspaceDao.getAllFlashcardsForBackup(),
            quizResults = workspaceDao.getAllQuizResultsForBackup(),
            conversations = workspaceDao.getAllConversationsForBackup(),
            chatMessages = workspaceDao.getAllChatMessagesForBackup(),
            activities = workspaceDao.getAllActivitiesForBackup(),
            homeworkSolutions = normalizedHomeworks,
            topicMastery = workspaceDao.getAllTopicMasteryForBackup(),
            courseTopics = workspaceDao.getAllCourseTopicsForBackup(),
            extractionReports = workspaceDao.getAllExtractionReportsForBackup(),
            autonomousSessions = workspaceDao.getAllAutonomousSessionsForBackup(),
            subjectMemories = workspaceDao.getAllSubjectMemoriesForBackup(),
            documentAiMemories = workspaceDao.getAllDocumentAiMemoriesForBackup(),
            documentBlocks = docIntelDao.getAllBlocksForBackup(),
            semanticChunks = docIntelDao.getAllSemanticChunksForBackup(),
            knowledgeMaps = docIntelDao.getAllKnowledgeMapsForBackup(),
            knowledgeTopics = docIntelDao.getAllKnowledgeTopicsForBackup(),
            documentCoverages = docIntelDao.getAllDocumentCoveragesForBackup(),
            topicExplanations = docIntelDao.getAllTopicExplanationsForBackup(),
            topicExplanationVersions = docIntelDao.getAllExplanationVersionsForBackup(),
            pageCheckpoints = docIntelDao.getAllPageCheckpointsForBackup(),
            processingJobs = docIntelDao.getAllProcessingJobsForBackup(),
            teachingLearningProgress = docIntelDao.getAllTeachingLearningProgressForBackup(),
            teachingSectionProgress = docIntelDao.getAllTeachingSectionProgressForBackup(),
            teachingDuplicateFindings = docIntelDao.getAllTeachingDuplicateFindingsForBackup()
        )

        val safePrefs = preferencesRepository.exportSafePreferencesMap()
        val assets = scanUserBinaryAssets(filesRoot, rawHomeworks.map { it.imagePath })

        CollectedBackupData(
            databaseSnapshot = dbSnapshot,
            safePreferences = safePrefs,
            assets = assets
        )
    }

    private fun scanUserBinaryAssets(
        filesRoot: File,
        homeworkImagePaths: List<String>
    ): List<CollectedAssetFile> {
        val collected = LinkedHashMap<String, CollectedAssetFile>()
        val rootCanonical = filesRoot.canonicalPath

        fun registerDirectory(subDirName: String, category: String) {
            val dir = File(filesRoot, subDirName)
            if (!dir.exists() || !dir.isDirectory) return
            dir.walkTopDown()
                .filter { it.isFile && it.length() > 0L && !it.name.endsWith(".tmp") && !it.name.endsWith(".dlpart") }
                .forEach { file ->
                    val rel = toPortableRelativePath(file.canonicalPath, rootCanonical)
                    if (BackupVerifier.isSafeRelativePath(rel) && !collected.containsKey(rel)) {
                        val sha = BackupVerifier.computeSha256(file)
                        collected[rel] = CollectedAssetFile(
                            metadata = BackupFileAsset(
                                assetId = rel,
                                category = category,
                                relativePath = rel,
                                fileName = file.name,
                                sha256 = sha,
                                sizeBytes = file.length(),
                                modifiedAtMillis = file.lastModified()
                            ),
                            localFile = file
                        )
                    }
                }
        }

        registerDirectory("study_pdfs", "documents")
        registerDirectory("smartboard_images", "smartboard")
        registerDirectory("attachments", "attachments")
        registerDirectory("exports", "exports")

        // Also capture any homework image attachments stored directly inside filesDir
        homeworkImagePaths.forEach { path ->
            if (path.isBlank()) return@forEach
            val file = File(path)
            if (file.exists() && file.isFile && file.length() > 0L) {
                val canonical = runCatching { file.canonicalPath }.getOrDefault("")
                if (canonical.startsWith(rootCanonical + File.separator)) {
                    val rel = toPortableRelativePath(canonical, rootCanonical)
                    if (BackupVerifier.isSafeRelativePath(rel) && !collected.containsKey(rel)) {
                        val sha = BackupVerifier.computeSha256(file)
                        collected[rel] = CollectedAssetFile(
                            metadata = BackupFileAsset(
                                assetId = rel,
                                category = "attachments",
                                relativePath = rel,
                                fileName = file.name,
                                sha256 = sha,
                                sizeBytes = file.length(),
                                modifiedAtMillis = file.lastModified()
                            ),
                            localFile = file
                        )
                    }
                }
            }
        }

        return collected.values.toList()
    }

    companion object {
        /**
         * Converts an absolute app `filesDir` path to a portable relative path (e.g., `study_pdfs/doc_1.pdf`)
         * so restored records resolve cleanly across reinstalls and different devices.
         */
        fun toPortableRelativePath(rawPath: String, filesRootCanonical: String): String {
            if (rawPath.isBlank()) return ""
            val normalizedRoot = filesRootCanonical.trimEnd('/', '\\')
            val normalizedPath = rawPath.replace('\\', '/')
            val rootSlash = normalizedRoot.replace('\\', '/') + "/"
            if (normalizedPath.startsWith(rootSlash)) {
                return normalizedPath.removePrefix(rootSlash)
            }
            val canonicalRaw = runCatching { File(rawPath).canonicalPath.replace('\\', '/') }.getOrDefault("")
            if (canonicalRaw.startsWith(rootSlash)) {
                return canonicalRaw.removePrefix(rootSlash)
            }
            for (knownDir in listOf("study_pdfs/", "smartboard_images/", "attachments/", "exports/")) {
                val idx = normalizedPath.indexOf(knownDir)
                if (idx >= 0) {
                    val rel = normalizedPath.substring(idx)
                    if (BackupVerifier.isSafeRelativePath(rel)) {
                        return rel
                    }
                }
            }
            return rawPath
        }

        fun resolveRestoredLocalPath(storedPath: String, filesRoot: File, fallbackFileId: String = ""): String {
            if (storedPath.isBlank() && fallbackFileId.isNotBlank()) {
                return File(File(filesRoot, "study_pdfs"), "$fallbackFileId.pdf").absolutePath
            }
            if (storedPath.isBlank()) return ""
            if (BackupVerifier.isSafeRelativePath(storedPath) && !storedPath.startsWith("/")) {
                return BackupVerifier.resolveConfinedTarget(filesRoot, storedPath).absolutePath
            }
            // Legacy absolute path from another device or symlink: extract known subfolder if present
            val normalized = storedPath.replace('\\', '/')
            for (knownDir in listOf("study_pdfs/", "smartboard_images/", "attachments/", "exports/")) {
                val idx = normalized.indexOf(knownDir)
                if (idx >= 0) {
                    val rel = normalized.substring(idx)
                    if (BackupVerifier.isSafeRelativePath(rel)) {
                        return BackupVerifier.resolveConfinedTarget(filesRoot, rel).absolutePath
                    }
                }
            }
            val fileNameOnly = normalized.substringAfterLast('/').takeIf { it.isNotBlank() }
            if (fileNameOnly != null && BackupVerifier.isSafeRelativePath("study_pdfs/$fileNameOnly")) {
                return BackupVerifier.resolveConfinedTarget(filesRoot, "study_pdfs/$fileNameOnly").absolutePath
            }
            return storedPath
        }
    }
}
