package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.data.model.Folder
import com.example.data.model.Lecture
import com.example.data.model.LectureSourceType
import com.example.data.model.LectureTranscriptionStatus
import com.example.media.AudioRecorderManager
import com.example.media.RecordedPlaybackState
import com.example.ui.components.MasteryBadgeChip
import com.example.ui.components.RafiqAiEntrance
import com.example.ui.components.RafiqLogoMark
import com.example.ui.components.ThinIcons
import com.example.ui.components.formatItemShortDate
import com.example.ui.viewmodel.AiTaskState
import com.example.ui.viewmodel.SyncState
import kotlinx.coroutines.delay

@Composable
fun LecturesScreen(
    foldersState: SyncState<List<Folder>>,
    lecturesState: SyncState<List<Lecture>>,
    aiTaskState: AiTaskState,
    e2eeEnabled: Boolean,
    isE2eeUnlocked: Boolean,
    isOnline: Boolean = true,
    recordedPlaybackState: RecordedPlaybackState = RecordedPlaybackState(),
    onCreateFolder: (String, String) -> Unit,
    onDeleteFolder: (String) -> Unit,
    onProcessAudioFile: (Uri, String, String) -> Unit,
    onProcessRecordedAudio: (java.io.File, Long, String, String) -> Unit,
    onProcessTextLecture: (String, String, String) -> Unit,
    onTranscribePendingNow: (Lecture) -> Unit = {},
    onToggleRecordedAudio: (Lecture) -> Unit = {},
    onUnlockE2ee: (String) -> Boolean,
    onDismissAiState: () -> Unit,
    onOpenLecture: (Lecture) -> Unit
) {
    val context = LocalContext.current
    val recorder = remember(context) { AudioRecorderManager(context) }
    var isRecording by remember { mutableStateOf(false) }
    var isPaused by remember { mutableStateOf(false) }
    var showRecorderSheet by remember { mutableStateOf(false) }
    var recordingSeconds by remember { mutableLongStateOf(0L) }
    val waveform = remember { mutableStateListOf<Float>().apply { repeat(32) { add(0.08f) } } }

    var selectedFolderId by remember { mutableStateOf("") }
    var titleHint by remember { mutableStateOf("") }
    var showNewFolderDialog by remember { mutableStateOf(false) }
    var showPasteTextDialog by remember { mutableStateOf(false) }
    var showUnlockDialog by remember { mutableStateOf(false) }
    var micPermissionError by remember { mutableStateOf(false) }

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
                    if (tick % 8 == 0) {
                        recordingSeconds += 1L
                    }
                }
            }
        } else {
            recordingSeconds = 0L
        }
    }

    val startFreshRecording: () -> Unit = {
        recorder.startRecording().onSuccess {
            recordingSeconds = 0L
            isPaused = false
            isRecording = true
            showRecorderSheet = true
        }
    }

    val stopAndProcessRecording: () -> Unit = {
        isRecording = false
        isPaused = false
        showRecorderSheet = false
        val result = recorder.stopRecording()
        if (result != null) {
            onProcessRecordedAudio(result.first, result.second, selectedFolderId, titleHint)
            titleHint = ""
        }
    }

    val togglePauseRecording: () -> Unit = {
        if (isPaused) {
            if (recorder.resumeRecording()) isPaused = false
        } else {
            if (recorder.pauseRecording()) isPaused = true
        }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            micPermissionError = false
            startFreshRecording()
        } else {
            micPermissionError = true
        }
    }

    val audioPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            onProcessAudioFile(uri, selectedFolderId, titleHint)
            titleHint = ""
        }
    }

    val folders = (foldersState as? SyncState.Ready)?.data.orEmpty()
    val lectures = (lecturesState as? SyncState.Ready)?.data.orEmpty()
    val filteredLectures = remember(lectures, selectedFolderId) {
        if (selectedFolderId.isBlank()) lectures else lectures.filter { it.folderId == selectedFolderId }
    }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 680.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(
                start = 20.dp,
                end = 20.dp,
                top = 16.dp,
                bottom = if (isRecording && !showRecorderSheet) 92.dp else 20.dp
            ),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                CaptureLecturePanel(
                    isRecording = isRecording,
                    titleHint = titleHint,
                    onTitleHintChange = { titleHint = it },
                    micPermissionError = micPermissionError,
                    onStartOrOpenRecorder = {
                        if (isRecording) {
                            showRecorderSheet = true
                        } else {
                            val hasPerm = ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.RECORD_AUDIO
                            ) == PackageManager.PERMISSION_GRANTED
                            if (hasPerm) {
                                micPermissionError = false
                                startFreshRecording()
                            } else {
                                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            }
                        }
                    },
                    onPickAudioFile = { audioPickerLauncher.launch(arrayOf("audio/*")) },
                    onPasteText = { showPasteTextDialog = true }
                )
            }

            if (aiTaskState !is AiTaskState.Idle) {
                item {
                    AiStatusBanner(state = aiTaskState, onDismiss = onDismissAiState)
                }
            }

            if (e2eeEnabled && !isE2eeUnlocked) {
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = ThinIcons.Lock,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = "المحتوى مقفل",
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = { showUnlockDialog = true }) {
                                Text("فتح")
                            }
                        }
                    }
                }
            }

            item {
                FoldersStrip(
                    folders = folders,
                    selectedFolderId = selectedFolderId,
                    onSelectFolder = { selectedFolderId = it },
                    onAddFolderClick = { showNewFolderDialog = true },
                    onDeleteFolder = onDeleteFolder
                )
            }

            when (lecturesState) {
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
                        Text(
                            text = lecturesState.message,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
                is SyncState.Ready -> {
                    if (filteredLectures.isEmpty()) {
                        item {
                            EmptyMinimalState(
                                icon = ThinIcons.AudioWave,
                                title = "لا توجد محاضرات بعد"
                            )
                        }
                    } else {
                        items(filteredLectures, key = { it.id }) { lecture ->
                            val folderName = folders.firstOrNull { it.id == lecture.folderId }?.name
                            val isPlayingThis = recordedPlaybackState.activeLectureId == lecture.id &&
                                recordedPlaybackState.isPlaying
                            LectureSummaryCard(
                                lecture = lecture,
                                folderName = folderName,
                                isOnline = isOnline,
                                isPlayingAudio = isPlayingThis,
                                onTranscribeNow = { onTranscribePendingNow(lecture) },
                                onTogglePlayAudio = { onToggleRecordedAudio(lecture) },
                                onClick = { onOpenLecture(lecture) }
                            )
                        }
                    }
                }
            }
        }

        if (isRecording && !showRecorderSheet) {
            MinimizedRecorderPill(
                recordingSeconds = recordingSeconds,
                isPaused = isPaused,
                onExpand = { showRecorderSheet = true },
                onTogglePause = togglePauseRecording,
                onStop = stopAndProcessRecording,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .widthIn(max = 520.dp)
                    .padding(horizontal = 20.dp, vertical = 16.dp)
            )
        }
    }

    if (isRecording && showRecorderSheet) {
        AudioRecorderBottomSheet(
            recordingSeconds = recordingSeconds,
            isPaused = isPaused,
            waveform = waveform,
            onTogglePause = togglePauseRecording,
            onMinimize = { showRecorderSheet = false },
            onStopAndTranscribe = stopAndProcessRecording
        )
    }

    if (showNewFolderDialog) {
        CreateFolderDialog(
            onDismiss = { showNewFolderDialog = false },
            onConfirm = { name, hex ->
                onCreateFolder(name, hex)
                showNewFolderDialog = false
            }
        )
    }

    if (showPasteTextDialog) {
        PasteLectureTextDialog(
            initialTitle = titleHint,
            onDismiss = { showPasteTextDialog = false },
            onSubmit = { title, text ->
                onProcessTextLecture(text, selectedFolderId, title)
                titleHint = ""
                showPasteTextDialog = false
            }
        )
    }

    if (showUnlockDialog) {
        UnlockVaultDialog(
            onDismiss = { showUnlockDialog = false },
            onUnlock = { pass ->
                if (onUnlockE2ee(pass)) {
                    showUnlockDialog = false
                }
            }
        )
    }
}

