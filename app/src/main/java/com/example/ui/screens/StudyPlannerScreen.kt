package com.example.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.example.data.model.SessionType
import com.example.data.model.StudySession
import com.example.notifications.NotificationChannels
import com.example.ui.components.ThinIcons
import com.example.ui.viewmodel.AiTaskState
import com.example.ui.viewmodel.SyncState
import java.util.Calendar

private val ARABIC_DAYS = listOf(
    6L to "السبت",
    7L to "الأحد",
    1L to "الاثنين",
    2L to "الثلاثاء",
    3L to "الأربعاء",
    4L to "الخميس",
    5L to "الجمعة"
)

private fun currentArabicDayOfWeek(): Long {
    return when (Calendar.getInstance().get(Calendar.DAY_OF_WEEK)) {
        Calendar.SATURDAY -> 6L
        Calendar.SUNDAY -> 7L
        Calendar.MONDAY -> 1L
        Calendar.TUESDAY -> 2L
        Calendar.WEDNESDAY -> 3L
        Calendar.THURSDAY -> 4L
        Calendar.FRIDAY -> 5L
        else -> 6L
    }
}

@Composable
fun StudyPlannerScreen(
    scheduleState: SyncState<List<StudySession>>,
    aiTaskState: AiTaskState,
    onGenerateAiPlan: (String, String) -> Unit,
    onAddManualSession: (String, String, Long, String, String, SessionType, Boolean, String) -> Unit,
    onToggleCompleted: (StudySession) -> Unit,
    onToggleReminder: (StudySession) -> Unit,
    onDeleteSession: (String) -> Unit,
    onDismissAiState: () -> Unit
) {
    val context = LocalContext.current
    var hasNotifPermission by remember {
        mutableStateOf(NotificationChannels.hasNotificationPermission(context))
    }
    val notifPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasNotifPermission = granted
    }

    var selectedDay by remember { mutableLongStateOf(currentArabicDayOfWeek()) }
    var showAiPlannerDialog by remember { mutableStateOf(false) }
    var showManualDialog by remember { mutableStateOf(false) }

    val sessions = (scheduleState as? SyncState.Ready)?.data.orEmpty()
    val daysWithSessions = remember(sessions) {
        sessions.map { it.dayOfWeek }.toSet()
    }
    val daySessions = remember(sessions, selectedDay) {
        sessions.filter { it.dayOfWeek == selectedDay }.sortedBy { it.startTime }
    }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .widthIn(max = 680.dp)
                .fillMaxSize()
        ) {
            // Top Header + Manual Session Action
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = ARABIC_DAYS.firstOrNull { it.first == selectedDay }?.second ?: "الجدول",
                    style = MaterialTheme.typography.titleLarge
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!hasNotifPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        OutlinedButton(
                            onClick = { notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) },
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.height(40.dp)
                        ) {
                            Icon(
                                Icons.Rounded.NotificationsActive,
                                contentDescription = "تفعيل التنبيهات",
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }

                    OutlinedButton(
                        onClick = { showManualDialog = true },
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .height(40.dp)
                            .testTag("add_manual_session_button")
                    ) {
                        Icon(ThinIcons.Plus, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("جلسة")
                    }
                }
            }

            // Horizontal Weekdays Strip with Activity Dots
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ARABIC_DAYS.forEach { (dayNum, dayLabel) ->
                    val isSelected = selectedDay == dayNum
                    val hasSessions = dayNum in daysWithSessions
                    Surface(
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.surfaceVariant
                        } else {
                            MaterialTheme.colorScheme.surface
                        },
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(
                            width = 1.dp,
                            color = if (isSelected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.outline
                            }
                        ),
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { selectedDay = dayNum }
                            .testTag("planner_day_$dayNum")
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Text(
                                text = dayLabel,
                                style = MaterialTheme.typography.labelLarge,
                                color = if (isSelected) {
                                    MaterialTheme.colorScheme.onSurface
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                            Box(
                                modifier = Modifier
                                    .size(5.dp)
                                    .clip(CircleShape)
                                    .background(
                                        when {
                                            hasSessions && isSelected -> MaterialTheme.colorScheme.primary
                                            hasSessions -> MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)
                                            else -> Color.Transparent
                                        }
                                    )
                            )
                        }
                    }
                }
            }

            if (aiTaskState !is AiTaskState.Idle) {
                Box(modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
                    AiStatusBanner(state = aiTaskState, onDismiss = onDismissAiState)
                }
            }

            // Timeline Content
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(
                    start = 20.dp,
                    end = 20.dp,
                    top = 14.dp,
                    bottom = 96.dp
                ),
                verticalArrangement = Arrangement.spacedBy(0.dp)
            ) {
                when (scheduleState) {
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
                            Text(scheduleState.message, color = MaterialTheme.colorScheme.error)
                        }
                    }
                    is SyncState.Ready -> {
                        if (daySessions.isEmpty()) {
                            item {
                                EmptyMinimalState(
                                    icon = ThinIcons.Calendar,
                                    title = "لا توجد جلسات في هذا اليوم"
                                )
                            }
                        } else {
                            itemsIndexed(daySessions, key = { _, s -> s.id }) { idx, session ->
                                TimelineSessionRow(
                                    session = session,
                                    isLast = idx == daySessions.lastIndex,
                                    onToggleCompleted = { onToggleCompleted(session) },
                                    onToggleReminder = { onToggleReminder(session) },
                                    onDelete = { onDeleteSession(session.id) }
                                )
                            }
                        }
                    }
                }
            }
        }

        // Floating Bottom AI Schedule Button
        ExtendedFloatingActionButton(
            onClick = {
                if (!hasNotifPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
                showAiPlannerDialog = true
            },
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            shape = RoundedCornerShape(18.dp),
            icon = {
                Icon(ThinIcons.Spark, contentDescription = null, modifier = Modifier.size(18.dp))
            },
            text = {
                Text("تنظيم ذكي بالـ AI")
            },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 20.dp)
                .testTag("generate_study_plan_button")
        )
    }

    if (showAiPlannerDialog) {
        AiStudyPlanDialog(
            onDismiss = { showAiPlannerDialog = false },
            onGenerate = { timetable, goal ->
                onGenerateAiPlan(timetable, goal)
                showAiPlannerDialog = false
            }
        )
    }

    if (showManualDialog) {
        AddManualSessionDialog(
            initialDay = selectedDay,
            onDismiss = { showManualDialog = false },
            onAdd = { title, course, day, start, end, type, remind, notes ->
                onAddManualSession(title, course, day, start, end, type, remind, notes)
                selectedDay = day
                showManualDialog = false
            }
        )
    }
}

