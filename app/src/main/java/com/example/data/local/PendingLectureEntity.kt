package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.data.model.LectureSourceType
import com.example.data.model.LectureTranscriptionStatus

@Entity(tableName = "pending_lectures")
data class PendingLectureEntity(
    @PrimaryKey val localId: String,
    val userId: String,
    val folderId: String,
    val title: String,
    val audioFilePath: String,
    val mimeType: String = "audio/mp4",
    val sourceType: String = LectureSourceType.RECORDING.name,
    val durationSeconds: Long = 0L,
    val status: String = LectureTranscriptionStatus.PENDING_TRANSCRIPTION,
    val firestoreLectureId: String = "",
    val errorMessage: String = "",
    val createdAtMillis: Long = System.currentTimeMillis(),
    val updatedAtMillis: Long = System.currentTimeMillis()
)
