package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface StudyWorkspaceLocalDao {
    // --- SUBJECTS ---
    @Query("SELECT * FROM local_subjects ORDER BY updatedAtMillis DESC, createdAtMillis DESC")
    fun observeSubjects(): Flow<List<LocalSubjectEntity>>

    @Query("SELECT * FROM local_subjects WHERE id = :subjectId LIMIT 1")
    suspend fun getSubjectById(subjectId: String): LocalSubjectEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSubject(subject: LocalSubjectEntity)

    @Query(
        "UPDATE local_subjects SET title = :title, description = :description, " +
            "colorIndex = :colorIndex, iconKey = :iconKey, updatedAtMillis = :updatedAtMillis " +
            "WHERE id = :subjectId"
    )
    suspend fun updateSubjectMetadata(
        subjectId: String,
        title: String,
        description: String,
        colorIndex: Int,
        iconKey: String,
        updatedAtMillis: Long
    )

    @Query("DELETE FROM local_subjects WHERE id = :subjectId")
    suspend fun deleteSubject(subjectId: String)

    // --- ARTIFACTS ---
    @Query("SELECT * FROM local_artifacts WHERE subjectId = :subjectId ORDER BY updatedAtMillis DESC, createdAtMillis DESC")
    fun observeArtifacts(subjectId: String): Flow<List<LocalArtifactEntity>>

    @Query("SELECT * FROM local_artifacts WHERE id = :artifactId LIMIT 1")
    suspend fun getArtifactById(artifactId: String): LocalArtifactEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertArtifact(artifact: LocalArtifactEntity)

    @Query("DELETE FROM local_artifacts WHERE subjectId = :subjectId")
    suspend fun deleteArtifactsBySubject(subjectId: String)

    // --- FLASHCARDS ---
    @Query("SELECT * FROM local_flashcards WHERE subjectId = :subjectId ORDER BY createdAtMillis DESC")
    fun observeFlashcards(subjectId: String): Flow<List<LocalFlashcardEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFlashcards(cards: List<LocalFlashcardEntity>)

    @Query(
        "UPDATE local_flashcards SET mastered = :mastered, reviewCount = :reviewCount, " +
            "updatedAtMillis = :updatedAtMillis WHERE id = :cardId"
    )
    suspend fun updateFlashcardMastery(
        cardId: String,
        mastered: Boolean,
        reviewCount: Int,
        updatedAtMillis: Long
    )

    @Query("DELETE FROM local_flashcards WHERE subjectId = :subjectId")
    suspend fun deleteFlashcardsBySubject(subjectId: String)

    // --- QUIZ RESULTS ---
    @Query("SELECT * FROM local_quiz_results WHERE subjectId = :subjectId ORDER BY createdAtMillis DESC")
    fun observeQuizResults(subjectId: String): Flow<List<LocalQuizResultEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertQuizResult(result: LocalQuizResultEntity)

    @Query("DELETE FROM local_quiz_results WHERE subjectId = :subjectId")
    suspend fun deleteQuizResultsBySubject(subjectId: String)

    // --- CHAT MESSAGES ---
    @Query("SELECT * FROM local_chat_messages WHERE subjectId = :subjectId ORDER BY createdAtMillis ASC")
    fun observeChatMessages(subjectId: String): Flow<List<LocalChatMessageEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertChatMessage(message: LocalChatMessageEntity)

    @Query("DELETE FROM local_chat_messages WHERE subjectId = :subjectId")
    suspend fun deleteChatMessagesBySubject(subjectId: String)

    // --- RECENT ACTIVITIES ---
    @Query("SELECT * FROM local_activities ORDER BY createdAtMillis DESC LIMIT 15")
    fun observeActivities(): Flow<List<LocalActivityEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertActivity(activity: LocalActivityEntity)

    @Query("DELETE FROM local_activities WHERE subjectId = :subjectId")
    suspend fun deleteActivitiesBySubject(subjectId: String)
}
