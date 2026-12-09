package com.example.ui.viewmodel

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ai.AssistantToolsConfig
import com.example.data.ai.GeneratedStudySlot
import com.example.data.ai.GeminiStudyService
import com.example.data.ai.ToolExecutionResult
import com.example.data.local.AiModelStore
import com.example.data.local.LocalFileVault
import com.example.data.local.LocalPrefsStore
import com.example.data.local.PendingLectureEntity
import com.example.data.local.RafiqLocalDatabase
import com.example.data.model.AiModelOption
import com.example.data.model.AiProviderType
import com.example.data.model.AssistantAction
import com.example.data.model.AssistantActionType
import com.example.data.model.AssistantChatMessage
import com.example.data.model.ChatMessage
import com.example.data.model.CustomAiModelConfig
import com.example.data.model.CurriculumPdf
import com.example.data.model.Folder
import com.example.data.model.Lecture
import com.example.data.model.LectureReviewState
import com.example.data.model.LectureSourceType
import com.example.data.model.LectureTranscriptionStatus
import com.example.data.model.NewsArticle
import com.example.data.model.NewsSource
import com.example.data.model.RapidReviewOverlayState
import com.example.data.model.ReviewTargetType
import com.example.data.model.SearchCategory
import com.example.data.model.SearchHit
import com.example.data.model.SessionType
import com.example.data.model.SpacedReviewCandidate
import com.example.data.model.StudyAssistState
import com.example.data.model.StudySession
import com.example.data.model.UserPreferences
import com.example.data.model.formatSessionNotes
import com.example.data.news.CampusNewsFetcher
import com.example.data.repository.StudyRepository
import com.example.data.sync.NetworkConnectivityObserver
import com.example.data.sync.TranscriptionProcessOutcome
import com.example.data.sync.TranscriptionQueueCoordinator
import com.example.media.AudioOverviewPlayer
import com.example.media.AudioPlaybackState
import com.example.media.RecordedAudioPlayer
import com.example.media.RecordedPlaybackState
import com.example.notifications.NotificationChannels
import com.example.notifications.StudyReminderScheduler
import com.example.security.CryptoManager
import com.google.firebase.Timestamp
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import javax.crypto.SecretKey
import kotlin.math.roundToLong

private const val TAG = "StudyViewModel"
private const val THREE_DAYS_MILLIS = 3L * 24L * 60L * 60L * 1000L

sealed interface SyncState<out T> {
    data object Loading : SyncState<Nothing>
    data class Ready<T>(val data: T) : SyncState<T>
    data class Error(val message: String) : SyncState<Nothing>
}

sealed interface AiTaskState {
    data object Idle : AiTaskState
    data class Busy(val statusLabel: String) : AiTaskState
    data class Error(val message: String) : AiTaskState
    data class Done(val message: String) : AiTaskState
}

