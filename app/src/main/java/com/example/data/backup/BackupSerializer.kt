package com.example.data.backup

import com.example.data.backup.BackupJsonCodec.boolVal
import com.example.data.backup.BackupJsonCodec.escapeJson
import com.example.data.backup.BackupJsonCodec.floatVal
import com.example.data.backup.BackupJsonCodec.intVal
import com.example.data.backup.BackupJsonCodec.longVal
import com.example.data.backup.BackupJsonCodec.strVal
import com.example.data.local.AutonomousTutorSessionEntity
import com.example.data.local.CourseTopicEntity
import com.example.data.local.DocumentAiMemoryEntity
import com.example.data.local.DocumentBlockEntity
import com.example.data.local.DocumentCoverageEntity
import com.example.data.local.DocumentProcessingJobEntity
import com.example.data.local.HomeworkSolutionEntity
import com.example.data.local.KnowledgeMapEntity
import com.example.data.local.KnowledgeTopicEntity
import com.example.data.local.LocalActivityEntity
import com.example.data.local.LocalArtifactEntity
import com.example.data.local.LocalChatMessageEntity
import com.example.data.local.LocalConversationEntity
import com.example.data.local.LocalFlashcardEntity
import com.example.data.local.LocalQuizResultEntity
import com.example.data.local.LocalSubjectEntity
import com.example.data.local.MaterialExtractionReportEntity
import com.example.data.local.PageProcessingCheckpointEntity
import com.example.data.local.PdfAnnotationEntity
import com.example.data.local.PdfChunkEntity
import com.example.data.local.PdfFileEntity
import com.example.data.local.PdfPageEntity
import com.example.data.local.SemanticChunkEntity
import com.example.data.local.SubjectMemoryEntity
import com.example.data.local.TeachingDuplicateInfoEntity
import com.example.data.local.TeachingLearningProgressEntity
import com.example.data.local.TeachingSectionProgressEntity
import com.example.data.local.TopicExplanationEntity
import com.example.data.local.TopicExplanationVersionEntity
import com.example.data.local.TopicMasteryEntity
import java.io.BufferedWriter
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStreamWriter

/**
 * Complete snapshot of all user-owned ScholarAI Room database tables.
 * Disposable caches (`ai_analysis_cache`, `ocr_result_cache`, `chunk_embeddings`, `ai_usage_logs`)
 * are intentionally excluded to keep backups fast, lean, and clean.
 */
data class BackupDatabaseSnapshot(
    val dbSchemaVersion: Int = BackupManifest.CURRENT_DB_SCHEMA_VERSION,
    val exportedAtMillis: Long = System.currentTimeMillis(),
    val firebaseUid: String = "",
    val subjects: List<LocalSubjectEntity> = emptyList(),
    val pdfFiles: List<PdfFileEntity> = emptyList(),
    val pdfPages: List<PdfPageEntity> = emptyList(),
    val pdfChunks: List<PdfChunkEntity> = emptyList(),
    val pdfAnnotations: List<PdfAnnotationEntity> = emptyList(),
    val artifacts: List<LocalArtifactEntity> = emptyList(),
    val flashcards: List<LocalFlashcardEntity> = emptyList(),
    val quizResults: List<LocalQuizResultEntity> = emptyList(),
    val conversations: List<LocalConversationEntity> = emptyList(),
    val chatMessages: List<LocalChatMessageEntity> = emptyList(),
    val activities: List<LocalActivityEntity> = emptyList(),
    val homeworkSolutions: List<HomeworkSolutionEntity> = emptyList(),
    val topicMastery: List<TopicMasteryEntity> = emptyList(),
    val courseTopics: List<CourseTopicEntity> = emptyList(),
    val extractionReports: List<MaterialExtractionReportEntity> = emptyList(),
    val autonomousSessions: List<AutonomousTutorSessionEntity> = emptyList(),
    val subjectMemories: List<SubjectMemoryEntity> = emptyList(),
    val documentAiMemories: List<DocumentAiMemoryEntity> = emptyList(),
    val documentBlocks: List<DocumentBlockEntity> = emptyList(),
    val semanticChunks: List<SemanticChunkEntity> = emptyList(),
    val knowledgeMaps: List<KnowledgeMapEntity> = emptyList(),
    val knowledgeTopics: List<KnowledgeTopicEntity> = emptyList(),
    val documentCoverages: List<DocumentCoverageEntity> = emptyList(),
    val topicExplanations: List<TopicExplanationEntity> = emptyList(),
    val topicExplanationVersions: List<TopicExplanationVersionEntity> = emptyList(),
    val pageCheckpoints: List<PageProcessingCheckpointEntity> = emptyList(),
    val processingJobs: List<DocumentProcessingJobEntity> = emptyList(),
    val teachingLearningProgress: List<TeachingLearningProgressEntity> = emptyList(),
    val teachingSectionProgress: List<TeachingSectionProgressEntity> = emptyList(),
    val teachingDuplicateFindings: List<TeachingDuplicateInfoEntity> = emptyList()
)

/**
 * Streaming JSON serializer & pure-Kotlin deserializer for [BackupDatabaseSnapshot].
 * Writes directly to a [BufferedWriter] so large workspaces never build giant Strings in RAM.
 */
object BackupSerializer {

