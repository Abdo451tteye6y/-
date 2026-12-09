package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.model.AiModelOption
import com.example.data.model.BuiltInAiModels
import com.example.data.model.ChatMessage
import com.example.data.model.CurriculumPdf
import com.example.data.model.Folder
import com.example.data.model.Lecture
import com.example.data.model.LectureReviewState
import com.example.data.model.LectureTranscriptionStatus
import com.example.data.model.StudyAssistState
import com.example.media.AudioPlaybackState
import com.example.media.RecordedPlaybackState
import com.example.ui.components.ModelSwitcherBottomSheet
import com.example.ui.components.OfflineRecordingPlayerBar
import com.example.ui.components.RafiqAiEntrance
import com.example.ui.components.RafiqLogoMark
import com.example.ui.components.SocraticChatComposer
import com.example.ui.components.ThinIcons

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LectureDetailScreen(
    lecture: Lecture,
    folders: List<Folder>,
    pdfs: List<CurriculumPdf>,
    chatMessages: List<ChatMessage>,
    reviewState: LectureReviewState,
    assistState: StudyAssistState,
    audioPlaybackState: AudioPlaybackState,
    recordedPlaybackState: RecordedPlaybackState = RecordedPlaybackState(),
    isOnline: Boolean = true,
    isStreaming: Boolean,
    socraticMode: Boolean,
    availableModels: List<AiModelOption> = BuiltInAiModels.defaults,
    activeModel: AiModelOption = BuiltInAiModels.defaults.first(),
    onSelectActiveModel: (String) -> Unit = {},
    onOpenModelSettings: () -> Unit = {},
    onToggleSocraticMode: (Boolean) -> Unit,
    nightReadingMode: Boolean,
    onToggleNightReading: () -> Unit,
    onMoveToFolder: (String) -> Unit,
    onDeleteLecture: () -> Unit,
    onAskQuestion: (String) -> Unit,
    onGenerateFlashcards: () -> Unit,
    onGenerateQuiz: () -> Unit,
    onListenSummary: () -> Unit,
    onToggleAudioPlayPause: () -> Unit,
    onCycleAudioSpeed: () -> Unit,
    onSkipAudioNext: () -> Unit,
    onSkipAudioPrevious: () -> Unit,
    onCloseAudioPlayer: () -> Unit,
    onTranscribePendingNow: () -> Unit = {},
    onToggleRecordedAudio: () -> Unit = {},
    onSeekRecordedAudio: (Long) -> Unit = {},
    onSkipRecordedAudio: (Long) -> Unit = {},
    onCycleRecordedAudioSpeed: () -> Unit = {},
    onGenerateMindMap: (Boolean) -> Unit,
    onStartQuickExam: (Boolean) -> Unit,
    onLinkAndComparePdf: (CurriculumPdf) -> Unit,
    onRecordMastery: (Long) -> Unit = {},
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    var selectedTab by remember { mutableIntStateOf(0) }
    var questionInput by remember { mutableStateOf("") }
    var showMoveDialog by remember { mutableStateOf(false) }
    var showMindMap by remember(lecture.id) { mutableStateOf(false) }
    var showMindMapDialog by remember { mutableStateOf(false) }
    var showQuickExamDialog by remember { mutableStateOf(false) }
    var showLinkPdfSheet by remember { mutableStateOf(false) }
    var showModelSwitcher by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                ),
                title = {
                    Column {
                        Text(
                            text = lecture.title,
                            maxLines = 1,
                            style = MaterialTheme.typography.titleMedium
                        )
                        if (lecture.courseName.isNotBlank()) {
                            Text(
                                text = lecture.courseName,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("lecture_back_button")) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "رجوع")
                    }
                },
                actions = {
                    IconButton(onClick = onToggleNightReading) {
                        Icon(
                            imageVector = if (nightReadingMode) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                            contentDescription = "تبديل المظهر",
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    IconButton(onClick = { showMoveDialog = true }) {
                        Icon(
                            Icons.AutoMirrored.Rounded.DriveFileMove,
                            contentDescription = "نقل لمجلد",
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    IconButton(onClick = {
                        onDeleteLecture()
                        onBack()
                    }) {
                        Icon(
                            Icons.Rounded.DeleteOutline,
                            contentDescription = "حذف",
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding(),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 720.dp)
                    .fillMaxSize()
            ) {
                LectureMetadataLinkBar(
                    courseName = lecture.courseName,
                    durationSeconds = lecture.durationSeconds,
                    linkedPdfTitle = lecture.linkedPdfTitle,
                    isComparing = assistState.isComparingPdf,
                    onLinkPdfClick = { showLinkPdfSheet = true }
                )

                TabRow(
                    selectedTabIndex = selectedTab,
                    containerColor = MaterialTheme.colorScheme.background,
                    indicator = { tabPositions ->
                        TabRowDefaults.SecondaryIndicator(
                            modifier = Modifier.tabIndicatorOffset(tabPositions[selectedTab]),
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                ) {
                    Tab(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        text = { Text("الملخص", maxLines = 1) }
                    )
                    Tab(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        text = { Text("التفريغ", maxLines = 1) }
                    )
                    Tab(
                        selected = selectedTab == 2,
                        onClick = { selectedTab = 2 },
                        text = { Text("اسأل الذكاء", maxLines = 1) }
                    )
                    Tab(
                        selected = selectedTab == 3,
                        onClick = { selectedTab = 3 },
                        text = { Text("مراجعة ذكية", maxLines = 1) },
                        modifier = Modifier.testTag("smart_review_tab")
                    )
                }

                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    when (selectedTab) {
                        0 -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState())
                                    .padding(20.dp),
                                verticalArrangement = Arrangement.spacedBy(16.dp)
                            ) {
                                if (lecture.transcriptionStatus != LectureTranscriptionStatus.COMPLETED) {
                                    PendingTranscriptionDetailBanner(
                                        status = lecture.transcriptionStatus,
                                        errorMessage = lecture.transcriptionError,
                                        isOnline = isOnline,
                                        onTranscribeNow = onTranscribePendingNow
                                    )
                                }

                                ExtraCurricularAlertsCard(
                                    linkedPdfId = lecture.linkedPdfId,
                                    linkedPdfTitle = lecture.linkedPdfTitle,
                                    notes = lecture.extraCurricularNotes,
                                    isComparing = assistState.isComparingPdf,
                                    error = assistState.comparisonError,
                                    onRetry = {
                                        val linked = pdfs.firstOrNull { it.id == lecture.linkedPdfId }
                                        if (linked != null) {
                                            onLinkAndComparePdf(linked)
                                        } else {
                                            showLinkPdfSheet = true
                                        }
                                    }
                                )

                                if (lecture.localAudioPath.isNotBlank()) {
                                    OfflineRecordingPlayerBar(
                                        lectureId = lecture.id,
                                        durationFallbackSeconds = lecture.durationSeconds,
                                        playbackState = recordedPlaybackState,
                                        onTogglePlay = onToggleRecordedAudio,
                                        onSeekTo = onSeekRecordedAudio,
                                        onSkipBackward = { onSkipRecordedAudio(-10_000L) },
                                        onSkipForward = { onSkipRecordedAudio(10_000L) },
                                        onCycleSpeed = onCycleRecordedAudioSpeed
                                    )
                                }

                                StudyAssistActionRow(
                                    isGeneratingExam = assistState.isGeneratingExam,
                                    examTag = "lecture_quick_exam_button",
                                    onOpenQuickExam = {
                                        showQuickExamDialog = true
                                        onStartQuickExam(false)
                                    }
                                )

                                RafiqAiEntrance {
                                    Surface(
                                        color = MaterialTheme.colorScheme.surface,
                                        shape = RoundedCornerShape(18.dp),
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(20.dp),
                                            verticalArrangement = Arrangement.spacedBy(12.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text("الملخص", style = MaterialTheme.typography.titleLarge)
                                                ListenSummaryHeaderButton(
                                                    isLoading = assistState.isGeneratingAudio,
                                                    onClick = onListenSummary,
                                                    modifier = Modifier.testTag("lecture_listen_summary_button")
                                                )
                                            }
                                            SummaryViewModeToggle(
                                                showMindMap = showMindMap,
                                                onSelectMode = { mindMap ->
                                                    showMindMap = mindMap
                                                    if (mindMap && assistState.mindMap == null && !assistState.isGeneratingMindMap) {
                                                        onGenerateMindMap(false)
                                                    }
                                                },
                                                textTag = "lecture_summary_text_mode",
                                                mindMapTag = "lecture_summary_mindmap_mode"
                                            )
                                            AnimatedContent(
                                                targetState = showMindMap,
                                                transitionSpec = { fadeIn() togetherWith fadeOut() },
                                                label = "lecture_summary_mindmap_toggle"
                                            ) { isMindMap ->
                                                if (isMindMap) {
                                                    InlineMindMapCanvasCard(
                                                        graph = assistState.mindMap,
                                                        isLoading = assistState.isGeneratingMindMap,
                                                        error = assistState.error,
                                                        onRegenerate = { onGenerateMindMap(true) },
                                                        onExpandFullscreen = { showMindMapDialog = true }
                                                    )
                                                } else {
                                                    Text(
                                                        text = lecture.summary.ifBlank { "لا يوجد ملخص." },
                                                        style = MaterialTheme.typography.bodyLarge
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                            if (lecture.keyPoints.isNotEmpty()) {
                                RafiqAiEntrance {
                                    Surface(
                                        color = MaterialTheme.colorScheme.surface,
                                        shape = RoundedCornerShape(18.dp),
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(20.dp),
                                            verticalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Text("النقاط الأساسية", style = MaterialTheme.typography.titleMedium)
                                            lecture.keyPoints.forEach { point ->
                                                Row(verticalAlignment = Alignment.Top) {
                                                    Text("• ", color = MaterialTheme.colorScheme.primary)
                                                    Text(point, style = MaterialTheme.typography.bodyMedium)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    1 -> {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            if (lecture.localAudioPath.isNotBlank()) {
                                OfflineRecordingPlayerBar(
                                    lectureId = lecture.id,
                                    durationFallbackSeconds = lecture.durationSeconds,
                                    playbackState = recordedPlaybackState,
                                    onTogglePlay = onToggleRecordedAudio,
                                    onSeekTo = onSeekRecordedAudio,
                                    onSkipBackward = { onSkipRecordedAudio(-10_000L) },
                                    onSkipForward = { onSkipRecordedAudio(10_000L) },
                                    onCycleSpeed = onCycleRecordedAudioSpeed
                                )
                            }
                            Surface(
                                color = MaterialTheme.colorScheme.surface,
                                shape = RoundedCornerShape(18.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(20.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Text("النص المفرّغ", style = MaterialTheme.typography.titleLarge)
                                    Text(
                                        text = lecture.transcript.ifBlank { "لا يوجد تفريغ نصي." },
                                        style = MaterialTheme.typography.bodyLarge
                                    )
                                }
                            }
                        }
                    }
                    2 -> {
                        Column(modifier = Modifier.fillMaxSize()) {
                            LazyColumn(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth(),
                                contentPadding = PaddingValues(20.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                if (chatMessages.isEmpty()) {
                                    item {
                                        EmptyMinimalState(
                                            icon = ThinIcons.Spark,
                                            title = "اسأل عن هذه المحاضرة"
                                        )
                                    }
                                }
                                items(chatMessages, key = { it.id }) { msg ->
                                    ChatBubble(message = msg)
                                }
                            }

                            SocraticChatComposer(
                                value = questionInput,
                                onValueChange = { questionInput = it },
                                defaultPlaceholder = "اكتب سؤالك...",
                                socraticMode = socraticMode,
                                onToggleSocraticMode = onToggleSocraticMode,
                                isStreaming = isStreaming,
                                onSend = {
                                    onAskQuestion(questionInput)
                                    questionInput = ""
                                },
                                inputTestTag = "lecture_question_input",
                                sendTestTag = "send_lecture_question_button",
                                socraticSwitchTestTag = "lecture_socratic_mode_switch",
                                activeModelName = activeModel.displayName,
                                isCustomModel = activeModel.isCustom,
                                onModelPillClick = { showModelSwitcher = true }
                            )
                        }
                    }
                        3 -> {
                            LectureReviewTab(
                                reviewState = reviewState,
                                onGenerateFlashcards = onGenerateFlashcards,
                                onGenerateQuiz = onGenerateQuiz,
                                onRecordMastery = onRecordMastery
                            )
                        }
                    }
                }

                if (audioPlaybackState.isActive) {
                    AudioOverviewMiniPlayer(
                        playbackState = audioPlaybackState,
                        onTogglePlayPause = onToggleAudioPlayPause,
                        onCycleSpeed = onCycleAudioSpeed,
                        onSkipNext = onSkipAudioNext,
                        onSkipPrevious = onSkipAudioPrevious,
                        onClose = onCloseAudioPlayer,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                    )
                }
            }
        }
    }

    if (showMindMapDialog) {
        MindMapDialog(
            graph = assistState.mindMap,
            isLoading = assistState.isGeneratingMindMap,
            error = assistState.error,
            onRegenerate = { onGenerateMindMap(true) },
            onDismiss = { showMindMapDialog = false }
        )
    }

    if (showQuickExamDialog) {
        QuickExamSimulatorDialog(
            questions = assistState.examQuestions,
            isLoading = assistState.isGeneratingExam,
            error = assistState.error,
            onRegenerate = { onStartQuickExam(true) },
            onDismiss = { showQuickExamDialog = false },
            onExamCompleted = onRecordMastery
        )
    }

    if (showLinkPdfSheet) {
        LinkCurriculumPdfBottomSheet(
            pdfs = pdfs,
            linkedPdfId = lecture.linkedPdfId,
            onSelectPdf = { selectedPdf ->
                showLinkPdfSheet = false
                selectedTab = 0
                onLinkAndComparePdf(selectedPdf)
            },
            onDismiss = { showLinkPdfSheet = false }
        )
    }

    if (showModelSwitcher) {
        ModelSwitcherBottomSheet(
            availableModels = availableModels,
            activeModelId = activeModel.id,
            onSelectModel = onSelectActiveModel,
            onManageModels = onOpenModelSettings,
            onDismiss = { showModelSwitcher = false }
        )
    }

    if (showMoveDialog) {
        AlertDialog(
            onDismissRequest = { showMoveDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("حفظ في مجلد") },
            text = {
                Column {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        RadioButton(
                            selected = lecture.folderId.isBlank(),
                            onClick = {
                                onMoveToFolder("")
                                showMoveDialog = false
                            }
                        )
                        Text("بدون مجلد")
                    }
                    folders.forEach { folder ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            RadioButton(
                                selected = lecture.folderId == folder.id,
                                onClick = {
                                    onMoveToFolder(folder.id)
                                    showMoveDialog = false
                                }
                            )
                            Text(folder.name)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showMoveDialog = false }) { Text("إغلاق") }
            }
        )
    }
}

@Composable
fun ChatBubble(message: ChatMessage) {
    val content: @Composable () -> Unit = {
        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = if (message.isFromUser) Alignment.CenterStart else Alignment.CenterEnd
        ) {
            Surface(
                color = if (message.isFromUser) {
                    MaterialTheme.colorScheme.surfaceVariant
                } else {
                    MaterialTheme.colorScheme.surface
                },
                shape = RoundedCornerShape(18.dp),
                border = if (message.isFromUser) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.widthIn(max = 360.dp)
            ) {
                if (!message.isFromUser && message.text == "...") {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        RafiqLogoMark(
                            modifier = Modifier.size(20.dp),
                            isThinking = true,
                            showContainer = false
                        )
                        Text(
                            text = "جارٍ التحليل...",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                } else {
                    Text(
                        text = message.text,
                        color = MaterialTheme.colorScheme.onSurface,
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                    )
                }
            }
        }
    }

    if (message.isFromUser) {
        content()
    } else {
        RafiqAiEntrance { content() }
    }
}

@Composable
private fun PendingTranscriptionDetailBanner(
    status: String,
    errorMessage: String,
    isOnline: Boolean,
    onTranscribeNow: () -> Unit
) {
    val isTranscribing = status == LectureTranscriptionStatus.TRANSCRIBING
    val isFailed = status == LectureTranscriptionStatus.FAILED
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = when {
                        isTranscribing -> "جارٍ تفريغ التسجيل بالذكاء الاصطناعي..."
                        isFailed -> "تعذر التفريغ التلقائي"
                        else -> "بانتظار الإنترنت للتفريغ"
                    },
                    style = MaterialTheme.typography.titleSmall,
                    color = if (isFailed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                )
                Text(
                    text = when {
                        isFailed && errorMessage.isNotBlank() -> errorMessage
                        isTranscribing -> "سيتم حفظ الملخص والتفريغ ومزامنتهما فور الانتهاء."
                        else -> "التسجيل محفوظ بأمان على جهازك وسيُفرّغ تلقائياً بمجرد عودة الاتصال."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (isTranscribing) {
                Spacer(modifier = Modifier.width(12.dp))
                CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
            } else if (isOnline) {
                Spacer(modifier = Modifier.width(12.dp))
                androidx.compose.material3.Button(
                    onClick = onTranscribeNow,
                    colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.secondary,
                        contentColor = MaterialTheme.colorScheme.onSecondary
                    ),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.testTag("detail_transcribe_now_button")
                ) {
                    Text("تفريغ الآن")
                }
            }
        }
    }
}
