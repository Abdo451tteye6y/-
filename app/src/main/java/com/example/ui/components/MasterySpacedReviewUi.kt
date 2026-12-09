package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.RapidReviewOverlayState
import com.example.data.model.SpacedReviewCandidate
import com.google.firebase.Timestamp
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Locale

fun formatItemShortDate(timestamp: Timestamp?): String {
    val date = timestamp?.toDate() ?: return "اليوم"
    val formatter = SimpleDateFormat("d MMM", Locale("ar"))
    return formatter.format(date)
}

@Composable
fun MasteryBadgeChip(
    masteryPercent: Long,
    modifier: Modifier = Modifier
) {
    val pct = masteryPercent.coerceIn(0L, 100L)
    val highMastery = pct >= 80L
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = modifier.testTag("mastery_badge_$pct")
    ) {
        Text(
            text = "إتقان $pct%",
            style = MaterialTheme.typography.labelSmall,
            color = if (highMastery) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
        )
    }
}

@Composable
fun HomeRapidReviewCard(
    candidate: SpacedReviewCandidate,
    onStartClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    RafiqAiEntrance(modifier = modifier) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(18.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("home_rapid_review_card")
        ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = "مراجعة اليوم (٣ دقائق)",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = candidate.title,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Button(
                onClick = onStartClick,
                shape = RoundedCornerShape(12.dp),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.secondary,
                    contentColor = MaterialTheme.colorScheme.onSecondary
                ),
                modifier = Modifier
                    .height(40.dp)
                    .testTag("start_rapid_review_button")
            ) {
                Text("ابدأ", style = MaterialTheme.typography.labelLarge)
            }
        }
    }
    }
}

