package com.example.ui.screens

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.ChatMessage
import com.example.data.model.CurriculumPdf
import com.example.data.model.StudyAssistState
import com.example.media.AudioPlaybackState
import com.example.ui.components.MasteryBadgeChip
import com.example.ui.components.RafiqLogoMark
import com.example.ui.components.SocraticChatComposer
import com.example.ui.components.ThinIcons
import com.example.ui.components.formatItemShortDate
import com.example.ui.viewmodel.AiTaskState
import com.example.ui.viewmodel.SyncState

private val PAGE_CITATION_REGEX = Regex("""\[?\(?ص\s*(\d+)\)?\]?""")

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
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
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
    assistState: StudyAssistState,
    audioPlaybackState: AudioPlaybackState,
    isStreaming: Boolean,
    socraticMode: Boolean,
    onToggleSocraticMode: (Boolean) -> Unit,
    isLocalAvailable: Boolean,
    onAskQuestion: (String) -> Unit,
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
    var input by remember { mutableStateOf("") }
    var previewPageNumber by remember { mutableStateOf<Int?>(null) }
    var showMindMapDialog by remember { mutableStateOf(false) }
    var showQuickExamDialog by remember { mutableStateOf(false) }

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
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item {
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
                                Text(pdf.summary, style = MaterialTheme.typography.bodyMedium)
                                StudyAssistActionRow(
                                    isGeneratingAudio = assistState.isGeneratingAudio,
                                    isGeneratingMindMap = assistState.isGeneratingMindMap,
                                    isGeneratingExam = assistState.isGeneratingExam,
                                    listenTag = "pdf_listen_summary_button",
                                    mindMapTag = "pdf_mind_map_button",
                                    examTag = "pdf_quick_exam_button",
                                    onListenSummary = onListenSummary,
                                    onOpenMindMap = {
                                        showMindMapDialog = true
                                        onGenerateMindMap(false)
                                    },
                                    onOpenQuickExam = {
                                        showQuickExamDialog = true
                                        onStartQuickExam(false)
                                    }
                                )
                            }
                        }
                    }

                    items(messages, key = { it.id }) { msg ->
                        if (msg.isFromUser) {
                            ChatBubble(message = msg)
                        } else {
                            CitedPdfAnswerBubble(
                                message = msg,
                                onPageClick = { page -> previewPageNumber = page }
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
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                    )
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
                    socraticSwitchTestTag = "pdf_socratic_mode_switch"
                )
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

    previewPageNumber?.let { pageNum ->
        PdfPagePreviewDialog(
            pageNumber = pageNum,
            isLocalAvailable = isLocalAvailable,
            onRenderPdfPage = onRenderPdfPage,
            onDismiss = { previewPageNumber = null }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CitedPdfAnswerBubble(
    message: ChatMessage,
    onPageClick: (Int) -> Unit
) {
    val citedPages = remember(message.text) {
        PAGE_CITATION_REGEX.findAll(message.text)
            .mapNotNull { it.groupValues.getOrNull(1)?.toIntOrNull() }
            .distinct()
            .toList()
    }
    val cleanedText = remember(message.text) {
        message.text
            .replace(PAGE_CITATION_REGEX, "")
            .replace(Regex(" {2,}"), " ")
            .trim()
    }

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
                verticalArrangement = Arrangement.spacedBy(10.dp)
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
                        text = cleanedText.ifBlank { message.text },
                        color = MaterialTheme.colorScheme.onSurface,
                        style = MaterialTheme.typography.bodyLarge
                    )
                }

                if (citedPages.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        citedPages.forEach { page ->
                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer,
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(
                                    1.dp,
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)
                                ),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { onPageClick(page) }
                                    .testTag("pdf_citation_chip_$page")
                            ) {
                                Text(
                                    text = "ص $page",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PdfPagePreviewDialog(
    pageNumber: Int,
    isLocalAvailable: Boolean,
    onRenderPdfPage: suspend (Int) -> Bitmap?,
    onDismiss: () -> Unit
) {
    var bitmap by remember(pageNumber) { mutableStateOf<Bitmap?>(null) }
    var isLoading by remember(pageNumber) { mutableStateOf(true) }

    LaunchedEffect(pageNumber) {
        isLoading = true
        bitmap = onRenderPdfPage(pageNumber)
        isLoading = false
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(20.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
                .widthIn(max = 560.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "صفحة $pageNumber",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "إغلاق")
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 240.dp, max = 520.dp)
                        .clip(RoundedCornerShape(12.dp))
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
                                    "تعذر عرض الصفحة"
                                } else {
                                    "الملف غير محفوظ على هذا الجهاز"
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
}
