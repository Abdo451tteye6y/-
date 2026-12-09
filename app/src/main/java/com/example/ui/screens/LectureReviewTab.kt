package com.example.ui.screens

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.FlashcardItem
import com.example.data.model.LectureReviewState
import com.example.data.model.QuizQuestionItem
import com.example.ui.components.RafiqAiEntrance
import com.example.ui.components.RafiqLogoMark
import com.example.ui.components.ThinIcons
import kotlinx.coroutines.delay
import java.util.Locale

private enum class ReviewMode { FLASHCARDS, QUIZ }

@Composable
fun LectureReviewTab(
    reviewState: LectureReviewState,
    onGenerateFlashcards: () -> Unit,
    onGenerateQuiz: () -> Unit,
    onRecordMastery: (Long) -> Unit = {}
) {
    var mode by remember { mutableStateOf(ReviewMode.FLASHCARDS) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        // Two Compact Modes
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            val isFlashSelected = mode == ReviewMode.FLASHCARDS
            Button(
                onClick = {
                    mode = ReviewMode.FLASHCARDS
                    if (reviewState.flashcards.isEmpty() && !reviewState.isGenerating) {
                        onGenerateFlashcards()
                    }
                },
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isFlashSelected) {
                        MaterialTheme.colorScheme.secondary
                    } else {
                        MaterialTheme.colorScheme.surface
                    },
                    contentColor = if (isFlashSelected) {
                        MaterialTheme.colorScheme.onSecondary
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    }
                ),
                border = if (isFlashSelected) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("generate_flashcards_button")
            ) {
                Text(
                    text = "بطاقات استذكار",
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            val isQuizSelected = mode == ReviewMode.QUIZ
            Button(
                onClick = {
                    mode = ReviewMode.QUIZ
                    if (reviewState.quizQuestions.isEmpty() && !reviewState.isGenerating) {
                        onGenerateQuiz()
                    }
                },
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isQuizSelected) {
                        MaterialTheme.colorScheme.secondary
                    } else {
                        MaterialTheme.colorScheme.surface
                    },
                    contentColor = if (isQuizSelected) {
                        MaterialTheme.colorScheme.onSecondary
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    }
                ),
                border = if (isQuizSelected) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("generate_quiz_button")
            ) {
                Text(
                    text = "اختبار سريع (٥ دقائق)",
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (reviewState.isGenerating) {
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
        } else if (reviewState.error != null) {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = reviewState.error,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = {
                            if (mode == ReviewMode.FLASHCARDS) onGenerateFlashcards() else onGenerateQuiz()
                        }
                    ) {
                        Text("إعادة")
                    }
                }
            }
        } else {
            when (mode) {
                ReviewMode.FLASHCARDS -> {
                    if (reviewState.flashcards.isEmpty()) {
                        EmptyMinimalState(
                            icon = ThinIcons.Spark,
                            title = "بطاقات استذكار"
                        )
                    } else {
                        FlashcardsDeck(
                            cards = reviewState.flashcards,
                            onRegenerate = onGenerateFlashcards,
                            onMasteryUpdated = onRecordMastery
                        )
                    }
                }
                ReviewMode.QUIZ -> {
                    if (reviewState.quizQuestions.isEmpty()) {
                        EmptyMinimalState(
                            icon = ThinIcons.Spark,
                            title = "اختبار سريع (٥ دقائق)"
                        )
                    } else {
                        QuizDeck(
                            questions = reviewState.quizQuestions,
                            onRegenerate = onGenerateQuiz,
                            onQuizFinished = onRecordMastery
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FlashcardsDeck(
    cards: List<FlashcardItem>,
    onRegenerate: () -> Unit,
    onMasteryUpdated: (Long) -> Unit
) {
    var activeCards by remember(cards) { mutableStateOf(cards) }
    var index by remember(activeCards) { mutableIntStateOf(0) }
    var isFlipped by remember(activeCards, index) { mutableStateOf(false) }
    var recalledIds by remember(cards) { mutableStateOf<Set<String>>(emptySet()) }
    var needsReviewIds by remember(cards) { mutableStateOf<Set<String>>(emptySet()) }
    var deckCompleted by remember(activeCards) { mutableStateOf(false) }

    if (deckCompleted) {
        val evaluated = (recalledIds + needsReviewIds).size.coerceAtLeast(1)
        val masteryPct = (recalledIds.size * 100L) / evaluated
        val reviewOnlyCards = cards.filter { it.id in needsReviewIds }

        RafiqAiEntrance {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text(
                        text = "${recalledIds.size} / ${cards.size}",
                        style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "أعرفها • إتقان $masteryPct%",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (reviewOnlyCards.isNotEmpty()) {
                            OutlinedButton(
                                onClick = {
                                    activeCards = reviewOnlyCards
                                    index = 0
                                    deckCompleted = false
                                },
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                            ) {
                                Text("أحتاج مراجعة (${reviewOnlyCards.size})", maxLines = 1)
                            }
                        } else {
                            OutlinedButton(
                                onClick = {
                                    activeCards = cards
                                    index = 0
                                    deckCompleted = false
                                },
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                            ) {
                                Text("إعادة", maxLines = 1)
                            }
                        }
                        Button(
                            onClick = onRegenerate,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.secondary,
                                contentColor = MaterialTheme.colorScheme.onSecondary
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                        ) {
                            Text("بطاقات جديدة", maxLines = 1)
                        }
                    }
                }
            }
        }
        return
    }

    val safeIndex = index.coerceIn(0, activeCards.lastIndex)
    val card = activeCards[safeIndex]
    val rotation by animateFloatAsState(
        targetValue = if (isFlipped) 180f else 0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "flashcard_flip"
    )

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "${safeIndex + 1} / ${activeCards.size}",
                style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            TextButton(onClick = onRegenerate) {
                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("تجديد")
            }
        }

        RafiqAiEntrance {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(22.dp),
                border = BorderStroke(
                    width = 1.dp,
                    color = if (isFlipped) {
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                    } else {
                        MaterialTheme.colorScheme.outline
                    }
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(236.dp)
                    .graphicsLayer {
                        rotationY = rotation
                        cameraDistance = 12f * density
                    }
                    .clip(RoundedCornerShape(22.dp))
                    .clickable { isFlipped = !isFlipped }
                    .testTag("flashcard_surface")
            ) {
                val showingBack = rotation > 90f
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp)
                        .graphicsLayer {
                            if (showingBack) rotationY = 180f
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = if (showingBack) "الإجابة" else "المفهوم",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = if (showingBack) card.back else card.front,
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }

        // "أعرفها / أحتاج مراجعة" buttons
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            val isMarkedReview = card.id in needsReviewIds
            OutlinedButton(
                onClick = {
                    recalledIds = recalledIds - card.id
                    needsReviewIds = needsReviewIds + card.id
                    val evaluated = (recalledIds + needsReviewIds).size.coerceAtLeast(1)
                    onMasteryUpdated((recalledIds.size * 100L) / evaluated)
                    if (safeIndex < activeCards.lastIndex) {
                        index = safeIndex + 1
                    } else {
                        deckCompleted = true
                    }
                },
                border = BorderStroke(
                    1.dp,
                    if (isMarkedReview) MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)
                    else MaterialTheme.colorScheme.outline
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("flashcard_needs_review_button")
            ) {
                Text("أحتاج مراجعة", maxLines = 1)
            }

            Button(
                onClick = {
                    needsReviewIds = needsReviewIds - card.id
                    recalledIds = recalledIds + card.id
                    val evaluated = (recalledIds + needsReviewIds).size.coerceAtLeast(1)
                    onMasteryUpdated((recalledIds.size * 100L) / evaluated)
                    if (safeIndex < activeCards.lastIndex) {
                        index = safeIndex + 1
                    } else {
                        deckCompleted = true
                    }
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.secondary,
                    contentColor = MaterialTheme.colorScheme.onSecondary
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("flashcard_know_button")
            ) {
                Text("أعرفها", maxLines = 1)
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(
                onClick = { if (safeIndex > 0) index = safeIndex - 1 },
                enabled = safeIndex > 0,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp)
            ) {
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null)
                Spacer(modifier = Modifier.width(4.dp))
                Text("السابق")
            }
            OutlinedButton(
                onClick = { if (safeIndex < activeCards.lastIndex) index = safeIndex + 1 },
                enabled = safeIndex < activeCards.lastIndex,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp)
            ) {
                Text("التالي")
                Spacer(modifier = Modifier.width(4.dp))
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, contentDescription = null)
            }
        }
    }
}

