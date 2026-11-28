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
        LocalChatMessageEntity::class,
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
        DocumentAiMemoryEntity::class
    ],
    version = 8,
    exportSchema = false
)
abstract class StudyLocalDatabase : RoomDatabase() {
    abstract fun studyLocalDao(): StudyLocalDao
    abstract fun workspaceLocalDao(): StudyWorkspaceLocalDao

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
                    MIGRATION_7_8
                )
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
