package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.data.model.AiModelOption
import com.example.data.model.BuiltInAiModels
import com.example.data.model.SpacedReviewCandidate
import com.example.media.AudioRecorderManager
import com.example.ui.components.HomeRapidReviewCard
import com.example.ui.components.ModelSelectorPill
import com.example.ui.components.ModelSwitcherBottomSheet
import com.example.ui.components.RafiqAiEntrance
import com.example.ui.components.RafiqLogoMark
import com.example.ui.components.ThinIcons
import com.example.ui.viewmodel.AiTaskState
import kotlinx.coroutines.delay
import java.io.File

/**
 * Claude / ChatGPT-inspired centered prompt and action canvas.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomeWorkspaceScreen(
    aiTaskState: AiTaskState,
    aiQuickAnswer: String?,
    isSearching: Boolean,
    dueReviewCandidate: SpacedReviewCandidate? = null,
    availableModels: List<AiModelOption> = BuiltInAiModels.defaults,
    activeModel: AiModelOption = BuiltInAiModels.defaults.first(),
    onSelectActiveModel: (String) -> Unit = {},
    onOpenModelSettings: () -> Unit = {},
    onStartRapidReview: (SpacedReviewCandidate) -> Unit = {},
    onAskSmartPrompt: (String) -> Unit,
    onSummarizeText: (String) -> Unit,
    onProcessRecordedAudio: (File, Long) -> Unit,
    onPickAudioFile: (Uri) -> Unit,
    onPickPdfFile: (Uri) -> Unit,
    onOpenLectures: () -> Unit,
    onOpenPlanner: () -> Unit,
    onOpenNews: () -> Unit,
    onOpenAssistant: () -> Unit = {},
    onDismissAiState: () -> Unit
) {
    val context = LocalContext.current
    val recorder = remember(context) { AudioRecorderManager(context) }
    var promptText by remember { mutableStateOf("") }
    var showModelSwitcher by remember { mutableStateOf(false) }
    var isRecording by remember { mutableStateOf(false) }
    var isPaused by remember { mutableStateOf(false) }
    var showRecorderSheet by remember { mutableStateOf(false) }
    var recordingSeconds by remember { mutableLongStateOf(0L) }
    val waveform = remember { mutableStateListOf<Float>().apply { repeat(32) { add(0.08f) } } }

    DisposableEffect(Unit) {
        onDispose { recorder.stopSilently() }
    }

    LaunchedEffect(isRecording, isPaused) {
        if (isRecording) {
            var tick = 0
            while (isRecording) {
                delay(125L)
                if (!isPaused) {
                    val amp = recorder.getMaxAmplitudeNormalized()
                    if (waveform.size >= 32) waveform.removeAt(0)
                    waveform.add(amp)
                    tick++
                    if (tick % 8 == 0) recordingSeconds += 1L
                }
            }
        } else {
            recordingSeconds = 0L
        }
    }

    val startHomeRecording: () -> Unit = {
        recorder.startRecording().onSuccess {
            recordingSeconds = 0L
            isPaused = false
            isRecording = true
            showRecorderSheet = true
        }
    }

    val stopHomeRecording: () -> Unit = {
        isRecording = false
        isPaused = false
        showRecorderSheet = false
        recorder.stopRecording()?.let { (f, dur) ->
            onProcessRecordedAudio(f, dur)
        }
    }

    val toggleHomePause: () -> Unit = {
        if (isPaused) {
            if (recorder.resumeRecording()) isPaused = false
        } else {
            if (recorder.pauseRecording()) isPaused = true
        }
    }

    val micPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            startHomeRecording()
        }
    }

    val audioPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) onPickAudioFile(uri) }

    val pdfPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) onPickPdfFile(uri) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .padding(horizontal = 20.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 620.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(24.dp)
        ) {
            // Centered Brand Mark & Concise Heading
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                RafiqLogoMark(
                    modifier = Modifier.size(46.dp),
                    isThinking = (aiTaskState is AiTaskState.Busy) || isSearching
                )
                Text(
                    text = "بمَ نبدأ اليوم؟",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    textAlign = TextAlign.Center
                )
            }

            if (aiTaskState !is AiTaskState.Idle) {
                RafiqAiEntrance {
                    AiStatusBanner(state = aiTaskState, onDismiss = onDismissAiState)
                }
            }

            if (!aiQuickAnswer.isNullOrBlank() || isSearching) {
                RafiqAiEntrance {
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(18.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (isSearching) {
                            Row(
                                modifier = Modifier.padding(18.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                RafiqLogoMark(
                                    modifier = Modifier.size(20.dp),
                                    isThinking = true,
                                    showContainer = false
                                )
                                Text(
                                    text = "جارٍ التفكير...",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        } else {
                            Text(
                                text = aiQuickAnswer.orEmpty(),
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(18.dp)
                            )
                        }
                    }
                }
            }

            // Sleek Floating Prompt Composer
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(24.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {

                    BasicTextField(
                        value = promptText,
                        onValueChange = { promptText = it },
                        textStyle = MaterialTheme.typography.bodyLarge.copy(
                            color = MaterialTheme.colorScheme.onSurface
                        ),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        maxLines = 5,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .testTag("home_prompt_input"),
                        decorationBox = { inner ->
                            if (promptText.isEmpty()) {
                                Text(
                                    text = "اسأل في محاضراتك، أو الصق نصاً لتلخيصه...",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            inner()
                        }
                    )

                    if (promptText.length > 60) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        onSummarizeText(promptText)
                                        promptText = ""
                                    }
                            ) {
                                Text(
                                    text = "تلخيص النص",
                                    style = MaterialTheme.typography.labelMedium,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            IconButton(
                                onClick = {
                                    if (isRecording) {
                                        showRecorderSheet = true
                                    } else {
                                        val hasMic = ContextCompat.checkSelfPermission(
                                            context,
                                            Manifest.permission.RECORD_AUDIO
                                        ) == PackageManager.PERMISSION_GRANTED
                                        if (hasMic) {
                                            startHomeRecording()
                                        } else {
                                            micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                        }
                                    }
                                },
                                modifier = Modifier
                                    .size(40.dp)
                                    .testTag("home_record_button")
                            ) {
                                Icon(
                                    imageVector = if (isRecording) ThinIcons.AudioWave else ThinIcons.Mic,
                                    contentDescription = "تسجيل صوتي",
                                    tint = if (isRecording) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                            IconButton(
                                onClick = { audioPicker.launch(arrayOf("audio/*")) },
                                modifier = Modifier.size(40.dp)
                            ) {
                                Icon(
                                    imageVector = ThinIcons.AudioWave,
                                    contentDescription = "ملف صوتي",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                            IconButton(
                                onClick = { pdfPicker.launch(arrayOf("application/pdf")) },
                                modifier = Modifier.size(40.dp)
                            ) {
                                Icon(
                                    imageVector = ThinIcons.Document,
                                    contentDescription = "رفع PDF",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ModelSelectorPill(
                                activeModelName = activeModel.displayName,
                                isCustom = activeModel.isCustom,
                                onClick = { showModelSwitcher = true },
                                testTag = "home_model_selector_pill"
                            )

                            Surface(
                                color = if (promptText.isNotBlank()) {
                                    MaterialTheme.colorScheme.secondary
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant
                                },
                                shape = CircleShape,
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .clickable(enabled = promptText.isNotBlank()) {
                                        onAskSmartPrompt(promptText)
                                        promptText = ""
                                    }
                                    .testTag("home_send_button")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = ThinIcons.SendArrow,
                                        contentDescription = "إرسال",
                                        tint = if (promptText.isNotBlank()) {
                                            MaterialTheme.colorScheme.onSecondary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Minimalist Quick Action Pills (Max 2-3 words each)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                WorkspaceActionChip(
                    icon = ThinIcons.Spark,
                    label = "المساعد الذكي",
                    onClick = onOpenAssistant
                )
                WorkspaceActionChip(
                    icon = ThinIcons.AudioWave,
                    label = "تفريغ محاضرة",
                    onClick = onOpenLectures
                )
                WorkspaceActionChip(
                    icon = ThinIcons.Document,
                    label = "اسأل PDF",
                    onClick = { pdfPicker.launch(arrayOf("application/pdf")) }
                )
                WorkspaceActionChip(
                    icon = ThinIcons.Calendar,
                    label = "جدول المذاكرة",
                    onClick = onOpenPlanner
                )
                WorkspaceActionChip(
                    icon = ThinIcons.News,
                    label = "أخبار الجامعة",
                    onClick = onOpenNews
                )
            }

            if (dueReviewCandidate != null) {
                Spacer(modifier = Modifier.height(4.dp))
                HomeRapidReviewCard(
                    candidate = dueReviewCandidate,
                    onStartClick = { onStartRapidReview(dueReviewCandidate) }
                )
            }
        }

        if (isRecording && !showRecorderSheet) {
            MinimizedRecorderPill(
                recordingSeconds = recordingSeconds,
                isPaused = isPaused,
                onExpand = { showRecorderSheet = true },
                onTogglePause = toggleHomePause,
                onStop = stopHomeRecording,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .widthIn(max = 520.dp)
                    .padding(bottom = 16.dp)
            )
        }
    }

    if (isRecording && showRecorderSheet) {
        AudioRecorderBottomSheet(
            recordingSeconds = recordingSeconds,
            isPaused = isPaused,
            waveform = waveform,
            onTogglePause = toggleHomePause,
            onMinimize = { showRecorderSheet = false },
            onStopAndTranscribe = stopHomeRecording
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
private fun WorkspaceActionChip(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier
            .height(40.dp)
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}