@Composable
private fun QuizDeck(
    questions: List<QuizQuestionItem>,
    onRegenerate: () -> Unit,
    onQuizFinished: (Long) -> Unit
) {
    var index by remember(questions) { mutableIntStateOf(0) }
    var selectedAnswers by remember(questions) { mutableStateOf<Map<Int, Int>>(emptyMap()) }
    var remainingSeconds by remember(questions) { mutableIntStateOf(300) }
    var finished by remember(questions) { mutableStateOf(false) }
    var masteryReported by remember(questions) { mutableStateOf(false) }

    LaunchedEffect(questions, finished) {
        if (!finished && questions.isNotEmpty()) {
            while (remainingSeconds > 0 && !finished) {
                delay(1000L)
                remainingSeconds -= 1
            }
            if (remainingSeconds <= 0) {
                finished = true
            }
        }
    }

    LaunchedEffect(finished, questions) {
        if (finished && !masteryReported && questions.isNotEmpty()) {
            masteryReported = true
            val score = questions.indices.count { idx ->
                selectedAnswers[idx] == questions[idx].correctIndex
            }
            onQuizFinished(((score * 100L) / questions.size.coerceAtLeast(1)).coerceIn(0L, 100L))
        }
    }

    if (finished) {
        val correctCount = questions.indices.count { idx ->
            selectedAnswers[idx] == questions[idx].correctIndex
        }
        val scorePercent = ((correctCount * 100L) / questions.size.coerceAtLeast(1)).coerceIn(0L, 100L)
        val incorrectItems = questions.mapIndexedNotNull { idx, q ->
            if (selectedAnswers[idx] != q.correctIndex) idx to q else null
        }

        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            RafiqAiEntrance {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "$correctCount / ${questions.size}",
                            style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "النتيجة • $scorePercent%",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    index = 0
                                    selectedAnswers = emptyMap()
                                    remainingSeconds = 300
                                    masteryReported = false
                                    finished = false
                                },
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                            ) {
                                Text("إعادة المحاولة")
                            }
                            Button(
                                onClick = onRegenerate,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.secondary,
                                    contentColor = MaterialTheme.colorScheme.onSecondary
                                ),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                            ) {
                                Text("اختبار جديد")
                            }
                        }
                    }
                }
            }

            if (incorrectItems.isNotEmpty()) {
                Text(
                    text = "توضيح الإجابات غير الصحيحة",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                incorrectItems.forEach { (_, item) ->
                    val correctAnswer = item.options.getOrNull(item.correctIndex).orEmpty()
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = item.question,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            if (correctAnswer.isNotBlank()) {
                                Text(
                                    text = "الإجابة الصحيحة: $correctAnswer",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            if (item.explanation.isNotBlank()) {
                                Text(
                                    text = item.explanation,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
        return
    }

    val safeIndex = index.coerceIn(0, questions.lastIndex)
    val q = questions[safeIndex]
    val selectedOption = selectedAnswers[safeIndex]
    val mins = remainingSeconds / 60
    val secs = remainingSeconds % 60
    val timeText = String.format(Locale.US, "%02d:%02d", mins, secs)

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // Calm Countdown Timer + Counter at the top
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "${safeIndex + 1} / ${questions.size}",
                style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.testTag("quiz_countdown_timer")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Timer,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = timeText,
                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            TextButton(onClick = onRegenerate) {
                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("تجديد")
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
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(q.question, style = MaterialTheme.typography.titleMedium)

                q.options.forEachIndexed { optIdx, optionText ->
                    val isSelected = selectedOption == optIdx
                    val borderColor = if (isSelected) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.outline
                    }
                    val bgColor = if (isSelected) {
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                    } else {
                        MaterialTheme.colorScheme.background
                    }

                    Surface(
                        color = bgColor,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, borderColor),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                selectedAnswers = selectedAnswers + (safeIndex to optIdx)
                            }
                    ) {
                        Text(
                            text = optionText,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                        )
                    }
                }
            }
        }

        if (selectedOption != null) {
            Button(
                onClick = {
                    if (safeIndex < questions.lastIndex) {
                        index = safeIndex + 1
                    } else {
                        finished = true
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
                    .testTag("quiz_next_button")
            ) {
                Text(if (safeIndex < questions.lastIndex) "التالي" else "عرض النتيجة")
            }
        }
    }
}
