package com.example.data.sync

import android.content.Context
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.data.ai.GeminiStudyService
import com.example.data.local.AiModelStore
import com.example.data.local.PendingLectureEntity
import com.example.data.local.RafiqLocalDatabase
import com.example.data.model.LectureSourceType
import com.example.data.model.LectureTranscriptionStatus
import com.example.data.repository.StudyRepository
import com.example.notifications.NotificationChannels
import com.google.firebase.Firebase
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ServerException
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

private const val TAG = "TranscriptionSync"
private const val UNIQUE_SYNC_WORK_NAME = "rafiq_offline_lecture_transcription_sync"

sealed interface TranscriptionProcessOutcome {
    data class Completed(val firestoreLectureId: String, val finalTitle: String) : TranscriptionProcessOutcome
    data class RetryableError(val message: String) : TranscriptionProcessOutcome
    data class PermanentError(val message: String) : TranscriptionProcessOutcome
}

object TranscriptionQueueCoordinator {
    private val processingMutex = Mutex()

    fun enqueueAutoSync(context: Context) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val request = OneTimeWorkRequestBuilder<TranscriptionSyncWorker>()
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30L, TimeUnit.SECONDS)
            .build()

        WorkManager.getInstance(context.applicationContext)
            .enqueueUniqueWork(
                UNIQUE_SYNC_WORK_NAME,
                ExistingWorkPolicy.APPEND_OR_REPLACE,
                request
            )
    }

    suspend fun processSinglePendingLecture(
        context: Context,
        localId: String,
        notifyQuietly: Boolean = true
    ): TranscriptionProcessOutcome = processingMutex.withLock {
        val appContext = context.applicationContext
        val dao = RafiqLocalDatabase.getInstance(appContext).pendingLectureDao()
        val entity = dao.getByLocalId(localId)
            ?: return@withLock TranscriptionProcessOutcome.PermanentError("التسجيل غير موجود محلياً.")

        if (entity.status == LectureTranscriptionStatus.COMPLETED && entity.firestoreLectureId.isNotBlank()) {
            return@withLock TranscriptionProcessOutcome.Completed(
                firestoreLectureId = entity.firestoreLectureId,
                finalTitle = entity.title
            )
        }

        val currentUid = Firebase.auth.currentUser?.uid
        if (currentUid.isNullOrBlank() || currentUid != entity.userId) {
            return@withLock TranscriptionProcessOutcome.RetryableError("بانتظار تسجيل الدخول للمزامنة.")
        }

        val audioFile = File(entity.audioFilePath)
        if (!audioFile.exists() || audioFile.length() <= 0L) {
            dao.updateStatus(
                localId = localId,
                status = LectureTranscriptionStatus.FAILED,
                errorMessage = "ملف التسجيل الصوتي غير موجود على الجهاز."
            )
            return@withLock TranscriptionProcessOutcome.PermanentError("ملف التسجيل الصوتي مفقود.")
        }

        dao.updateStatus(
            localId = localId,
            status = LectureTranscriptionStatus.TRANSCRIBING,
            errorMessage = ""
        )

        return@withLock try {
            val bytes = withContext(Dispatchers.IO) { audioFile.readBytes() }
            if (bytes.size > 19 * 1024 * 1024) {
                dao.updateStatus(
                    localId = localId,
                    status = LectureTranscriptionStatus.FAILED,
                    errorMessage = "حجم التسجيل يتجاوز 19 ميجابايت للتفريغ المباشر."
                )
                return@withLock TranscriptionProcessOutcome.PermanentError("حجم التسجيل كبير جداً.")
            }

            val aiService = GeminiStudyService(AiModelStore.getInstance(appContext))
            val analysis = aiService.transcribeAndSummarizeAudio(
                audioBytes = bytes,
                mimeType = entity.mimeType,
                titleHint = entity.title
            )

            val repository = StudyRepository(appContext)
            val finalTitle = analysis.title.ifBlank { entity.title }
            val firestoreId = repository.createLecture(
                folderId = entity.folderId,
                title = finalTitle,
                courseName = analysis.courseName,
                transcript = analysis.transcript,
                summary = analysis.summary,
                keyPoints = analysis.keyPoints,
                sourceType = LectureSourceType.fromRaw(entity.sourceType),
                durationSeconds = entity.durationSeconds,
                encrypted = false
            ).getOrThrow()

            // Mark COMPLETED in Room while retaining local audioFilePath for offline playback anytime
            dao.markCompleted(
                localId = localId,
                firestoreId = firestoreId,
                finalTitle = finalTitle
            )

            if (notifyQuietly) {
                NotificationChannels.showQuietTranscriptionNotification(
                    context = appContext,
                    notificationId = localId.hashCode(),
                    title = "اكتمل تفريغ المحاضرة",
                    body = "تم تفريغ وتلخيص «$finalTitle» ومزامنتها تلقائياً."
                )
            }

            TranscriptionProcessOutcome.Completed(firestoreId, finalTitle)
        } catch (e: CancellationException) {
            dao.updateStatus(
                localId = localId,
                status = LectureTranscriptionStatus.PENDING_TRANSCRIPTION,
                errorMessage = ""
            )
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Transcription processing failed for $localId", e)
            val retryable = isRetryableException(e)
            dao.updateStatus(
                localId = localId,
                status = if (retryable) {
                    LectureTranscriptionStatus.PENDING_TRANSCRIPTION
                } else {
                    LectureTranscriptionStatus.FAILED
                },
                errorMessage = e.localizedMessage ?: "تعذر تفريغ التسجيل."
            )
            if (retryable) {
                TranscriptionProcessOutcome.RetryableError(
                    e.localizedMessage ?: "بانتظار اتصال مستقر بالإنترنت."
                )
            } else {
                TranscriptionProcessOutcome.PermanentError(
                    e.localizedMessage ?: "تعذر تفريغ التسجيل."
                )
            }
        }
    }

    private fun isRetryableException(e: Throwable): Boolean {
        val chain = generateSequence(e) { it.cause }.toList()
        return chain.any { cause ->
            cause is IOException ||
                cause is TimeoutCancellationException ||
                cause is RequestTimeoutException ||
                cause is QuotaExceededException ||
                (cause is ServerException && cause.message.orEmpty().let { msg ->
                    !msg.contains("400") && !msg.contains("403")
                })
        }
    }
}

class TranscriptionSyncWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val uid = Firebase.auth.currentUser?.uid
        if (uid.isNullOrBlank()) {
            return Result.success()
        }

        val dao = RafiqLocalDatabase.getInstance(applicationContext).pendingLectureDao()
        val actionable: List<PendingLectureEntity> = dao.getActionableForUser(uid)
        if (actionable.isEmpty()) {
            return Result.success()
        }

        var shouldRetry = false
        for (item in actionable) {
            val outcome = TranscriptionQueueCoordinator.processSinglePendingLecture(
                context = applicationContext,
                localId = item.localId,
                notifyQuietly = true
            )
            if (outcome is TranscriptionProcessOutcome.RetryableError) {
                shouldRetry = true
            }
        }

        return if (shouldRetry && runAttemptCount < 4) {
            Result.retry()
        } else {
            Result.success()
        }
    }
}