class StudyViewModel(
    private val currentUserId: String,
    private val repository: StudyRepository,
    private val aiService: GeminiStudyService,
    private val newsFetcher: CampusNewsFetcher,
    private val localVault: LocalFileVault,
    private val localPrefs: LocalPrefsStore,
    private val appContext: Context,
    private val modelStore: AiModelStore = AiModelStore.getInstance(appContext)
) : ViewModel() {

    val customAiModels: StateFlow<List<CustomAiModelConfig>> = modelStore.customModels
    val availableAiModels: StateFlow<List<AiModelOption>> = modelStore.availableModels
    val activeAiModel: StateFlow<AiModelOption> = modelStore.activeModel

    fun selectActiveAiModel(modelId: String) {
        modelStore.selectActiveModel(modelId)
    }

    fun saveCustomAiModel(
        existingId: String? = null,
        displayName: String,
        providerType: AiProviderType,
        baseUrl: String,
        modelId: String,
        apiKey: String
    ) {
        val cleanName = displayName.trim()
        val cleanModelId = modelId.trim()
        val cleanKey = apiKey.trim()
        if (cleanName.isBlank() || cleanModelId.isBlank() || cleanKey.isBlank()) {
            _snackbarMessage.value = "يرجى إدخال الاسم ومعرف النموذج ومفتاح API."
            return
        }
        modelStore.saveCustomModel(
            existingId = existingId,
            displayName = cleanName,
            providerType = providerType,
            baseUrl = baseUrl,
            modelId = cleanModelId,
            apiKey = cleanKey,
            activateAfterSave = true
        )
        _snackbarMessage.value = "تم حفظ وتفعيل النموذج «$cleanName»"
    }

    fun deleteCustomAiModel(modelId: String) {
        modelStore.deleteCustomModel(modelId)
        _snackbarMessage.value = "تم حذف النموذج المخصص"
    }

    private val pendingDao = RafiqLocalDatabase.getInstance(appContext).pendingLectureDao()
    private val recordedPlayer = RecordedAudioPlayer()
    val recordedPlaybackState: StateFlow<RecordedPlaybackState> = recordedPlayer.state

    val isOnline: StateFlow<Boolean> = NetworkConnectivityObserver.observeOnline(appContext)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = NetworkConnectivityObserver.isCurrentlyOnline(appContext)
        )

    private val unlockedE2eeKey = MutableStateFlow<SecretKey?>(null)
    val isE2eeUnlocked: StateFlow<Boolean> = unlockedE2eeKey
        .map { it != null }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), false)

    init {
        viewModelScope.launch(Dispatchers.IO) {
            if (pendingDao.getActionableForUser(currentUserId).isNotEmpty()) {
                TranscriptionQueueCoordinator.enqueueAutoSync(appContext)
            }
        }
    }

    private fun <T> observeSafe(flow: kotlinx.coroutines.flow.Flow<T>, label: String): StateFlow<SyncState<T>> =
        flow.map<T, SyncState<T>> { SyncState.Ready(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val root = firestoreError ?: error
                Log.w(TAG, "Stream error on $label", root)
                emit(SyncState.Error(root.localizedMessage ?: "تعذر مزامنة $label"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = SyncState.Loading
            )

    val foldersState: StateFlow<SyncState<List<Folder>>> =
        observeSafe(repository.observeFolders(currentUserId), "المجلدات")

    private val rawLecturesState = observeSafe(repository.observeLectures(currentUserId), "المحاضرات")

    private val pendingLecturesFlow = pendingDao.observeAllForUser(currentUserId)

    val pendingToSyncedIds: StateFlow<Map<String, String>> = pendingLecturesFlow
        .map { entities ->
            entities.filter { it.firestoreLectureId.isNotBlank() }
                .associate { it.localId to it.firestoreLectureId }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyMap())

    val lecturesState: StateFlow<SyncState<List<Lecture>>> = combine(
        rawLecturesState,
        unlockedE2eeKey,
        pendingLecturesFlow
    ) { state, key, localEntities ->
        val localAudioByFirestoreId = localEntities
            .filter { it.firestoreLectureId.isNotBlank() && File(it.audioFilePath).exists() }
            .associate { it.firestoreLectureId to it.audioFilePath }

        val pendingItems = localEntities
            .filter { it.status != LectureTranscriptionStatus.COMPLETED }
            .map { entity ->
                val audioExists = File(entity.audioFilePath).exists()
                Lecture(
                    id = entity.localId,
                    userId = entity.userId,
                    folderId = entity.folderId,
                    title = entity.title,
                    courseName = "تسجيل صوتي",
                    transcript = when (entity.status) {
                        LectureTranscriptionStatus.TRANSCRIBING -> "جارٍ تفريغ التسجيل الصوتي بالذكاء الاصطناعي..."
                        LectureTranscriptionStatus.FAILED -> entity.errorMessage.ifBlank { "تعذر تفريغ التسجيل." }
                        else -> "التسجيل الصوتي محفوظ على جهازك وبانتظار توفر الإنترنت للتفريغ التلقائي."
                    },
                    summary = when (entity.status) {
                        LectureTranscriptionStatus.TRANSCRIBING -> "جارٍ التحليل والتلخيص ومزامنة المحاضرة..."
                        LectureTranscriptionStatus.FAILED -> "اضغط «تفريغ الآن» عند توفر الإنترنت لإعادة المحاولة."
                        else -> "بانتظار الإنترنت للتفريغ — يمكنك تشغيل الصوت الآن دون إنترنت."
                    },
                    sourceType = entity.sourceType,
                    durationSeconds = entity.durationSeconds,
                    encrypted = false,
                    createdAt = Timestamp(Date(entity.createdAtMillis)),
                    updatedAt = Timestamp(Date(entity.updatedAtMillis)),
                    transcriptionStatus = entity.status,
                    localAudioPath = if (audioExists) entity.audioFilePath else "",
                    transcriptionError = entity.errorMessage
                )
            }

        when (state) {
            is SyncState.Loading -> {
                if (pendingItems.isNotEmpty()) SyncState.Ready(pendingItems) else SyncState.Loading
            }
            is SyncState.Error -> {
                if (pendingItems.isNotEmpty()) SyncState.Ready(pendingItems) else state
            }
            is SyncState.Ready -> {
                val syncedIds = state.data.map { it.id }.toSet()
                val visiblePending = pendingItems.filter { p ->
                    val linkedFirestoreId = localEntities.firstOrNull { it.localId == p.id }?.firestoreLectureId.orEmpty()
                    linkedFirestoreId.isBlank() || linkedFirestoreId !in syncedIds
                }
                val mappedRemote = state.data.map { lecture ->
                    val localPath = localAudioByFirestoreId[lecture.id].orEmpty()
                    val decrypted = if (!lecture.encrypted) {
                        lecture
                    } else if (key == null) {
                        lecture.copy(
                            transcript = "المحتوى مقفل. أدخل كلمة المرور للفتح.",
                            summary = "ملخص مقفل.",
                            keyPoints = emptyList(),
                            extraCurricularNotes = emptyList()
                        )
                    } else {
                        lecture.copy(
                            transcript = CryptoManager.decryptWithKey(lecture.transcript, key).ifBlank { lecture.transcript },
                            summary = CryptoManager.decryptWithKey(lecture.summary, key).ifBlank { lecture.summary },
                            keyPoints = lecture.keyPoints.map { CryptoManager.decryptWithKey(it, key).ifBlank { it } },
                            extraCurricularNotes = lecture.extraCurricularNotes.map {
                                CryptoManager.decryptWithKey(it, key).ifBlank { it }
                            }
                        )
                    }
                    decrypted.copy(
                        transcriptionStatus = LectureTranscriptionStatus.COMPLETED,
                        localAudioPath = localPath
                    )
                }
                val merged = (visiblePending + mappedRemote)
                    .sortedByDescending { it.createdAt?.toDate()?.time ?: Long.MAX_VALUE }
                SyncState.Ready(merged)
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), SyncState.Loading)

    val pdfsState: StateFlow<SyncState<List<CurriculumPdf>>> =
        observeSafe(
            repository.observePdfs(currentUserId).map { list ->
                list.sortedByDescending { it.createdAt?.seconds ?: Long.MAX_VALUE }
            },
            "ملفات المنهج"
        )

    val scheduleState: StateFlow<SyncState<List<StudySession>>> =
        observeSafe(
            repository.observeStudySessions(currentUserId).map { list ->
                list.sortedWith(compareBy({ it.dayOfWeek }, { it.startTime }))
            },
            "جدول المذاكرة"
        )

    val newsSourcesState: StateFlow<SyncState<List<NewsSource>>> =
        observeSafe(repository.observeNewsSources(currentUserId), "مصادر الأخبار")

    val newsArticlesState: StateFlow<SyncState<List<NewsArticle>>> =
        observeSafe(
            repository.observeNewsArticles(currentUserId).map { list ->
                list.sortedByDescending { it.createdAt?.seconds ?: Long.MAX_VALUE }
            },
            "أخبار الجامعة"
        )

    val remotePreferencesState: StateFlow<UserPreferences?> =
        repository.observePreferences(currentUserId)
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                Log.w(TAG, "Error observing preferences", firestoreError ?: error)
                emit(null)
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)

    val nightReadingMode: StateFlow<Boolean> = combine(
        localPrefs.nightReadingFlow,
        remotePreferencesState
    ) { localNight, remote ->
        val resolved = remote?.nightReadingMode ?: localNight
        localPrefs.syncNightReadingImmediate(resolved)
        resolved
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), localPrefs.getNightReadingSync())

    val readingFontScale: StateFlow<Float> = combine(
        localPrefs.fontScaleFlow,
        remotePreferencesState
    ) { localScale, remote ->
        val resolved = remote?.readingFontScale ?: localScale
        localPrefs.syncFontScaleImmediate(resolved)
        resolved.toFloat()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), localPrefs.getFontScaleSync())

    private val _aiTaskState = MutableStateFlow<AiTaskState>(AiTaskState.Idle)
    val aiTaskState: StateFlow<AiTaskState> = _aiTaskState.asStateFlow()

    private val _lectureChatMessages = MutableStateFlow<Map<String, List<ChatMessage>>>(emptyMap())
    val lectureChatMessages: StateFlow<Map<String, List<ChatMessage>>> = _lectureChatMessages.asStateFlow()

    private val _lectureReviewStates = MutableStateFlow<Map<String, LectureReviewState>>(emptyMap())
    val lectureReviewStates: StateFlow<Map<String, LectureReviewState>> = _lectureReviewStates.asStateFlow()

    private val _pdfReviewStates = MutableStateFlow<Map<String, LectureReviewState>>(emptyMap())
    val pdfReviewStates: StateFlow<Map<String, LectureReviewState>> = _pdfReviewStates.asStateFlow()

    private val audioPlayer = AudioOverviewPlayer(appContext)
    val audioPlaybackState: StateFlow<AudioPlaybackState> = audioPlayer.state

    private val _itemAssistStates = MutableStateFlow<Map<String, StudyAssistState>>(emptyMap())
    val itemAssistStates: StateFlow<Map<String, StudyAssistState>> = _itemAssistStates.asStateFlow()

    private val _pdfChatMessages = MutableStateFlow<Map<String, List<ChatMessage>>>(emptyMap())
    val pdfChatMessages: StateFlow<Map<String, List<ChatMessage>>> = _pdfChatMessages.asStateFlow()

    private val _isChatStreaming = MutableStateFlow(false)
    val isChatStreaming: StateFlow<Boolean> = _isChatStreaming.asStateFlow()

    private val _socraticMode = MutableStateFlow(false)
    val socraticMode: StateFlow<Boolean> = _socraticMode.asStateFlow()

    fun setSocraticMode(enabled: Boolean) {
        _socraticMode.value = enabled
    }

    val dueForReviewCandidate: StateFlow<SpacedReviewCandidate?> = combine(
        lecturesState,
        pdfsState
    ) { lecturesSync, pdfsSync ->
        val now = System.currentTimeMillis()
        val dueLectures = (lecturesSync as? SyncState.Ready)?.data.orEmpty()
            .filter { lec ->
                val createdMs = lec.createdAt?.toDate()?.time ?: return@filter false
                lec.transcriptionStatus == LectureTranscriptionStatus.COMPLETED &&
                    lec.masteryPercent < 80L &&
                    (now - createdMs) >= THREE_DAYS_MILLIS
            }
            .map { lec ->
                SpacedReviewCandidate(
                    id = lec.id,
                    type = ReviewTargetType.LECTURE,
                    title = lec.title,
                    summary = lec.summary,
                    contentText = lec.transcript,
                    masteryPercent = lec.masteryPercent,
                    createdAtMillis = lec.createdAt?.toDate()?.time ?: now
                )
            }
        val duePdfs = (pdfsSync as? SyncState.Ready)?.data.orEmpty()
            .filter { pdf ->
                val createdMs = pdf.createdAt?.toDate()?.time ?: return@filter false
                pdf.masteryPercent < 80L && (now - createdMs) >= THREE_DAYS_MILLIS
            }
            .map { pdf ->
                SpacedReviewCandidate(
                    id = pdf.id,
                    type = ReviewTargetType.PDF,
                    title = pdf.title,
                    summary = pdf.summary,
                    contentText = "",
                    localCacheKey = pdf.localCacheKey,
                    masteryPercent = pdf.masteryPercent,
                    createdAtMillis = pdf.createdAt?.toDate()?.time ?: now
                )
            }
        (dueLectures + duePdfs)
            .sortedWith(compareBy<SpacedReviewCandidate> { it.masteryPercent }.thenBy { it.createdAtMillis })
            .firstOrNull()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)

    private val _rapidReviewState = MutableStateFlow(RapidReviewOverlayState())
    val rapidReviewState: StateFlow<RapidReviewOverlayState> = _rapidReviewState.asStateFlow()

    private val _smartSearchAnswer = MutableStateFlow<String?>(null)
    val smartSearchAnswer: StateFlow<String?> = _smartSearchAnswer.asStateFlow()

    private val _isSmartSearching = MutableStateFlow(false)
    val isSmartSearching: StateFlow<Boolean> = _isSmartSearching.asStateFlow()

    private val _assistantMessages = MutableStateFlow<List<AssistantChatMessage>>(emptyList())
    val assistantMessages: StateFlow<List<AssistantChatMessage>> = _assistantMessages.asStateFlow()

    private val _isAssistantBusy = MutableStateFlow(false)
    val isAssistantBusy: StateFlow<Boolean> = _isAssistantBusy.asStateFlow()

    private val _pendingImportedSlots = MutableStateFlow<List<GeneratedStudySlot>?>(null)
    val pendingImportedSlots: StateFlow<List<GeneratedStudySlot>?> = _pendingImportedSlots.asStateFlow()

    private val _isImportingTimetable = MutableStateFlow(false)
    val isImportingTimetable: StateFlow<Boolean> = _isImportingTimetable.asStateFlow()

    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    fun consumeSnackbar() {
        _snackbarMessage.value = null
    }

    fun resetAiTaskState() {
        _aiTaskState.value = AiTaskState.Idle
    }

    // --- FOLDERS ---

    fun createFolder(name: String, colorHex: String = "#0D9488", iconName: String = "folder") {
        viewModelScope.launch {
            repository.createFolder(name, colorHex, iconName)
                .onSuccess { _snackbarMessage.value = "تم إنشاء المجلد بنجاح" }
                .onFailure { _snackbarMessage.value = it.localizedMessage ?: "تعذر إنشاء المجلد" }
        }
    }

    fun deleteFolder(folderId: String) {
        viewModelScope.launch {
            repository.deleteFolder(folderId)
                .onSuccess { _snackbarMessage.value = "تم حذف المجلد" }
                .onFailure { _snackbarMessage.value = it.localizedMessage ?: "تعذر حذف المجلد" }
        }
    }

    // --- LECTURES: AUDIO RECORDING, FILE IMPORT, TEXT ---

    fun processRecordedAudio(audioFile: File, durationSeconds: Long, folderId: String, titleHint: String) {
        viewModelScope.launch {
            try {
                val storedFile = withContext(Dispatchers.IO) {
                    val dir = File(appContext.filesDir, "offline_recordings").apply {
                        if (!exists()) mkdirs()
                    }
                    if (audioFile.parentFile?.absolutePath == dir.absolutePath) {
                        audioFile
                    } else {
                        val dest = File(dir, "lecture_rec_${System.currentTimeMillis()}.m4a")
                        audioFile.copyTo(dest, overwrite = true)
                        audioFile.delete()
                        dest
                    }
                }

                val now = System.currentTimeMillis()
                val timeLabel = SimpleDateFormat("dd/MM HH:mm", Locale.getDefault()).format(Date(now))
                val resolvedTitle = titleHint.trim().ifBlank { "تسجيل محاضرة ($timeLabel)" }
                val localId = "pending_${UUID.randomUUID().toString().replace("-", "").take(16)}"

                val entity = PendingLectureEntity(
                    localId = localId,
                    userId = currentUserId,
                    folderId = folderId,
                    title = resolvedTitle,
                    audioFilePath = storedFile.absolutePath,
                    mimeType = "audio/mp4",
                    sourceType = LectureSourceType.RECORDING.name,
                    durationSeconds = durationSeconds,
                    status = LectureTranscriptionStatus.PENDING_TRANSCRIPTION,
                    createdAtMillis = now,
                    updatedAtMillis = now
                )
                pendingDao.upsert(entity)
                TranscriptionQueueCoordinator.enqueueAutoSync(appContext)

                val onlineNow = NetworkConnectivityObserver.isCurrentlyOnline(appContext)
                _snackbarMessage.value = if (onlineNow) {
                    "تم حفظ التسجيل وجارٍ التفريغ في الخلفية"
                } else {
                    "تم حفظ التسجيل محلياً وسيُفرّغ تلقائياً عند توفر الإنترنت"
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Offline recording queue save failed", e)
                _snackbarMessage.value = e.localizedMessage ?: "تعذر حفظ التسجيل الصوتي."
            }
        }
    }

    fun transcribePendingLectureNow(lecture: Lecture) {
        if (!NetworkConnectivityObserver.isCurrentlyOnline(appContext)) {
            _snackbarMessage.value = "لا يوجد اتصال بالإنترنت حالياً"
            return
        }
        viewModelScope.launch {
            _aiTaskState.value = AiTaskState.Busy("جارٍ تفريغ المحاضرة «${lecture.title}»...")
            when (val outcome = TranscriptionQueueCoordinator.processSinglePendingLecture(
                context = appContext,
                localId = lecture.id,
                notifyQuietly = true
            )) {
                is TranscriptionProcessOutcome.Completed -> {
                    _aiTaskState.value = AiTaskState.Done("تم تفريغ «${outcome.finalTitle}» ومزامنتها")
                }
                is TranscriptionProcessOutcome.RetryableError -> {
                    _aiTaskState.value = AiTaskState.Error(outcome.message)
                }
                is TranscriptionProcessOutcome.PermanentError -> {
                    _aiTaskState.value = AiTaskState.Error(outcome.message)
                }
            }
        }
    }

    fun toggleRecordedAudio(lecture: Lecture) {
        if (lecture.localAudioPath.isBlank()) {
            _snackbarMessage.value = "لا يوجد ملف صوتي محلي لهذه المحاضرة"
            return
        }
        audioPlayer.stopAndClose()
        recordedPlayer.togglePlay(lecture.id, lecture.title, lecture.localAudioPath)
    }

    fun seekRecordedAudio(positionMs: Long) {
        recordedPlayer.seekTo(positionMs)
    }

    fun skipRecordedAudio(deltaMs: Long) {
        recordedPlayer.skipBy(deltaMs)
    }

    fun cycleRecordedAudioSpeed() {
        recordedPlayer.cycleSpeed()
    }

    fun processPickedAudioUri(uri: Uri, folderId: String, titleHint: String) {
        viewModelScope.launch {
            val onlineNow = NetworkConnectivityObserver.isCurrentlyOnline(appContext)
            if (!onlineNow) {
                try {
                    val (savedFile, mimeType, displayName) = withContext(Dispatchers.IO) {
                        val resolver = appContext.contentResolver
                        val mime = resolver.getType(uri) ?: "audio/mpeg"
                        val name = queryFileName(uri) ?: "محاضرة صوتية"
                        val dir = File(appContext.filesDir, "offline_recordings").apply {
                            if (!exists()) mkdirs()
                        }
                        val dest = File(dir, "imported_${System.currentTimeMillis()}.m4a")
                        resolver.openInputStream(uri)?.use { input ->
                            dest.outputStream().use { output -> input.copyTo(output) }
                        } ?: throw IllegalStateException("تعذر قراءة الملف الصوتي.")
                        Triple(dest, mime, name)
                    }
                    val now = System.currentTimeMillis()
                    val resolvedTitle = titleHint.trim().ifBlank { displayName.substringBeforeLast(".") }
                    val localId = "pending_${UUID.randomUUID().toString().replace("-", "").take(16)}"
                    pendingDao.upsert(
                        PendingLectureEntity(
                            localId = localId,
                            userId = currentUserId,
                            folderId = folderId,
                            title = resolvedTitle,
                            audioFilePath = savedFile.absolutePath,
                            mimeType = mimeType,
                            sourceType = LectureSourceType.AUDIO_FILE.name,
                            durationSeconds = 0L,
                            status = LectureTranscriptionStatus.PENDING_TRANSCRIPTION,
                            createdAtMillis = now,
                            updatedAtMillis = now
                        )
                    )
                    TranscriptionQueueCoordinator.enqueueAutoSync(appContext)
                    _snackbarMessage.value = "تم حفظ الملف الصوتي محلياً وبانتظار الإنترنت للتفريغ"
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    _snackbarMessage.value = e.localizedMessage ?: "تعذر حفظ الملف الصوتي."
                }
                return@launch
            }

            _aiTaskState.value = AiTaskState.Busy("جارٍ قراءة الملف الصوتي وتفريغه...")
            try {
                val (bytes, mimeType, displayName) = withContext(Dispatchers.IO) {
                    val resolver = appContext.contentResolver
                    val mime = resolver.getType(uri) ?: "audio/mpeg"
                    val name = queryFileName(uri) ?: "محاضرة صوتية"
                    val data = resolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: throw IllegalStateException("تعذر فتح الملف الصوتي.")
                    Triple(data, mime, name)
                }
                val effectiveHint = titleHint.ifBlank { displayName.substringBeforeLast(".") }
                val analysis = aiService.transcribeAndSummarizeAudio(bytes, mimeType, effectiveHint)
                saveAnalyzedLecture(
                    folderId = folderId,
                    title = analysis.title,
                    courseName = analysis.courseName,
                    transcript = analysis.transcript,
                    summary = analysis.summary,
                    keyPoints = analysis.keyPoints,
                    sourceType = LectureSourceType.AUDIO_FILE,
                    durationSeconds = 0L
                )
                _aiTaskState.value = AiTaskState.Done("تم تفريغ الملف الصوتي وحفظه")
            } catch (e: TimeoutCancellationException) {
                _aiTaskState.value = AiTaskState.Error("انتهت مهلة تفريغ الملف الصوتي.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Picked audio processing failed", e)
                _aiTaskState.value = AiTaskState.Error(e.localizedMessage ?: "تعذر تحليل الملف الصوتي.")
            }
        }
    }

    fun processLectureText(rawText: String, folderId: String, titleHint: String) {
        viewModelScope.launch {
            _aiTaskState.value = AiTaskState.Busy("جارٍ استيعاب المحاضرة وتوليد الملخص الذكي...")
            try {
                val analysis = aiService.summarizeLectureText(rawText, titleHint)
                saveAnalyzedLecture(
                    folderId = folderId,
                    title = analysis.title,
                    courseName = analysis.courseName,
                    transcript = analysis.transcript,
                    summary = analysis.summary,
                    keyPoints = analysis.keyPoints,
                    sourceType = LectureSourceType.TEXT_NOTE,
                    durationSeconds = 0L
                )
                _aiTaskState.value = AiTaskState.Done("تم تلخيص المحاضرة وحفظها في المجلد")
            } catch (e: TimeoutCancellationException) {
                _aiTaskState.value = AiTaskState.Error("انتهت مهلة التلخيص. حاول مرة أخرى.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Text summarization failed", e)
                _aiTaskState.value = AiTaskState.Error(e.localizedMessage ?: "فشل تلخيص النص.")
            }
        }
    }

    private suspend fun saveAnalyzedLecture(
        folderId: String,
        title: String,
        courseName: String,
        transcript: String,
        summary: String,
        keyPoints: List<String>,
        sourceType: LectureSourceType,
        durationSeconds: Long
    ) {
        val key = unlockedE2eeKey.value
        val prefs = remotePreferencesState.value
        val shouldEncrypt = key != null && prefs?.e2eeEnabled == true
        val storedTranscript = if (shouldEncrypt) CryptoManager.encryptWithKey(transcript, key!!) else transcript
        val storedSummary = if (shouldEncrypt) CryptoManager.encryptWithKey(summary, key!!) else summary
        val storedPoints = if (shouldEncrypt) keyPoints.map { CryptoManager.encryptWithKey(it, key!!) } else keyPoints

        repository.createLecture(
            folderId = folderId,
            title = title,
            courseName = courseName,
            transcript = storedTranscript,
            summary = storedSummary,
            keyPoints = storedPoints,
            sourceType = sourceType,
            durationSeconds = durationSeconds,
            encrypted = shouldEncrypt
        ).getOrThrow()
    }

    fun moveLectureToFolder(lecture: Lecture, newFolderId: String) {
        viewModelScope.launch {
            val key = unlockedE2eeKey.value
            val prefs = remotePreferencesState.value
            val shouldEncrypt = key != null && prefs?.e2eeEnabled == true
            val storedTranscript = if (shouldEncrypt && !CryptoManager.isEncryptedPayload(lecture.transcript)) {
                CryptoManager.encryptWithKey(lecture.transcript, key!!)
            } else lecture.transcript
            val storedSummary = if (shouldEncrypt && !CryptoManager.isEncryptedPayload(lecture.summary)) {
                CryptoManager.encryptWithKey(lecture.summary, key!!)
            } else lecture.summary
            val storedPoints = if (shouldEncrypt) {
                lecture.keyPoints.map {
                    if (CryptoManager.isEncryptedPayload(it)) it else CryptoManager.encryptWithKey(it, key!!)
                }
            } else lecture.keyPoints

            repository.updateLecture(
                lectureId = lecture.id,
                folderId = newFolderId,
                title = lecture.title,
                courseName = lecture.courseName,
                transcript = storedTranscript,
                summary = storedSummary,
                keyPoints = storedPoints,
                encrypted = lecture.encrypted || shouldEncrypt
            ).onSuccess {
                _snackbarMessage.value = "تم نقل المحاضرة إلى المجلد"
            }.onFailure {
                _snackbarMessage.value = it.localizedMessage ?: "تعذر تحديث المجلد"
            }
        }
    }

    fun deleteLecture(lectureId: String) {
        viewModelScope.launch {
            if (recordedPlayer.state.value.activeLectureId == lectureId) {
                recordedPlayer.stopAndClose()
            }
            val pendingEntity = withContext(Dispatchers.IO) {
                pendingDao.getByLocalId(lectureId) ?: pendingDao.getByFirestoreId(lectureId)
            }
            if (pendingEntity != null) {
                withContext(Dispatchers.IO) {
                    runCatching { File(pendingEntity.audioFilePath).delete() }
                    pendingDao.deleteByLocalId(pendingEntity.localId)
                }
                if (lectureId == pendingEntity.localId) {
                    _snackbarMessage.value = "تم حذف التسجيل المحلي"
                    return@launch
                }
            }

            repository.deleteLecture(lectureId)
                .onSuccess { _snackbarMessage.value = "تم حذف المحاضرة" }
                .onFailure { _snackbarMessage.value = it.localizedMessage ?: "تعذر حذف المحاضرة" }
        }
    }

    fun linkAndCompareLectureWithPdf(lecture: Lecture, pdf: CurriculumPdf) {
        if (lecture.transcriptionStatus != LectureTranscriptionStatus.COMPLETED) {
            _snackbarMessage.value = "انتظر اكتمال تفريغ المحاضرة قبل مقارنتها بالمنهج"
            return
        }
        val current = _itemAssistStates.value[lecture.id] ?: StudyAssistState()
        if (current.isComparingPdf) return

        _itemAssistStates.value = _itemAssistStates.value + (
            lecture.id to current.copy(isComparingPdf = true, comparisonError = null)
        )
        viewModelScope.launch {
            try {
                val pdfBytes = withContext(Dispatchers.IO) {
                    localVault.readDecryptedBytes(pdf.localCacheKey)
                }
                val notes = aiService.compareLectureWithPdf(
                    lectureTitle = lecture.title,
                    transcript = lecture.transcript,
                    lectureSummary = lecture.summary,
                    pdfTitle = pdf.title,
                    pdfBytes = pdfBytes,
                    pdfSummary = pdf.summary
                )
                val key = unlockedE2eeKey.value
                val shouldEncrypt = lecture.encrypted && key != null
                val storedNotes = if (shouldEncrypt) {
                    notes.map { CryptoManager.encryptWithKey(it, key!!) }
                } else {
                    notes
                }
                repository.updateLecturePdfComparison(
                    lectureId = lecture.id,
                    linkedPdfId = pdf.id,
                    linkedPdfTitle = pdf.title,
                    extraCurricularNotes = storedNotes
                ).onFailure { err ->
                    val latest = _itemAssistStates.value[lecture.id] ?: StudyAssistState()
                    _itemAssistStates.value = _itemAssistStates.value + (
                        lecture.id to latest.copy(
                            isComparingPdf = false,
                            comparisonError = err.localizedMessage ?: "تعذر حفظ المقارنة"
                        )
                    )
                    return@launch
                }
                val latest = _itemAssistStates.value[lecture.id] ?: StudyAssistState()
                _itemAssistStates.value = _itemAssistStates.value + (
                    lecture.id to latest.copy(isComparingPdf = false, comparisonError = null)
                )
                _snackbarMessage.value = "تم ربط المحاضرة ومقارنتها بالمنهج"
            } catch (e: TimeoutCancellationException) {
                val latest = _itemAssistStates.value[lecture.id] ?: StudyAssistState()
                _itemAssistStates.value = _itemAssistStates.value + (
                    lecture.id to latest.copy(
                        isComparingPdf = false,
                        comparisonError = "انتهت مهلة المقارنة بالمنهج."
                    )
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Lecture vs PDF comparison failed", e)
                val latest = _itemAssistStates.value[lecture.id] ?: StudyAssistState()
                _itemAssistStates.value = _itemAssistStates.value + (
                    lecture.id to latest.copy(
                        isComparingPdf = false,
                        comparisonError = e.localizedMessage ?: "تعذر مقارنة المحاضرة بالمنهج."
                    )
                )
            }
        }
    }

    fun askLectureQuestion(lecture: Lecture, question: String) {
        val cleanQuestion = question.trim()
        if (cleanQuestion.isEmpty() || _isChatStreaming.value) return
        val existingHistory = _lectureChatMessages.value[lecture.id].orEmpty()
        val userMsg = ChatMessage(UUID.randomUUID().toString(), true, cleanQuestion)
        val aiMsgId = UUID.randomUUID().toString()
        _lectureChatMessages.value = _lectureChatMessages.value + (
            lecture.id to (existingHistory + userMsg + ChatMessage(aiMsgId, false, "..."))
            )
        _isChatStreaming.value = true

        viewModelScope.launch {
            try {
                aiService.askAboutLectureStream(
                    lectureTitle = lecture.title,
                    transcript = lecture.transcript,
                    summary = lecture.summary,
                    history = existingHistory,
                    question = cleanQuestion,
                    socraticMode = _socraticMode.value
                ).collect { partial ->
                    updateChatBubble(_lectureChatMessages, lecture.id, aiMsgId, partial)
                }
            } catch (e: TimeoutCancellationException) {
                updateChatBubble(_lectureChatMessages, lecture.id, aiMsgId, "انتهت مهلة الاتصال بالذكاء الاصطناعي. حاول مرة أخرى.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Lecture Q&A failed", e)
                updateChatBubble(_lectureChatMessages, lecture.id, aiMsgId, "تعذر الحصول على إجابة: ${e.localizedMessage ?: "خطأ غير متوقع"}")
            } finally {
                _isChatStreaming.value = false
            }
        }
    }

    fun generateFlashcardsForLecture(lecture: Lecture) {
        val current = _lectureReviewStates.value[lecture.id] ?: LectureReviewState()
        if (current.isGenerating) return
        _lectureReviewStates.value = _lectureReviewStates.value + (
            lecture.id to current.copy(isGenerating = true, error = null)
        )
        viewModelScope.launch {
            try {
                val cards = aiService.generateLectureFlashcards(
                    lectureTitle = lecture.title,
                    summary = lecture.summary,
                    transcript = lecture.transcript
                )
                val updated = _lectureReviewStates.value[lecture.id] ?: LectureReviewState()
                _lectureReviewStates.value = _lectureReviewStates.value + (
                    lecture.id to updated.copy(flashcards = cards, isGenerating = false, error = null)
                )
            } catch (e: TimeoutCancellationException) {
                val updated = _lectureReviewStates.value[lecture.id] ?: LectureReviewState()
                _lectureReviewStates.value = _lectureReviewStates.value + (
                    lecture.id to updated.copy(isGenerating = false, error = "انتهت مهلة التوليد")
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val updated = _lectureReviewStates.value[lecture.id] ?: LectureReviewState()
                _lectureReviewStates.value = _lectureReviewStates.value + (
                    lecture.id to updated.copy(
                        isGenerating = false,
                        error = e.localizedMessage ?: "تعذر توليد البطاقات"
                    )
                )
            }
        }
    }

    fun generateQuizForLecture(lecture: Lecture) {
        val current = _lectureReviewStates.value[lecture.id] ?: LectureReviewState()
        if (current.isGenerating) return
        _lectureReviewStates.value = _lectureReviewStates.value + (
            lecture.id to current.copy(isGenerating = true, error = null)
        )
        viewModelScope.launch {
            try {
                val questions = aiService.generateLectureQuiz(
                    lectureTitle = lecture.title,
                    summary = lecture.summary,
                    transcript = lecture.transcript
                )
                val updated = _lectureReviewStates.value[lecture.id] ?: LectureReviewState()
                _lectureReviewStates.value = _lectureReviewStates.value + (
                    lecture.id to updated.copy(quizQuestions = questions, isGenerating = false, error = null)
                )
            } catch (e: TimeoutCancellationException) {
                val updated = _lectureReviewStates.value[lecture.id] ?: LectureReviewState()
                _lectureReviewStates.value = _lectureReviewStates.value + (
                    lecture.id to updated.copy(isGenerating = false, error = "انتهت مهلة التوليد")
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val updated = _lectureReviewStates.value[lecture.id] ?: LectureReviewState()
                _lectureReviewStates.value = _lectureReviewStates.value + (
                    lecture.id to updated.copy(
                        isGenerating = false,
                        error = e.localizedMessage ?: "تعذر توليد الاختبار"
                    )
                )
            }
        }
    }

    fun generateFlashcardsForPdf(pdf: CurriculumPdf) {
        val current = _pdfReviewStates.value[pdf.id] ?: LectureReviewState()
        if (current.isGenerating) return
        _pdfReviewStates.value = _pdfReviewStates.value + (
            pdf.id to current.copy(isGenerating = true, error = null)
        )
        viewModelScope.launch {
            try {
                val pdfBytes = withContext(Dispatchers.IO) {
                    localVault.readDecryptedBytes(pdf.localCacheKey)
                }
                val cards = aiService.generateLectureFlashcards(
                    lectureTitle = pdf.title,
                    summary = pdf.summary,
                    transcript = "",
                    pdfBytes = pdfBytes
                )
                val updated = _pdfReviewStates.value[pdf.id] ?: LectureReviewState()
                _pdfReviewStates.value = _pdfReviewStates.value + (
                    pdf.id to updated.copy(flashcards = cards, isGenerating = false, error = null)
                )
            } catch (e: TimeoutCancellationException) {
                val updated = _pdfReviewStates.value[pdf.id] ?: LectureReviewState()
                _pdfReviewStates.value = _pdfReviewStates.value + (
                    pdf.id to updated.copy(isGenerating = false, error = "انتهت مهلة التوليد")
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val updated = _pdfReviewStates.value[pdf.id] ?: LectureReviewState()
                _pdfReviewStates.value = _pdfReviewStates.value + (
                    pdf.id to updated.copy(
                        isGenerating = false,
                        error = e.localizedMessage ?: "تعذر توليد البطاقات"
                    )
                )
            }
        }
    }

    fun generateQuizForPdf(pdf: CurriculumPdf) {
        val current = _pdfReviewStates.value[pdf.id] ?: LectureReviewState()
        if (current.isGenerating) return
        _pdfReviewStates.value = _pdfReviewStates.value + (
            pdf.id to current.copy(isGenerating = true, error = null)
        )
        viewModelScope.launch {
            try {
                val pdfBytes = withContext(Dispatchers.IO) {
                    localVault.readDecryptedBytes(pdf.localCacheKey)
                }
                val questions = aiService.generateLectureQuiz(
                    lectureTitle = pdf.title,
                    summary = pdf.summary,
                    transcript = "",
                    pdfBytes = pdfBytes
                )
                val updated = _pdfReviewStates.value[pdf.id] ?: LectureReviewState()
                _pdfReviewStates.value = _pdfReviewStates.value + (
                    pdf.id to updated.copy(quizQuestions = questions, isGenerating = false, error = null)
                )
            } catch (e: TimeoutCancellationException) {
                val updated = _pdfReviewStates.value[pdf.id] ?: LectureReviewState()
                _pdfReviewStates.value = _pdfReviewStates.value + (
                    pdf.id to updated.copy(isGenerating = false, error = "انتهت مهلة التوليد")
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val updated = _pdfReviewStates.value[pdf.id] ?: LectureReviewState()
                _pdfReviewStates.value = _pdfReviewStates.value + (
                    pdf.id to updated.copy(
                        isGenerating = false,
                        error = e.localizedMessage ?: "تعذر توليد الاختبار"
                    )
                )
            }
        }
    }

    // --- CURRICULUM PDFs & PDF Q&A ---

    fun importCurriculumPdf(uri: Uri, folderId: String) {
        viewModelScope.launch {
            _aiTaskState.value = AiTaskState.Busy("جارٍ تحليل ملف PDF...")
            try {
                val fileName = withContext(Dispatchers.IO) { queryFileName(uri) ?: "منهج_دراسي.pdf" }
                val bytes = withContext(Dispatchers.IO) {
                    appContext.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: throw IllegalStateException("تعذر قراءة ملف PDF.")
                }
                val pageCount = withContext(Dispatchers.IO) { countPdfPages(uri) }
                val cacheKey = "pdf_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(8)}"
                localVault.saveEncryptedBytes(cacheKey, bytes).getOrThrow()

                val analysis = aiService.analyzeCurriculumPdf(bytes, fileName)
                val fullSummary = buildString {
                    append(analysis.summary)
                    if (analysis.keyTopics.isNotEmpty()) {
                        append("\n\nأبرز الموضوعات:\n")
                        analysis.keyTopics.forEach { append("• $it\n") }
                    }
                }
                repository.createPdf(
                    folderId = folderId,
                    title = analysis.title,
                    fileName = fileName,
                    summary = fullSummary,
                    pageCount = pageCount,
                    sizeBytes = bytes.size.toLong(),
                    localCacheKey = cacheKey
                ).getOrThrow()
                _aiTaskState.value = AiTaskState.Done("تم حفظ المنهج")
            } catch (e: TimeoutCancellationException) {
                _aiTaskState.value = AiTaskState.Error("انتهت مهلة تحليل ملف PDF.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "PDF import failed", e)
                _aiTaskState.value = AiTaskState.Error(e.localizedMessage ?: "فشل رفع وتحليل ملف PDF.")
            }
        }
    }

    fun askPdfQuestion(pdf: CurriculumPdf, question: String) {
        val cleanQuestion = question.trim()
        if (cleanQuestion.isEmpty() || _isChatStreaming.value) return
        val existingHistory = _pdfChatMessages.value[pdf.id].orEmpty()
        val userMsg = ChatMessage(UUID.randomUUID().toString(), true, cleanQuestion)
        val aiMsgId = UUID.randomUUID().toString()
        _pdfChatMessages.value = _pdfChatMessages.value + (
            pdf.id to (existingHistory + userMsg + ChatMessage(aiMsgId, false, "..."))
            )
        _isChatStreaming.value = true

        viewModelScope.launch {
            try {
                val pdfBytes = localVault.readDecryptedBytes(pdf.localCacheKey)
                aiService.askAboutPdfStream(
                    pdfTitle = pdf.title,
                    pdfBytes = pdfBytes,
                    fallbackSummary = pdf.summary,
                    history = existingHistory,
                    question = cleanQuestion,
                    socraticMode = _socraticMode.value
                ).collect { partial ->
                    updateChatBubble(_pdfChatMessages, pdf.id, aiMsgId, partial)
                }
            } catch (e: TimeoutCancellationException) {
                updateChatBubble(_pdfChatMessages, pdf.id, aiMsgId, "انتهت مهلة تحليل المنهج. حاول بسؤال أكثر تحديداً.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "PDF Q&A failed", e)
                updateChatBubble(_pdfChatMessages, pdf.id, aiMsgId, "تعذر الإجابة: ${e.localizedMessage ?: "خطأ غير متوقع"}")
            } finally {
                _isChatStreaming.value = false
            }
        }
    }

    fun deletePdf(pdf: CurriculumPdf) {
        viewModelScope.launch {
            localVault.deleteFile(pdf.localCacheKey)
            repository.deletePdf(pdf.id)
                .onSuccess { _snackbarMessage.value = "تم حذف ملف المنهج" }
                .onFailure { _snackbarMessage.value = it.localizedMessage ?: "تعذر حذف الملف" }
        }
    }

    fun isPdfAvailableLocally(pdf: CurriculumPdf): Boolean = localVault.exists(pdf.localCacheKey)

    suspend fun renderPdfPageBitmap(pdf: CurriculumPdf, pageNumberOneBased: Int): Bitmap? =
        withContext(Dispatchers.IO) {
            val bytes = localVault.readDecryptedBytes(pdf.localCacheKey) ?: return@withContext null
            val tempFile = File(appContext.cacheDir, "preview_${pdf.id}_${System.currentTimeMillis()}.pdf")
            try {
                tempFile.writeBytes(bytes)
                ParcelFileDescriptor.open(tempFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                    PdfRenderer(pfd).use { renderer ->
                        if (renderer.pageCount <= 0) return@withContext null
                        val pageIdx = (pageNumberOneBased - 1).coerceIn(0, renderer.pageCount - 1)
                        renderer.openPage(pageIdx).use { page ->
                            val targetW = 1080
                            val targetH = ((targetW.toFloat() / page.width.coerceAtLeast(1)) * page.height)
                                .toInt()
                                .coerceAtLeast(1)
                            val bitmap = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
                            Canvas(bitmap).drawColor(AndroidColor.WHITE)
                            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            bitmap
                        }
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Failed to render PDF page $pageNumberOneBased", e)
                null
            } finally {
                tempFile.delete()
            }
        }

    // --- STUDY PLANNER & REMINDERS ---

    fun generateAiStudyPlan(timetableText: String, examGoal: String) {
        if (timetableText.isBlank()) return
        viewModelScope.launch {
            _aiTaskState.value = AiTaskState.Busy("جارٍ تنظيم جدول المذاكرة الذكي من جدول محاضراتك...")
            try {
                val slots = aiService.generateStudySchedule(timetableText, examGoal)
                slots.forEach { slot ->
                    val res = repository.createStudySession(
                        title = slot.title,
                        courseName = slot.courseName,
                        dayOfWeek = slot.dayOfWeek,
                        startTime = slot.startTime,
                        endTime = slot.endTime,
                        sessionType = slot.sessionType,
                        reminderEnabled = true,
                        notes = slot.notes
                    )
                    res.onSuccess { newId ->
                        StudyReminderScheduler.scheduleSessionReminder(
                            appContext,
                            StudySession(
                                id = newId,
                                title = slot.title,
                                courseName = slot.courseName,
                                dayOfWeek = slot.dayOfWeek,
                                startTime = slot.startTime,
                                endTime = slot.endTime,
                                reminderEnabled = true,
                                completed = false
                            )
                        )
                    }
                }
                _aiTaskState.value = AiTaskState.Done("تمت إضافة ${slots.size} جلسات وتفعيل التنبيهات")
            } catch (e: TimeoutCancellationException) {
                _aiTaskState.value = AiTaskState.Error("انتهت مهلة توليد الجدول.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Schedule generation failed", e)
                _aiTaskState.value = AiTaskState.Error(e.localizedMessage ?: "تعذر تنظيم جدول المذاكرة.")
            }
        }
    }

    fun importTimetableFromMedia(uri: Uri, examGoal: String = "") {
        if (_isImportingTimetable.value) return
        _isImportingTimetable.value = true
        _aiTaskState.value = AiTaskState.Busy("جارٍ قراءة الجدول واستخراج المحاضرات والمواعيد...")
        viewModelScope.launch {
            try {
                val (bytes, mimeType) = withContext(Dispatchers.IO) {
                    val resolver = appContext.contentResolver
                    val mime = resolver.getType(uri) ?: "application/pdf"
                    val data = resolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: throw IllegalStateException("تعذر قراءة الملف المحدد.")
                    data to mime
                }
                val slots = aiService.extractStudyScheduleFromAttachment(
                    textInput = "",
                    attachmentBytes = bytes,
                    mimeType = mimeType,
                    examGoal = examGoal
                )
                if (slots.isEmpty()) {
                    _aiTaskState.value = AiTaskState.Error("لم يتم العثور على مواعيد واضحة داخل الملف.")
                } else {
                    _pendingImportedSlots.value = slots
                    _aiTaskState.value = AiTaskState.Idle
                }
            } catch (e: TimeoutCancellationException) {
                _aiTaskState.value = AiTaskState.Error("انتهت مهلة تحليل ملف الجدول.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Timetable import failed", e)
                _aiTaskState.value = AiTaskState.Error(e.localizedMessage ?: "تعذر قراءة الجدول الدراسي.")
            } finally {
                _isImportingTimetable.value = false
            }
        }
    }

    fun dismissPendingImportedSlots() {
        _pendingImportedSlots.value = null
    }

    fun commitImportedTimetable(slots: List<GeneratedStudySlot>) {
        if (slots.isEmpty()) {
            _pendingImportedSlots.value = null
            return
        }
        _pendingImportedSlots.value = null
        viewModelScope.launch {
            _aiTaskState.value = AiTaskState.Busy("جارٍ حفظ ${slots.size} موعداً في جدولك الدراسي...")
            var savedCount = 0
            slots.forEach { slot ->
                val formattedNotes = formatSessionNotes(slot.room, slot.lecturer, slot.notes)
                repository.createStudySession(
                    title = slot.title,
                    courseName = slot.courseName,
                    dayOfWeek = slot.dayOfWeek,
                    startTime = slot.startTime,
                    endTime = slot.endTime,
                    sessionType = slot.sessionType,
                    reminderEnabled = true,
                    notes = formattedNotes
                ).onSuccess { newId ->
                    savedCount++
                    StudyReminderScheduler.scheduleSessionReminder(
                        appContext,
                        StudySession(
                            id = newId,
                            title = slot.title,
                            courseName = slot.courseName,
                            dayOfWeek = slot.dayOfWeek,
                            startTime = slot.startTime,
                            endTime = slot.endTime,
                            reminderEnabled = true,
                            completed = false,
                            notes = formattedNotes
                        )
                    )
                }
            }
            _aiTaskState.value = AiTaskState.Done("تم حفظ $savedCount موعداً في جدولك وتفعيل التنبيهات")
        }
    }

    fun addManualStudySession(
        title: String,
        courseName: String,
        dayOfWeek: Long,
        startTime: String,
        endTime: String,
        sessionType: SessionType,
        reminderEnabled: Boolean,
        notes: String
    ) {
        viewModelScope.launch {
            repository.createStudySession(
                title = title,
                courseName = courseName,
                dayOfWeek = dayOfWeek,
                startTime = startTime,
                endTime = endTime,
                sessionType = sessionType,
                reminderEnabled = reminderEnabled,
                notes = notes
            ).onSuccess { newId ->
                if (reminderEnabled) {
                    StudyReminderScheduler.scheduleSessionReminder(
                        appContext,
                        StudySession(
                            id = newId,
                            title = title,
                            courseName = courseName,
                            dayOfWeek = dayOfWeek,
                            startTime = startTime,
                            endTime = endTime,
                            reminderEnabled = true,
                            completed = false,
                            notes = notes
                        )
                    )
                }
                _snackbarMessage.value = "تمت إضافة الجلسة لجدولك"
            }.onFailure {
                _snackbarMessage.value = it.localizedMessage ?: "تعذر حفظ الجلسة"
            }
        }
    }

    fun editStudySession(
        session: StudySession,
        title: String,
        courseName: String,
        dayOfWeek: Long,
        startTime: String,
        endTime: String,
        sessionType: SessionType,
        reminderEnabled: Boolean,
        notes: String
    ) {
        viewModelScope.launch {
            repository.updateStudySession(
                sessionId = session.id,
                title = title,
                courseName = courseName,
                dayOfWeek = dayOfWeek,
                startTime = startTime,
                endTime = endTime,
                sessionType = sessionType,
                reminderEnabled = reminderEnabled,
                notes = notes
            ).onSuccess {
                StudyReminderScheduler.scheduleSessionReminder(
                    appContext,
                    session.copy(
                        title = title,
                        courseName = courseName,
                        dayOfWeek = dayOfWeek,
                        startTime = startTime,
                        endTime = endTime,
                        sessionType = sessionType.name,
                        reminderEnabled = reminderEnabled,
                        notes = notes
                    )
                )
                _snackbarMessage.value = "تم تحديث الموعد"
            }.onFailure {
                _snackbarMessage.value = it.localizedMessage ?: "تعذر تحديث الموعد"
            }
        }
    }

    fun toggleSessionCompleted(session: StudySession) {
        viewModelScope.launch {
            val nextCompleted = !session.completed
            repository.updateStudySessionState(session.id, nextCompleted, session.reminderEnabled)
                .onSuccess {
                    StudyReminderScheduler.scheduleSessionReminder(
                        appContext,
                        session.copy(completed = nextCompleted)
                    )
                }
        }
    }

    fun toggleSessionReminder(session: StudySession) {
        viewModelScope.launch {
            val nextReminder = !session.reminderEnabled
            repository.updateStudySessionState(session.id, session.completed, nextReminder)
                .onSuccess {
                    StudyReminderScheduler.scheduleSessionReminder(
                        appContext,
                        session.copy(reminderEnabled = nextReminder)
                    )
                }
        }
    }

    fun deleteStudySession(sessionId: String) {
        viewModelScope.launch {
            StudyReminderScheduler.cancelSessionReminder(appContext, sessionId)
            repository.deleteStudySession(sessionId)
        }
    }

    // --- INTEGRATED AI ASSISTANT CHAT WITH FUNCTION CALLING ---

    fun sendAssistantMessage(text: String, attachmentUri: Uri? = null) {
        val cleanText = text.trim()
        if ((cleanText.isEmpty() && attachmentUri == null) || _isAssistantBusy.value) return

        val historySnapshot = _assistantMessages.value
        _isAssistantBusy.value = true

        viewModelScope.launch {
            var attachmentBytes: ByteArray? = null
            var attachmentMimeType: String? = null
            var attachmentName: String? = null

            try {
                if (attachmentUri != null) {
                    val loaded = withContext(Dispatchers.IO) {
                        val resolver = appContext.contentResolver
                        val mime = resolver.getType(attachmentUri) ?: "application/octet-stream"
                        val name = queryFileName(attachmentUri) ?: if (mime.contains("pdf")) "مستند.pdf" else "صورة"
                        val bytes = resolver.openInputStream(attachmentUri)?.use { it.readBytes() }
                            ?: throw IllegalStateException("تعذر قراءة الملف المرفق.")
                        Triple(bytes, mime, name)
                    }
                    attachmentBytes = loaded.first
                    attachmentMimeType = loaded.second
                    attachmentName = loaded.third
                }

                val userBubble = AssistantChatMessage(
                    id = UUID.randomUUID().toString(),
                    isFromUser = true,
                    text = cleanText.ifBlank { "حلّل المرفق وساعدني فيه" },
                    attachmentLabel = attachmentName
                )
                val thinkingId = UUID.randomUUID().toString()
                _assistantMessages.value = historySnapshot + userBubble + AssistantChatMessage(
                    id = thinkingId,
                    isFromUser = false,
                    text = "..."
                )

                val reply = aiService.chatWithAssistantTools(
                    history = historySnapshot,
                    userText = cleanText,
                    attachmentBytes = attachmentBytes,
                    attachmentMimeType = attachmentMimeType,
                    attachmentName = attachmentName,
                    socraticMode = _socraticMode.value,
                    onExecuteTool = { toolName, args ->
                        executeAssistantTool(
                            toolName = toolName,
                            args = args,
                            attachmentUri = attachmentUri,
                            attachmentBytes = attachmentBytes,
                            attachmentMimeType = attachmentMimeType,
                            attachmentName = attachmentName
                        )
                    }
                )

                _assistantMessages.value = _assistantMessages.value.map { msg ->
                    if (msg.id == thinkingId) {
                        msg.copy(text = reply.text, actions = reply.actions)
                    } else {
                        msg
                    }
                }
            } catch (e: TimeoutCancellationException) {
                replaceLastAssistantThinking("انتهت مهلة الاتصال بالمساعد الذكي. حاول مرة أخرى.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Assistant chat failed", e)
                replaceLastAssistantThinking("تعذر تنفيذ الطلب: ${e.localizedMessage ?: "خطأ غير متوقع"}")
            } finally {
                _isAssistantBusy.value = false
            }
        }
    }

    fun clearAssistantChat() {
        if (!_isAssistantBusy.value) {
            _assistantMessages.value = emptyList()
        }
    }

    private fun replaceLastAssistantThinking(errorText: String) {
        val current = _assistantMessages.value
        val last = current.lastOrNull()
        if (last != null && !last.isFromUser && last.text == "...") {
            _assistantMessages.value = current.dropLast(1) + last.copy(text = errorText)
        } else {
            _assistantMessages.value = current + AssistantChatMessage(
                id = UUID.randomUUID().toString(),
                isFromUser = false,
                text = errorText
            )
        }
    }

    private suspend fun executeAssistantTool(
        toolName: String,
        args: JSONObject,
        attachmentUri: Uri?,
        attachmentBytes: ByteArray?,
        attachmentMimeType: String?,
        attachmentName: String?
    ): ToolExecutionResult {
        return when (toolName) {
            AssistantToolsConfig.TOOL_SAVE_TIMETABLE -> {
                val arr = args.optJSONArray("sessions") ?: JSONArray()
                var saved = 0
                val savedTitles = mutableListOf<String>()
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i) ?: continue
                    val title = item.optString("title").trim()
                        .ifBlank { item.optString("courseName").trim() }
                    if (title.isEmpty()) continue
                    val courseName = item.optString("courseName").trim().ifBlank { title }
                    val dayOfWeek = item.optLong("dayOfWeek", 6L).coerceIn(1L, 7L)
                    val startTime = item.optString("startTime").trim().ifBlank { "09:00" }
                    val endTime = item.optString("endTime").trim().ifBlank { "10:30" }
                    val room = item.optString("room").trim()
                    val lecturer = item.optString("lecturer").trim()
                    val notes = formatSessionNotes(room, lecturer, item.optString("notes").trim())
                    val type = SessionType.fromRaw(item.optString("sessionType", SessionType.LECTURE.name))
                    repository.createStudySession(
                        title = title,
                        courseName = courseName,
                        dayOfWeek = dayOfWeek,
                        startTime = startTime,
                        endTime = endTime,
                        sessionType = type,
                        reminderEnabled = true,
                        notes = notes
                    ).onSuccess { newId ->
                        saved++
                        savedTitles.add(title)
                        StudyReminderScheduler.scheduleSessionReminder(
                            appContext,
                            StudySession(
                                id = newId,
                                title = title,
                                courseName = courseName,
                                dayOfWeek = dayOfWeek,
                                startTime = startTime,
                                endTime = endTime,
                                sessionType = type.name,
                                reminderEnabled = true,
                                completed = false,
                                notes = notes
                            )
                        )
                    }
                }
                val summary = if (saved > 0) {
                    "تمت إضافة $saved مواعيد إلى الجدول الدراسي (${savedTitles.take(3).joinToString("، ")})"
                } else {
                    "لم يتم العثور على مواعيد صالحة للحفظ."
                }
                ToolExecutionResult(
                    responseJson = buildJsonObject {
                        put("status", if (saved > 0) "ok" else "empty")
                        put("savedCount", saved)
                        put("message", summary)
                    },
                    action = if (saved > 0) AssistantAction(AssistantActionType.STUDY_PLANNER, summary) else null
                )
            }

            AssistantToolsConfig.TOOL_CREATE_STUDY_TASK -> {
                val title = args.optString("title").trim().ifBlank { "جلسة مذاكرة" }
                val courseName = args.optString("courseName").trim().ifBlank { title }
                val dayOfWeek = args.optLong("dayOfWeek", 6L).coerceIn(1L, 7L)
                val startTime = args.optString("startTime").trim().ifBlank { "18:00" }
                val endTime = args.optString("endTime").trim().ifBlank { "19:30" }
                val room = args.optString("room").trim()
                val lecturer = args.optString("lecturer").trim()
                val notes = formatSessionNotes(room, lecturer, args.optString("notes").trim())
                val type = SessionType.fromRaw(args.optString("sessionType", SessionType.STUDY.name))
                val res = repository.createStudySession(
                    title = title,
                    courseName = courseName,
                    dayOfWeek = dayOfWeek,
                    startTime = startTime,
                    endTime = endTime,
                    sessionType = type,
                    reminderEnabled = true,
                    notes = notes
                )
                val newId = res.getOrNull()
                if (newId != null) {
                    StudyReminderScheduler.scheduleSessionReminder(
                        appContext,
                        StudySession(
                            id = newId,
                            title = title,
                            courseName = courseName,
                            dayOfWeek = dayOfWeek,
                            startTime = startTime,
                            endTime = endTime,
                            sessionType = type.name,
                            reminderEnabled = true,
                            completed = false,
                            notes = notes
                        )
                    )
                }
                val summary = "تمت إضافة «$title» إلى الجدول الدراسي"
                ToolExecutionResult(
                    responseJson = buildJsonObject {
                        put("status", if (newId != null) "ok" else "error")
                        put("message", summary)
                    },
                    action = if (newId != null) AssistantAction(AssistantActionType.STUDY_PLANNER, summary) else null
                )
            }

            AssistantToolsConfig.TOOL_ADD_NEWS_SOURCE -> {
                val institutionName = args.optString("institutionName").trim()
                val feedUrl = args.optString("feedUrl").trim().ifBlank { institutionName }
                val kwArr = args.optJSONArray("alertKeywords") ?: JSONArray()
                val keywords = (0 until kwArr.length()).mapNotNull { i ->
                    kwArr.optString(i).trim().takeIf { it.isNotEmpty() }
                }
                if (institutionName.isBlank()) {
                    return ToolExecutionResult(
                        responseJson = buildJsonObject {
                            put("status", "error")
                            put("message", "اسم الجامعة أو المصدر مطلوب")
                        }
                    )
                }
                val sourceId = repository.createNewsSource(
                    institutionName = institutionName,
                    feedUrl = feedUrl,
                    alertKeywords = keywords,
                    alertsEnabled = true
                ).getOrElse { err ->
                    return ToolExecutionResult(
                        responseJson = buildJsonObject {
                            put("status", "error")
                            put("message", err.localizedMessage ?: "تعذر حفظ المصدر")
                        }
                    )
                }
                val source = NewsSource(
                    id = sourceId,
                    userId = currentUserId,
                    institutionName = institutionName,
                    feedUrl = feedUrl,
                    alertKeywords = keywords,
                    alertsEnabled = true
                )
                val fetchedCount = runCatching { fetchNewsForSourceInternal(source) }.getOrDefault(0)
                val summary = if (fetchedCount > 0) {
                    "تم ربط أخبار $institutionName وجلب $fetchedCount خبر جديد"
                } else {
                    "تمت إضافة $institutionName إلى مصادر الأخبار"
                }
                ToolExecutionResult(
                    responseJson = buildJsonObject {
                        put("status", "ok")
                        put("articlesCount", fetchedCount)
                        put("message", summary)
                    },
                    action = AssistantAction(AssistantActionType.CAMPUS_NEWS, summary)
                )
            }

            AssistantToolsConfig.TOOL_SAVE_LECTURE -> {
                val title = args.optString("title").trim().ifBlank { "محاضرة محفوظة" }
                val courseName = args.optString("courseName").trim().ifBlank { "مادة عامة" }
                val summaryText = args.optString("summary").trim()
                val transcript = args.optString("transcript").trim().ifBlank { summaryText }
                val kpArr = args.optJSONArray("keyPoints") ?: JSONArray()
                val keyPoints = (0 until kpArr.length()).mapNotNull { i ->
                    kpArr.optString(i).trim().takeIf { it.isNotEmpty() }
                }
                saveAnalyzedLecture(
                    folderId = "",
                    title = title,
                    courseName = courseName,
                    transcript = transcript,
                    summary = summaryText.ifBlank { transcript.take(600) },
                    keyPoints = keyPoints,
                    sourceType = LectureSourceType.TEXT_NOTE,
                    durationSeconds = 0L
                )
                val summary = "تم حفظ محاضرة «$title» في المحاضرات"
                ToolExecutionResult(
                    responseJson = buildJsonObject {
                        put("status", "ok")
                        put("message", summary)
                    },
                    action = AssistantAction(AssistantActionType.LECTURES, summary)
                )
            }

            AssistantToolsConfig.TOOL_SAVE_PDF -> {
                if (attachmentBytes == null || attachmentMimeType?.contains("pdf", ignoreCase = true) != true) {
                    return ToolExecutionResult(
                        responseJson = buildJsonObject {
                            put("status", "error")
                            put("message", "لا يوجد ملف PDF مرفق لحفظه في المكتبة.")
                        }
                    )
                }
                val fileName = attachmentName ?: "منهج_دراسي.pdf"
                val title = args.optString("title").trim().ifBlank { fileName.removeSuffix(".pdf") }
                val summaryText = args.optString("summary").trim()
                    .ifBlank { "ملف منهج محفوظ من المساعد الذكي ($fileName)" }
                val pageCount = if (attachmentUri != null) {
                    withContext(Dispatchers.IO) { countPdfPages(attachmentUri) }
                } else {
                    0L
                }
                val cacheKey = "pdf_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(8)}"
                localVault.saveEncryptedBytes(cacheKey, attachmentBytes).getOrThrow()
                repository.createPdf(
                    folderId = "",
                    title = title,
                    fileName = fileName,
                    summary = summaryText,
                    pageCount = pageCount,
                    sizeBytes = attachmentBytes.size.toLong(),
                    localCacheKey = cacheKey
                ).getOrThrow()
                val summary = "تم حفظ المنهج «$title» في مكتبة المناهج"
                ToolExecutionResult(
                    responseJson = buildJsonObject {
                        put("status", "ok")
                        put("message", summary)
                    },
                    action = AssistantAction(AssistantActionType.PDFS, summary)
                )
            }

            else -> ToolExecutionResult(
                responseJson = buildJsonObject {
                    put("status", "error")
                    put("message", "أداة غير معروفة: $toolName")
                }
            )
        }
    }

    // --- UNIVERSITY NEWS ---

    fun addAndFetchNewsSource(institutionName: String, feedUrl: String, keywordsCsv: String) {
        viewModelScope.launch {
            _aiTaskState.value = AiTaskState.Busy("جارٍ إضافة المصدر وجلب آخر الأخبار...")
            try {
                val keywords = keywordsCsv.split(",", "،").map { it.trim() }.filter { it.isNotEmpty() }
                val sourceId = repository.createNewsSource(
                    institutionName = institutionName,
                    feedUrl = feedUrl,
                    alertKeywords = keywords,
                    alertsEnabled = true
                ).getOrThrow()
                val source = NewsSource(
                    id = sourceId,
                    userId = currentUserId,
                    institutionName = institutionName,
                    feedUrl = feedUrl,
                    alertKeywords = keywords,
                    alertsEnabled = true
                )
                fetchNewsForSourceInternal(source)
                _aiTaskState.value = AiTaskState.Done("تم ربط أخبار $institutionName بنجاح")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Add/fetch news failed", e)
                _aiTaskState.value = AiTaskState.Error(e.localizedMessage ?: "تعذر جلب أخبار المؤسسة.")
            }
        }
    }

    fun refreshNewsSource(source: NewsSource) {
        viewModelScope.launch {
            _aiTaskState.value = AiTaskState.Busy("جارٍ تحديث أخبار ${source.institutionName}...")
            try {
                fetchNewsForSourceInternal(source)
                _aiTaskState.value = AiTaskState.Done("تم تحديث أخبار ${source.institutionName}")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Refresh news failed", e)
                _aiTaskState.value = AiTaskState.Error(e.localizedMessage ?: "فشل تحديث الأخبار.")
            }
        }
    }

    private suspend fun fetchNewsForSourceInternal(source: NewsSource): Int {
        val rawItems = newsFetcher.fetchFromUrl(
            rawUrl = source.feedUrl,
            fallbackQuery = source.institutionName
        ).getOrThrow()
        val analyzed = aiService.analyzeUniversityNews(
            institutionName = source.institutionName,
            rawItems = rawItems,
            alertKeywords = source.alertKeywords
        )
        val existingTitles = (newsArticlesState.value as? SyncState.Ready)?.data
            ?.map { it.title }
            ?.toSet()
            ?: emptySet()
        var savedCount = 0
        var importantCount = 0
        var latestImportantTitle = ""
        analyzed.forEach { item ->
            if (item.title !in existingTitles) {
                repository.saveNewsArticle(
                    sourceId = source.id,
                    institutionName = source.institutionName,
                    title = item.title,
                    summary = item.summary,
                    articleUrl = item.url,
                    publishedLabel = item.publishedLabel,
                    important = item.important
                )
                savedCount++
                if (item.important) {
                    importantCount++
                    if (latestImportantTitle.isBlank()) latestImportantTitle = item.title
                }
            }
        }
        if (source.alertsEnabled && importantCount > 0) {
            NotificationChannels.showImmediateNotification(
                context = appContext,
                channelId = NotificationChannels.CHANNEL_NEWS,
                notificationId = source.id.hashCode(),
                title = "خبر مهم من ${source.institutionName}",
                body = if (importantCount == 1) latestImportantTitle else "يوجد $importantCount أخبار مهمة جديدة: $latestImportantTitle"
            )
        }
        return savedCount
    }

    fun deleteNewsSource(sourceId: String) {
        viewModelScope.launch {
            repository.deleteNewsSource(sourceId)
        }
    }

    fun toggleArticleBookmark(article: NewsArticle) {
        viewModelScope.launch {
            repository.toggleArticleBookmark(article.id, !article.bookmarked)
        }
    }

    // --- SMART SEARCH ---

    fun searchHits(query: String): List<SearchHit> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return emptyList()
        val hits = mutableListOf<SearchHit>()

        (foldersState.value as? SyncState.Ready)?.data.orEmpty().forEach { folder ->
            if (folder.name.lowercase().contains(q)) {
                hits.add(SearchHit(folder.id, SearchCategory.FOLDER, folder.name, "مجلد دراسي", "مجلد منظم لحفظ الملخصات"))
            }
        }
        (lecturesState.value as? SyncState.Ready)?.data.orEmpty().forEach { lec ->
            if (lec.title.lowercase().contains(q) || lec.courseName.lowercase().contains(q) ||
                lec.summary.lowercase().contains(q) || lec.transcript.lowercase().contains(q)
            ) {
                hits.add(SearchHit(lec.id, SearchCategory.LECTURE, lec.title, lec.courseName, lec.summary.take(140)))
            }
        }
        (pdfsState.value as? SyncState.Ready)?.data.orEmpty().forEach { pdf ->
            if (pdf.title.lowercase().contains(q) || pdf.fileName.lowercase().contains(q) || pdf.summary.lowercase().contains(q)) {
                hits.add(SearchHit(pdf.id, SearchCategory.PDF, pdf.title, pdf.fileName, pdf.summary.take(140)))
            }
        }
        (scheduleState.value as? SyncState.Ready)?.data.orEmpty().forEach { sess ->
            if (sess.title.lowercase().contains(q) || sess.courseName.lowercase().contains(q) || sess.notes.lowercase().contains(q)) {
                hits.add(SearchHit(sess.id, SearchCategory.SCHEDULE, sess.title, "${sess.startTime} - ${sess.endTime}", sess.notes))
            }
        }
        (newsArticlesState.value as? SyncState.Ready)?.data.orEmpty().forEach { art ->
            if (art.title.lowercase().contains(q) || art.summary.lowercase().contains(q) || art.institutionName.lowercase().contains(q)) {
                hits.add(SearchHit(art.id, SearchCategory.NEWS, art.title, art.institutionName, art.summary.take(140)))
            }
        }
        return hits
    }

    fun runAiSmartSearch(query: String) {
        val clean = query.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            _isSmartSearching.value = true
            _smartSearchAnswer.value = null
            try {
                val corpus = buildString {
                    (lecturesState.value as? SyncState.Ready)?.data.orEmpty().take(15).forEach {
                        append("[محاضرة: ${it.title} | ${it.courseName}] ملخص: ${it.summary.take(600)}\n")
                    }
                    (pdfsState.value as? SyncState.Ready)?.data.orEmpty().take(10).forEach {
                        append("[منهج PDF: ${it.title}] ملخص: ${it.summary.take(500)}\n")
                    }
                    (scheduleState.value as? SyncState.Ready)?.data.orEmpty().take(20).forEach {
                        append("[جدول: ${it.title}] يوم ${it.dayOfWeek} الساعة ${it.startTime}\n")
                    }
                    (newsArticlesState.value as? SyncState.Ready)?.data.orEmpty().take(15).forEach {
                        append("[خبر ${it.institutionName}: ${it.title}] ${it.summary.take(300)}\n")
                    }
                }
                if (corpus.isBlank()) {
                    _smartSearchAnswer.value = "لا توجد بيانات محفوظة بعد للبحث الذكي فيها."
                } else {
                    _smartSearchAnswer.value = aiService.smartAnswerFromCorpus(clean, corpus)
                }
            } catch (e: TimeoutCancellationException) {
                _smartSearchAnswer.value = "انتهت مهلة البحث الذكي."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _smartSearchAnswer.value = "تعذر إكمال البحث الذكي: ${e.localizedMessage ?: "خطأ"}"
            } finally {
                _isSmartSearching.value = false
            }
        }
    }

    // --- NIGHT READING & ADVANCED E2EE ENCRYPTION ---

    fun setNightReadingMode(enabled: Boolean) {
        viewModelScope.launch {
            localPrefs.setNightReading(enabled)
            val current = remotePreferencesState.value
            repository.savePreferences(
                nightReadingMode = enabled,
                readingFontScale = current?.readingFontScale ?: readingFontScale.value.toDouble(),
                e2eeEnabled = current?.e2eeEnabled ?: false,
                e2eeSalt = current?.e2eeSalt ?: "",
                e2eeVerifier = current?.e2eeVerifier ?: ""
            )
        }
    }

    fun setReadingFontScale(scale: Float) {
        viewModelScope.launch {
            localPrefs.setFontScale(scale.toDouble())
            val current = remotePreferencesState.value
            repository.savePreferences(
                nightReadingMode = current?.nightReadingMode ?: nightReadingMode.value,
                readingFontScale = scale.toDouble(),
                e2eeEnabled = current?.e2eeEnabled ?: false,
                e2eeSalt = current?.e2eeSalt ?: "",
                e2eeVerifier = current?.e2eeVerifier ?: ""
            )
        }
    }

    fun enableCloudE2ee(passphrase: String) {
        if (passphrase.length < 4) {
            _snackbarMessage.value = "يجب أن يتكون مفتاح التشفير من 4 أحرف على الأقل"
            return
        }
        viewModelScope.launch {
            val salt = CryptoManager.generateSaltBase64()
            val key = CryptoManager.derivePassphraseKey(passphrase, salt)
            val verifier = CryptoManager.createPassphraseVerifier(key)
            unlockedE2eeKey.value = key
            val current = remotePreferencesState.value
            repository.savePreferences(
                nightReadingMode = current?.nightReadingMode ?: nightReadingMode.value,
                readingFontScale = current?.readingFontScale ?: readingFontScale.value.toDouble(),
                e2eeEnabled = true,
                e2eeSalt = salt,
                e2eeVerifier = verifier
            ).onSuccess {
                _snackbarMessage.value = "تم تفعيل قفل الملاحظات"
            }.onFailure {
                _snackbarMessage.value = it.localizedMessage ?: "تعذر تفعيل القفل"
            }
        }
    }

    fun unlockCloudE2ee(passphrase: String): Boolean {
        val prefs = remotePreferencesState.value ?: return false
        val key = CryptoManager.verifyPassphrase(passphrase, prefs.e2eeSalt, prefs.e2eeVerifier)
        return if (key != null) {
            unlockedE2eeKey.value = key
            _snackbarMessage.value = "تم فك تشفير بياناتك السحابية بنجاح"
            true
        } else {
            _snackbarMessage.value = "مفتاح التشفير غير صحيح"
            false
        }
    }

    private fun updateChatBubble(
        target: MutableStateFlow<Map<String, List<ChatMessage>>>,
        itemId: String,
        msgId: String,
        newText: String
    ) {
        val list = target.value[itemId].orEmpty().map {
            if (it.id == msgId) it.copy(text = newText) else it
        }
        target.value = target.value + (itemId to list)
    }

    private fun queryFileName(uri: Uri): String? {
        appContext.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && cursor.moveToFirst()) {
                return cursor.getString(idx)
            }
        }
        return null
    }

    // --- AUDIO OVERVIEW, MIND MAP & QUICK EXAM SIMULATOR ---

    fun startAudioOverview(
        itemId: String,
        title: String,
        summary: String,
        keyPoints: List<String> = emptyList()
    ) {
        val current = _itemAssistStates.value[itemId] ?: StudyAssistState()
        if (current.isGeneratingAudio) return
        if (current.podcastTurns.isNotEmpty()) {
            audioPlayer.startPlayback(itemId, title, current.podcastTurns)
            return
        }
        _itemAssistStates.value = _itemAssistStates.value + (
            itemId to current.copy(isGeneratingAudio = true, error = null)
        )
        viewModelScope.launch {
            try {
                val turns = aiService.generateAudioOverview(title, summary, keyPoints)
                val latest = _itemAssistStates.value[itemId] ?: StudyAssistState()
                _itemAssistStates.value = _itemAssistStates.value + (
                    itemId to latest.copy(isGeneratingAudio = false, podcastTurns = turns)
                )
                audioPlayer.startPlayback(itemId, title, turns)
            } catch (e: TimeoutCancellationException) {
                val latest = _itemAssistStates.value[itemId] ?: StudyAssistState()
                _itemAssistStates.value = _itemAssistStates.value + (
                    itemId to latest.copy(isGeneratingAudio = false)
                )
                _snackbarMessage.value = "انتهت مهلة تجهيز الملخص الصوتي"
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Audio overview generation failed", e)
                val latest = _itemAssistStates.value[itemId] ?: StudyAssistState()
                _itemAssistStates.value = _itemAssistStates.value + (
                    itemId to latest.copy(isGeneratingAudio = false)
                )
                _snackbarMessage.value = e.localizedMessage ?: "تعذر تجهيز الملخص الصوتي"
            }
        }
    }

    fun toggleAudioPlayPause() = audioPlayer.togglePlayPause()

    fun cycleAudioSpeed() = audioPlayer.cycleSpeed()

    fun skipAudioNext() = audioPlayer.skipNext()

    fun skipAudioPrevious() = audioPlayer.skipPrevious()

    fun stopAudioOverview() = audioPlayer.stopAndClose()

    fun generateMindMapForItem(
        itemId: String,
        title: String,
        summary: String,
        contentText: String,
        localCacheKey: String = "",
        forceRegenerate: Boolean = false
    ) {
        val current = _itemAssistStates.value[itemId] ?: StudyAssistState()
        if (current.isGeneratingMindMap) return
        if (!forceRegenerate && current.mindMap != null) return

        _itemAssistStates.value = _itemAssistStates.value + (
            itemId to current.copy(isGeneratingMindMap = true, error = null)
        )
        viewModelScope.launch {
            try {
                val pdfBytes = if (localCacheKey.isNotBlank()) {
                    withContext(Dispatchers.IO) {
                        localVault.readDecryptedBytes(localCacheKey)
                    }
                } else {
                    null
                }
                val graph = aiService.generateMindMap(title, summary, contentText, pdfBytes)
                val latest = _itemAssistStates.value[itemId] ?: StudyAssistState()
                _itemAssistStates.value = _itemAssistStates.value + (
                    itemId to latest.copy(isGeneratingMindMap = false, mindMap = graph)
                )
            } catch (e: TimeoutCancellationException) {
                val latest = _itemAssistStates.value[itemId] ?: StudyAssistState()
                _itemAssistStates.value = _itemAssistStates.value + (
                    itemId to latest.copy(isGeneratingMindMap = false, error = "انتهت مهلة إنشاء الخريطة الذهنية.")
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Mind map generation failed", e)
                val latest = _itemAssistStates.value[itemId] ?: StudyAssistState()
                _itemAssistStates.value = _itemAssistStates.value + (
                    itemId to latest.copy(
                        isGeneratingMindMap = false,
                        error = e.localizedMessage ?: "تعذر إنشاء الخريطة الذهنية."
                    )
                )
            }
        }
    }

    fun generateQuickExamForItem(
        itemId: String,
        title: String,
        summary: String,
        contentText: String,
        forceRegenerate: Boolean = false
    ) {
        val current = _itemAssistStates.value[itemId] ?: StudyAssistState()
        if (current.isGeneratingExam) return
        if (!forceRegenerate && current.examQuestions.isNotEmpty()) return

        _itemAssistStates.value = _itemAssistStates.value + (
            itemId to current.copy(isGeneratingExam = true, error = null)
        )
        viewModelScope.launch {
            try {
                val questions = aiService.generateQuickExam(title, summary, contentText)
                val latest = _itemAssistStates.value[itemId] ?: StudyAssistState()
                _itemAssistStates.value = _itemAssistStates.value + (
                    itemId to latest.copy(isGeneratingExam = false, examQuestions = questions)
                )
            } catch (e: TimeoutCancellationException) {
                val latest = _itemAssistStates.value[itemId] ?: StudyAssistState()
                _itemAssistStates.value = _itemAssistStates.value + (
                    itemId to latest.copy(isGeneratingExam = false, error = "انتهت مهلة تجهيز الاختبار السريع.")
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Quick exam generation failed", e)
                val latest = _itemAssistStates.value[itemId] ?: StudyAssistState()
                _itemAssistStates.value = _itemAssistStates.value + (
                    itemId to latest.copy(
                        isGeneratingExam = false,
                        error = e.localizedMessage ?: "تعذر تجهيز الاختبار السريع."
                    )
                )
            }
        }
    }

    // --- MASTERY & SPACED REPETITION ---

    private fun computeUpdatedMastery(currentMastery: Long, scorePercent: Long): Long {
        val clampedScore = scorePercent.coerceIn(0L, 100L)
        return if (currentMastery <= 0L) {
            clampedScore
        } else {
            ((currentMastery * 0.35) + (clampedScore * 0.65)).roundToLong().coerceIn(0L, 100L)
        }
    }

    fun recordLectureMastery(lectureId: String, scorePercent: Long) {
        val current = (lecturesState.value as? SyncState.Ready)?.data
            ?.firstOrNull { it.id == lectureId }
            ?.masteryPercent
            ?: 0L
        val next = computeUpdatedMastery(current, scorePercent)
        viewModelScope.launch {
            repository.updateLectureMastery(lectureId, next)
        }
    }

    fun recordPdfMastery(pdfId: String, scorePercent: Long) {
        val current = (pdfsState.value as? SyncState.Ready)?.data
            ?.firstOrNull { it.id == pdfId }
            ?.masteryPercent
            ?: 0L
        val next = computeUpdatedMastery(current, scorePercent)
        viewModelScope.launch {
            repository.updatePdfMastery(pdfId, next)
        }
    }

    fun startRapidReview(candidate: SpacedReviewCandidate) {
        _rapidReviewState.value = RapidReviewOverlayState(
            isVisible = true,
            candidate = candidate,
            items = emptyList(),
            isLoading = true,
            error = null
        )
        viewModelScope.launch {
            try {
                val pdfBytes = if (candidate.type == ReviewTargetType.PDF && candidate.localCacheKey.isNotBlank()) {
                    withContext(Dispatchers.IO) {
                        localVault.readDecryptedBytes(candidate.localCacheKey)
                    }
                } else {
                    null
                }
                val items = aiService.generateRapidReviewQuestions(
                    title = candidate.title,
                    summary = candidate.summary,
                    contentText = candidate.contentText,
                    pdfBytes = pdfBytes
                )
                _rapidReviewState.value = _rapidReviewState.value.copy(
                    items = items,
                    isLoading = false,
                    error = if (items.isEmpty()) "تعذر توليد أسئلة المراجعة" else null
                )
            } catch (e: TimeoutCancellationException) {
                _rapidReviewState.value = _rapidReviewState.value.copy(
                    isLoading = false,
                    error = "انتهت مهلة تجهيز المراجعة السريعة."
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Rapid review generation failed", e)
                _rapidReviewState.value = _rapidReviewState.value.copy(
                    isLoading = false,
                    error = e.localizedMessage ?: "تعذر تجهيز المراجعة السريعة."
                )
            }
        }
    }

    fun completeRapidReview(scorePercent: Long) {
        val candidate = _rapidReviewState.value.candidate ?: return
        when (candidate.type) {
            ReviewTargetType.LECTURE -> recordLectureMastery(candidate.id, scorePercent)
            ReviewTargetType.PDF -> recordPdfMastery(candidate.id, scorePercent)
        }
    }

    fun dismissRapidReview() {
        _rapidReviewState.value = RapidReviewOverlayState()
    }

    override fun onCleared() {
        audioPlayer.release()
        recordedPlayer.release()
        super.onCleared()
    }

    private fun countPdfPages(uri: Uri): Long {
        return try {
            appContext.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    renderer.pageCount.toLong()
                }
            } ?: 0L
        } catch (_: Exception) {
            0L
        }
    }
}