    fun writeDatabaseSnapshotToFile(snapshot: BackupDatabaseSnapshot, outputFile: File) {
        outputFile.parentFile?.mkdirs()
        BufferedWriter(OutputStreamWriter(FileOutputStream(outputFile), Charsets.UTF_8), 32 * 1024).use { w ->
            w.write("{")
            w.write("\"dbSchemaVersion\":${snapshot.dbSchemaVersion},")
            w.write("\"exportedAtMillis\":${snapshot.exportedAtMillis},")
            w.write("\"firebaseUid\":\"${escapeJson(snapshot.firebaseUid)}\",")

            writeList(w, "subjects", snapshot.subjects, true) { s ->
                obj(
                    "id" to s.id, "title" to s.title, "description" to s.description,
                    "colorIndex" to s.colorIndex, "iconKey" to s.iconKey,
                    "fileCount" to s.fileCount, "totalPages" to s.totalPages,
                    "progressPercent" to s.progressPercent, "lastFileName" to s.lastFileName,
                    "lastPageRead" to s.lastPageRead, "knowledgeSummary" to s.knowledgeSummary,
                    "createdAtMillis" to s.createdAtMillis, "updatedAtMillis" to s.updatedAtMillis
                )
            }
            writeList(w, "pdfFiles", snapshot.pdfFiles, false) { f ->
                obj(
                    "id" to f.id, "subjectId" to f.subjectId, "displayName" to f.displayName,
                    "localPath" to f.localPath, "pageCount" to f.pageCount,
                    "fileSizeBytes" to f.fileSizeBytes, "sortOrder" to f.sortOrder,
                    "lastReadPage" to f.lastReadPage, "diagramPageNumbersCsv" to f.diagramPageNumbersCsv,
                    "ocrApplied" to f.ocrApplied, "status" to f.status, "errorMessage" to f.errorMessage,
                    "addedAtMillis" to f.addedAtMillis, "docFormat" to f.docFormat,
                    "contentHash" to f.contentHash, "isTrashed" to f.isTrashed,
                    "trashedAtMillis" to f.trashedAtMillis, "documentKind" to f.documentKind
                )
            }
            writeList(w, "pdfPages", snapshot.pdfPages, false) { p ->
                obj(
                    "id" to p.id, "subjectId" to p.subjectId, "pdfFileId" to p.pdfFileId,
                    "fileName" to p.fileName, "pageNumber" to p.pageNumber,
                    "extractedText" to p.extractedText, "headings" to p.headings,
                    "hasDiagramOrImage" to p.hasDiagramOrImage, "ocrProcessed" to p.ocrProcessed,
                    "pageHash" to p.pageHash
                )
            }
            writeList(w, "pdfChunks", snapshot.pdfChunks, false) { c ->
                obj(
                    "id" to c.id, "subjectId" to c.subjectId, "pdfFileId" to c.pdfFileId,
                    "fileName" to c.fileName, "pageNumber" to c.pageNumber,
                    "chunkIndex" to c.chunkIndex, "text" to c.text, "normalizedText" to c.normalizedText
                )
            }
            writeList(w, "pdfAnnotations", snapshot.pdfAnnotations, false) { a ->
                obj(
                    "id" to a.id, "subjectId" to a.subjectId, "pdfFileId" to a.pdfFileId,
                    "pageNumber" to a.pageNumber, "toolType" to a.toolType, "colorArgb" to a.colorArgb,
                    "strokeWidthNorm" to a.strokeWidthNorm, "opacity" to a.opacity,
                    "pointsJson" to a.pointsJson, "isUnderlineMarkup" to a.isUnderlineMarkup,
                    "textSnippet" to a.textSnippet, "createdAtMillis" to a.createdAtMillis,
                    "updatedAtMillis" to a.updatedAtMillis
                )
            }
            writeList(w, "artifacts", snapshot.artifacts, false) { a ->
                obj(
                    "id" to a.id, "subjectId" to a.subjectId, "mode" to a.mode,
                    "title" to a.title, "content" to a.content, "scopeLabel" to a.scopeLabel,
                    "createdAtMillis" to a.createdAtMillis, "updatedAtMillis" to a.updatedAtMillis
                )
            }
            writeList(w, "flashcards", snapshot.flashcards, false) { fc ->
                obj(
                    "id" to fc.id, "subjectId" to fc.subjectId, "front" to fc.front,
                    "back" to fc.back, "citation" to fc.citation, "mastered" to fc.mastered,
                    "reviewCount" to fc.reviewCount, "easeFactor" to fc.easeFactor,
                    "intervalDays" to fc.intervalDays, "repetitions" to fc.repetitions,
                    "nextReviewAtMillis" to fc.nextReviewAtMillis,
                    "createdAtMillis" to fc.createdAtMillis, "updatedAtMillis" to fc.updatedAtMillis
                )
            }
            writeList(w, "quizResults", snapshot.quizResults, false) { q ->
                obj(
                    "id" to q.id, "subjectId" to q.subjectId, "quizTitle" to q.quizTitle,
                    "score" to q.score, "totalQuestions" to q.totalQuestions,
                    "percentage" to q.percentage, "summaryNote" to q.summaryNote,
                    "createdAtMillis" to q.createdAtMillis
                )
            }
            writeList(w, "conversations", snapshot.conversations, false) { cv ->
                obj(
                    "id" to cv.id, "subjectId" to cv.subjectId, "userId" to cv.userId,
                    "title" to cv.title, "linkedDocumentId" to cv.linkedDocumentId,
                    "linkedDocumentName" to cv.linkedDocumentName,
                    "lastMessagePreview" to cv.lastMessagePreview, "messageCount" to cv.messageCount,
                    "isPinned" to cv.isPinned, "createdAtMillis" to cv.createdAtMillis,
                    "updatedAtMillis" to cv.updatedAtMillis
                )
            }
            writeList(w, "chatMessages", snapshot.chatMessages, false) { m ->
                obj(
                    "id" to m.id, "subjectId" to m.subjectId, "senderRole" to m.senderRole,
                    "content" to m.content, "citationsJson" to m.citationsJson,
                    "scopeFileName" to m.scopeFileName, "createdAtMillis" to m.createdAtMillis,
                    "conversationId" to m.conversationId, "userId" to m.userId,
                    "attachmentsJson" to m.attachmentsJson, "modelUsed" to m.modelUsed,
                    "requestedModelId" to m.requestedModelId
                )
            }
            writeList(w, "activities", snapshot.activities, false) { act ->
                obj(
                    "id" to act.id, "subjectId" to act.subjectId, "subjectTitle" to act.subjectTitle,
                    "activityType" to act.activityType, "detail" to act.detail,
                    "createdAtMillis" to act.createdAtMillis
                )
            }
            writeList(w, "homeworkSolutions", snapshot.homeworkSolutions, false) { hw ->
                obj(
                    "id" to hw.id, "subjectTag" to hw.subjectTag, "problemText" to hw.problemText,
                    "imagePath" to hw.imagePath, "solutionJson" to hw.solutionJson,
                    "followUpsJson" to hw.followUpsJson, "createdAtMillis" to hw.createdAtMillis
                )
            }
            writeList(w, "topicMastery", snapshot.topicMastery, false) { tm ->
                obj(
                    "id" to tm.id, "subjectId" to tm.subjectId, "topicKey" to tm.topicKey,
                    "topicLabel" to tm.topicLabel, "correctCount" to tm.correctCount,
                    "totalCount" to tm.totalCount, "lastTestedAtMillis" to tm.lastTestedAtMillis
                )
            }
            writeList(w, "courseTopics", snapshot.courseTopics, false) { ct ->
                obj(
                    "id" to ct.id, "subjectId" to ct.subjectId, "orderIndex" to ct.orderIndex,
                    "chapterTitle" to ct.chapterTitle, "unitTitle" to ct.unitTitle,
                    "topicTitle" to ct.topicTitle, "subConceptsJson" to ct.subConceptsJson,
                    "objectivesJson" to ct.objectivesJson, "prerequisitesJson" to ct.prerequisitesJson,
                    "sourceFileName" to ct.sourceFileName, "startPage" to ct.startPage,
                    "endPage" to ct.endPage, "coverageStatus" to ct.coverageStatus,
                    "objectivesCoveredCount" to ct.objectivesCoveredCount,
                    "objectivesTotalCount" to ct.objectivesTotalCount,
                    "understandingScore" to ct.understandingScore, "updatedAtMillis" to ct.updatedAtMillis
                )
            }
            writeList(w, "extractionReports", snapshot.extractionReports, false) { r ->
                obj(
                    "subjectId" to r.subjectId, "totalFiles" to r.totalFiles, "totalPages" to r.totalPages,
                    "extractedTextPages" to r.extractedTextPages, "ocrCompletedPages" to r.ocrCompletedPages,
                    "unextractablePagesJson" to r.unextractablePagesJson,
                    "coveragePercent" to r.coveragePercent, "updatedAtMillis" to r.updatedAtMillis
                )
            }
            writeList(w, "autonomousSessions", snapshot.autonomousSessions, false) { s ->
                obj(
                    "subjectId" to s.subjectId, "activeTopicId" to s.activeTopicId,
                    "preferredStyleKey" to s.preferredStyleKey, "turnCount" to s.turnCount,
                    "boardElementsJson" to s.boardElementsJson,
                    "segmentsHistoryJson" to s.segmentsHistoryJson,
                    "interruptStackJson" to s.interruptStackJson,
                    "lastSegmentIndex" to s.lastSegmentIndex, "updatedAtMillis" to s.updatedAtMillis
                )
            }
            writeList(w, "subjectMemories", snapshot.subjectMemories, false) { sm ->
                obj(
                    "subjectId" to sm.subjectId, "materialHash" to sm.materialHash,
                    "extractedDigest" to sm.extractedDigest, "summaryDigest" to sm.summaryDigest,
                    "keyConceptsJson" to sm.keyConceptsJson,
                    "terminologyGlossaryJson" to sm.terminologyGlossaryJson,
                    "explanationsDigest" to sm.explanationsDigest, "quizzesDigest" to sm.quizzesDigest,
                    "weakTopicsJson" to sm.weakTopicsJson, "updatedAtMillis" to sm.updatedAtMillis
                )
            }
            writeList(w, "documentAiMemories", snapshot.documentAiMemories, false) { dm ->
                obj(
                    "pdfFileId" to dm.pdfFileId, "subjectId" to dm.subjectId,
                    "documentInstructions" to dm.documentInstructions,
                    "instructionsEnabled" to dm.instructionsEnabled,
                    "customNotesJson" to dm.customNotesJson, "notesEnabled" to dm.notesEnabled,
                    "updatedAtMillis" to dm.updatedAtMillis
                )
            }
            writeList(w, "documentBlocks", snapshot.documentBlocks, false) { b ->
                obj(
                    "blockId" to b.blockId, "documentId" to b.documentId, "subjectId" to b.subjectId,
                    "fileName" to b.fileName, "pageNumber" to b.pageNumber,
                    "readingOrder" to b.readingOrder, "blockType" to b.blockType,
                    "sectionId" to b.sectionId, "content" to b.content,
                    "extractionStatus" to b.extractionStatus, "isIndexed" to b.isIndexed,
                    "updatedAtMillis" to b.updatedAtMillis
                )
            }
            writeList(w, "semanticChunks", snapshot.semanticChunks, false) { sc ->
                obj(
                    "chunkId" to sc.chunkId, "documentId" to sc.documentId, "subjectId" to sc.subjectId,
                    "fileName" to sc.fileName, "chunkOrder" to sc.chunkOrder,
                    "sectionId" to sc.sectionId, "sectionTitle" to sc.sectionTitle,
                    "pageNumbersCsv" to sc.pageNumbersCsv, "blockIdsJson" to sc.blockIdsJson,
                    "content" to sc.content, "normalizedText" to sc.normalizedText,
                    "hasTable" to sc.hasTable, "hasEquation" to sc.hasEquation,
                    "hasFigure" to sc.hasFigure, "batchIndex" to sc.batchIndex,
                    "isAnalyzed" to sc.isAnalyzed, "updatedAtMillis" to sc.updatedAtMillis
                )
            }
            writeList(w, "knowledgeMaps", snapshot.knowledgeMaps, false) { km ->
                obj(
                    "mapId" to km.mapId, "subjectId" to km.subjectId, "documentId" to km.documentId,
                    "documentName" to km.documentName, "materialHash" to km.materialHash,
                    "status" to km.status, "totalBatches" to km.totalBatches,
                    "completedBatches" to km.completedBatches,
                    "lastCompletedBatchIndex" to km.lastCompletedBatchIndex,
                    "lastError" to km.lastError, "overview" to km.overview,
                    "totalTopics" to km.totalTopics, "updatedAtMillis" to km.updatedAtMillis
                )
            }
            writeList(w, "knowledgeTopics", snapshot.knowledgeTopics, false) { kt ->
                obj(
                    "topicId" to kt.topicId, "mapId" to kt.mapId, "subjectId" to kt.subjectId,
                    "documentId" to kt.documentId, "parentTopicId" to kt.parentTopicId,
                    "level" to kt.level, "orderIndex" to kt.orderIndex, "title" to kt.title,
                    "normalizedTitle" to kt.normalizedTitle, "summary" to kt.summary,
                    "nodeType" to kt.nodeType, "pageNumbersJson" to kt.pageNumbersJson,
                    "blockIdsJson" to kt.blockIdsJson, "chunkIdsJson" to kt.chunkIdsJson,
                    "definitionsJson" to kt.definitionsJson, "terminologyJson" to kt.terminologyJson,
                    "mechanismsJson" to kt.mechanismsJson, "equationsJson" to kt.equationsJson,
                    "tablesJson" to kt.tablesJson, "figuresJson" to kt.figuresJson,
                    "examplesJson" to kt.examplesJson, "comparisonsJson" to kt.comparisonsJson,
                    "clinicalAppsJson" to kt.clinicalAppsJson,
                    "relatedTopicIdsJson" to kt.relatedTopicIdsJson,
                    "crossReferencesJson" to kt.crossReferencesJson,
                    "updatedAtMillis" to kt.updatedAtMillis
                )
            }
            writeList(w, "documentCoverages", snapshot.documentCoverages, false) { dc ->
                obj(
                    "coverageId" to dc.coverageId, "subjectId" to dc.subjectId,
                    "documentId" to dc.documentId, "documentName" to dc.documentName,
                    "totalPages" to dc.totalPages, "extractedPages" to dc.extractedPages,
                    "ocrPendingPages" to dc.ocrPendingPages, "ocrCompletedPages" to dc.ocrCompletedPages,
                    "failedPages" to dc.failedPages, "totalBlocks" to dc.totalBlocks,
                    "analyzedBlocks" to dc.analyzedBlocks, "indexedBlocks" to dc.indexedBlocks,
                    "unprocessedBlocks" to dc.unprocessedBlocks, "failedBlocks" to dc.failedBlocks,
                    "tablesProcessed" to dc.tablesProcessed, "figuresProcessed" to dc.figuresProcessed,
                    "equationsProcessed" to dc.equationsProcessed,
                    "isTrulyComplete" to dc.isTrulyComplete,
                    "incompleteReasonsJson" to dc.incompleteReasonsJson,
                    "updatedAtMillis" to dc.updatedAtMillis
                )
            }
            writeList(w, "topicExplanations", snapshot.topicExplanations, false) { te ->
                obj(
                    "explanationId" to te.explanationId, "subjectId" to te.subjectId,
                    "documentId" to te.documentId, "workflowType" to te.workflowType,
                    "topicId" to te.topicId, "topicQuery" to te.topicQuery,
                    "pageNumber" to te.pageNumber, "materialHash" to te.materialHash,
                    "languageCode" to te.languageCode, "title" to te.title,
                    "fullMarkdown" to te.fullMarkdown, "sectionsJson" to te.sectionsJson,
                    "sourcePageNumbersJson" to te.sourcePageNumbersJson,
                    "retrievedBlockIdsJson" to te.retrievedBlockIdsJson,
                    "coveredBlockIdsJson" to te.coveredBlockIdsJson,
                    "uncoveredReasonsJson" to te.uncoveredReasonsJson,
                    "coveragePercent" to te.coveragePercent, "modelUsed" to te.modelUsed,
                    "updatedAtMillis" to te.updatedAtMillis,
                    "versionNumber" to te.versionNumber, "totalVersions" to te.totalVersions,
                    "providerUsed" to te.providerUsed, "createdAtMillis" to te.createdAtMillis,
                    "regenerationReason" to te.regenerationReason
                )
            }
            writeList(w, "topicExplanationVersions", snapshot.topicExplanationVersions, false) { tv ->
                obj(
                    "versionId" to tv.versionId, "explanationId" to tv.explanationId,
                    "subjectId" to tv.subjectId, "documentId" to tv.documentId,
                    "topicId" to tv.topicId, "topicTitle" to tv.topicTitle,
                    "workflowType" to tv.workflowType, "versionNumber" to tv.versionNumber,
                    "languageCode" to tv.languageCode, "fullMarkdown" to tv.fullMarkdown,
                    "sectionsJson" to tv.sectionsJson, "sourcePageNumbersJson" to tv.sourcePageNumbersJson,
                    "retrievedBlockIdsJson" to tv.retrievedBlockIdsJson,
                    "coveredBlockIdsJson" to tv.coveredBlockIdsJson,
                    "uncoveredReasonsJson" to tv.uncoveredReasonsJson,
                    "coveragePercent" to tv.coveragePercent, "providerUsed" to tv.providerUsed,
                    "modelUsed" to tv.modelUsed, "regenerationReason" to tv.regenerationReason,
                    "createdAtMillis" to tv.createdAtMillis
                )
            }
            writeList(w, "pageCheckpoints", snapshot.pageCheckpoints, false) { pc ->
                obj(
                    "checkpointId" to pc.checkpointId, "documentId" to pc.documentId,
                    "subjectId" to pc.subjectId, "pageNumber" to pc.pageNumber,
                    "stage" to pc.stage, "processingVersion" to pc.processingVersion,
                    "inputHash" to pc.inputHash, "outputHash" to pc.outputHash,
                    "indexedContentHash" to pc.indexedContentHash,
                    "extractionMethod" to pc.extractionMethod,
                    "extractionQualityScore" to pc.extractionQualityScore,
                    "ocrConfidence" to pc.ocrConfidence, "modelUsed" to pc.modelUsed,
                    "status" to pc.status, "retryCount" to pc.retryCount,
                    "processCount" to pc.processCount, "lastReprocessReason" to pc.lastReprocessReason,
                    "lastError" to pc.lastError, "lastUsageJson" to pc.lastUsageJson,
                    "updatedAtMillis" to pc.updatedAtMillis
                )
            }
            writeList(w, "processingJobs", snapshot.processingJobs, false) { j ->
                obj(
                    "documentId" to j.documentId, "subjectId" to j.subjectId,
                    "documentName" to j.documentName, "documentFingerprint" to j.documentFingerprint,
                    "processingVersion" to j.processingVersion, "currentStage" to j.currentStage,
                    "status" to j.status, "totalPages" to j.totalPages,
                    "completedPages" to j.completedPages, "ocrRequiredPages" to j.ocrRequiredPages,
                    "ocrCompletedPages" to j.ocrCompletedPages, "failedPages" to j.failedPages,
                    "needsReviewPages" to j.needsReviewPages,
                    "crossLinksTopicsHash" to j.crossLinksTopicsHash,
                    "lastError" to j.lastError, "updatedAtMillis" to j.updatedAtMillis
                )
            }
            writeList(w, "teachingLearningProgress", snapshot.teachingLearningProgress, false) { lp ->
                obj(
                    "progressKey" to lp.progressKey, "explanationId" to lp.explanationId,
                    "subjectId" to lp.subjectId, "documentId" to lp.documentId,
                    "topicId" to lp.topicId, "topicTitle" to lp.topicTitle,
                    "lastSectionId" to lp.lastSectionId, "lastSectionTitle" to lp.lastSectionTitle,
                    "lastSectionIndex" to lp.lastSectionIndex,
                    "lastSubsectionId" to lp.lastSubsectionId,
                    "lastSubsectionTitle" to lp.lastSubsectionTitle,
                    "lastContentBlockId" to lp.lastContentBlockId,
                    "lastPositionLabel" to lp.lastPositionLabel,
                    "lastPositionIndex" to lp.lastPositionIndex,
                    "updatedAtMillis" to lp.updatedAtMillis
                )
            }
            writeList(w, "teachingSectionProgress", snapshot.teachingSectionProgress, false) { sp ->
                obj(
                    "id" to sp.id, "explanationId" to sp.explanationId,
                    "subjectId" to sp.subjectId, "topicId" to sp.topicId,
                    "sectionId" to sp.sectionId, "sectionTitle" to sp.sectionTitle,
                    "sectionIndex" to sp.sectionIndex, "status" to sp.status,
                    "completedAtMillis" to sp.completedAtMillis,
                    "lastVisitedAtMillis" to sp.lastVisitedAtMillis,
                    "updatedAtMillis" to sp.updatedAtMillis
                )
            }
            writeList(w, "teachingDuplicateFindings", snapshot.teachingDuplicateFindings, false) { df ->
                obj(
                    "id" to df.id, "explanationId" to df.explanationId,
                    "subjectId" to df.subjectId, "contentHash" to df.contentHash,
                    "currentSectionId" to df.currentSectionId,
                    "currentSubsectionId" to df.currentSubsectionId,
                    "currentBlockId" to df.currentBlockId,
                    "originalSectionId" to df.originalSectionId,
                    "originalSectionTitle" to df.originalSectionTitle,
                    "originalSubsectionId" to df.originalSubsectionId,
                    "originalBlockId" to df.originalBlockId,
                    "duplicateType" to df.duplicateType, "confidence" to df.confidence,
                    "explanation" to df.explanation, "matchedExcerpt" to df.matchedExcerpt,
                    "analysisSource" to df.analysisSource, "updatedAtMillis" to df.updatedAtMillis
                )
            }
            w.write("}")
            w.flush()
        }
    }

