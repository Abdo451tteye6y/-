package com.example

import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.ai.GeminiStudyService
import com.example.data.local.AiModelStore
import com.example.data.local.LocalFileVault
import com.example.data.local.LocalPrefsStore
import com.example.data.model.AssistantActionType
import com.example.data.model.CurriculumPdf
import com.example.data.model.Lecture
import com.example.data.model.LectureReviewState
import com.example.data.model.SearchCategory
import com.example.data.model.StudyAssistState
import com.example.data.news.CampusNewsFetcher
import com.example.data.repository.StudyRepository
import com.example.security.configureAppCheck
import com.example.ui.auth.AuthScreen
import com.example.ui.auth.signOutUser
import com.example.ui.components.RafiqLogoMark
import com.example.ui.components.RapidReviewOverlayDialog
import com.example.ui.components.ThinIcons
import com.example.ui.screens.AiAssistantScreen
import com.example.ui.screens.AudioOverviewMiniPlayer
import com.example.ui.screens.CampusNewsScreen
import com.example.ui.screens.HomeWorkspaceScreen
import com.example.ui.screens.LectureDetailScreen
import com.example.ui.screens.LecturesScreen
import com.example.ui.screens.PdfChatScreen
import com.example.ui.screens.PdfLibraryScreen
import com.example.ui.screens.SettingsBottomSheet
import com.example.ui.screens.SmartSearchScreen
import com.example.ui.screens.StudyPlannerScreen
import com.example.ui.theme.RafiqTheme
import com.example.ui.viewmodel.AiTaskState
import com.example.ui.viewmodel.StudyViewModel
import com.example.ui.viewmodel.SyncState
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch

internal fun FirebaseAuth.authStateFlow(): Flow<FirebaseUser?> = callbackFlow {
    val listener = FirebaseAuth.AuthStateListener { auth ->
        trySend(auth.currentUser)
    }
    addAuthStateListener(listener)
    awaitClose { removeAuthStateListener(listener) }
}

private enum class WorkspaceDestination(
    val label: String,
    val icon: ImageVector
) {
    HOME("رفيق", ThinIcons.Spark),
    ASSISTANT("المساعد الذكي", ThinIcons.Spark),
    LECTURES("المحاضرات", ThinIcons.AudioWave),
    PDFS("المناهج", ThinIcons.Document),
    PLANNER("الجدول", ThinIcons.Calendar),
    NEWS("الأخبار", ThinIcons.News)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure App Check with launch intent before any UI or Firebase calls
        configureAppCheck(this, intent)

        // STEP 2: Read saved theme & font scale synchronously before setContent to avoid cold-launch flash
        val syncPrefs = LocalPrefsStore(applicationContext)
        val initialNightMode = syncPrefs.getNightReadingSync()
        val initialFontScale = syncPrefs.getFontScaleSync()
        window.decorView.setBackgroundColor(
            if (initialNightMode) 0xFF161618.toInt() else 0xFFFAF6EE.toInt()
        )
        enableEdgeToEdge(
            statusBarStyle = if (initialNightMode) {
                SystemBarStyle.dark(AndroidColor.TRANSPARENT)
            } else {
                SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
            },
            navigationBarStyle = if (initialNightMode) {
                SystemBarStyle.dark(AndroidColor.TRANSPARENT)
            } else {
                SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
            }
        )

        setContent {
            val localPrefs = remember(applicationContext) { LocalPrefsStore(applicationContext) }
            val localNight by localPrefs.nightReadingFlow.collectAsStateWithLifecycle(initialValue = initialNightMode)
            val localScale by localPrefs.fontScaleFlow.collectAsStateWithLifecycle(initialValue = initialFontScale.toDouble())

            var themeNightOverride by remember { mutableStateOf<Boolean?>(null) }
            var themeScaleOverride by remember { mutableStateOf<Float?>(null) }
            var showAnimatedSplash by rememberSaveable { mutableStateOf(true) }

            LaunchedEffect(Unit) {
                kotlinx.coroutines.delay(900L)
                showAnimatedSplash = false
            }

            RafiqTheme(
                nightReadingMode = themeNightOverride ?: localNight,
                readingFontScale = themeScaleOverride ?: localScale.toFloat()
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    AppNavigation(
                        onThemeUpdated = { night, scale ->
                            themeNightOverride = night
                            themeScaleOverride = scale
                        }
                    )
                    AnimatedVisibility(
                        visible = showAnimatedSplash,
                        enter = fadeIn(tween(150)),
                        exit = fadeOut(tween(320))
                    ) {
                        RafiqSplashOverlay()
                    }
                }
            }
        }
    }
}

