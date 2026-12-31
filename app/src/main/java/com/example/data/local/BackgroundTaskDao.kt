package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface BackgroundTaskDao {

    @Query(
        "SELECT * FROM background_tasks WHERE ownerUserId = :ownerUserId " +
            "ORDER BY CASE WHEN status IN ('RUNNING', 'QUEUED', 'WAITING', 'RETRYING') THEN 0 ELSE 1 END ASC, " +
            "updatedAtMillis DESC LIMIT :limit"
    )
    fun observeTasksForOwner(ownerUserId: String, limit: Int = 60): Flow<List<BackgroundTaskEntity>>

    @Query(
        "SELECT * FROM background_tasks WHERE ownerUserId = :ownerUserId " +
            "AND status IN ('RUNNING', 'QUEUED', 'WAITING', 'RETRYING') " +
            "ORDER BY updatedAtMillis DESC"
    )
    fun observeActiveTasksForOwner(ownerUserId: String): Flow<List<BackgroundTaskEntity>>

    @Query(
        "SELECT * FROM background_tasks WHERE ownerUserId = :ownerUserId " +
            "ORDER BY updatedAtMillis DESC LIMIT :limit"
    )
    suspend fun getTasksForOwner(ownerUserId: String, limit: Int = 60): List<BackgroundTaskEntity>

    @Query("SELECT * FROM background_tasks WHERE taskId = :taskId LIMIT 1")
    suspend fun getTaskById(taskId: String): BackgroundTaskEntity?

    @Query(
        "SELECT * FROM background_tasks WHERE ownerUserId = :ownerUserId " +
            "AND uniqueWorkKey = :uniqueWorkKey " +
            "AND status IN ('RUNNING', 'QUEUED', 'WAITING', 'RETRYING') " +
            "ORDER BY updatedAtMillis DESC LIMIT 1"
    )
    suspend fun getActiveTaskByUniqueKey(
        ownerUserId: String,
        uniqueWorkKey: String
    ): BackgroundTaskEntity?

    @Query(
        "SELECT * FROM background_tasks WHERE ownerUserId = :ownerUserId " +
            "AND status IN ('RUNNING', 'QUEUED', 'WAITING', 'RETRYING')"
    )
    suspend fun getAllActiveTasksForOwner(ownerUserId: String): List<BackgroundTaskEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTask(task: BackgroundTaskEntity)

    @Query(
        "UPDATE background_tasks SET status = :status, currentStage = :stage, " +
            "progressFraction = :progressFraction, completedItems = :completedItems, " +
            "totalItems = :totalItems, partialOutputPreview = :partialPreview, " +
            "updatedAtMillis = :updatedAtMillis WHERE taskId = :taskId"
    )
    suspend fun updateTaskProgress(
        taskId: String,
        status: String,
        stage: String,
        progressFraction: Float,
        completedItems: Int,
        totalItems: Int,
        partialPreview: String,
        updatedAtMillis: Long = System.currentTimeMillis()
    )

    @Query(
        "UPDATE background_tasks SET status = :status, currentStage = :stage, " +
            "progressFraction = :progressFraction, errorMessage = :errorMessage, " +
            "retryCount = :retryCount, canCancel = :canCancel, canRetry = :canRetry, " +
            "canResume = :canResume, resultReferenceId = :resultReferenceId, " +
            "updatedAtMillis = :updatedAtMillis WHERE taskId = :taskId"
    )
    suspend fun updateTaskState(
        taskId: String,
        status: String,
        stage: String,
        progressFraction: Float,
        errorMessage: String,
        retryCount: Int,
        canCancel: Boolean,
        canRetry: Boolean,
        canResume: Boolean,
        resultReferenceId: String,
        updatedAtMillis: Long = System.currentTimeMillis()
    )

    /** Preserve saved progress when Android stops a worker; never revive a user-cancelled task. */
    @Query("UPDATE background_tasks SET status = 'WAITING', currentStage = :stage, errorMessage = '', " +
        "canCancel = 1, canRetry = 0, canResume = 0, updatedAtMillis = :updatedAtMillis " +
        "WHERE taskId = :taskId AND status IN ('QUEUED', 'RUNNING', 'WAITING', 'RETRYING')")
    suspend fun markInterruptedWaiting(taskId: String, stage: String, updatedAtMillis: Long = System.currentTimeMillis())

    @Query(
        "UPDATE background_tasks SET isDismissedFromBanner = 1, updatedAtMillis = :updatedAtMillis " +
            "WHERE taskId = :taskId"
    )
    suspend fun dismissTaskFromBanner(
        taskId: String,
        updatedAtMillis: Long = System.currentTimeMillis()
    )

    @Query(
        "DELETE FROM background_tasks WHERE ownerUserId = :ownerUserId " +
            "AND status IN ('COMPLETED', 'FAILED', 'CANCELLED') " +
            "AND updatedAtMillis < :olderThanMillis"
    )
    suspend fun pruneOldTerminalTasks(ownerUserId: String, olderThanMillis: Long)

    @Query("DELETE FROM background_tasks WHERE subjectId = :subjectId")
    suspend fun deleteTasksForSubject(subjectId: String)
}
