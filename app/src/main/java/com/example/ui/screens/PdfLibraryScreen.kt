package com.example.ui.screens

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.AiModelOption
import com.example.data.model.BuiltInAiModels
import com.example.data.model.ChatMessage
import com.example.data.model.CurriculumPdf
import com.example.data.model.LectureReviewState
import com.example.data.model.StudyAssistState
import com.example.media.AudioPlaybackState
import com.example.ui.components.MasteryBadgeChip
import com.example.ui.components.ModelSwitcherBottomSheet
import com.example.ui.components.RafiqAiEntrance
import com.example.ui.components.RafiqLogoMark
import com.example.ui.components.SocraticChatComposer
import com.example.ui.components.ThinIcons
import com.example.ui.components.formatItemShortDate
import com.example.ui.viewmodel.AiTaskState
import com.example.ui.viewmodel.SyncState

private val PAGE_CITATION_REGEX = Regex("""\[?\(?(?:ص|صفحة|page|p\.)\s*(\d+)\)?\]?""", RegexOption.IGNORE_CASE)

private data class PdfCitationPreviewRequest(
    val pageNumber: Int,
    val quotedSnippet: String
)

@Composable
fun PdfLibraryScreen(
    pdfsState: SyncState<List<CurriculumPdf>>,
    aiTaskState: AiTaskState,
    isPdfLocal: (CurriculumPdf) -> Boolean,
    onImportPdf: (Uri) -> Unit,
    onDeletePdf: (CurriculumPdf) -> Unit,
    onDismissAiState: () -> Unit,
    onOpenPdfChat: (CurriculumPdf) -> Unit
) {
    val pdfPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            onImportPdf(uri)
        }
    }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 680.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = ThinIcons.Document,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Text("المناهج", style = MaterialTheme.typography.titleLarge)
                        }

                        Button(
                            onClick = { pdfPickerLauncher.launch(arrayOf("application/pdf")) },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.secondary,
                                contentColor = MaterialTheme.colorScheme.onSecondary
                            ),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("upload_pdf_button")
                        ) {
                            Icon(ThinIcons.Plus, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("رفع PDF")
                        }
                    }
                }
            }

            if (aiTaskState !is AiTaskState.Idle) {
                item {
                    AiStatusBanner(state = aiTaskState, onDismiss = onDismissAiState)
                }
            }

            when (pdfsState) {
                is SyncState.Loading -> {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(36.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(strokeWidth = 2.dp)
                        }
                    }
                }
                is SyncState.Error -> {
                    item {
                        Text(pdfsState.message, color = MaterialTheme.colorScheme.error)
                    }
                }
                is SyncState.Ready -> {
                    if (pdfsState.data.isEmpty()) {
                        item {
                            EmptyMinimalState(
                                icon = ThinIcons.Document,
                                title = "لا توجد ملفات PDF"
                            )
                        }
                    } else {
                        items(pdfsState.data, key = { it.id }) { pdf ->
                            val localAvailable = isPdfLocal(pdf)
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(18.dp))
                                    .clickable { onOpenPdfChat(pdf) }
                                    .testTag("pdf_card_${pdf.id}")
                            ) {
                                Column(
                                    modifier = Modifier.padding(18.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Text(
                                                text = if (pdf.pageCount > 0) "${pdf.pageCount} صفحة" else "PDF",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                            if (localAvailable) {
                                                Icon(
                                                    imageVector = ThinIcons.Lock,
                                                    contentDescription = "محفوظ على الجهاز",
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.size(14.dp)
                                                )
                                            }
                                        }
                                        IconButton(onClick = { onDeletePdf(pdf) }) {
                                            Icon(
                                                Icons.Rounded.DeleteOutline,
                                                contentDescription = "حذف",
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                    Text(pdf.title, style = MaterialTheme.typography.titleLarge)
                                    Text(
                                        text = pdf.summary,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 3,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = formatItemShortDate(pdf.createdAt),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        MasteryBadgeChip(masteryPercent = pdf.masteryPercent)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfChatScreen(
    pdf: CurriculumPdf,
    messages: List<ChatMessage>,
    reviewState: LectureReviewState = LectureReviewState(),
    assistState: StudyAssistState,
    audioPlaybackState: AudioPlaybackState,
    isStreaming: Boolean,
    socraticMode: Boolean,
    availableModels: List<AiModelOption> = BuiltInAiModels.defaults,
    activeModel: AiModelOption = BuiltInAiModels.defaults.first(),
    onSelectActiveModel: (String) -> Unit = {},
    onOpenModelSettings: () -> Unit = {},
    onToggleSocraticMode: (Boolean) -> Unit,
    isLocalAvailable: Boolean,
    onAskQuestion: (String) -> Unit,
    onGenerateFlashcards: () -> Unit = {},
    onGenerateQuiz: () -> Unit = {},
    onRenderPdfPage: suspend (Int) -> Bitmap?,
    onListenSummary: () -> Unit,
    onToggleAudioPlayPause: () -> Unit,
    onCycleAudioSpeed: () -> Unit,
    onSkipAudioNext: () -> Unit,
    onSkipAudioPrevious: () -> Unit,
    onCloseAudioPlayer: () -> Unit,
    onGenerateMindMap: (Boolean) -> Unit,
    onStartQuickExam: (Boolean) -> Unit,
    onRecordMastery: (Long) -> Unit = {},
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    var selectedTab by remember { mutableIntStateOf(0) }
    var input by remember { mutableStateOf("") }
    var previewCitation by remember { mutableStateOf<PdfCitationPreviewRequest?>(null) }
    var showMindMap by remember(pdf.id) { mutableStateOf(false) }
    var showMindMapDialog by remember { mutableStateOf(false) }
    var showQuickExamDialog by remember { mutableStateOf(false) }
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
                        Text(pdf.title, maxLines = 1, style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = if (isLocalAvailable) "الملف الكامل متاح" else "الملخص متاح",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("pdf_chat_back_button")) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "رجوع")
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
                        text = { Text("اسأل المنهج", maxLines = 1) },
                        modifier = Modifier.testTag("pdf_chat_tab")
                    )
                    Tab(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        text = { Text("مراجعة ذكية", maxLines = 1) },
                        modifier = Modifier.testTag("pdf_smart_review_tab")
                    )
                }

                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    when (selectedTab) {
                        0 -> {
                            Column(modifier = Modifier.fillMaxSize()) {
                                LazyColumn(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxWidth(),
                                    contentPadding = PaddingValues(20.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    item {
                                        RafiqAiEntrance {
                                            Surface(
                                                color = MaterialTheme.colorScheme.surface,
                                                shape = RoundedCornerShape(18.dp),
                                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Column(
                                                    modifier = Modifier.padding(18.dp),
                                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                                ) {
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.SpaceBetween,
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                                            Icon(
                                                                imageVector = ThinIcons.Spark,
                                                                contentDescription = null,
                                                                tint = MaterialTheme.colorScheme.primary,
                                                                modifier = Modifier.size(16.dp)
                                                            )
                                                            Spacer(modifier = Modifier.width(8.dp))
                                                            Text("ملخص المنهج", style = MaterialTheme.typography.titleMedium)
                                                        }
                                                        ListenSummaryHeaderButton(
                                                            isLoading = assistState.isGeneratingAudio,
                                                            onClick = onListenSummary,
                                                            modifier = Modifier.testTag("pdf_listen_summary_button")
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
                                                        textTag = "pdf_summary_text_mode",
                                                        mindMapTag = "pdf_summary_mindmap_mode"
                                                    )
                                                    AnimatedContent(
                                                        targetState = showMindMap,
                                                        transitionSpec = { fadeIn() togetherWith fadeOut() },
                                                        label = "pdf_summary_mindmap_toggle"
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
                                                            Text(pdf.summary, style = MaterialTheme.typography.bodyMedium)
                                                        }
                                                    }
                                                    StudyAssistActionRow(
                                                        isGeneratingExam = assistState.isGeneratingExam,
                                                        examTag = "pdf_quick_exam_button",
                                                        onOpenQuickExam = {
                                                            showQuickExamDialog = true
                                                            onStartQuickExam(false)
                                                        }
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    items(messages, key = { it.id }) { msg ->
                                        if (msg.isFromUser) {
                                            ChatBubble(message = msg)
                                        } else {
                                            CitedPdfAnswerBubble(
                                                message = msg,
                                                onCitationClick = { page, snippet ->
                                                    previewCitation = PdfCitationPreviewRequest(
                                                        pageNumber = page,
                                                        quotedSnippet = snippet
                                                    )
                                                }
                                            )
                                        }
                                    }
                                }

                                SocraticChatComposer(
                                    value = input,
                                    onValueChange = { input = it },
                                    defaultPlaceholder = "اسأل عن المنهج...",
                                    socraticMode = socraticMode,
                                    onToggleSocraticMode = onToggleSocraticMode,
                                    isStreaming = isStreaming,
                                    onSend = {
                                        onAskQuestion(input)
                                        input = ""
                                    },
                                    inputTestTag = "pdf_question_input",
                                    sendTestTag = "send_pdf_question_button",
                                    socraticSwitchTestTag = "pdf_socratic_mode_switch",
                                    activeModelName = activeModel.displayName,
                                    isCustomModel = activeModel.isCustom,
                                    onModelPillClick = { showModelSwitcher = true }
                                )
                            }
                        }
                        1 -> {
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

    previewCitation?.let { citation ->
        PdfCitationBottomSheet(
            pageNumber = citation.pageNumber,
            quotedSnippet = citation.quotedSnippet,
            isLocalAvailable = isLocalAvailable,
            onRenderPdfPage = onRenderPdfPage,
            onDismiss = { previewCitation = null }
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
}

@Composable
private fun CitedPdfAnswerBubble(
    message: ChatMessage,
    onCitationClick: (Int, String) -> Unit
) {
    val parsed = remember(message.text) {
        val pages = mutableSetOf<Int>()
        val snippets = mutableMapOf<Int, String>()
        val builder = buildAnnotatedString {
            var lastIdx = 0
            PAGE_CITATION_REGEX.findAll(message.text).forEach { match ->
                val page = match.groupValues.getOrNull(1)?.toIntOrNull()
                if (page != null && page > 0) {
                    if (match.range.first > lastIdx) {
                        append(message.text.substring(lastIdx, match.range.first))
                    }
                    pages.add(page)
                    if (!snippets.containsKey(page)) {
                        snippets[page] = extractSnippetForCitation(message.text, match.range.first)
                    }
                    append(" ")
                    appendInlineContent("cite_$page", "[ص $page]")
                    lastIdx = match.range.last + 1
                }
            }
            if (lastIdx < message.text.length) {
                append(message.text.substring(lastIdx))
            }
        }
        Triple(builder, pages.toList(), snippets.toMap())
    }

    val annotatedText = parsed.first
    val citedPages = parsed.second
    val snippetsByPage = parsed.third

    val inlineContentMap = remember(citedPages) {
        citedPages.associate { page ->
            val label = "ص $page"
            val widthSp = (label.length * 9 + 20).coerceAtLeast(44).sp
            "cite_$page" to InlineTextContent(
                placeholder = Placeholder(
                    width = widthSp,
                    height = 24.sp,
                    placeholderVerticalAlign = PlaceholderVerticalAlign.Center
                )
            ) {
                CitationPill(
                    pageNumber = page,
                    onClick = {
                        onCitationClick(page, snippetsByPage[page].orEmpty())
                    }
                )
            }
        }
    }

    RafiqAiEntrance {
        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.CenterEnd
        ) {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.widthIn(max = 380.dp)
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (!message.isFromUser && message.text == "...") {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            RafiqLogoMark(
                                modifier = Modifier.size(20.dp),
                                isThinking = true,
                                showContainer = false
                            )
                            Text(
                                text = "جارٍ البحث في المنهج...",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    } else {
                        Text(
                            text = annotatedText,
                            inlineContent = inlineContentMap,
                            color = MaterialTheme.colorScheme.onSurface,
                            style = MaterialTheme.typography.bodyLarge
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CitationPill(
    pageNumber: Int,
    onClick: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .testTag("pdf_citation_chip_$pageNumber")
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
        ) {
            Text(
                text = "ص $pageNumber",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 11.sp
                ),
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1
            )
        }
    }
}

private fun extractSnippetForCitation(fullText: String, citationStartIndex: Int): String {
    val lineStart = fullText.lastIndexOf('\n', startIndex = (citationStartIndex - 1).coerceAtLeast(0))
        .let { if (it < 0) 0 else it + 1 }
    val lineEnd = fullText.indexOf('\n', startIndex = citationStartIndex)
        .let { if (it < 0) fullText.length else it }
    val rawLine = fullText.substring(lineStart, lineEnd)
        .replace(PAGE_CITATION_REGEX, "")
        .trim()
        .removePrefix("•")
        .trim()
    return rawLine.ifBlank {
        fullText.replace(PAGE_CITATION_REGEX, "").trim().take(240)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PdfCitationBottomSheet(
    pageNumber: Int,
    quotedSnippet: String,
    isLocalAvailable: Boolean,
    onRenderPdfPage: suspend (Int) -> Bitmap?,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var bitmap by remember(pageNumber) { mutableStateOf<Bitmap?>(null) }
    var isLoading by remember(pageNumber) { mutableStateOf(true) }

    LaunchedEffect(pageNumber) {
        isLoading = true
        bitmap = onRenderPdfPage(pageNumber)
        isLoading = false
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CitationPill(pageNumber = pageNumber, onClick = {})
                    Text(
                        text = "المصدر المقتبس من صفحة $pageNumber",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "إغلاق")
                }
            }

            if (quotedSnippet.isNotBlank()) {
                Surface(
                    color = MaterialTheme.colorScheme.background,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "المقتطف المرتبط بالإجابة",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = quotedSnippet,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 200.dp, max = 420.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.background),
                contentAlignment = Alignment.Center
            ) {
                when {
                    isLoading -> {
                        CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    bitmap != null -> {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState())
                        ) {
                            Image(
                                bitmap = bitmap!!.asImageBitmap(),
                                contentDescription = "صفحة $pageNumber",
                                contentScale = ContentScale.FillWidth,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                    else -> {
                        Text(
                            text = if (isLocalAvailable) {
                                "تعذر عرض صورة الصفحة"
                            } else {
                                "الملف الأصلي غير محفوظ على هذا الجهاز"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(20.dp)
                        )
                    }
                }
            }
        }
    }
}