@Composable
private fun CaptureLecturePanel(
    isRecording: Boolean,
    titleHint: String,
    onTitleHintChange: (String) -> Unit,
    micPermissionError: Boolean,
    onStartOrOpenRecorder: () -> Unit,
    onPickAudioFile: () -> Unit,
    onPasteText: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = ThinIcons.AudioWave,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = "تسجيل وتفريغ",
                    style = MaterialTheme.typography.titleLarge
                )
            }

            OutlinedTextField(
                value = titleHint,
                onValueChange = onTitleHintChange,
                placeholder = { Text("عنوان المحاضرة (اختياري)") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("lecture_title_hint_input")
            )

            if (micPermissionError) {
                Text(
                    text = "اسمح بصلاحية الميكروفون للتسجيل",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onStartOrOpenRecorder,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.secondary,
                        contentColor = MaterialTheme.colorScheme.onSecondary
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1.2f)
                        .height(48.dp)
                        .testTag("record_lecture_button")
                ) {
                    Icon(
                        imageVector = if (isRecording) ThinIcons.AudioWave else ThinIcons.Mic,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (isRecording) "فتح المسجل" else "تسجيل")
                }

                OutlinedButton(
                    onClick = onPickAudioFile,
                    enabled = !isRecording,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("import_audio_button")
                ) {
                    Icon(ThinIcons.AudioWave, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("ملف صوتي", maxLines = 1)
                }

                OutlinedButton(
                    onClick = onPasteText,
                    enabled = !isRecording,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("paste_lecture_text_button")
                ) {
                    Icon(Icons.Rounded.EditNote, contentDescription = "لصق نص")
                }
            }
        }
    }
}

