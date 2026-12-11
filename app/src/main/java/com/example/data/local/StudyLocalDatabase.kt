package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        PdfFileEntity::class,
        PdfPageEntity::class,
        PdfChunkEntity::class,
        LocalSubjectEntity::class,
        LocalArtifactEntity::class,
        LocalFlashcardEntity::class,
        LocalQuizResultEntity::class,
        LocalConversationEntity::class,
        LocalChatMessageEntity::class,
        ChunkEmbeddingEntity::class,
        LocalActivityEntity::class,
        HomeworkSolutionEntity::class,
        TopicMasteryEntity::class,
        CourseTopicEntity::class,
        MaterialExtractionReportEntity::class,
        AutonomousTutorSessionEntity::class,
        AiAnalysisCacheEntity::class,
        SubjectMemoryEntity::class,
        AiUsageLogEntity::class,
        PdfAnnotationEntity::class,
        DocumentAiMemoryEntity::class,
        DocumentBlockEntity::class,
        SemanticChunkEntity::class,
        KnowledgeMapEntity::class,
        KnowledgeTopicEntity::class,
        DocumentCoverageEntity::class,
        TopicExplanationEntity::class,
        TopicExplanationVersionEntity::class,
        PageProcessingCheckpointEntity::class,
        OcrResultCacheEntity::class,
        DocumentProcessingJobEntity::class,
        TeachingLearningProgressEntity::class,
        TeachingSectionProgressEntity::class,
        TeachingDuplicateInfoEntity::class,
        BackgroundTaskEntity::class,
        PdfReadingPositionEntity::class,
        KnowledgeBasePositionEntity::class,
        TopicReadingPositionEntity::class
    ],
    version = 15,
    exportSchema = true
)
abstract class StudyLocalDatabase : RoomDatabase() {
    abstract fun studyLocalDao(): StudyLocalDao
    abstract fun workspaceLocalDao(): StudyWorkspaceLocalDao
    abstract fun documentIntelligenceDao(): DocumentIntelligenceDao
    abstract fun backgroundTaskDao(): BackgroundTaskDao
    abstract fun readingPositionDao(): ReadingPositionDao