@Composable
fun RapidReviewOverlayDialog(
    state: RapidReviewOverlayState,
    onRetry: () -> Unit,
    onComplete: (Long) -> Unit,
    onDismiss: () -> Unit
) {
    if (!state.isVisible) return

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                color = MaterialTheme.colorScheme.background,
                shape = RoundedCornerShape(22.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 560.dp)
            ) {
                val items = state.items
                var remainingSeconds by remember(items) { mutableIntStateOf(180) }
                var currentIndex by remember(items) { mutableIntStateOf(0) }
                var selectedAnswers by remember(items) { mutableStateOf<Map<Int, Int>>(emptyMap()) }
                var cueRevealed by remember(items, currentIndex) { mutableStateOf(false) }
                var isSubmitted by remember(items) { mutableStateOf(false) }
                var recorded by remember(items) { mutableStateOf(false) }

                LaunchedEffect(items, isSubmitted, state.isLoading) {
                    if (!state.isLoading && items.isNotEmpty() && !isSubmitted) {
                        while (remainingSeconds > 0 && !isSubmitted) {
                            delay(1000L)
                            remainingSeconds -= 1
                        }
                        if (remainingSeconds <= 0) {
                            isSubmitted = true
                        }
                    }
                }

                LaunchedEffect(isSubmitted, items) {
                    if (isSubmitted && !recorded && items.isNotEmpty()) {
                        recorded = true
                        val correct = items.indices.count { idx ->
                            selectedAnswers[idx] == items[idx].correctIndex
                        }
                        val scorePct = ((correct * 100L) / items.size.coerceAtLeast(1)).coerceIn(0L, 100L)
                        onComplete(scorePct)
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "مراجعة اليوم (٣ دقائق)",
                                style = MaterialTheme.typography.titleMedium
                            )
                            state.candidate?.title?.let { title ->
                                Text(
                                    text = title,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (!state.isLoading && items.isNotEmpty() && !isSubmitted) {
                                val mins = remainingSeconds / 60
                                val secs = remainingSeconds % 60
                                val timeText = String.format(Locale.US, "%02d:%02d", mins, secs)
                                Surface(
                                    color = MaterialTheme.colorScheme.surface,
                                    shape = RoundedCornerShape(8.dp),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Timer,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Text(
                                            text = timeText,
                                            style = MaterialTheme.typography.labelMedium.copy(
                                                fontFeatureSettings = "tnum"
                                            )
                                        )
                                    }
                                }
                            }
                            IconButton(onClick = onDismiss) {
                                Icon(Icons.Rounded.Close, contentDescription = "إغلاق")
                            }
                        }
                    }

                    when {
                        state.isLoading -> {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 48.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                RafiqLogoMark(
                                    modifier = Modifier.size(40.dp),
                                    isThinking = true,
                                    showContainer = false
                                )
                            }
                        }
                        state.error != null -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = state.error,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.error,
                                    textAlign = TextAlign.Center
                                )
                                TextButton(onClick = onRetry) {
                                    Text("إعادة")
                                }
                            }
                        }
                        isSubmitted && items.isNotEmpty() -> {
                            val correctCount = items.indices.count { idx ->
                                selectedAnswers[idx] == items[idx].correctIndex
                            }
                            val scorePct = ((correctCount * 100L) / items.size.coerceAtLeast(1)).coerceIn(0L, 100L)

                            Surface(
                                color = MaterialTheme.colorScheme.surface,
                                shape = RoundedCornerShape(18.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(24.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = "$correctCount / ${items.size}",
                                        style = MaterialTheme.typography.displaySmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = "نسبة الجلسة: $scorePct%",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            Button(
                                onClick = onDismiss,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.secondary,
                                    contentColor = MaterialTheme.colorScheme.onSecondary
                                ),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                            ) {
                                Text("تم")
                            }
                        }
                        items.isNotEmpty() -> {
                            val idx = currentIndex.coerceIn(0, items.lastIndex)
                            val item = items[idx]
                            val picked = selectedAnswers[idx]
                            val answered = picked != null
                            val correctGreen = Color(0xFF34A853)

                            Text(
                                text = "${idx + 1} / ${items.size}",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            // Compact interactive flashcard cue
                            if (item.cueFront.isNotBlank()) {
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable { cueRevealed = !cueRevealed }
                                ) {
                                    Column(
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = item.cueFront,
                                                style = MaterialTheme.typography.labelLarge,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                            Text(
                                                text = if (cueRevealed) "إخفاء" else "تلميح",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        AnimatedVisibility(visible = cueRevealed && item.cueBack.isNotBlank()) {
                                            Text(
                                                text = item.cueBack,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                    }
                                }
                            }

                            Surface(
                                color = MaterialTheme.colorScheme.surface,
                                shape = RoundedCornerShape(18.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(18.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Text(
                                        text = item.question,
                                        style = MaterialTheme.typography.titleMedium
                                    )

                                    item.options.forEachIndexed { optIdx, optionText ->
                                        val isSelected = picked == optIdx
                                        val isCorrect = optIdx == item.correctIndex
                                        val borderColor = when {
                                            !answered -> MaterialTheme.colorScheme.outline
                                            isCorrect -> correctGreen
                                            isSelected -> MaterialTheme.colorScheme.error
                                            else -> MaterialTheme.colorScheme.outline
                                        }
                                        val bgColor = when {
                                            !answered -> MaterialTheme.colorScheme.background
                                            isCorrect -> correctGreen.copy(alpha = 0.14f)
                                            isSelected -> MaterialTheme.colorScheme.error.copy(alpha = 0.14f)
                                            else -> MaterialTheme.colorScheme.background
                                        }

                                        Surface(
                                            color = bgColor,
                                            shape = RoundedCornerShape(12.dp),
                                            border = BorderStroke(1.dp, borderColor),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(12.dp))
                                                .clickable(enabled = !answered) {
                                                    selectedAnswers = selectedAnswers + (idx to optIdx)
                                                }
                                        ) {
                                            Text(
                                                text = optionText,
                                                style = MaterialTheme.typography.bodyMedium,
                                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                                            )
                                        }
                                    }

                                    if (answered && item.explanation.isNotBlank()) {
                                        Text(
                                            text = item.explanation,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }

                            if (answered) {
                                Button(
                                    onClick = {
                                        if (idx < items.lastIndex) {
                                            currentIndex = idx + 1
                                        } else {
                                            isSubmitted = true
                                        }
                                    },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.secondary,
                                        contentColor = MaterialTheme.colorScheme.onSecondary
                                    ),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                ) {
                                    Text(if (idx < items.lastIndex) "التالي" else "عرض النتيجة")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
