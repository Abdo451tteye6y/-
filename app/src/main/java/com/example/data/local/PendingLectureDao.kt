package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.example.data.model.LectureTranscriptionStatus
import kotlinx.coroutines.flow.Flow

@Dao
interface PendingLectureDao {
    @Query("SELECT * FROM pending_lectures WHERE userId = :userId ORDER BY createdAtMillis DESC")
    fun observeAllForUser(userId: String): Flow<List<PendingLectureEntity>>

    @Query(
        "SELECT * FROM pending_lectures WHERE userId = :userId " +
            "AND status IN ('PENDING_TRANSCRIPTION', 'FAILED', 'TRANSCRIBING') " +
            "ORDER BY createdAtMillis ASC"
    )
    suspend fun getActionableForUser(userId: String): List<PendingLectureEntity>

    @Query("SELECT * FROM pending_lectures WHERE localId = :localId LIMIT 1")
    suspend fun getByLocalId(localId: String): PendingLectureEntity?

    @Query("SELECT * FROM pending_lectures WHERE firestoreLectureId = :firestoreId LIMIT 1")
    suspend fun getByFirestoreId(firestoreId: String): PendingLectureEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: PendingLectureEntity)

    @Query(
        "UPDATE pending_lectures SET status = :status, errorMessage = :errorMessage, updatedAtMillis = :updatedAt " +
            "WHERE localId = :localId"
    )
    suspend fun updateStatus(
        localId: String,
        status: String,
        errorMessage: String = "",
        updatedAt: Long = System.currentTimeMillis()
    )

    @Query(
        "UPDATE pending_lectures SET status = :completedStatus, firestoreLectureId = :firestoreId, " +
            "title = :finalTitle, errorMessage = '', updatedAtMillis = :updatedAt WHERE localId = :localId"
    )
    suspend fun markCompleted(
        localId: String,
        firestoreId: String,
        finalTitle: String,
        completedStatus: String = LectureTranscriptionStatus.COMPLETED,
        updatedAt: Long = System.currentTimeMillis()
    )

    @Query("DELETE FROM pending_lectures WHERE localId = :localId")
    suspend fun deleteByLocalId(localId: String)

    @Query("DELETE FROM pending_lectures WHERE firestoreLectureId = :firestoreId")
    suspend fun deleteByFirestoreId(firestoreId: String)
}