    companion object {
        @Volatile
        private var INSTANCE: StudyLocalDatabase? = null

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `local_subjects` (
                        `id` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `description` TEXT NOT NULL,
                        `colorIndex` INTEGER NOT NULL,
                        `iconKey` TEXT NOT NULL,
                        `fileCount` INTEGER NOT NULL,
                        `totalPages` INTEGER NOT NULL,
                        `progressPercent` INTEGER NOT NULL,
                        `lastFileName` TEXT NOT NULL,
                        `lastPageRead` INTEGER NOT NULL,
                        `knowledgeSummary` TEXT NOT NULL,
                        `createdAtMillis` INTEGER NOT NULL,
                        `updatedAtMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `local_artifacts` (
                        `id` TEXT NOT NULL,
                        `subjectId` TEXT NOT NULL,
                        `mode` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `content` TEXT NOT NULL,
                        `scopeLabel` TEXT NOT NULL,
                        `createdAtMillis` INTEGER NOT NULL,
                        `updatedAtMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_local_artifacts_subjectId_mode` ON `local_artifacts` (`subjectId`, `mode`)")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `local_flashcards` (
                        `id` TEXT NOT NULL,
                        `subjectId` TEXT NOT NULL,
                        `front` TEXT NOT NULL,
                        `back` TEXT NOT NULL,
                        `citation` TEXT NOT NULL,
                        `mastered` INTEGER NOT NULL,
                        `reviewCount` INTEGER NOT NULL,
                        `createdAtMillis` INTEGER NOT NULL,
                        `updatedAtMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_local_flashcards_subjectId` ON `local_flashcards` (`subjectId`)")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `local_quiz_results` (
                        `id` TEXT NOT NULL,
                        `subjectId` TEXT NOT NULL,
                        `quizTitle` TEXT NOT NULL,
                        `score` INTEGER NOT NULL,
                        `totalQuestions` INTEGER NOT NULL,
                        `percentage` INTEGER NOT NULL,
                        `summaryNote` TEXT NOT NULL,
                        `createdAtMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_local_quiz_results_subjectId` ON `local_quiz_results` (`subjectId`)")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `local_chat_messages` (
                        `id` TEXT NOT NULL,
                        `subjectId` TEXT NOT NULL,
                        `senderRole` TEXT NOT NULL,
                        `content` TEXT NOT NULL,
                        `citationsJson` TEXT NOT NULL,
                        `scopeFileName` TEXT NOT NULL,
                        `createdAtMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_local_chat_messages_subjectId_createdAtMillis` ON `local_chat_messages` (`subjectId`, `createdAtMillis`)")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `local_activities` (
                        `id` TEXT NOT NULL,
                        `subjectId` TEXT NOT NULL,
                        `subjectTitle` TEXT NOT NULL,
                        `activityType` TEXT NOT NULL,
                        `detail` TEXT NOT NULL,
                        `createdAtMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_local_activities_createdAtMillis` ON `local_activities` (`createdAtMillis`)")
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `pdf_files` ADD COLUMN `docFormat` TEXT NOT NULL DEFAULT 'PDF'")
                db.execSQL("ALTER TABLE `local_flashcards` ADD COLUMN `easeFactor` REAL NOT NULL DEFAULT 2.5")
                db.execSQL("ALTER TABLE `local_flashcards` ADD COLUMN `intervalDays` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `local_flashcards` ADD COLUMN `repetitions` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `local_flashcards` ADD COLUMN `nextReviewAtMillis` INTEGER NOT NULL DEFAULT 0")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `homework_solutions` (
                        `id` TEXT NOT NULL,
                        `subjectTag` TEXT NOT NULL,
                        `problemText` TEXT NOT NULL,
                        `imagePath` TEXT NOT NULL,
                        `solutionJson` TEXT NOT NULL,
                        `followUpsJson` TEXT NOT NULL,
                        `createdAtMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_homework_solutions_createdAtMillis` ON `homework_solutions` (`createdAtMillis`)")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `topic_mastery` (
                        `id` TEXT NOT NULL,
                        `subjectId` TEXT NOT NULL,
                        `topicKey` TEXT NOT NULL,
                        `topicLabel` TEXT NOT NULL,
                        `correctCount` INTEGER NOT NULL,
                        `totalCount` INTEGER NOT NULL,
                        `lastTestedAtMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_topic_mastery_subjectId_topicKey` ON `topic_mastery` (`subjectId`, `topicKey`)")
            }
        }

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `course_topics` (
                        `id` TEXT NOT NULL,
                        `subjectId` TEXT NOT NULL,
                        `orderIndex` INTEGER NOT NULL,
                        `chapterTitle` TEXT NOT NULL,
                        `unitTitle` TEXT NOT NULL,
                        `topicTitle` TEXT NOT NULL,
                        `subConceptsJson` TEXT NOT NULL,
                        `objectivesJson` TEXT NOT NULL,
                        `prerequisitesJson` TEXT NOT NULL,
                        `sourceFileName` TEXT NOT NULL,
                        `startPage` INTEGER NOT NULL,
                        `endPage` INTEGER NOT NULL,
                        `coverageStatus` TEXT NOT NULL,
                        `objectivesCoveredCount` INTEGER NOT NULL,
                        `objectivesTotalCount` INTEGER NOT NULL,
                        `understandingScore` INTEGER NOT NULL,
                        `updatedAtMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_course_topics_subjectId_orderIndex` ON `course_topics` (`subjectId`, `orderIndex`)")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `material_extraction_reports` (
                        `subjectId` TEXT NOT NULL,
                        `totalFiles` INTEGER NOT NULL,
                        `totalPages` INTEGER NOT NULL,
                        `extractedTextPages` INTEGER NOT NULL,
                        `ocrCompletedPages` INTEGER NOT NULL,
                        `unextractablePagesJson` TEXT NOT NULL,
                        `coveragePercent` INTEGER NOT NULL,
                        `updatedAtMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`subjectId`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `autonomous_tutor_sessions` (
                        `subjectId` TEXT NOT NULL,
                        `activeTopicId` TEXT NOT NULL,
                        `preferredStyleKey` TEXT NOT NULL,
                        `turnCount` INTEGER NOT NULL,
                        `boardElementsJson` TEXT NOT NULL,
                        `segmentsHistoryJson` TEXT NOT NULL,
                        `interruptStackJson` TEXT NOT NULL,
                        `lastSegmentIndex` INTEGER NOT NULL,
                        `updatedAtMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`subjectId`)
                    )
                    """.trimIndent()
                )
            }
        }

        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `pdf_files` ADD COLUMN `contentHash` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `pdf_pages` ADD COLUMN `pageHash` TEXT NOT NULL DEFAULT ''")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `ai_analysis_cache` (
                        `cacheKey` TEXT NOT NULL,
                        `subjectId` TEXT NOT NULL,
                        `operationType` TEXT NOT NULL,
                        `scopeFileId` TEXT NOT NULL,
                        `materialHash` TEXT NOT NULL,
                        `focusKey` TEXT NOT NULL,
                        `languageCode` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `resultJson` TEXT NOT NULL,
                        `modelUsed` TEXT NOT NULL,
                        `isComplete` INTEGER NOT NULL,
                        `updatedAtMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`cacheKey`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_ai_analysis_cache_subjectId_operationType` ON `ai_analysis_cache` (`subjectId`, `operationType`)")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `subject_memory` (
                        `subjectId` TEXT NOT NULL,
                        `materialHash` TEXT NOT NULL,
                        `extractedDigest` TEXT NOT NULL,
                        `summaryDigest` TEXT NOT NULL,
                        `keyConceptsJson` TEXT NOT NULL,
                        `terminologyGlossaryJson` TEXT NOT NULL,
                        `explanationsDigest` TEXT NOT NULL,
                        `quizzesDigest` TEXT NOT NULL,
                        `weakTopicsJson` TEXT NOT NULL,
                        `updatedAtMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`subjectId`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `ai_usage_logs` (
                        `id` TEXT NOT NULL,
                        `operationName` TEXT NOT NULL,
                        `subjectId` TEXT NOT NULL,
                        `modelId` TEXT NOT NULL,
                        `apiRequestCount` INTEGER NOT NULL,
                        `inputTokens` INTEGER NOT NULL,
                        `outputTokens` INTEGER NOT NULL,
                        `totalTokens` INTEGER NOT NULL,
                        `hasActualUsageMetadata` INTEGER NOT NULL,
                        `durationMs` INTEGER NOT NULL,
                        `usedCache` INTEGER NOT NULL,
                        `reusedPreviousResult` INTEGER NOT NULL,
                        `retried` INTEGER NOT NULL,
                        `retryReason` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `createdAtMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_ai_usage_logs_createdAtMillis` ON `ai_usage_logs` (`createdAtMillis`)")
            }
        }

        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `pdf_annotations` (
                        `id` TEXT NOT NULL,
                        `subjectId` TEXT NOT NULL,
                        `pdfFileId` TEXT NOT NULL,
                        `pageNumber` INTEGER NOT NULL,
                        `toolType` TEXT NOT NULL,
                        `colorArgb` INTEGER NOT NULL,
                        `strokeWidthNorm` REAL NOT NULL,
                        `opacity` REAL NOT NULL,
                        `pointsJson` TEXT NOT NULL,
                        `isUnderlineMarkup` INTEGER NOT NULL DEFAULT 0,
                        `textSnippet` TEXT NOT NULL DEFAULT '',
                        `createdAtMillis` INTEGER NOT NULL,
                        `updatedAtMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`id`),
                        FOREIGN KEY(`pdfFileId`) REFERENCES `pdf_files`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_pdf_annotations_pdfFileId_pageNumber` ON `pdf_annotations` (`pdfFileId`, `pageNumber`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_pdf_annotations_subjectId` ON `pdf_annotations` (`subjectId`)")
            }
        }

        private val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `document_ai_memory` (
                        `pdfFileId` TEXT NOT NULL,
                        `subjectId` TEXT NOT NULL,
                        `documentInstructions` TEXT NOT NULL DEFAULT '',
                        `instructionsEnabled` INTEGER NOT NULL DEFAULT 1,
                        `customNotesJson` TEXT NOT NULL DEFAULT '[]',
                        `notesEnabled` INTEGER NOT NULL DEFAULT 1,
                        `updatedAtMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`pdfFileId`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_document_ai_memory_subjectId` ON `document_ai_memory` (`subjectId`)")
            }
        }

        private val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `pdf_files` ADD COLUMN `isTrashed` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `pdf_files` ADD COLUMN `trashedAtMillis` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `pdf_files` ADD COLUMN `documentKind` TEXT NOT NULL DEFAULT 'PDF'")
            }
        }

        private val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `document_blocks` (
                        `blockId` TEXT NOT NULL,
                        `documentId` TEXT NOT NULL,
                        `subjectId` TEXT NOT NULL,
                        `fileName` TEXT NOT NULL,
                        `pageNumber` INTEGER NOT NULL,
                        `readingOrder` INTEGER NOT NULL,
                        `blockType` TEXT NOT NULL,
                        `sectionId` TEXT NOT NULL,
                        `content` TEXT NOT NULL,
                        `extractionStatus` TEXT NOT NULL,
                        `isIndexed` INTEGER NOT NULL,
                        `updatedAtMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`blockId`),
                        FOREIGN KEY(`documentId`) REFERENCES `pdf_files`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_document_blocks_documentId_pageNumber_readingOrder` ON `document_blocks` (`documentId`, `pageNumber`, `readingOrder`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_document_blocks_subjectId` ON `document_blocks` (`subjectId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_document_blocks_sectionId` ON `document_blocks` (`sectionId`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `semantic_chunks` (
                        `chunkId` TEXT NOT NULL,
                        `documentId` TEXT NOT NULL,
                        `subjectId` TEXT NOT NULL,
                        `fileName` TEXT NOT NULL,
                        `chunkOrder` INTEGER NOT NULL,
                        `sectionId` TEXT NOT NULL,
                        `sectionTitle` TEXT NOT NULL,
                        `pageNumbersCsv` TEXT NOT NULL,
                        `blockIdsJson` TEXT NOT NULL,
                        `content` TEXT NOT NULL,
                        `normalizedText` TEXT NOT NULL,
                        `hasTable` INTEGER NOT NULL,
                        `hasEquation` INTEGER NOT NULL,
                        `hasFigure` INTEGER NOT NULL,
                        `batchIndex` INTEGER NOT NULL,
                        `isAnalyzed` INTEGER NOT NULL,
                        `updatedAtMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`chunkId`),
                        FOREIGN KEY(`documentId`) REFERENCES `pdf_files`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_semantic_chunks_documentId_chunkOrder` ON `semantic_chunks` (`documentId`, `chunkOrder`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_semantic_chunks_subjectId` ON `semantic_chunks` (`subjectId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_semantic_chunks_batchIndex` ON `semantic_chunks` (`batchIndex`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `knowledge_maps` (
                        `mapId` TEXT NOT NULL,
                        `subjectId` TEXT NOT NULL,
                        `documentId` TEXT NOT NULL,
                        `documentName` TEXT NOT NULL,
                        `materialHash` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `totalBatches` INTEGER NOT NULL,
                        `completedBatches` INTEGER NOT NULL,
                        `lastCompletedBatchIndex` INTEGER NOT NULL,
                        `lastError` TEXT NOT NULL,
                        `overview` TEXT NOT NULL,
                        `totalTopics` INTEGER NOT NULL,
                        `updatedAtMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`mapId`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_knowledge_maps_subjectId` ON `knowledge_maps` (`subjectId`)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_knowledge_maps_documentId` ON `knowledge_maps` (`documentId`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `knowledge_topics` (
                        `topicId` TEXT NOT NULL,
                        `mapId` TEXT NOT NULL,
                        `subjectId` TEXT NOT NULL,
                        `documentId` TEXT NOT NULL,
                        `parentTopicId` TEXT NOT NULL,
                        `level` INTEGER NOT NULL,
                        `orderIndex` INTEGER NOT NULL,
                        `title` TEXT NOT NULL,
                        `normalizedTitle` TEXT NOT NULL,
                        `summary` TEXT NOT NULL,
                        `nodeType` TEXT NOT NULL,
                        `pageNumbersJson` TEXT NOT NULL,
                        `blockIdsJson` TEXT NOT NULL,
                        `chunkIdsJson` TEXT NOT NULL,
                        `definitionsJson` TEXT NOT NULL,
                        `terminologyJson` TEXT NOT NULL,
                        `mechanismsJson` TEXT NOT NULL,
                        `equationsJson` TEXT NOT NULL,
                        `tablesJson` TEXT NOT NULL,
                        `figuresJson` TEXT NOT NULL,
                        `examplesJson` TEXT NOT NULL,
                        `comparisonsJson` TEXT NOT NULL,
                        `clinicalAppsJson` TEXT NOT NULL,
                        `relatedTopicIdsJson` TEXT NOT NULL,
                        `crossReferencesJson` TEXT NOT NULL,
                        `updatedAtMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`topicId`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_knowledge_topics_mapId_level_orderIndex` ON `knowledge_topics` (`mapId`, `level`, `orderIndex`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_knowledge_topics_subjectId` ON `knowledge_topics` (`subjectId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_knowledge_topics_documentId` ON `knowledge_topics` (`documentId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_knowledge_topics_parentTopicId` ON `knowledge_topics` (`parentTopicId`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `document_coverage` (
                        `coverageId` TEXT NOT NULL,
                        `subjectId` TEXT NOT NULL,
                        `documentId` TEXT NOT NULL,
                        `documentName` TEXT NOT NULL,
                        `totalPages` INTEGER NOT NULL,
                        `extractedPages` INTEGER NOT NULL,
                        `ocrPendingPages` INTEGER NOT NULL,
                        `ocrCompletedPages` INTEGER NOT NULL,
                        `failedPages` INTEGER NOT NULL,
                        `totalBlocks` INTEGER NOT NULL,
                        `analyzedBlocks` INTEGER NOT NULL,
                        `indexedBlocks` INTEGER NOT NULL,
                        `unprocessedBlocks` INTEGER NOT NULL,
                        `failedBlocks` INTEGER NOT NULL,
                        `tablesProcessed` INTEGER NOT NULL,
                        `figuresProcessed` INTEGER NOT NULL,
                        `equationsProcessed` INTEGER NOT NULL,
                        `isTrulyComplete` INTEGER NOT NULL,
                        `incompleteReasonsJson` TEXT NOT NULL,
                        `updatedAtMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`coverageId`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_document_coverage_subjectId` ON `document_coverage` (`subjectId`)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_document_coverage_documentId` ON `document_coverage` (`documentId`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `topic_explanations` (
                        `explanationId` TEXT NOT NULL,
                        `subjectId` TEXT NOT NULL,
                        `documentId` TEXT NOT NULL,
                        `workflowType` TEXT NOT NULL,
                        `topicId` TEXT NOT NULL,
                        `topicQuery` TEXT NOT NULL,
                        `pageNumber` INTEGER NOT NULL,
                        `materialHash` TEXT NOT NULL,
                        `languageCode` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `fullMarkdown` TEXT NOT NULL,
                        `sectionsJson` TEXT NOT NULL,
                        `sourcePageNumbersJson` TEXT NOT NULL,
                        `retrievedBlockIdsJson` TEXT NOT NULL,
                        `coveredBlockIdsJson` TEXT NOT NULL,
                        `uncoveredReasonsJson` TEXT NOT NULL,
                        `coveragePercent` INTEGER NOT NULL,
                        `modelUsed` TEXT NOT NULL,
                        `updatedAtMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`explanationId`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_topic_explanations_subjectId_workflowType` ON `topic_explanations` (`subjectId`, `workflowType`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_topic_explanations_documentId` ON `topic_explanations` (`documentId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_topic_explanations_topicId` ON `topic_explanations` (`topicId`)")
            }
        }

        internal val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Non-destructive expansion of ai_usage_logs for full token ledger & diagnostics
                db.execSQL("ALTER TABLE `ai_usage_logs` ADD COLUMN `requestId` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `ai_usage_logs` ADD COLUMN `parentOperationId` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `ai_usage_logs` ADD COLUMN `documentId` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `ai_usage_logs` ADD COLUMN `documentFingerprint` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `ai_usage_logs` ADD COLUMN `stage` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `ai_usage_logs` ADD COLUMN `pageNumbersCsv` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `ai_usage_logs` ADD COLUMN `batchIndex` INTEGER NOT NULL DEFAULT -1")
                db.execSQL("ALTER TABLE `ai_usage_logs` ADD COLUMN `waveIndex` INTEGER NOT NULL DEFAULT -1")
                db.execSQL("ALTER TABLE `ai_usage_logs` ADD COLUMN `thinkingConfigLabel` TEXT NOT NULL DEFAULT 'DEFAULT'")
                db.execSQL("ALTER TABLE `ai_usage_logs` ADD COLUMN `transport` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `ai_usage_logs` ADD COLUMN `retryAttempt` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `ai_usage_logs` ADD COLUMN `estimatedInputTokens` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `ai_usage_logs` ADD COLUMN `thoughtsTokens` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `ai_usage_logs` ADD COLUMN `cachedContentTokens` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `ai_usage_logs` ADD COLUMN `finishReason` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `ai_usage_logs` ADD COLUMN `payloadHash` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `ai_usage_logs` ADD COLUMN `errorMessage` TEXT NOT NULL DEFAULT ''")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_ai_usage_logs_documentId` ON `ai_usage_logs` (`documentId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_ai_usage_logs_stage` ON `ai_usage_logs` (`stage`)")

                // Deterministic per-page checkpoints
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `page_processing_checkpoints` (
                        `checkpointId` TEXT NOT NULL,
                        `documentId` TEXT NOT NULL,
                        `subjectId` TEXT NOT NULL,
                        `pageNumber` INTEGER NOT NULL,
                        `stage` TEXT NOT NULL,
                        `processingVersion` INTEGER NOT NULL,
                        `inputHash` TEXT NOT NULL,
                        `outputHash` TEXT NOT NULL,
                        `indexedContentHash` TEXT NOT NULL,
                        `extractionMethod` TEXT NOT NULL,
                        `extractionQualityScore` INTEGER NOT NULL,
                        `ocrConfidence` INTEGER NOT NULL,
                        `modelUsed` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `retryCount` INTEGER NOT NULL,
                        `processCount` INTEGER NOT NULL,
                        `lastReprocessReason` TEXT NOT NULL,
                        `lastError` TEXT NOT NULL,
                        `lastUsageJson` TEXT NOT NULL,
                        `updatedAtMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`checkpointId`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_page_processing_checkpoints_documentId_pageNumber` ON `page_processing_checkpoints` (`documentId`, `pageNumber`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_page_processing_checkpoints_subjectId` ON `page_processing_checkpoints` (`subjectId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_page_processing_checkpoints_stage` ON `page_processing_checkpoints` (`stage`)")

                // Layer-2 page-level OCR result cache
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `ocr_result_cache` (
                        `cacheKey` TEXT NOT NULL,
                        `documentFingerprint` TEXT NOT NULL,
                        `pageNumber` INTEGER NOT NULL,
                        `imageFingerprint` TEXT NOT NULL,
                        `ocrModel` TEXT NOT NULL,
                        `ocrConfigKey` TEXT NOT NULL,
                        `processingVersion` INTEGER NOT NULL,
                        `extractedText` TEXT NOT NULL,
                        `hasDiagram` INTEGER NOT NULL,
                        `ocrConfidence` INTEGER NOT NULL,
                        `qualityWarningsJson` TEXT NOT NULL,
                        `tokensUsed` INTEGER NOT NULL,
                        `updatedAtMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`cacheKey`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_ocr_result_cache_documentFingerprint_pageNumber` ON `ocr_result_cache` (`documentFingerprint`, `pageNumber`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_ocr_result_cache_updatedAtMillis` ON `ocr_result_cache` (`updatedAtMillis`)")

                // Document processing job state & cross-link hash cache
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `document_processing_jobs` (
                        `documentId` TEXT NOT NULL,
                        `subjectId` TEXT NOT NULL,
                        `documentName` TEXT NOT NULL,
                        `documentFingerprint` TEXT NOT NULL,
                        `processingVersion` INTEGER NOT NULL,
                        `currentStage` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `totalPages` INTEGER NOT NULL,
                        `completedPages` INTEGER NOT NULL,
                        `ocrRequiredPages` INTEGER NOT NULL,
                        `ocrCompletedPages` INTEGER NOT NULL,
                        `failedPages` INTEGER NOT NULL,
                        `needsReviewPages` INTEGER NOT NULL,
                        `crossLinksTopicsHash` TEXT NOT NULL,
                        `lastError` TEXT NOT NULL,
                        `updatedAtMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`documentId`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_document_processing_jobs_subjectId` ON `document_processing_jobs` (`subjectId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_document_processing_jobs_documentFingerprint` ON `document_processing_jobs` (`documentFingerprint`)")
            }
        }

        /**
         * Non-destructive migration from v10 -> v11:
         * 1. Creates `local_conversations` for separated, searchable, pinnable tutor threads.
         * 2. Expands `local_chat_messages` with `conversationId`, `userId`, `attachmentsJson`,
         *    `modelUsed`, and `requestedModelId` without deleting any existing rows.
         * 3. Automatically migrates every existing subject's legacy `local_chat_messages` into a
         *    preserved conversation (`conv_legacy_<subjectId>`) so zero prior messages are lost.
         * 4. Creates `chunk_embeddings` for cached real Gemini semantic embeddings.
         */
        internal val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `local_conversations` (
                        `id` TEXT NOT NULL,
                        `subjectId` TEXT NOT NULL,
                        `userId` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `linkedDocumentId` TEXT NOT NULL,
                        `linkedDocumentName` TEXT NOT NULL,
                        `lastMessagePreview` TEXT NOT NULL,
                        `messageCount` INTEGER NOT NULL,
                        `isPinned` INTEGER NOT NULL,
                        `createdAtMillis` INTEGER NOT NULL,
                        `updatedAtMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_local_conversations_subjectId_isPinned_updatedAtMillis` ON `local_conversations` (`subjectId`, `isPinned`, `updatedAtMillis`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_local_conversations_updatedAtMillis` ON `local_conversations` (`updatedAtMillis`)")

                db.execSQL("ALTER TABLE `local_chat_messages` ADD COLUMN `conversationId` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `local_chat_messages` ADD COLUMN `userId` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `local_chat_messages` ADD COLUMN `attachmentsJson` TEXT NOT NULL DEFAULT '[]'")
                db.execSQL("ALTER TABLE `local_chat_messages` ADD COLUMN `modelUsed` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `local_chat_messages` ADD COLUMN `requestedModelId` TEXT NOT NULL DEFAULT ''")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_local_chat_messages_conversationId_createdAtMillis` ON `local_chat_messages` (`conversationId`, `createdAtMillis`)")

                // Preserve ALL pre-existing flat subject chat messages by synthesizing one legacy conversation per subjectId
                db.execSQL(
                    """
                    INSERT OR IGNORE INTO `local_conversations` (
                        `id`, `subjectId`, `userId`, `title`, `linkedDocumentId`, `linkedDocumentName`,
                        `lastMessagePreview`, `messageCount`, `isPinned`, `createdAtMillis`, `updatedAtMillis`
                    )
                    SELECT
                        'conv_legacy_' || m.`subjectId`,
                        m.`subjectId`,
                        '',
                        COALESCE(
                            (SELECT substr(trim(m2.`content`), 1, 64)
                             FROM `local_chat_messages` m2
                             WHERE m2.`subjectId` = m.`subjectId` AND m2.`senderRole` = 'USER' AND length(trim(m2.`content`)) > 0
                             ORDER BY m2.`createdAtMillis` ASC LIMIT 1),
                            'Previous Conversation'
                        ),
                        '',
                        COALESCE(
                            (SELECT m4.`scopeFileName`
                             FROM `local_chat_messages` m4
                             WHERE m4.`subjectId` = m.`subjectId` AND length(trim(m4.`scopeFileName`)) > 0
                             ORDER BY m4.`createdAtMillis` DESC LIMIT 1),
                            ''
                        ),
                        COALESCE(
                            (SELECT substr(trim(m3.`content`), 1, 140)
                             FROM `local_chat_messages` m3
                             WHERE m3.`subjectId` = m.`subjectId`
                             ORDER BY m3.`createdAtMillis` DESC LIMIT 1),
                            ''
                        ),
                        COUNT(*),
                        0,
                        MIN(m.`createdAtMillis`),
                        MAX(m.`createdAtMillis`)
                    FROM `local_chat_messages` m
                    WHERE length(trim(m.`subjectId`)) > 0
                    GROUP BY m.`subjectId`
                    """.trimIndent()
                )
                db.execSQL(
                    "UPDATE `local_chat_messages` SET `conversationId` = 'conv_legacy_' || `subjectId` " +
                        "WHERE (`conversationId` IS NULL OR `conversationId` = '') AND length(trim(`subjectId`)) > 0"
                )

                // Persistent semantic chunk embedding cache for hybrid RAG
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `chunk_embeddings` (
                        `chunkKey` TEXT NOT NULL,
                        `chunkId` TEXT NOT NULL,
                        `documentId` TEXT NOT NULL,
                        `subjectId` TEXT NOT NULL,
                        `contentHash` TEXT NOT NULL,
                        `embeddingModel` TEXT NOT NULL,
                        `dimensions` INTEGER NOT NULL,
                        `vectorJson` TEXT NOT NULL,
                        `updatedAtMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`chunkKey`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_chunk_embeddings_documentId_embeddingModel` ON `chunk_embeddings` (`documentId`, `embeddingModel`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_chunk_embeddings_subjectId_embeddingModel` ON `chunk_embeddings` (`subjectId`, `embeddingModel`)")
            }
        }

        internal val MIGRATION_11_12_STATEMENTS: List<String> = listOf(
            """
            CREATE TABLE IF NOT EXISTS `teaching_learning_progress` (
                `progressKey` TEXT NOT NULL,
                `explanationId` TEXT NOT NULL,
                `subjectId` TEXT NOT NULL,
                `documentId` TEXT NOT NULL,
                `topicId` TEXT NOT NULL,
                `topicTitle` TEXT NOT NULL,
                `lastSectionId` TEXT NOT NULL,
                `lastSectionTitle` TEXT NOT NULL,
                `lastSectionIndex` INTEGER NOT NULL,
                `lastSubsectionId` TEXT NOT NULL,
                `lastSubsectionTitle` TEXT NOT NULL,
                `lastContentBlockId` TEXT NOT NULL,
                `lastPositionLabel` TEXT NOT NULL,
                `lastPositionIndex` INTEGER NOT NULL,
                `updatedAtMillis` INTEGER NOT NULL,
                PRIMARY KEY(`progressKey`)
            )
            """.trimIndent(),
            "CREATE INDEX IF NOT EXISTS `index_teaching_learning_progress_subjectId_updatedAtMillis` ON `teaching_learning_progress` (`subjectId`, `updatedAtMillis`)",
            "CREATE INDEX IF NOT EXISTS `index_teaching_learning_progress_topicId` ON `teaching_learning_progress` (`topicId`)",
            "CREATE INDEX IF NOT EXISTS `index_teaching_learning_progress_explanationId` ON `teaching_learning_progress` (`explanationId`)",
            """
            CREATE TABLE IF NOT EXISTS `teaching_section_progress` (
                `id` TEXT NOT NULL,
                `explanationId` TEXT NOT NULL,
                `subjectId` TEXT NOT NULL,
                `topicId` TEXT NOT NULL,
                `sectionId` TEXT NOT NULL,
                `sectionTitle` TEXT NOT NULL,
                `sectionIndex` INTEGER NOT NULL,
                `status` TEXT NOT NULL,
                `completedAtMillis` INTEGER NOT NULL,
                `lastVisitedAtMillis` INTEGER NOT NULL,
                `updatedAtMillis` INTEGER NOT NULL,
                PRIMARY KEY(`id`)
            )
            """.trimIndent(),
            "CREATE INDEX IF NOT EXISTS `index_teaching_section_progress_explanationId_sectionIndex` ON `teaching_section_progress` (`explanationId`, `sectionIndex`)",
            "CREATE INDEX IF NOT EXISTS `index_teaching_section_progress_subjectId` ON `teaching_section_progress` (`subjectId`)",
            """
            CREATE TABLE IF NOT EXISTS `teaching_duplicate_findings` (
                `id` TEXT NOT NULL,
                `explanationId` TEXT NOT NULL,
                `subjectId` TEXT NOT NULL,
                `contentHash` TEXT NOT NULL,
                `currentSectionId` TEXT NOT NULL,
                `currentSubsectionId` TEXT NOT NULL,
                `currentBlockId` TEXT NOT NULL,
                `originalSectionId` TEXT NOT NULL,
                `originalSectionTitle` TEXT NOT NULL,
                `originalSubsectionId` TEXT NOT NULL,
                `originalBlockId` TEXT NOT NULL,
                `duplicateType` TEXT NOT NULL,
                `confidence` REAL NOT NULL,
                `explanation` TEXT NOT NULL,
                `matchedExcerpt` TEXT NOT NULL,
                `analysisSource` TEXT NOT NULL,
                `updatedAtMillis` INTEGER NOT NULL,
                PRIMARY KEY(`id`)
            )
            """.trimIndent(),
            "CREATE INDEX IF NOT EXISTS `index_teaching_duplicate_findings_explanationId_contentHash` ON `teaching_duplicate_findings` (`explanationId`, `contentHash`)",
            "CREATE INDEX IF NOT EXISTS `index_teaching_duplicate_findings_subjectId` ON `teaching_duplicate_findings` (`subjectId`)"
        )

        internal val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                MIGRATION_11_12_STATEMENTS.forEach { sql -> db.execSQL(sql) }
            }
        }

        internal val MIGRATION_12_13_STATEMENTS: List<String> = listOf(
            """
            CREATE TABLE IF NOT EXISTS `background_tasks` (
                `taskId` TEXT NOT NULL,
                `uniqueWorkKey` TEXT NOT NULL,
                `taskType` TEXT NOT NULL,
                `ownerUserId` TEXT NOT NULL,
                `subjectId` TEXT NOT NULL,
                `documentId` TEXT NOT NULL,
                `documentName` TEXT NOT NULL,
                `titleAr` TEXT NOT NULL,
                `titleEn` TEXT NOT NULL,
                `pageRangeCsv` TEXT NOT NULL,
                `payloadJson` TEXT NOT NULL,
                `status` TEXT NOT NULL,
                `currentStage` TEXT NOT NULL,
                `progressFraction` REAL NOT NULL,
                `completedItems` INTEGER NOT NULL,
                `totalItems` INTEGER NOT NULL,
                `startedAtMillis` INTEGER NOT NULL,
                `updatedAtMillis` INTEGER NOT NULL,
                `errorMessage` TEXT NOT NULL,
                `retryCount` INTEGER NOT NULL,
                `maxRetries` INTEGER NOT NULL,
                `canCancel` INTEGER NOT NULL,
                `canRetry` INTEGER NOT NULL,
                `canResume` INTEGER NOT NULL,
                `resultReferenceId` TEXT NOT NULL,
                `partialOutputPreview` TEXT NOT NULL,
                `isDismissedFromBanner` INTEGER NOT NULL,
                PRIMARY KEY(`taskId`)
            )
            """.trimIndent(),
            "CREATE INDEX IF NOT EXISTS `index_background_tasks_ownerUserId_updatedAtMillis` ON `background_tasks` (`ownerUserId`, `updatedAtMillis`)",
            "CREATE INDEX IF NOT EXISTS `index_background_tasks_uniqueWorkKey` ON `background_tasks` (`uniqueWorkKey`)",
            "CREATE INDEX IF NOT EXISTS `index_background_tasks_status` ON `background_tasks` (`status`)",
            "CREATE INDEX IF NOT EXISTS `index_background_tasks_subjectId` ON `background_tasks` (`subjectId`)",
            "CREATE INDEX IF NOT EXISTS `index_background_tasks_documentId` ON `background_tasks` (`documentId`)"
        )

        internal val MIGRATION_12_13 = object : Migration(12, 13) {
            override fun migrate(db: SupportSQLiteDatabase) {
                MIGRATION_12_13_STATEMENTS.forEach { sql -> db.execSQL(sql) }
            }
        }

        /**
         * Non-destructive migration from v13 -> v14:
         * 1. Expands `topic_explanations` with version tracking (`versionNumber`, `totalVersions`),
         *    `providerUsed`, `createdAtMillis`, and `regenerationReason` plus a composite index on
         *    `(documentId, topicId, workflowType)` for strict per-file isolation and fast "Explained" lookups.
         * 2. Creates `topic_explanation_versions` so re-explaining a topic preserves every prior version
         *    with its timestamp, provider, and full markdown.
         * 3. Backfills every pre-existing `topic_explanations` row into `topic_explanation_versions` as v1
         *    so zero existing explanations are ever lost.
         */
        internal val MIGRATION_13_14_STATEMENTS: List<String> = listOf(
            "ALTER TABLE `topic_explanations` ADD COLUMN `versionNumber` INTEGER NOT NULL DEFAULT 1",
            "ALTER TABLE `topic_explanations` ADD COLUMN `totalVersions` INTEGER NOT NULL DEFAULT 1",
            "ALTER TABLE `topic_explanations` ADD COLUMN `providerUsed` TEXT NOT NULL DEFAULT 'GEMINI'",
            "ALTER TABLE `topic_explanations` ADD COLUMN `createdAtMillis` INTEGER NOT NULL DEFAULT 0",
            "ALTER TABLE `topic_explanations` ADD COLUMN `regenerationReason` TEXT NOT NULL DEFAULT ''",
            "UPDATE `topic_explanations` SET `createdAtMillis` = `updatedAtMillis` WHERE `createdAtMillis` = 0",
            "CREATE INDEX IF NOT EXISTS `index_topic_explanations_documentId_topicId_workflowType` ON `topic_explanations` (`documentId`, `topicId`, `workflowType`)",
            """
            CREATE TABLE IF NOT EXISTS `topic_explanation_versions` (
                `versionId` TEXT NOT NULL,
                `explanationId` TEXT NOT NULL,
                `subjectId` TEXT NOT NULL,
                `documentId` TEXT NOT NULL,
                `topicId` TEXT NOT NULL,
                `topicTitle` TEXT NOT NULL,
                `workflowType` TEXT NOT NULL,
                `versionNumber` INTEGER NOT NULL,
                `languageCode` TEXT NOT NULL,
                `fullMarkdown` TEXT NOT NULL,
                `sectionsJson` TEXT NOT NULL,
                `sourcePageNumbersJson` TEXT NOT NULL,
                `retrievedBlockIdsJson` TEXT NOT NULL,
                `coveredBlockIdsJson` TEXT NOT NULL,
                `uncoveredReasonsJson` TEXT NOT NULL,
                `coveragePercent` INTEGER NOT NULL,
                `providerUsed` TEXT NOT NULL,
                `modelUsed` TEXT NOT NULL,
                `regenerationReason` TEXT NOT NULL,
                `createdAtMillis` INTEGER NOT NULL,
                PRIMARY KEY(`versionId`)
            )
            """.trimIndent(),
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_topic_explanation_versions_explanationId_versionNumber` ON `topic_explanation_versions` (`explanationId`, `versionNumber`)",
            "CREATE INDEX IF NOT EXISTS `index_topic_explanation_versions_documentId_topicId_versionNumber` ON `topic_explanation_versions` (`documentId`, `topicId`, `versionNumber`)",
            "CREATE INDEX IF NOT EXISTS `index_topic_explanation_versions_subjectId` ON `topic_explanation_versions` (`subjectId`)",
            """
            INSERT OR IGNORE INTO `topic_explanation_versions` (
                `versionId`, `explanationId`, `subjectId`, `documentId`, `topicId`, `topicTitle`,
                `workflowType`, `versionNumber`, `languageCode`, `fullMarkdown`, `sectionsJson`,
                `sourcePageNumbersJson`, `retrievedBlockIdsJson`, `coveredBlockIdsJson`,
                `uncoveredReasonsJson`, `coveragePercent`, `providerUsed`, `modelUsed`,
                `regenerationReason`, `createdAtMillis`
            )
            SELECT
                `explanationId` || '::v' || `versionNumber`,
                `explanationId`,
                `subjectId`,
                `documentId`,
                `topicId`,
                `title`,
                `workflowType`,
                `versionNumber`,
                `languageCode`,
                `fullMarkdown`,
                `sectionsJson`,
                `sourcePageNumbersJson`,
                `retrievedBlockIdsJson`,
                `coveredBlockIdsJson`,
                `uncoveredReasonsJson`,
                `coveragePercent`,
                `providerUsed`,
                `modelUsed`,
                `regenerationReason`,
                CASE WHEN `createdAtMillis` > 0 THEN `createdAtMillis` ELSE `updatedAtMillis` END
            FROM `topic_explanations`
            WHERE length(trim(`fullMarkdown`)) > 0
            """.trimIndent()
        )

        internal val MIGRATION_13_14 = object : Migration(13, 14) {
            override fun migrate(db: SupportSQLiteDatabase) {
                MIGRATION_13_14_STATEMENTS.forEach { sql -> db.execSQL(sql) }
            }
        }

        /**
         * Non-destructive migration from v14 -> v15:
         * 1. Creates `pdf_reading_positions`, `kb_reading_positions`, and `topic_reading_positions`
         *    for independent, offline-first reading position persistence across PDFs, Knowledge Base,
         *    and individual topics.
         * 2. Backfills `pdf_reading_positions` from existing `pdf_files.lastReadPage` so users
         *    upgrading from v14 immediately keep their per-file page progress.
         */
        internal val MIGRATION_14_15_STATEMENTS: List<String> = listOf(
            """
            CREATE TABLE IF NOT EXISTS `pdf_reading_positions` (
                `documentId` TEXT NOT NULL,
                `subjectId` TEXT NOT NULL,
                `pageNumber` INTEGER NOT NULL,
                `visiblePageNumber` INTEGER NOT NULL,
                `scrollOffsetPx` INTEGER NOT NULL,
                `scrollOffsetFraction` REAL NOT NULL,
                `zoomScale` REAL NOT NULL,
                `panOffsetX` REAL NOT NULL,
                `panOffsetY` REAL NOT NULL,
                `lastReadAtMillis` INTEGER NOT NULL,
                PRIMARY KEY(`documentId`)
            )
            """.trimIndent(),
            "CREATE INDEX IF NOT EXISTS `index_pdf_reading_positions_subjectId` ON `pdf_reading_positions` (`subjectId`)",
            "CREATE INDEX IF NOT EXISTS `index_pdf_reading_positions_lastReadAtMillis` ON `pdf_reading_positions` (`lastReadAtMillis`)",
            """
            INSERT OR IGNORE INTO `pdf_reading_positions` (
                `documentId`, `subjectId`, `pageNumber`, `visiblePageNumber`,
                `scrollOffsetPx`, `scrollOffsetFraction`, `zoomScale`, `panOffsetX`, `panOffsetY`, `lastReadAtMillis`
            )
            SELECT
                `id`,
                `subjectId`,
                CASE WHEN `lastReadPage` >= 1 THEN `lastReadPage` ELSE 1 END,
                CASE WHEN `lastReadPage` >= 1 THEN `lastReadPage` ELSE 1 END,
                0,
                0.0,
                1.0,
                0.0,
                0.0,
                `addedAtMillis`
            FROM `pdf_files`
            """.trimIndent(),
            """
            CREATE TABLE IF NOT EXISTS `kb_reading_positions` (
                `scopeKey` TEXT NOT NULL,
                `subjectId` TEXT NOT NULL,
                `documentId` TEXT NOT NULL,
                `subTabKey` TEXT NOT NULL,
                `listPageNumber` INTEGER NOT NULL,
                `firstVisibleItemIndex` INTEGER NOT NULL,
                `firstVisibleItemScrollOffset` INTEGER NOT NULL,
                `lastOpenedTopicId` TEXT NOT NULL,
                `lastOpenedExplanationId` TEXT NOT NULL,
                `zoomScale` REAL NOT NULL,
                `lastReadAtMillis` INTEGER NOT NULL,
                PRIMARY KEY(`scopeKey`)
            )
            """.trimIndent(),
            "CREATE INDEX IF NOT EXISTS `index_kb_reading_positions_subjectId` ON `kb_reading_positions` (`subjectId`)",
            "CREATE INDEX IF NOT EXISTS `index_kb_reading_positions_documentId` ON `kb_reading_positions` (`documentId`)",
            "CREATE INDEX IF NOT EXISTS `index_kb_reading_positions_lastReadAtMillis` ON `kb_reading_positions` (`lastReadAtMillis`)",
            """
            CREATE TABLE IF NOT EXISTS `topic_reading_positions` (
                `topicKey` TEXT NOT NULL,
                `subjectId` TEXT NOT NULL,
                `documentId` TEXT NOT NULL,
                `topicId` TEXT NOT NULL,
                `explanationId` TEXT NOT NULL,
                `firstVisibleItemIndex` INTEGER NOT NULL,
                `firstVisibleItemScrollOffset` INTEGER NOT NULL,
                `scrollProgressFraction` REAL NOT NULL,
                `sectionId` TEXT NOT NULL,
                `sectionTitle` TEXT NOT NULL,
                `sectionIndex` INTEGER NOT NULL,
                `zoomScale` REAL NOT NULL,
                `lastReadAtMillis` INTEGER NOT NULL,
                PRIMARY KEY(`topicKey`)
            )
            """.trimIndent(),
            "CREATE INDEX IF NOT EXISTS `index_topic_reading_positions_subjectId` ON `topic_reading_positions` (`subjectId`)",
            "CREATE INDEX IF NOT EXISTS `index_topic_reading_positions_documentId` ON `topic_reading_positions` (`documentId`)",
            "CREATE INDEX IF NOT EXISTS `index_topic_reading_positions_topicId` ON `topic_reading_positions` (`topicId`)",
            "CREATE INDEX IF NOT EXISTS `index_topic_reading_positions_explanationId` ON `topic_reading_positions` (`explanationId`)",
            "CREATE INDEX IF NOT EXISTS `index_topic_reading_positions_lastReadAtMillis` ON `topic_reading_positions` (`lastReadAtMillis`)"
        )

        internal val MIGRATION_14_15 = object : Migration(14, 15) {
            override fun migrate(db: SupportSQLiteDatabase) {
                MIGRATION_14_15_STATEMENTS.forEach { sql -> db.execSQL(sql) }
            }
        }

        fun getInstance(context: Context): StudyLocalDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    StudyLocalDatabase::class.java,
                    "study_companion_local.db"
                ).addMigrations(
                    MIGRATION_1_2,
                    MIGRATION_2_3,
                    MIGRATION_3_4,
                    MIGRATION_4_5,
                    MIGRATION_5_6,
                    MIGRATION_6_7,
                    MIGRATION_7_8,
                    MIGRATION_8_9,
                    MIGRATION_9_10,
                    MIGRATION_10_11,
                    MIGRATION_11_12,
                    MIGRATION_12_13,
                    MIGRATION_13_14,
                    MIGRATION_14_15
                )
                    .setJournalMode(JournalMode.WRITE_AHEAD_LOGGING)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