@Composable
private fun RafiqSplashOverlay() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            RafiqLogoMark(
                modifier = Modifier.size(64.dp),
                isThinking = true,
                showContainer = false
            )
            Text(
                text = "رفيق",
                style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onBackground
            )
            Text(
                text = "رفيقك الذكي في الدراسة",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun AppNavigation(
    onThemeUpdated: (Boolean, Float) -> Unit,
    auth: FirebaseAuth = Firebase.auth
) {
    val currentUser by auth.authStateFlow().collectAsStateWithLifecycle(initialValue = auth.currentUser)
    val user = currentUser

    if (user == null) {
        AuthScreen(onAuthSuccess = {})
    } else {
        key(user.uid) {
            RafiqAuthenticatedShell(
                currentUserId = user.uid,
                userEmail = user.email.orEmpty(),
                onThemeUpdated = onThemeUpdated
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RafiqAuthenticatedShell(
    currentUserId: String,
    userEmail: String,
    onThemeUpdated: (Boolean, Float) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val viewModel: StudyViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                val modelStore = AiModelStore.getInstance(app)
                StudyViewModel(
                    currentUserId = currentUserId,
                    repository = StudyRepository(db),
                    aiService = GeminiStudyService(modelStore = modelStore),
                    newsFetcher = CampusNewsFetcher(),
                    localVault = LocalFileVault(app),
                    localPrefs = LocalPrefsStore(app),
                    appContext = app.applicationContext,
                    modelStore = modelStore
                )
            }
        }
    )

    val foldersState by viewModel.foldersState.collectAsStateWithLifecycle()
    val lecturesState by viewModel.lecturesState.collectAsStateWithLifecycle()
    val pdfsState by viewModel.pdfsState.collectAsStateWithLifecycle()
    val scheduleState by viewModel.scheduleState.collectAsStateWithLifecycle()
    val newsSourcesState by viewModel.newsSourcesState.collectAsStateWithLifecycle()
    val newsArticlesState by viewModel.newsArticlesState.collectAsStateWithLifecycle()
    val remotePrefs by viewModel.remotePreferencesState.collectAsStateWithLifecycle()
    val nightReadingMode by viewModel.nightReadingMode.collectAsStateWithLifecycle()
    val readingFontScale by viewModel.readingFontScale.collectAsStateWithLifecycle()
    val isE2eeUnlocked by viewModel.isE2eeUnlocked.collectAsStateWithLifecycle()
    val aiTaskState by viewModel.aiTaskState.collectAsStateWithLifecycle()
    val lectureChats by viewModel.lectureChatMessages.collectAsStateWithLifecycle()
    val lectureReviews by viewModel.lectureReviewStates.collectAsStateWithLifecycle()
    val pdfReviews by viewModel.pdfReviewStates.collectAsStateWithLifecycle()
    val audioPlaybackState by viewModel.audioPlaybackState.collectAsStateWithLifecycle()
    val recordedPlaybackState by viewModel.recordedPlaybackState.collectAsStateWithLifecycle()
    val isOnline by viewModel.isOnline.collectAsStateWithLifecycle()
    val pendingToSyncedIds by viewModel.pendingToSyncedIds.collectAsStateWithLifecycle()
    val itemAssistStates by viewModel.itemAssistStates.collectAsStateWithLifecycle()
    val pdfChats by viewModel.pdfChatMessages.collectAsStateWithLifecycle()
    val isChatStreaming by viewModel.isChatStreaming.collectAsStateWithLifecycle()
    val socraticMode by viewModel.socraticMode.collectAsStateWithLifecycle()
    val dueReviewCandidate by viewModel.dueForReviewCandidate.collectAsStateWithLifecycle()
    val rapidReviewState by viewModel.rapidReviewState.collectAsStateWithLifecycle()
    val smartSearchAnswer by viewModel.smartSearchAnswer.collectAsStateWithLifecycle()
    val isSmartSearching by viewModel.isSmartSearching.collectAsStateWithLifecycle()
    val assistantMessages by viewModel.assistantMessages.collectAsStateWithLifecycle()
    val isAssistantBusy by viewModel.isAssistantBusy.collectAsStateWithLifecycle()
    val pendingImportedSlots by viewModel.pendingImportedSlots.collectAsStateWithLifecycle()
    val isImportingTimetable by viewModel.isImportingTimetable.collectAsStateWithLifecycle()
    val customAiModels by viewModel.customAiModels.collectAsStateWithLifecycle()
    val availableAiModels by viewModel.availableAiModels.collectAsStateWithLifecycle()
    val activeAiModel by viewModel.activeAiModel.collectAsStateWithLifecycle()
    val snackbarMessage by viewModel.snackbarMessage.collectAsStateWithLifecycle()

    LaunchedEffect(nightReadingMode, readingFontScale) {
        onThemeUpdated(nightReadingMode, readingFontScale)
    }

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(snackbarMessage) {
        val msg = snackbarMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.consumeSnackbar()
        }
    }

    var activeDestination by remember { mutableStateOf(WorkspaceDestination.HOME) }
    var openLectureId by remember { mutableStateOf<String?>(null) }
    var openPdfId by remember { mutableStateOf<String?>(null) }
    var showSmartSearch by remember { mutableStateOf(false) }
    var showSettingsSheet by remember { mutableStateOf(false) }
    var desktopSidebarOpen by remember { mutableStateOf(true) }
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)

    val lecturesList = (lecturesState as? SyncState.Ready)?.data.orEmpty()
    val pdfsList = (pdfsState as? SyncState.Ready)?.data.orEmpty()
    val isAnyAiBusy = (aiTaskState is AiTaskState.Busy) ||
        isChatStreaming ||
        isSmartSearching ||
        isAssistantBusy ||
        isImportingTimetable ||
        rapidReviewState.isLoading ||
        itemAssistStates.values.any {
            it.isGeneratingAudio || it.isGeneratingMindMap || it.isGeneratingExam || it.isComparingPdf
        } ||
        lectureReviews.values.any { it.isGenerating } ||
        pdfReviews.values.any { it.isGenerating }

    val openLecture = remember(lecturesList, openLectureId, pendingToSyncedIds) {
        val resolvedId = pendingToSyncedIds[openLectureId] ?: openLectureId
        lecturesList.firstOrNull { it.id == resolvedId }
    }
    val openPdf = remember(pdfsList, openPdfId) {
        pdfsList.firstOrNull { it.id == openPdfId }
    }

    when {
        showSmartSearch -> {
            SmartSearchScreen(
                searchProvider = viewModel::searchHits,
                aiAnswer = smartSearchAnswer,
                isAiSearching = isSmartSearching,
                onRunAiSearch = viewModel::runAiSmartSearch,
                onHitClick = { hit ->
                    showSmartSearch = false
                    when (hit.category) {
                        SearchCategory.LECTURE -> {
                            activeDestination = WorkspaceDestination.LECTURES
                            openLectureId = hit.id
                        }
                        SearchCategory.PDF -> {
                            activeDestination = WorkspaceDestination.PDFS
                            openPdfId = hit.id
                        }
                        SearchCategory.FOLDER -> activeDestination = WorkspaceDestination.LECTURES
                        SearchCategory.SCHEDULE -> activeDestination = WorkspaceDestination.PLANNER
                        SearchCategory.NEWS -> activeDestination = WorkspaceDestination.NEWS
                    }
                },
                onBack = { showSmartSearch = false }
            )
        }
        openLecture != null -> {
            val folders = (foldersState as? SyncState.Ready)?.data.orEmpty()
            LectureDetailScreen(
                lecture = openLecture,
                folders = folders,
                pdfs = pdfsList,
                chatMessages = lectureChats[openLecture.id].orEmpty(),
                reviewState = lectureReviews[openLecture.id] ?: LectureReviewState(),
                assistState = itemAssistStates[openLecture.id] ?: StudyAssistState(),
                audioPlaybackState = audioPlaybackState,
                recordedPlaybackState = recordedPlaybackState,
                isOnline = isOnline,
                isStreaming = isChatStreaming,
                socraticMode = socraticMode,
                availableModels = availableAiModels,
                activeModel = activeAiModel,
                onSelectActiveModel = viewModel::selectActiveAiModel,
                onOpenModelSettings = { showSettingsSheet = true },
                onToggleSocraticMode = viewModel::setSocraticMode,
                nightReadingMode = nightReadingMode,
                onToggleNightReading = { viewModel.setNightReadingMode(!nightReadingMode) },
                onMoveToFolder = { fid -> viewModel.moveLectureToFolder(openLecture, fid) },
                onDeleteLecture = { viewModel.deleteLecture(openLecture.id) },
                onAskQuestion = { q -> viewModel.askLectureQuestion(openLecture, q) },
                onGenerateFlashcards = { viewModel.generateFlashcardsForLecture(openLecture) },
                onGenerateQuiz = { viewModel.generateQuizForLecture(openLecture) },
                onListenSummary = {
                    viewModel.startAudioOverview(
                        itemId = openLecture.id,
                        title = openLecture.title,
                        summary = openLecture.summary,
                        keyPoints = openLecture.keyPoints
                    )
                },
                onToggleAudioPlayPause = viewModel::toggleAudioPlayPause,
                onCycleAudioSpeed = viewModel::cycleAudioSpeed,
                onSkipAudioNext = viewModel::skipAudioNext,
                onSkipAudioPrevious = viewModel::skipAudioPrevious,
                onCloseAudioPlayer = viewModel::stopAudioOverview,
                onTranscribePendingNow = { viewModel.transcribePendingLectureNow(openLecture) },
                onToggleRecordedAudio = { viewModel.toggleRecordedAudio(openLecture) },
                onSeekRecordedAudio = viewModel::seekRecordedAudio,
                onSkipRecordedAudio = viewModel::skipRecordedAudio,
                onCycleRecordedAudioSpeed = viewModel::cycleRecordedAudioSpeed,
                onGenerateMindMap = { force ->
                    viewModel.generateMindMapForItem(
                        itemId = openLecture.id,
                        title = openLecture.title,
                        summary = openLecture.summary,
                        contentText = openLecture.transcript,
                        forceRegenerate = force
                    )
                },
                onStartQuickExam = { force ->
                    viewModel.generateQuickExamForItem(
                        itemId = openLecture.id,
                        title = openLecture.title,
                        summary = openLecture.summary,
                        contentText = openLecture.transcript,
                        forceRegenerate = force
                    )
                },
                onLinkAndComparePdf = { pdf ->
                    viewModel.linkAndCompareLectureWithPdf(openLecture, pdf)
                },
                onRecordMastery = { pct ->
                    viewModel.recordLectureMastery(openLecture.id, pct)
                },
                onBack = { openLectureId = null }
            )
        }
        openPdf != null -> {
            PdfChatScreen(
                pdf = openPdf,
                messages = pdfChats[openPdf.id].orEmpty(),
                reviewState = pdfReviews[openPdf.id] ?: LectureReviewState(),
                assistState = itemAssistStates[openPdf.id] ?: StudyAssistState(),
                audioPlaybackState = audioPlaybackState,
                isStreaming = isChatStreaming,
                socraticMode = socraticMode,
                availableModels = availableAiModels,
                activeModel = activeAiModel,
                onSelectActiveModel = viewModel::selectActiveAiModel,
                onOpenModelSettings = { showSettingsSheet = true },
                onToggleSocraticMode = viewModel::setSocraticMode,
                isLocalAvailable = viewModel.isPdfAvailableLocally(openPdf),
                onAskQuestion = { q -> viewModel.askPdfQuestion(openPdf, q) },
                onGenerateFlashcards = { viewModel.generateFlashcardsForPdf(openPdf) },
                onGenerateQuiz = { viewModel.generateQuizForPdf(openPdf) },
                onRenderPdfPage = { page -> viewModel.renderPdfPageBitmap(openPdf, page) },
                onListenSummary = {
                    viewModel.startAudioOverview(
                        itemId = openPdf.id,
                        title = openPdf.title,
                        summary = openPdf.summary
                    )
                },
                onToggleAudioPlayPause = viewModel::toggleAudioPlayPause,
                onCycleAudioSpeed = viewModel::cycleAudioSpeed,
                onSkipAudioNext = viewModel::skipAudioNext,
                onSkipAudioPrevious = viewModel::skipAudioPrevious,
                onCloseAudioPlayer = viewModel::stopAudioOverview,
                onGenerateMindMap = { force ->
                    viewModel.generateMindMapForItem(
                        itemId = openPdf.id,
                        title = openPdf.title,
                        summary = openPdf.summary,
                        contentText = "",
                        localCacheKey = openPdf.localCacheKey,
                        forceRegenerate = force
                    )
                },
                onStartQuickExam = { force ->
                    viewModel.generateQuickExamForItem(
                        itemId = openPdf.id,
                        title = openPdf.title,
                        summary = openPdf.summary,
                        contentText = "",
                        forceRegenerate = force
                    )
                },
                onRecordMastery = { pct ->
                    viewModel.recordPdfMastery(openPdf.id, pct)
                },
                onBack = { openPdfId = null }
            )
        }
        else -> {
            BackHandler(enabled = activeDestination != WorkspaceDestination.HOME) {
                activeDestination = WorkspaceDestination.HOME
            }

            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val isWide = maxWidth >= 600.dp

                val workspaceScaffold: @Composable () -> Unit = {
                    Scaffold(
                        containerColor = MaterialTheme.colorScheme.background,
                        contentWindowInsets = WindowInsets.safeDrawing,
                        snackbarHost = { SnackbarHost(snackbarHostState) },
                        topBar = {
                            TopAppBar(
                                colors = TopAppBarDefaults.topAppBarColors(
                                    containerColor = MaterialTheme.colorScheme.background
                                ),
                                navigationIcon = {
                                    IconButton(
                                        onClick = {
                                            if (isWide) {
                                                desktopSidebarOpen = !desktopSidebarOpen
                                            } else {
                                                scope.launch { drawerState.open() }
                                            }
                                        },
                                        modifier = Modifier.testTag("toggle_sidebar_button")
                                    ) {
                                        Icon(
                                            imageVector = ThinIcons.Sidebar,
                                            contentDescription = "القائمة",
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                },
                                title = {
                                    Text(
                                        text = activeDestination.label,
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                },
                                actions = {
                                    if (activeDestination != WorkspaceDestination.HOME) {
                                        IconButton(
                                            onClick = { activeDestination = WorkspaceDestination.HOME },
                                            modifier = Modifier.testTag("new_workspace_button")
                                        ) {
                                            Icon(
                                                imageVector = ThinIcons.Plus,
                                                contentDescription = "جديد",
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }
                                    IconButton(
                                        onClick = { showSmartSearch = true },
                                        modifier = Modifier.testTag("open_smart_search_button")
                                    ) {
                                        Icon(
                                            imageVector = ThinIcons.Search,
                                            contentDescription = "بحث ذكي",
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                    IconButton(
                                        onClick = { showSettingsSheet = true },
                                        modifier = Modifier.testTag("open_settings_button")
                                    ) {
                                        Icon(
                                            imageVector = ThinIcons.Sliders,
                                            contentDescription = "الإعدادات",
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            )
                        }
                    ) { innerPadding ->
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(innerPadding)
                        ) {
                            Box(modifier = Modifier.weight(1f)) {
                                AnimatedContent(
                                    targetState = activeDestination,
                                    transitionSpec = {
                                        fadeIn(tween(200)) togetherWith fadeOut(tween(200))
                                    },
                                    label = "workspace_destination"
                                ) { dest ->
                                    when (dest) {
                                        WorkspaceDestination.HOME -> HomeWorkspaceScreen(
                                            aiTaskState = aiTaskState,
                                            aiQuickAnswer = smartSearchAnswer,
                                            isSearching = isSmartSearching,
                                            dueReviewCandidate = dueReviewCandidate,
                                            availableModels = availableAiModels,
                                            activeModel = activeAiModel,
                                            onSelectActiveModel = viewModel::selectActiveAiModel,
                                            onOpenModelSettings = { showSettingsSheet = true },
                                            onStartRapidReview = viewModel::startRapidReview,
                                            onAskSmartPrompt = viewModel::runAiSmartSearch,
                                            onSummarizeText = { text -> viewModel.processLectureText(text, "", "") },
                                            onProcessRecordedAudio = { file, dur ->
                                                viewModel.processRecordedAudio(file, dur, "", "")
                                            },
                                            onPickAudioFile = { uri -> viewModel.processPickedAudioUri(uri, "", "") },
                                            onPickPdfFile = { uri -> viewModel.importCurriculumPdf(uri, "") },
                                            onOpenLectures = { activeDestination = WorkspaceDestination.LECTURES },
                                            onOpenPlanner = { activeDestination = WorkspaceDestination.PLANNER },
                                            onOpenNews = { activeDestination = WorkspaceDestination.NEWS },
                                            onOpenAssistant = { activeDestination = WorkspaceDestination.ASSISTANT },
                                            onDismissAiState = viewModel::resetAiTaskState
                                        )
                                        WorkspaceDestination.ASSISTANT -> AiAssistantScreen(
                                            messages = assistantMessages,
                                            isBusy = isAssistantBusy,
                                            socraticMode = socraticMode,
                                            availableModels = availableAiModels,
                                            activeModel = activeAiModel,
                                            onSelectActiveModel = viewModel::selectActiveAiModel,
                                            onOpenModelSettings = { showSettingsSheet = true },
                                            onToggleSocraticMode = viewModel::setSocraticMode,
                                            onSendMessage = viewModel::sendAssistantMessage,
                                            onNavigateAction = { actionType ->
                                                activeDestination = when (actionType) {
                                                    AssistantActionType.STUDY_PLANNER -> WorkspaceDestination.PLANNER
                                                    AssistantActionType.CAMPUS_NEWS -> WorkspaceDestination.NEWS
                                                    AssistantActionType.LECTURES -> WorkspaceDestination.LECTURES
                                                    AssistantActionType.PDFS -> WorkspaceDestination.PDFS
                                                }
                                            },
                                            onClearChat = viewModel::clearAssistantChat
                                        )
                                        WorkspaceDestination.LECTURES -> LecturesScreen(
                                            foldersState = foldersState,
                                            lecturesState = lecturesState,
                                            aiTaskState = aiTaskState,
                                            e2eeEnabled = remotePrefs?.e2eeEnabled ?: false,
                                            isE2eeUnlocked = isE2eeUnlocked,
                                            isOnline = isOnline,
                                            recordedPlaybackState = recordedPlaybackState,
                                            onCreateFolder = { name, hex -> viewModel.createFolder(name, hex) },
                                            onDeleteFolder = viewModel::deleteFolder,
                                            onProcessAudioFile = viewModel::processPickedAudioUri,
                                            onProcessRecordedAudio = viewModel::processRecordedAudio,
                                            onProcessTextLecture = viewModel::processLectureText,
                                            onTranscribePendingNow = viewModel::transcribePendingLectureNow,
                                            onToggleRecordedAudio = viewModel::toggleRecordedAudio,
                                            onUnlockE2ee = viewModel::unlockCloudE2ee,
                                            onDismissAiState = viewModel::resetAiTaskState,
                                            onOpenLecture = { lec -> openLectureId = lec.id }
                                        )
                                        WorkspaceDestination.PDFS -> PdfLibraryScreen(
                                            pdfsState = pdfsState,
                                            aiTaskState = aiTaskState,
                                            isPdfLocal = viewModel::isPdfAvailableLocally,
                                            onImportPdf = { uri -> viewModel.importCurriculumPdf(uri, "") },
                                            onDeletePdf = viewModel::deletePdf,
                                            onDismissAiState = viewModel::resetAiTaskState,
                                            onOpenPdfChat = { pdf -> openPdfId = pdf.id }
                                        )
                                        WorkspaceDestination.PLANNER -> StudyPlannerScreen(
                                            scheduleState = scheduleState,
                                            aiTaskState = aiTaskState,
                                            pendingImportedSlots = pendingImportedSlots,
                                            isImportingTimetable = isImportingTimetable,
                                            onGenerateAiPlan = viewModel::generateAiStudyPlan,
                                            onImportTimetableUri = { uri -> viewModel.importTimetableFromMedia(uri) },
                                            onCommitImportedTimetable = viewModel::commitImportedTimetable,
                                            onDismissImportedTimetable = viewModel::dismissPendingImportedSlots,
                                            onAddManualSession = viewModel::addManualStudySession,
                                            onEditSession = viewModel::editStudySession,
                                            onToggleCompleted = viewModel::toggleSessionCompleted,
                                            onToggleReminder = viewModel::toggleSessionReminder,
                                            onDeleteSession = viewModel::deleteStudySession,
                                            onDismissAiState = viewModel::resetAiTaskState
                                        )
                                        WorkspaceDestination.NEWS -> CampusNewsScreen(
                                            sourcesState = newsSourcesState,
                                            articlesState = newsArticlesState,
                                            aiTaskState = aiTaskState,
                                            onAddSource = viewModel::addAndFetchNewsSource,
                                            onRefreshSource = viewModel::refreshNewsSource,
                                            onDeleteSource = viewModel::deleteNewsSource,
                                            onToggleBookmark = viewModel::toggleArticleBookmark,
                                            onDismissAiState = viewModel::resetAiTaskState
                                        )
                                    }
                                }
                            }

                            if (audioPlaybackState.isActive) {
                                AudioOverviewMiniPlayer(
                                    playbackState = audioPlaybackState,
                                    onTogglePlayPause = viewModel::toggleAudioPlayPause,
                                    onCycleSpeed = viewModel::cycleAudioSpeed,
                                    onSkipNext = viewModel::skipAudioNext,
                                    onSkipPrevious = viewModel::skipAudioPrevious,
                                    onClose = viewModel::stopAudioOverview,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                                )
                            }
                        }
                    }
                }

                if (isWide) {
                    Row(modifier = Modifier.fillMaxSize()) {
                        AnimatedVisibility(
                            visible = desktopSidebarOpen,
                            enter = fadeIn(tween(200)) + expandHorizontally(tween(200)),
                            exit = fadeOut(tween(200)) + shrinkHorizontally(tween(200))
                        ) {
                            Row {
                                RafiqSidebarContent(
                                    activeDestination = activeDestination,
                                    recentLectures = lecturesList.take(6),
                                    recentPdfs = pdfsList.take(3),
                                    userEmail = userEmail,
                                    isAiThinking = isAnyAiBusy,
                                    onSelectDestination = { dest -> activeDestination = dest },
                                    onOpenSearch = { showSmartSearch = true },
                                    onOpenLecture = { lec -> openLectureId = lec.id },
                                    onOpenPdf = { pdf -> openPdfId = pdf.id },
                                    onOpenSettings = { showSettingsSheet = true },
                                    modifier = Modifier
                                        .width(268.dp)
                                        .fillMaxHeight()
                                        .background(MaterialTheme.colorScheme.surface)
                                        .safeDrawingPadding()
                                )
                                VerticalDivider(color = MaterialTheme.colorScheme.outline)
                            }
                        }
                        Box(modifier = Modifier.weight(1f)) {
                            workspaceScaffold()
                        }
                    }
                } else {
                    ModalNavigationDrawer(
                        drawerState = drawerState,
                        drawerContent = {
                            ModalDrawerSheet(
                                drawerContainerColor = MaterialTheme.colorScheme.surface,
                                modifier = Modifier.width(292.dp)
                            ) {
                                RafiqSidebarContent(
                                    activeDestination = activeDestination,
                                    recentLectures = lecturesList.take(6),
                                    recentPdfs = pdfsList.take(3),
                                    userEmail = userEmail,
                                    isAiThinking = isAnyAiBusy,
                                    onSelectDestination = { dest ->
                                        activeDestination = dest
                                        scope.launch { drawerState.close() }
                                    },
                                    onOpenSearch = {
                                        scope.launch { drawerState.close() }
                                        showSmartSearch = true
                                    },
                                    onOpenLecture = { lec ->
                                        scope.launch { drawerState.close() }
                                        openLectureId = lec.id
                                    },
                                    onOpenPdf = { pdf ->
                                        scope.launch { drawerState.close() }
                                        openPdfId = pdf.id
                                    },
                                    onOpenSettings = {
                                        scope.launch { drawerState.close() }
                                        showSettingsSheet = true
                                    },
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                    ) {
                        workspaceScaffold()
                    }
                }
            }
        }
    }

    if (showSettingsSheet) {
        SettingsBottomSheet(
            userEmail = userEmail,
            nightReadingMode = nightReadingMode,
            readingFontScale = readingFontScale,
            e2eeEnabled = remotePrefs?.e2eeEnabled ?: false,
            isE2eeUnlocked = isE2eeUnlocked,
            customModels = customAiModels,
            activeModel = activeAiModel,
            onToggleNightReading = viewModel::setNightReadingMode,
            onFontScaleChange = viewModel::setReadingFontScale,
            onEnableE2ee = viewModel::enableCloudE2ee,
            onUnlockE2ee = viewModel::unlockCloudE2ee,
            onSelectActiveModel = viewModel::selectActiveAiModel,
            onSaveCustomModel = viewModel::saveCustomAiModel,
            onDeleteCustomModel = viewModel::deleteCustomAiModel,
            onSignOut = {
                showSettingsSheet = false
                signOutUser(credentialManager, scope)
            },
            onDismiss = { showSettingsSheet = false }
        )
    }

    if (rapidReviewState.isVisible) {
        RapidReviewOverlayDialog(
            state = rapidReviewState,
            onRetry = {
                rapidReviewState.candidate?.let { viewModel.startRapidReview(it) }
            },
            onComplete = viewModel::completeRapidReview,
            onDismiss = viewModel::dismissRapidReview
        )
    }
}

@Composable
private fun RafiqSidebarContent(
    activeDestination: WorkspaceDestination,
    recentLectures: List<Lecture>,
    recentPdfs: List<CurriculumPdf>,
    userEmail: String,
    isAiThinking: Boolean,
    onSelectDestination: (WorkspaceDestination) -> Unit,
    onOpenSearch: () -> Unit,
    onOpenLecture: (Lecture) -> Unit,
    onOpenPdf: (CurriculumPdf) -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.padding(horizontal = 14.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Brand + New Workspace
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                RafiqLogoMark(
                    modifier = Modifier.size(30.dp),
                    isThinking = isAiThinking
                )
                Text(
                    text = "رفيق",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }

            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { onSelectDestination(WorkspaceDestination.HOME) }
                    .testTag("sidebar_new_button")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = ThinIcons.Plus,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp)
                    )
                    Text("جديد", style = MaterialTheme.typography.labelMedium)
                }
            }
        }

        // Primary Destinations
        SidebarNavRow(
            icon = ThinIcons.Search,
            label = "بحث ذكي",
            selected = false,
            onClick = onOpenSearch
        )
        listOf(
            WorkspaceDestination.ASSISTANT,
            WorkspaceDestination.LECTURES,
            WorkspaceDestination.PDFS,
            WorkspaceDestination.PLANNER,
            WorkspaceDestination.NEWS
        ).forEach { dest ->
            SidebarNavRow(
                icon = dest.icon,
                label = dest.label,
                selected = activeDestination == dest,
                onClick = { onSelectDestination(dest) },
                modifier = Modifier.testTag("nav_tab_${dest.name.lowercase()}")
            )
        }

        HorizontalDivider(
            color = MaterialTheme.colorScheme.outline,
            modifier = Modifier.padding(vertical = 6.dp)
        )

        // Recent History (Lectures & PDFs)
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (recentLectures.isNotEmpty() || recentPdfs.isNotEmpty()) {
                item {
                    Text(
                        text = "الأخيرة",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }
            items(recentLectures, key = { "lec_${it.id}" }) { lec ->
                SidebarHistoryRow(
                    title = lec.title,
                    onClick = { onOpenLecture(lec) }
                )
            }
            items(recentPdfs, key = { "pdf_${it.id}" }) { pdf ->
                SidebarHistoryRow(
                    title = pdf.title,
                    onClick = { onOpenPdf(pdf) }
                )
            }
        }

        // Bottom Account / Settings Pill
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .clickable(onClick = onOpenSettings)
                .testTag("sidebar_settings_row")
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = userEmail.ifBlank { "الحساب" },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Icon(
                    imageVector = ThinIcons.Sliders,
                    contentDescription = "الإعدادات",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@Composable
private fun SidebarNavRow(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = if (selected) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent,
        shape = RoundedCornerShape(12.dp),
        modifier = modifier
            .fillMaxWidth()
            .height(44.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.titleMedium,
                color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun SidebarHistoryRow(
    title: String,
    onClick: () -> Unit
) {
    Surface(
        color = Color.Transparent,
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .height(40.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
