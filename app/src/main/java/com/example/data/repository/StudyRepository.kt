package com.example.data.repository

import android.content.Context
import com.example.R
import com.example.data.firebase.OperationType
import com.example.data.firebase.handleFirestoreError
import com.example.data.model.CurriculumPdf
import com.example.data.model.Folder
import com.example.data.model.Lecture
import com.example.data.model.LectureSourceType
import com.example.data.model.NewsArticle
import com.example.data.model.NewsSource
import com.example.data.model.SessionType
import com.example.data.model.StudySession
import com.example.data.model.UserPreferences
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class StudyRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("يجب تسجيل الدخول بحساب Google قبل المزامنة السحابية.")

    private inline fun <reified T : Any> observeUserCollection(
        userId: String,
        collectionName: String
    ): Flow<List<T>> = flow {
        require(userId.isNotBlank()) { "User ID must not be blank" }
        val path = "users/$userId/$collectionName"
        emitAll(
            db.collection("users").document(userId).collection(collectionName)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        T::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeFolders(userId: String): Flow<List<Folder>> =
        observeUserCollection(userId, "folders")

    fun observeLectures(userId: String): Flow<List<Lecture>> =
        observeUserCollection(userId, "lectures")

    fun observePdfs(userId: String): Flow<List<CurriculumPdf>> =
        observeUserCollection(userId, "pdfs")

    fun observeStudySessions(userId: String): Flow<List<StudySession>> =
        observeUserCollection(userId, "studySessions")

    fun observeNewsSources(userId: String): Flow<List<NewsSource>> =
        observeUserCollection(userId, "newsSources")

    fun observeNewsArticles(userId: String): Flow<List<NewsArticle>> =
        observeUserCollection(userId, "newsArticles")

    fun observePreferences(userId: String): Flow<UserPreferences?> = flow {
        require(userId.isNotBlank()) { "User ID must not be blank" }
        val path = "users/$userId/preferences/settings"
        emitAll(
            db.collection("users").document(userId)
                .collection("preferences").document("settings")
                .snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) {
                        snapshot.toObject(
                            UserPreferences::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )
                    } else null
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(toLog, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    // --- FOLDERS ---

    suspend fun createFolder(name: String, colorHex: String, iconName: String): Result<String> {
        val cleanName = name.trim().take(80)
        var path = "users/unauthenticated/folders"
        return try {
            val uid = requireUserId()
            require(cleanName.isNotEmpty()) { "اسم المجلد مطلوب" }
            val ref = db.collection("users").document(uid).collection("folders").document()
            path = ref.path
            val payload = mapOf(
                "userId" to uid,
                "name" to cleanName,
                "colorHex" to colorHex.take(12).ifBlank { "#0D9488" },
                "iconName" to iconName.take(40).ifBlank { "folder" },
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            ref.set(payload).await()
            Result.success(ref.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateFolder(folderId: String, name: String, colorHex: String, iconName: String): Result<Unit> {
        var path = "users/unauthenticated/folders/$folderId"
        return try {
            val uid = requireUserId()
            require(folderId.isNotBlank())
            val cleanName = name.trim().take(80)
            require(cleanName.isNotEmpty()) { "اسم المجلد مطلوب" }
            val ref = db.collection("users").document(uid).collection("folders").document(folderId)
            path = ref.path
            ref.update(
                mapOf(
                    "name" to cleanName,
                    "colorHex" to colorHex.take(12),
                    "iconName" to iconName.take(40),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteFolder(folderId: String): Result<Unit> =
        deleteDocument("folders", folderId)

    // --- LECTURES ---

    suspend fun createLecture(
        folderId: String,
        title: String,
        courseName: String,
        transcript: String,
        summary: String,
        keyPoints: List<String>,
        sourceType: LectureSourceType,
        durationSeconds: Long,
        encrypted: Boolean
    ): Result<String> {
        var path = "users/unauthenticated/lectures"
        return try {
            val uid = requireUserId()
            val cleanTitle = title.trim().take(160)
            require(cleanTitle.isNotEmpty()) { "عنوان المحاضرة مطلوب" }
            val ref = db.collection("users").document(uid).collection("lectures").document()
            path = ref.path
            val payload = mapOf(
                "userId" to uid,
                "folderId" to folderId.take(128),
                "title" to cleanTitle,
                "courseName" to courseName.trim().take(100),
                "transcript" to transcript.take(120_000),
                "summary" to summary.take(40_000),
                "keyPoints" to keyPoints.take(30).map { it.take(500) },
                "sourceType" to sourceType.name,
                "durationSeconds" to durationSeconds.coerceIn(0L, 86_400L),
                "encrypted" to encrypted,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            ref.set(payload).await()
            Result.success(ref.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateLecture(
        lectureId: String,
        folderId: String,
        title: String,
        courseName: String,
        transcript: String,
        summary: String,
        keyPoints: List<String>,
        encrypted: Boolean
    ): Result<Unit> {
        var path = "users/unauthenticated/lectures/$lectureId"
        return try {
            val uid = requireUserId()
            require(lectureId.isNotBlank())
            val cleanTitle = title.trim().take(160)
            require(cleanTitle.isNotEmpty())
            val ref = db.collection("users").document(uid).collection("lectures").document(lectureId)
            path = ref.path
            ref.update(
                mapOf(
                    "folderId" to folderId.take(128),
                    "title" to cleanTitle,
                    "courseName" to courseName.trim().take(100),
                    "transcript" to transcript.take(120_000),
                    "summary" to summary.take(40_000),
                    "keyPoints" to keyPoints.take(30).map { it.take(500) },
                    "encrypted" to encrypted,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateLecturePdfComparison(
        lectureId: String,
        linkedPdfId: String,
        linkedPdfTitle: String,
        extraCurricularNotes: List<String>
    ): Result<Unit> {
        var path = "users/unauthenticated/lectures/$lectureId"
        return try {
            val uid = requireUserId()
            require(lectureId.isNotBlank())
            val ref = db.collection("users").document(uid).collection("lectures").document(lectureId)
            path = ref.path
            ref.update(
                mapOf(
                    "linkedPdfId" to linkedPdfId.take(128),
                    "linkedPdfTitle" to linkedPdfTitle.trim().take(160),
                    "extraCurricularNotes" to extraCurricularNotes.take(20).map { it.trim().take(500) }.filter { it.isNotEmpty() },
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateLectureMastery(lectureId: String, masteryPercent: Long): Result<Unit> {
        var path = "users/unauthenticated/lectures/$lectureId"
        return try {
            val uid = requireUserId()
            require(lectureId.isNotBlank())
            val ref = db.collection("users").document(uid).collection("lectures").document(lectureId)
            path = ref.path
            ref.update(
                mapOf(
                    "masteryPercent" to masteryPercent.coerceIn(0L, 100L),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteLecture(lectureId: String): Result<Unit> =
        deleteDocument("lectures", lectureId)

    // --- CURRICULUM PDFs ---

    suspend fun createPdf(
        folderId: String,
        title: String,
        fileName: String,
        summary: String,
        pageCount: Long,
        sizeBytes: Long,
        localCacheKey: String
    ): Result<String> {
        var path = "users/unauthenticated/pdfs"
        return try {
            val uid = requireUserId()
            val cleanTitle = title.trim().take(160)
            val cleanFileName = fileName.trim().take(200).ifBlank { "curriculum.pdf" }
            require(cleanTitle.isNotEmpty())
            val ref = db.collection("users").document(uid).collection("pdfs").document()
            path = ref.path
            val payload = mapOf(
                "userId" to uid,
                "folderId" to folderId.take(128),
                "title" to cleanTitle,
                "fileName" to cleanFileName,
                "summary" to summary.take(40_000),
                "pageCount" to pageCount.coerceIn(0L, 5000L),
                "sizeBytes" to sizeBytes.coerceIn(0L, 104_857_600L),
                "localCacheKey" to localCacheKey.take(200),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            ref.set(payload).await()
            Result.success(ref.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updatePdfFolder(pdfId: String, folderId: String, title: String, summary: String): Result<Unit> {
        var path = "users/unauthenticated/pdfs/$pdfId"
        return try {
            val uid = requireUserId()
            require(pdfId.isNotBlank())
            val ref = db.collection("users").document(uid).collection("pdfs").document(pdfId)
            path = ref.path
            ref.update(
                mapOf(
                    "folderId" to folderId.take(128),
                    "title" to title.trim().take(160),
                    "summary" to summary.take(40_000),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updatePdfMastery(pdfId: String, masteryPercent: Long): Result<Unit> {
        var path = "users/unauthenticated/pdfs/$pdfId"
        return try {
            val uid = requireUserId()
            require(pdfId.isNotBlank())
            val ref = db.collection("users").document(uid).collection("pdfs").document(pdfId)
            path = ref.path
            ref.update(
                mapOf(
                    "masteryPercent" to masteryPercent.coerceIn(0L, 100L),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deletePdf(pdfId: String): Result<Unit> =
        deleteDocument("pdfs", pdfId)

    // --- STUDY SESSIONS ---

    suspend fun createStudySession(
        title: String,
        courseName: String,
        dayOfWeek: Long,
        startTime: String,
        endTime: String,
        sessionType: SessionType,
        reminderEnabled: Boolean,
        notes: String
    ): Result<String> {
        var path = "users/unauthenticated/studySessions"
        return try {
            val uid = requireUserId()
            val cleanTitle = title.trim().take(120)
            require(cleanTitle.isNotEmpty())
            val ref = db.collection("users").document(uid).collection("studySessions").document()
            path = ref.path
            val payload = mapOf(
                "userId" to uid,
                "title" to cleanTitle,
                "courseName" to courseName.trim().take(100),
                "dayOfWeek" to dayOfWeek.coerceIn(1L, 7L),
                "startTime" to startTime.trim().take(10).ifBlank { "09:00" },
                "endTime" to endTime.trim().take(10).ifBlank { "10:00" },
                "sessionType" to sessionType.name,
                "reminderEnabled" to reminderEnabled,
                "completed" to false,
                "notes" to notes.trim().take(500),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            ref.set(payload).await()
            Result.success(ref.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateStudySessionState(
        sessionId: String,
        completed: Boolean,
        reminderEnabled: Boolean
    ): Result<Unit> {
        var path = "users/unauthenticated/studySessions/$sessionId"
        return try {
            val uid = requireUserId()
            require(sessionId.isNotBlank())
            val ref = db.collection("users").document(uid).collection("studySessions").document(sessionId)
            path = ref.path
            ref.update(
                mapOf(
                    "completed" to completed,
                    "reminderEnabled" to reminderEnabled,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateStudySession(
        sessionId: String,
        title: String,
        courseName: String,
        dayOfWeek: Long,
        startTime: String,
        endTime: String,
        sessionType: SessionType,
        reminderEnabled: Boolean,
        notes: String
    ): Result<Unit> {
        var path = "users/unauthenticated/studySessions/$sessionId"
        return try {
            val uid = requireUserId()
            require(sessionId.isNotBlank())
            val cleanTitle = title.trim().take(120)
            require(cleanTitle.isNotEmpty())
            val ref = db.collection("users").document(uid).collection("studySessions").document(sessionId)
            path = ref.path
            ref.update(
                mapOf(
                    "title" to cleanTitle,
                    "courseName" to courseName.trim().take(100),
                    "dayOfWeek" to dayOfWeek.coerceIn(1L, 7L),
                    "startTime" to startTime.trim().take(10).ifBlank { "09:00" },
                    "endTime" to endTime.trim().take(10).ifBlank { "10:00" },
                    "sessionType" to sessionType.name,
                    "reminderEnabled" to reminderEnabled,
                    "notes" to notes.trim().take(500),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteStudySession(sessionId: String): Result<Unit> =
        deleteDocument("studySessions", sessionId)

    // --- NEWS SOURCES & ARTICLES ---

    suspend fun createNewsSource(
        institutionName: String,
        feedUrl: String,
        alertKeywords: List<String>,
        alertsEnabled: Boolean
    ): Result<String> {
        var path = "users/unauthenticated/newsSources"
        return try {
            val uid = requireUserId()
            val cleanName = institutionName.trim().take(120)
            val cleanUrl = feedUrl.trim().take(500)
            require(cleanName.isNotEmpty() && cleanUrl.isNotEmpty())
            val ref = db.collection("users").document(uid).collection("newsSources").document()
            path = ref.path
            val payload = mapOf(
                "userId" to uid,
                "institutionName" to cleanName,
                "feedUrl" to cleanUrl,
                "alertKeywords" to alertKeywords.take(20).map { it.trim().take(60) }.filter { it.isNotEmpty() },
                "alertsEnabled" to alertsEnabled,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            ref.set(payload).await()
            Result.success(ref.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteNewsSource(sourceId: String): Result<Unit> =
        deleteDocument("newsSources", sourceId)

    suspend fun saveNewsArticle(
        sourceId: String,
        institutionName: String,
        title: String,
        summary: String,
        articleUrl: String,
        publishedLabel: String,
        important: Boolean,
        bookmarked: Boolean = false
    ): Result<String> {
        var path = "users/unauthenticated/newsArticles"
        return try {
            val uid = requireUserId()
            val cleanTitle = title.trim().take(300)
            require(cleanTitle.isNotEmpty())
            val ref = db.collection("users").document(uid).collection("newsArticles").document()
            path = ref.path
            val payload = mapOf(
                "userId" to uid,
                "sourceId" to sourceId.take(128),
                "institutionName" to institutionName.trim().take(120).ifBlank { "الجامعة" },
                "title" to cleanTitle,
                "summary" to summary.trim().take(2000),
                "articleUrl" to articleUrl.trim().take(500),
                "publishedLabel" to publishedLabel.trim().take(100),
                "important" to important,
                "bookmarked" to bookmarked,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            ref.set(payload).await()
            Result.success(ref.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun toggleArticleBookmark(articleId: String, bookmarked: Boolean): Result<Unit> {
        var path = "users/unauthenticated/newsArticles/$articleId"
        return try {
            val uid = requireUserId()
            require(articleId.isNotBlank())
            val ref = db.collection("users").document(uid).collection("newsArticles").document(articleId)
            path = ref.path
            ref.update(
                mapOf(
                    "bookmarked" to bookmarked,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteNewsArticle(articleId: String): Result<Unit> =
        deleteDocument("newsArticles", articleId)

    // --- PREFERENCES ---

    suspend fun savePreferences(
        nightReadingMode: Boolean,
        readingFontScale: Double,
        e2eeEnabled: Boolean,
        e2eeSalt: String,
        e2eeVerifier: String
    ): Result<Unit> {
        var path = "users/unauthenticated/preferences/settings"
        return try {
            val uid = requireUserId()
            val ref = db.collection("users").document(uid)
                .collection("preferences").document("settings")
            path = ref.path
            val payload = mapOf(
                "userId" to uid,
                "nightReadingMode" to nightReadingMode,
                "readingFontScale" to readingFontScale.coerceIn(0.8, 1.6),
                "e2eeEnabled" to e2eeEnabled,
                "e2eeSalt" to e2eeSalt.take(128),
                "e2eeVerifier" to e2eeVerifier.take(256),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            ref.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    private suspend fun deleteDocument(collectionName: String, docId: String): Result<Unit> {
        var path = "users/unauthenticated/$collectionName/$docId"
        return try {
            val uid = requireUserId()
            require(docId.isNotBlank())
            val ref = db.collection("users").document(uid).collection(collectionName).document(docId)
            path = ref.path
            ref.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }
}