@Composable
fun AiStatusBanner(
    state: AiTaskState,
    onDismiss: () -> Unit
) {
    RafiqAiEntrance {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            modifier = Modifier.fillMaxWidth()
        ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                when (state) {
                    is AiTaskState.Busy -> {
                        RafiqLogoMark(
                            modifier = Modifier.size(24.dp),
                            isThinking = true,
                            showContainer = false
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(state.statusLabel, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    }
                    is AiTaskState.Done -> {
                        Text(state.message, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        TextButton(onClick = onDismiss) { Text("تم") }
                    }
                    is AiTaskState.Error -> {
                        Text(
                            state.message,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = onDismiss) { Text("إغلاق") }
                    }
                    AiTaskState.Idle -> Unit
                }
            }
            if (state is AiTaskState.Busy) {
                Spacer(modifier = Modifier.height(8.dp))
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant
                )
            }
        }
    }
    }
}

@Composable
fun EmptyMinimalState(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 36.dp, horizontal = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(28.dp)
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun FoldersStrip(
    folders: List<Folder>,
    selectedFolderId: String,
    onSelectFolder: (String) -> Unit,
    onAddFolderClick: () -> Unit,
    onDeleteFolder: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("المجلدات", style = MaterialTheme.typography.titleMedium)
            TextButton(
                onClick = onAddFolderClick,
                modifier = Modifier.testTag("create_folder_chip")
            ) {
                Icon(ThinIcons.Plus, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("مجلد جديد")
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = selectedFolderId.isBlank(),
                onClick = { onSelectFolder("") },
                label = { Text("الكل") },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.surfaceVariant
                )
            )
            folders.forEach { folder ->
                val selected = selectedFolderId == folder.id
                FilterChip(
                    selected = selected,
                    onClick = { onSelectFolder(if (selected) "" else folder.id) },
                    label = { Text(folder.name) },
                    leadingIcon = {
                        Icon(
                            imageVector = ThinIcons.Folder,
                            contentDescription = null,
                            tint = parseHexColor(folder.colorHex, MaterialTheme.colorScheme.primary),
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    trailingIcon = if (selected) {
                        {
                            IconButton(
                                onClick = {
                                    onSelectFolder("")
                                    onDeleteFolder(folder.id)
                                },
                                modifier = Modifier.size(20.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = "حذف المجلد",
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    } else null,
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.surfaceVariant
                    )
                )
            }
        }
    }
}

@Composable
private fun LectureSummaryCard(
    lecture: Lecture,
    folderName: String?,
    isOnline: Boolean,
    isPlayingAudio: Boolean,
    onTranscribeNow: () -> Unit,
    onTogglePlayAudio: () -> Unit,
    onClick: () -> Unit
) {
    val sourceLabel = when (LectureSourceType.fromRaw(lecture.sourceType)) {
        LectureSourceType.RECORDING -> "تسجيل"
        LectureSourceType.AUDIO_FILE -> "ملف صوتي"
        LectureSourceType.TEXT_NOTE -> "ملاحظة"
    }
    val status = lecture.transcriptionStatus
    val isPending = status == LectureTranscriptionStatus.PENDING_TRANSCRIPTION
    val isTranscribing = status == LectureTranscriptionStatus.TRANSCRIBING
    val isFailed = status == LectureTranscriptionStatus.FAILED

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            1.dp,
            if (isPending || isTranscribing) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
            } else {
                MaterialTheme.colorScheme.outline
            }
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .testTag("lecture_card_${lecture.id}")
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
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f, fill = false)
                ) {
                    Text(
                        text = lecture.courseName.ifBlank { sourceLabel },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    if (!folderName.isNullOrBlank()) {
                        Text(
                            text = "• $folderName",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (lecture.encrypted) {
                    Icon(
                        imageVector = ThinIcons.Lock,
                        contentDescription = "مقفل",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            if (isPending || isTranscribing || isFailed) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        color = if (isFailed) {
                            MaterialTheme.colorScheme.error.copy(alpha = 0.12f)
                        } else {
                            MaterialTheme.colorScheme.primaryContainer
                        },
                        shape = RoundedCornerShape(999.dp),
                        border = BorderStroke(
                            1.dp,
                            if (isFailed) {
                                MaterialTheme.colorScheme.error.copy(alpha = 0.35f)
                            } else {
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.32f)
                            }
                        )
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (isTranscribing) {
                                CircularProgressIndicator(
                                    strokeWidth = 1.8.dp,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(11.dp)
                                )
                            } else {
                                Surface(
                                    color = if (isFailed) {
                                        MaterialTheme.colorScheme.error
                                    } else {
                                        MaterialTheme.colorScheme.primary
                                    },
                                    shape = CircleShape,
                                    modifier = Modifier.size(6.dp)
                                ) {}
                            }
                            Text(
                                text = when {
                                    isTranscribing -> "جارٍ التفريغ..."
                                    isFailed -> "تعذر التفريغ"
                                    else -> "بانتظار الإنترنت للتفريغ"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isFailed) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    MaterialTheme.colorScheme.primary
                                }
                            )
                        }
                    }

                    if ((isPending || isFailed) && isOnline) {
                        Surface(
                            color = MaterialTheme.colorScheme.secondary,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .clickable(onClick = onTranscribeNow)
                                .testTag("transcribe_now_${lecture.id}")
                        ) {
                            Text(
                                text = "تفريغ الآن",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSecondary,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }

            Text(
                text = lecture.title,
                style = MaterialTheme.typography.titleLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            Text(
                text = when {
                    isFailed && lecture.transcriptionError.isNotBlank() -> lecture.transcriptionError
                    else -> lecture.summary.ifBlank { lecture.transcript }
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )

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
                        text = formatItemShortDate(lecture.createdAt),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (status == LectureTranscriptionStatus.COMPLETED) {
                        MasteryBadgeChip(masteryPercent = lecture.masteryPercent)
                    } else if (lecture.durationSeconds > 0L) {
                        Text(
                            text = "• %02d:%02d".format(
                                lecture.durationSeconds / 60L,
                                lecture.durationSeconds % 60L
                            ),
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                if (lecture.localAudioPath.isNotBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(999.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .clickable(onClick = onTogglePlayAudio)
                            .testTag("play_offline_audio_${lecture.id}")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = if (isPlayingAudio) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = if (isPlayingAudio) "إيقاف مؤقت" else "تشغيل التسجيل",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = if (isPlayingAudio) "إيقاف" else "تشغيل التسجيل",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CreateFolderDialog(
    onDismiss: () -> Unit,
    onConfirm: (String, String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    val colors = listOf("#6E85F7", "#A8A298", "#5FA896", "#C48A69", "#8E7CE6")
    var selectedHex by remember { mutableStateOf(colors.first()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text("مجلد جديد") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    placeholder = { Text("اسم المجلد") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    colors.forEach { hex ->
                        val c = parseHexColor(hex, MaterialTheme.colorScheme.primary)
                        Surface(
                            color = c,
                            shape = CircleShape,
                            border = if (selectedHex == hex) BorderStroke(
                                2.dp,
                                MaterialTheme.colorScheme.onSurface
                            ) else null,
                            modifier = Modifier
                                .size(30.dp)
                                .clickable { selectedHex = hex }
                        ) {}
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { if (name.isNotBlank()) onConfirm(name, selectedHex) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.secondary,
                    contentColor = MaterialTheme.colorScheme.onSecondary
                ),
                enabled = name.isNotBlank()
            ) {
                Text("حفظ")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("إلغاء") }
        }
    )
}

@Composable
private fun PasteLectureTextDialog(
    initialTitle: String,
    onDismiss: () -> Unit,
    onSubmit: (String, String) -> Unit
) {
    var title by remember { mutableStateOf(initialTitle) }
    var text by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text("تلخيص نص") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    placeholder = { Text("العنوان") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    placeholder = { Text("الصق النص هنا...") },
                    minLines = 5,
                    maxLines = 8,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { if (text.isNotBlank()) onSubmit(title, text) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.secondary,
                    contentColor = MaterialTheme.colorScheme.onSecondary
                ),
                enabled = text.isNotBlank()
            ) {
                Text("تلخيص")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("إلغاء") }
        }
    )
}

@Composable
fun UnlockVaultDialog(
    onDismiss: () -> Unit,
    onUnlock: (String) -> Unit
) {
    var passphrase by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        icon = { Icon(ThinIcons.Lock, contentDescription = null, modifier = Modifier.size(20.dp)) },
        title = { Text("فتح القفل") },
        text = {
            OutlinedTextField(
                value = passphrase,
                onValueChange = { passphrase = it },
                placeholder = { Text("كلمة المرور") },
                visualTransformation = PasswordVisualTransformation(),
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(
                onClick = { onUnlock(passphrase) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.secondary,
                    contentColor = MaterialTheme.colorScheme.onSecondary
                ),
                enabled = passphrase.length >= 4
            ) {
                Text("فتح")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("إلغاء") }
        }
    )
}

fun parseHexColor(hex: String, fallback: Color): Color {
    return try {
        Color(android.graphics.Color.parseColor(hex))
    } catch (_: Exception) {
        fallback
    }
}
