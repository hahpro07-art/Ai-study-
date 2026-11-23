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
        LocalActivityEntity::class
    ],
    version = 2,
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

        fun getInstance(context: Context): StudyLocalDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    StudyLocalDatabase::class.java,
                    "study_companion_local.db"
                ).addMigrations(MIGRATION_1_2)
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