    fun readDatabaseSnapshotFromFile(inputFile: File): BackupDatabaseSnapshot {
        val raw = inputFile.readText(Charsets.UTF_8)
        return decodeDatabaseSnapshot(raw)
    }

    fun decodeDatabaseSnapshot(json: String): BackupDatabaseSnapshot {
        val root = MiniJsonParser(json).parseValue() as? Map<*, *>
            ?: throw IllegalArgumentException("Invalid database_export.json root object.")
        return BackupDatabaseSnapshot(
            dbSchemaVersion = root.intVal("dbSchemaVersion", BackupManifest.CURRENT_DB_SCHEMA_VERSION),
            exportedAtMillis = root.longVal("exportedAtMillis", 0L),
            firebaseUid = root.strVal("firebaseUid"),
            subjects = root.mapList("subjects") { m ->
                LocalSubjectEntity(
                    id = m.strVal("id"), title = m.strVal("title"), description = m.strVal("description"),
                    colorIndex = m.intVal("colorIndex"), iconKey = m.strVal("iconKey", "science"),
                    fileCount = m.intVal("fileCount"), totalPages = m.intVal("totalPages"),
                    progressPercent = m.intVal("progressPercent"), lastFileName = m.strVal("lastFileName"),
                    lastPageRead = m.intVal("lastPageRead"), knowledgeSummary = m.strVal("knowledgeSummary"),
                    createdAtMillis = m.longVal("createdAtMillis"), updatedAtMillis = m.longVal("updatedAtMillis")
                )
            },
            pdfFiles = root.mapList("pdfFiles") { m ->
                PdfFileEntity(
                    id = m.strVal("id"), subjectId = m.strVal("subjectId"),
                    displayName = m.strVal("displayName"), localPath = m.strVal("localPath"),
                    pageCount = m.intVal("pageCount"), fileSizeBytes = m.longVal("fileSizeBytes"),
                    sortOrder = m.intVal("sortOrder"), lastReadPage = m.intVal("lastReadPage", 1),
                    diagramPageNumbersCsv = m.strVal("diagramPageNumbersCsv"),
                    ocrApplied = m.boolVal("ocrApplied"), status = m.strVal("status", "READY"),
                    errorMessage = m.strVal("errorMessage"), addedAtMillis = m.longVal("addedAtMillis"),
                    docFormat = m.strVal("docFormat", "PDF"), contentHash = m.strVal("contentHash"),
                    isTrashed = m.boolVal("isTrashed"), trashedAtMillis = m.longVal("trashedAtMillis"),
                    documentKind = m.strVal("documentKind", "PDF")
                )
            },
            pdfPages = root.mapList("pdfPages") { m ->
                PdfPageEntity(
                    id = m.longVal("id"), subjectId = m.strVal("subjectId"),
                    pdfFileId = m.strVal("pdfFileId"), fileName = m.strVal("fileName"),
                    pageNumber = m.intVal("pageNumber", 1), extractedText = m.strVal("extractedText"),
                    headings = m.strVal("headings"), hasDiagramOrImage = m.boolVal("hasDiagramOrImage"),
                    ocrProcessed = m.boolVal("ocrProcessed"), pageHash = m.strVal("pageHash")
                )
            },
            pdfChunks = root.mapList("pdfChunks") { m ->
                PdfChunkEntity(
                    id = m.longVal("id"), subjectId = m.strVal("subjectId"),
                    pdfFileId = m.strVal("pdfFileId"), fileName = m.strVal("fileName"),
                    pageNumber = m.intVal("pageNumber", 1), chunkIndex = m.intVal("chunkIndex"),
                    text = m.strVal("text"), normalizedText = m.strVal("normalizedText")
                )
            },
            pdfAnnotations = root.mapList("pdfAnnotations") { m ->
                PdfAnnotationEntity(
                    id = m.strVal("id"), subjectId = m.strVal("subjectId"),
                    pdfFileId = m.strVal("pdfFileId"), pageNumber = m.intVal("pageNumber", 1),
                    toolType = m.strVal("toolType"), colorArgb = m.longVal("colorArgb"),
                    strokeWidthNorm = m.floatVal("strokeWidthNorm", 0.005f),
                    opacity = m.floatVal("opacity", 1f), pointsJson = m.strVal("pointsJson", "[]"),
                    isUnderlineMarkup = m.boolVal("isUnderlineMarkup"),
                    textSnippet = m.strVal("textSnippet"),
                    createdAtMillis = m.longVal("createdAtMillis"),
                    updatedAtMillis = m.longVal("updatedAtMillis")
                )
            },
            artifacts = root.mapList("artifacts") { m ->
                LocalArtifactEntity(
                    id = m.strVal("id"), subjectId = m.strVal("subjectId"), mode = m.strVal("mode"),
                    title = m.strVal("title"), content = m.strVal("content"),
                    scopeLabel = m.strVal("scopeLabel"),
                    createdAtMillis = m.longVal("createdAtMillis"), updatedAtMillis = m.longVal("updatedAtMillis")
                )
            },
            flashcards = root.mapList("flashcards") { m ->
                LocalFlashcardEntity(
                    id = m.strVal("id"), subjectId = m.strVal("subjectId"),
                    front = m.strVal("front"), back = m.strVal("back"),
                    citation = m.strVal("citation"), mastered = m.boolVal("mastered"),
                    reviewCount = m.intVal("reviewCount"), easeFactor = m.floatVal("easeFactor", 2.5f),
                    intervalDays = m.intVal("intervalDays"), repetitions = m.intVal("repetitions"),
                    nextReviewAtMillis = m.longVal("nextReviewAtMillis"),
                    createdAtMillis = m.longVal("createdAtMillis"), updatedAtMillis = m.longVal("updatedAtMillis")
                )
            },
            quizResults = root.mapList("quizResults") { m ->
                LocalQuizResultEntity(
                    id = m.strVal("id"), subjectId = m.strVal("subjectId"),
                    quizTitle = m.strVal("quizTitle"), score = m.intVal("score"),
                    totalQuestions = m.intVal("totalQuestions", 1), percentage = m.intVal("percentage"),
                    summaryNote = m.strVal("summaryNote"), createdAtMillis = m.longVal("createdAtMillis")
                )
            },
            conversations = root.mapList("conversations") { m ->
                LocalConversationEntity(
                    id = m.strVal("id"), subjectId = m.strVal("subjectId"), userId = m.strVal("userId"),
                    title = m.strVal("title"), linkedDocumentId = m.strVal("linkedDocumentId"),
                    linkedDocumentName = m.strVal("linkedDocumentName"),
                    lastMessagePreview = m.strVal("lastMessagePreview"),
                    messageCount = m.intVal("messageCount"), isPinned = m.boolVal("isPinned"),
                    createdAtMillis = m.longVal("createdAtMillis"), updatedAtMillis = m.longVal("updatedAtMillis")
                )
            },
            chatMessages = root.mapList("chatMessages") { m ->
                LocalChatMessageEntity(
                    id = m.strVal("id"), subjectId = m.strVal("subjectId"),
                    senderRole = m.strVal("senderRole", "USER"), content = m.strVal("content"),
                    citationsJson = m.strVal("citationsJson", "[]"),
                    scopeFileName = m.strVal("scopeFileName"), createdAtMillis = m.longVal("createdAtMillis"),
                    conversationId = m.strVal("conversationId"), userId = m.strVal("userId"),
                    attachmentsJson = m.strVal("attachmentsJson", "[]"),
                    modelUsed = m.strVal("modelUsed"), requestedModelId = m.strVal("requestedModelId")
                )
            },
            activities = root.mapList("activities") { m ->
                LocalActivityEntity(
                    id = m.strVal("id"), subjectId = m.strVal("subjectId"),
                    subjectTitle = m.strVal("subjectTitle"), activityType = m.strVal("activityType"),
                    detail = m.strVal("detail"), createdAtMillis = m.longVal("createdAtMillis")
                )
            },
            homeworkSolutions = root.mapList("homeworkSolutions") { m ->
                HomeworkSolutionEntity(
                    id = m.strVal("id"), subjectTag = m.strVal("subjectTag", "GENERAL"),
                    problemText = m.strVal("problemText"), imagePath = m.strVal("imagePath"),
                    solutionJson = m.strVal("solutionJson"), followUpsJson = m.strVal("followUpsJson", "[]"),
                    createdAtMillis = m.longVal("createdAtMillis")
                )
            },
            topicMastery = root.mapList("topicMastery") { m ->
                TopicMasteryEntity(
                    id = m.strVal("id"), subjectId = m.strVal("subjectId"),
                    topicKey = m.strVal("topicKey"), topicLabel = m.strVal("topicLabel"),
                    correctCount = m.intVal("correctCount"), totalCount = m.intVal("totalCount"),
                    lastTestedAtMillis = m.longVal("lastTestedAtMillis")
                )
            },
            courseTopics = root.mapList("courseTopics") { m ->
                CourseTopicEntity(
                    id = m.strVal("id"), subjectId = m.strVal("subjectId"),
                    orderIndex = m.intVal("orderIndex"), chapterTitle = m.strVal("chapterTitle"),
                    unitTitle = m.strVal("unitTitle"), topicTitle = m.strVal("topicTitle"),
                    subConceptsJson = m.strVal("subConceptsJson", "[]"),
                    objectivesJson = m.strVal("objectivesJson", "[]"),
                    prerequisitesJson = m.strVal("prerequisitesJson", "[]"),
                    sourceFileName = m.strVal("sourceFileName"), startPage = m.intVal("startPage", 1),
                    endPage = m.intVal("endPage", 1), coverageStatus = m.strVal("coverageStatus", "NOT_STARTED"),
                    objectivesCoveredCount = m.intVal("objectivesCoveredCount"),
                    objectivesTotalCount = m.intVal("objectivesTotalCount", 1),
                    understandingScore = m.intVal("understandingScore"),
                    updatedAtMillis = m.longVal("updatedAtMillis")
                )
            },
            extractionReports = root.mapList("extractionReports") { m ->
                MaterialExtractionReportEntity(
                    subjectId = m.strVal("subjectId"), totalFiles = m.intVal("totalFiles"),
                    totalPages = m.intVal("totalPages"), extractedTextPages = m.intVal("extractedTextPages"),
                    ocrCompletedPages = m.intVal("ocrCompletedPages"),
                    unextractablePagesJson = m.strVal("unextractablePagesJson", "[]"),
                    coveragePercent = m.intVal("coveragePercent"), updatedAtMillis = m.longVal("updatedAtMillis")
                )
            },
            autonomousSessions = root.mapList("autonomousSessions") { m ->
                AutonomousTutorSessionEntity(
                    subjectId = m.strVal("subjectId"), activeTopicId = m.strVal("activeTopicId"),
                    preferredStyleKey = m.strVal("preferredStyleKey", "SIMPLE_FROM_ZERO"),
                    turnCount = m.intVal("turnCount"),
                    boardElementsJson = m.strVal("boardElementsJson", "[]"),
                    segmentsHistoryJson = m.strVal("segmentsHistoryJson", "[]"),
                    interruptStackJson = m.strVal("interruptStackJson", "[]"),
                    lastSegmentIndex = m.intVal("lastSegmentIndex"),
                    updatedAtMillis = m.longVal("updatedAtMillis")
                )
            },
            subjectMemories = root.mapList("subjectMemories") { m ->
                SubjectMemoryEntity(
                    subjectId = m.strVal("subjectId"), materialHash = m.strVal("materialHash"),
                    extractedDigest = m.strVal("extractedDigest"), summaryDigest = m.strVal("summaryDigest"),
                    keyConceptsJson = m.strVal("keyConceptsJson", "[]"),
                    terminologyGlossaryJson = m.strVal("terminologyGlossaryJson", "[]"),
                    explanationsDigest = m.strVal("explanationsDigest"),
                    quizzesDigest = m.strVal("quizzesDigest"),
                    weakTopicsJson = m.strVal("weakTopicsJson", "[]"),
                    updatedAtMillis = m.longVal("updatedAtMillis")
                )
            },
            documentAiMemories = root.mapList("documentAiMemories") { m ->
                DocumentAiMemoryEntity(
                    pdfFileId = m.strVal("pdfFileId"), subjectId = m.strVal("subjectId"),
                    documentInstructions = m.strVal("documentInstructions"),
                    instructionsEnabled = m.boolVal("instructionsEnabled", true),
                    customNotesJson = m.strVal("customNotesJson", "[]"),
                    notesEnabled = m.boolVal("notesEnabled", true),
                    updatedAtMillis = m.longVal("updatedAtMillis")
                )
            },
            documentBlocks = root.mapList("documentBlocks") { m ->
                DocumentBlockEntity(
                    blockId = m.strVal("blockId"), documentId = m.strVal("documentId"),
                    subjectId = m.strVal("subjectId"), fileName = m.strVal("fileName"),
                    pageNumber = m.intVal("pageNumber", 1), readingOrder = m.intVal("readingOrder"),
                    blockType = m.strVal("blockType", "PARAGRAPH"), sectionId = m.strVal("sectionId"),
                    content = m.strVal("content"), extractionStatus = m.strVal("extractionStatus", "COMPLETED"),
                    isIndexed = m.boolVal("isIndexed"), updatedAtMillis = m.longVal("updatedAtMillis")
                )
            },
            semanticChunks = root.mapList("semanticChunks") { m ->
                SemanticChunkEntity(
                    chunkId = m.strVal("chunkId"), documentId = m.strVal("documentId"),
                    subjectId = m.strVal("subjectId"), fileName = m.strVal("fileName"),
                    chunkOrder = m.intVal("chunkOrder"), sectionId = m.strVal("sectionId"),
                    sectionTitle = m.strVal("sectionTitle"), pageNumbersCsv = m.strVal("pageNumbersCsv"),
                    blockIdsJson = m.strVal("blockIdsJson", "[]"), content = m.strVal("content"),
                    normalizedText = m.strVal("normalizedText"), hasTable = m.boolVal("hasTable"),
                    hasEquation = m.boolVal("hasEquation"), hasFigure = m.boolVal("hasFigure"),
                    batchIndex = m.intVal("batchIndex"), isAnalyzed = m.boolVal("isAnalyzed"),
                    updatedAtMillis = m.longVal("updatedAtMillis")
                )
            },
            knowledgeMaps = root.mapList("knowledgeMaps") { m ->
                KnowledgeMapEntity(
                    mapId = m.strVal("mapId"), subjectId = m.strVal("subjectId"),
                    documentId = m.strVal("documentId"), documentName = m.strVal("documentName"),
                    materialHash = m.strVal("materialHash"), status = m.strVal("status", "PENDING"),
                    totalBatches = m.intVal("totalBatches"), completedBatches = m.intVal("completedBatches"),
                    lastCompletedBatchIndex = m.intVal("lastCompletedBatchIndex", -1),
                    lastError = m.strVal("lastError"), overview = m.strVal("overview"),
                    totalTopics = m.intVal("totalTopics"), updatedAtMillis = m.longVal("updatedAtMillis")
                )
            },
            knowledgeTopics = root.mapList("knowledgeTopics") { m ->
                KnowledgeTopicEntity(
                    topicId = m.strVal("topicId"), mapId = m.strVal("mapId"),
                    subjectId = m.strVal("subjectId"), documentId = m.strVal("documentId"),
                    parentTopicId = m.strVal("parentTopicId"), level = m.intVal("level"),
                    orderIndex = m.intVal("orderIndex"), title = m.strVal("title"),
                    normalizedTitle = m.strVal("normalizedTitle"), summary = m.strVal("summary"),
                    nodeType = m.strVal("nodeType", "MAIN_TOPIC"),
                    pageNumbersJson = m.strVal("pageNumbersJson", "[]"),
                    blockIdsJson = m.strVal("blockIdsJson", "[]"),
                    chunkIdsJson = m.strVal("chunkIdsJson", "[]"),
                    definitionsJson = m.strVal("definitionsJson", "[]"),
                    terminologyJson = m.strVal("terminologyJson", "[]"),
                    mechanismsJson = m.strVal("mechanismsJson", "[]"),
                    equationsJson = m.strVal("equationsJson", "[]"),
                    tablesJson = m.strVal("tablesJson", "[]"),
                    figuresJson = m.strVal("figuresJson", "[]"),
                    examplesJson = m.strVal("examplesJson", "[]"),
                    comparisonsJson = m.strVal("comparisonsJson", "[]"),
                    clinicalAppsJson = m.strVal("clinicalAppsJson", "[]"),
                    relatedTopicIdsJson = m.strVal("relatedTopicIdsJson", "[]"),
                    crossReferencesJson = m.strVal("crossReferencesJson", "[]"),
                    updatedAtMillis = m.longVal("updatedAtMillis")
                )
            },
            documentCoverages = root.mapList("documentCoverages") { m ->
                DocumentCoverageEntity(
                    coverageId = m.strVal("coverageId"), subjectId = m.strVal("subjectId"),
                    documentId = m.strVal("documentId"), documentName = m.strVal("documentName"),
                    totalPages = m.intVal("totalPages"), extractedPages = m.intVal("extractedPages"),
                    ocrPendingPages = m.intVal("ocrPendingPages"),
                    ocrCompletedPages = m.intVal("ocrCompletedPages"), failedPages = m.intVal("failedPages"),
                    totalBlocks = m.intVal("totalBlocks"), analyzedBlocks = m.intVal("analyzedBlocks"),
                    indexedBlocks = m.intVal("indexedBlocks"),
                    unprocessedBlocks = m.intVal("unprocessedBlocks"), failedBlocks = m.intVal("failedBlocks"),
                    tablesProcessed = m.intVal("tablesProcessed"), figuresProcessed = m.intVal("figuresProcessed"),
                    equationsProcessed = m.intVal("equationsProcessed"),
                    isTrulyComplete = m.boolVal("isTrulyComplete"),
                    incompleteReasonsJson = m.strVal("incompleteReasonsJson", "[]"),
                    updatedAtMillis = m.longVal("updatedAtMillis")
                )
            },
            topicExplanations = root.mapList("topicExplanations") { m ->
                val updated = m.longVal("updatedAtMillis")
                TopicExplanationEntity(
                    explanationId = m.strVal("explanationId"), subjectId = m.strVal("subjectId"),
                    documentId = m.strVal("documentId"), workflowType = m.strVal("workflowType", "TOPIC"),
                    topicId = m.strVal("topicId"), topicQuery = m.strVal("topicQuery"),
                    pageNumber = m.intVal("pageNumber"), materialHash = m.strVal("materialHash"),
                    languageCode = m.strVal("languageCode", "ar"), title = m.strVal("title"),
                    fullMarkdown = m.strVal("fullMarkdown"), sectionsJson = m.strVal("sectionsJson", "[]"),
                    sourcePageNumbersJson = m.strVal("sourcePageNumbersJson", "[]"),
                    retrievedBlockIdsJson = m.strVal("retrievedBlockIdsJson", "[]"),
                    coveredBlockIdsJson = m.strVal("coveredBlockIdsJson", "[]"),
                    uncoveredReasonsJson = m.strVal("uncoveredReasonsJson", "[]"),
                    coveragePercent = m.intVal("coveragePercent"), modelUsed = m.strVal("modelUsed"),
                    updatedAtMillis = updated,
                    versionNumber = m.intVal("versionNumber", 1).coerceAtLeast(1),
                    totalVersions = m.intVal("totalVersions", 1).coerceAtLeast(1),
                    providerUsed = m.strVal("providerUsed", "GEMINI"),
                    createdAtMillis = m.longVal("createdAtMillis").takeIf { it > 0L } ?: updated,
                    regenerationReason = m.strVal("regenerationReason")
                )
            },
            topicExplanationVersions = root.mapList("topicExplanationVersions") { m ->
                TopicExplanationVersionEntity(
                    versionId = m.strVal("versionId"), explanationId = m.strVal("explanationId"),
                    subjectId = m.strVal("subjectId"), documentId = m.strVal("documentId"),
                    topicId = m.strVal("topicId"), topicTitle = m.strVal("topicTitle"),
                    workflowType = m.strVal("workflowType", "TOPIC"),
                    versionNumber = m.intVal("versionNumber", 1).coerceAtLeast(1),
                    languageCode = m.strVal("languageCode", "ar"), fullMarkdown = m.strVal("fullMarkdown"),
                    sectionsJson = m.strVal("sectionsJson", "[]"),
                    sourcePageNumbersJson = m.strVal("sourcePageNumbersJson", "[]"),
                    retrievedBlockIdsJson = m.strVal("retrievedBlockIdsJson", "[]"),
                    coveredBlockIdsJson = m.strVal("coveredBlockIdsJson", "[]"),
                    uncoveredReasonsJson = m.strVal("uncoveredReasonsJson", "[]"),
                    coveragePercent = m.intVal("coveragePercent"),
                    providerUsed = m.strVal("providerUsed", "GEMINI"),
                    modelUsed = m.strVal("modelUsed"),
                    regenerationReason = m.strVal("regenerationReason"),
                    createdAtMillis = m.longVal("createdAtMillis")
                )
            },
            pageCheckpoints = root.mapList("pageCheckpoints") { m ->
                PageProcessingCheckpointEntity(
                    checkpointId = m.strVal("checkpointId"), documentId = m.strVal("documentId"),
                    subjectId = m.strVal("subjectId"), pageNumber = m.intVal("pageNumber", 1),
                    stage = m.strVal("stage"), processingVersion = m.intVal("processingVersion", 2),
                    inputHash = m.strVal("inputHash"), outputHash = m.strVal("outputHash"),
                    indexedContentHash = m.strVal("indexedContentHash"),
                    extractionMethod = m.strVal("extractionMethod"),
                    extractionQualityScore = m.intVal("extractionQualityScore"),
                    ocrConfidence = m.intVal("ocrConfidence"), modelUsed = m.strVal("modelUsed"),
                    status = m.strVal("status", "PENDING"), retryCount = m.intVal("retryCount"),
                    processCount = m.intVal("processCount"),
                    lastReprocessReason = m.strVal("lastReprocessReason"),
                    lastError = m.strVal("lastError"), lastUsageJson = m.strVal("lastUsageJson"),
                    updatedAtMillis = m.longVal("updatedAtMillis")
                )
            },
            processingJobs = root.mapList("processingJobs") { m ->
                DocumentProcessingJobEntity(
                    documentId = m.strVal("documentId"), subjectId = m.strVal("subjectId"),
                    documentName = m.strVal("documentName"),
                    documentFingerprint = m.strVal("documentFingerprint"),
                    processingVersion = m.intVal("processingVersion", 2),
                    currentStage = m.strVal("currentStage"), status = m.strVal("status", "PENDING"),
                    totalPages = m.intVal("totalPages"), completedPages = m.intVal("completedPages"),
                    ocrRequiredPages = m.intVal("ocrRequiredPages"),
                    ocrCompletedPages = m.intVal("ocrCompletedPages"), failedPages = m.intVal("failedPages"),
                    needsReviewPages = m.intVal("needsReviewPages"),
                    crossLinksTopicsHash = m.strVal("crossLinksTopicsHash"),
                    lastError = m.strVal("lastError"), updatedAtMillis = m.longVal("updatedAtMillis")
                )
            },
            teachingLearningProgress = root.mapList("teachingLearningProgress") { m ->
                TeachingLearningProgressEntity(
                    progressKey = m.strVal("progressKey"), explanationId = m.strVal("explanationId"),
                    subjectId = m.strVal("subjectId"), documentId = m.strVal("documentId"),
                    topicId = m.strVal("topicId"), topicTitle = m.strVal("topicTitle"),
                    lastSectionId = m.strVal("lastSectionId"), lastSectionTitle = m.strVal("lastSectionTitle"),
                    lastSectionIndex = m.intVal("lastSectionIndex"),
                    lastSubsectionId = m.strVal("lastSubsectionId"),
                    lastSubsectionTitle = m.strVal("lastSubsectionTitle"),
                    lastContentBlockId = m.strVal("lastContentBlockId"),
                    lastPositionLabel = m.strVal("lastPositionLabel"),
                    lastPositionIndex = m.intVal("lastPositionIndex"),
                    updatedAtMillis = m.longVal("updatedAtMillis")
                )
            },
            teachingSectionProgress = root.mapList("teachingSectionProgress") { m ->
                TeachingSectionProgressEntity(
                    id = m.strVal("id"), explanationId = m.strVal("explanationId"),
                    subjectId = m.strVal("subjectId"), topicId = m.strVal("topicId"),
                    sectionId = m.strVal("sectionId"), sectionTitle = m.strVal("sectionTitle"),
                    sectionIndex = m.intVal("sectionIndex"),
                    status = m.strVal("status", "NOT_STARTED"),
                    completedAtMillis = m.longVal("completedAtMillis"),
                    lastVisitedAtMillis = m.longVal("lastVisitedAtMillis"),
                    updatedAtMillis = m.longVal("updatedAtMillis")
                )
            },
            teachingDuplicateFindings = root.mapList("teachingDuplicateFindings") { m ->
                TeachingDuplicateInfoEntity(
                    id = m.strVal("id"), explanationId = m.strVal("explanationId"),
                    subjectId = m.strVal("subjectId"), contentHash = m.strVal("contentHash"),
                    currentSectionId = m.strVal("currentSectionId"),
                    currentSubsectionId = m.strVal("currentSubsectionId"),
                    currentBlockId = m.strVal("currentBlockId"),
                    originalSectionId = m.strVal("originalSectionId"),
                    originalSectionTitle = m.strVal("originalSectionTitle"),
                    originalSubsectionId = m.strVal("originalSubsectionId"),
                    originalBlockId = m.strVal("originalBlockId"),
                    duplicateType = m.strVal("duplicateType", "NEW_INFORMATION"),
                    confidence = m.floatVal("confidence"),
                    explanation = m.strVal("explanation"),
                    matchedExcerpt = m.strVal("matchedExcerpt"),
                    analysisSource = m.strVal("analysisSource", "HYBRID_LOCAL"),
                    updatedAtMillis = m.longVal("updatedAtMillis")
                )
            }
        )
    }