@Composable
private fun TimelineSessionRow(
    session: StudySession,
    isLast: Boolean,
    onToggleCompleted: () -> Unit,
    onToggleReminder: () -> Unit,
    onDelete: () -> Unit
) {
    val type = SessionType.fromRaw(session.sessionType)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Time Column
        Column(
            modifier = Modifier
                .width(52.dp)
                .padding(top = 6.dp),
            horizontalAlignment = Alignment.End
        ) {
            Text(
                text = session.startTime,
                style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = session.endTime,
                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // Timeline Connector Rail & Dot
        Column(
            modifier = Modifier.fillMaxHeight(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(modifier = Modifier.height(10.dp))
            Surface(
                color = if (session.completed) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    MaterialTheme.colorScheme.primary
                },
                shape = CircleShape,
                modifier = Modifier.size(10.dp)
            ) {}
            if (!isLast) {
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .weight(1f)
                        .background(MaterialTheme.colorScheme.outline)
                )
            }
        }

        // Session Card
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            modifier = Modifier
                .weight(1f)
                .padding(bottom = 14.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Checkbox(
                    checked = session.completed,
                    onCheckedChange = { onToggleCompleted() }
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(
                        text = type.labelAr,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = session.title,
                        style = MaterialTheme.typography.titleMedium,
                        textDecoration = if (session.completed) TextDecoration.LineThrough else null
                    )
                    if (session.courseName.isNotBlank() || session.notes.isNotBlank()) {
                        Text(
                            text = listOf(session.courseName, session.notes)
                                .filter { it.isNotBlank() }
                                .joinToString(" — "),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                IconButton(onClick = onToggleReminder) {
                    Icon(
                        imageVector = if (session.reminderEnabled) {
                            Icons.Rounded.NotificationsActive
                        } else {
                            Icons.Rounded.NotificationsOff
                        },
                        contentDescription = "تبديل التنبيه",
                        tint = if (session.reminderEnabled) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(onClick = onDelete) {
                    Icon(
                        Icons.Rounded.DeleteOutline,
                        contentDescription = "حذف الجلسة",
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun AiStudyPlanDialog(
    onDismiss: () -> Unit,
    onGenerate: (String, String) -> Unit
) {
    var timetable by remember { mutableStateOf("") }
    var goal by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text("تنظيم جدول المذاكرة") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = timetable,
                    onValueChange = { timetable = it },
                    placeholder = { Text("اكتب مواعيد محاضراتك...") },
                    minLines = 4,
                    maxLines = 6,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = goal,
                    onValueChange = { goal = it },
                    placeholder = { Text("الأولويات (اختياري)") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onGenerate(timetable, goal) },
                enabled = timetable.isNotBlank()
            ) {
                Text("إنشاء")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("إلغاء") }
        }
    )
}

@Composable
private fun AddManualSessionDialog(
    initialDay: Long,
    onDismiss: () -> Unit,
    onAdd: (String, String, Long, String, String, SessionType, Boolean, String) -> Unit
) {
    var title by remember { mutableStateOf("") }
    var course by remember { mutableStateOf("") }
    var dayOfWeek by remember { mutableLongStateOf(initialDay) }
    var startTime by remember { mutableStateOf("18:00") }
    var endTime by remember { mutableStateOf("19:30") }
    var sessionType by remember { mutableStateOf(SessionType.STUDY) }
    var reminderEnabled by remember { mutableStateOf(true) }
    var notes by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text("إضافة جلسة") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    placeholder = { Text("العنوان") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = course,
                    onValueChange = { course = it },
                    placeholder = { Text("المادة") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ARABIC_DAYS.forEach { (num, label) ->
                        FilterChip(
                            selected = dayOfWeek == num,
                            onClick = { dayOfWeek = num },
                            label = { Text(label) }
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = startTime,
                        onValueChange = { startTime = it },
                        placeholder = { Text("من") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = endTime,
                        onValueChange = { endTime = it },
                        placeholder = { Text("إلى") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SessionType.entries.forEach { st ->
                        FilterChip(
                            selected = sessionType == st,
                            onClick = { sessionType = st },
                            label = { Text(st.labelAr) }
                        )
                    }
                }
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    placeholder = { Text("ملاحظات") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("تفعيل التنبيه")
                    Switch(checked = reminderEnabled, onCheckedChange = { reminderEnabled = it })
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onAdd(title, course, dayOfWeek, startTime, endTime, sessionType, reminderEnabled, notes) },
                enabled = title.isNotBlank()
            ) {
                Text("إضافة")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("إلغاء") }
        }
    )
}