    private fun <T> writeList(
        writer: BufferedWriter,
        key: String,
        items: List<T>,
        isFirst: Boolean,
        serialize: (T) -> String
    ) {
        if (!isFirst) writer.write(",")
        writer.write("\"$key\":[")
        items.forEachIndexed { idx, item ->
            if (idx > 0) writer.write(",")
            writer.write(serialize(item))
        }
        writer.write("]")
    }

    private fun obj(vararg pairs: Pair<String, Any?>): String = buildString {
        append('{')
        pairs.forEachIndexed { idx, (k, v) ->
            if (idx > 0) append(',')
            append('"').append(escapeJson(k)).append("\":")
            when (v) {
                null -> append("null")
                is Boolean, is Int, is Long -> append(v.toString())
                is Float -> append(if (v.isFinite()) v.toString() else "0.0")
                is Double -> append(if (v.isFinite()) v.toString() else "0.0")
                else -> append('"').append(escapeJson(v.toString())).append('"')
            }
        }
        append('}')
    }

    private fun <T> Map<*, *>.mapList(key: String, mapper: (Map<*, *>) -> T): List<T> {
        val raw = this[key] as? List<*> ?: return emptyList()
        return raw.mapNotNull { item ->
            val m = item as? Map<*, *> ?: return@mapNotNull null
            mapper(m)
        }
    }
}
