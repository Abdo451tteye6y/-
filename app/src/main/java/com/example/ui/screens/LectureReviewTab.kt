package com.example.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.data.model.FlashcardItem
import com.example.data.model.LectureReviewState
import com.example.data.model.QuizQuestionItem
import com.example.ui.components.RafiqLogoMark
import com.example.ui.components.ThinIcons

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
        // Mode & Generate Controls (Concise, zero extra text)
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
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isFlashSelected) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.surface
                    },
                    contentColor = if (isFlashSelected) {
                        MaterialTheme.colorScheme.onPrimary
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
                Icon(ThinIcons.Spark, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("بطاقات استذكار")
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
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isQuizSelected) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.surface
                    },
                    contentColor = if (isQuizSelected) {
                        MaterialTheme.colorScheme.onPrimary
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
                Icon(Icons.Rounded.CheckCircleOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("اختبار (5 أسئلة)")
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
                            title = "توليد بطاقات استذكار"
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
                            title = "توليد اختبار قصير"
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
    var index by remember(cards) { mutableIntStateOf(0) }
    var isFlipped by remember(cards, index) { mutableStateOf(false) }
    var recalledIds by remember(cards) { mutableStateOf<Set<String>>(emptySet()) }
    var needsReviewIds by remember(cards) { mutableStateOf<Set<String>>(emptySet()) }

    val rotation by animateFloatAsState(
        targetValue = if (isFlipped) 180f else 0f,
        animationSpec = tween(durationMillis = 280),
        label = "flashcard_flip"
    )
    val card = cards[index.coerceIn(0, cards.lastIndex)]

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "${index + 1} / ${cards.size}",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            TextButton(onClick = onRegenerate) {
                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("تجديد")
            }
        }

        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(22.dp),
            border = BorderStroke(
                width = 1.dp,
                color = if (isFlipped) MaterialTheme.colorScheme.primary.copy(alpha = 0.5f) else MaterialTheme.colorScheme.outline
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(240.dp)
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
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = if (showingBack) "الإجابة" else "السؤال",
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

        if (isFlipped) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        recalledIds = recalledIds - card.id
                        needsReviewIds = needsReviewIds + card.id
                        val evaluated = (recalledIds + needsReviewIds).size.coerceAtLeast(1)
                        onMasteryUpdated((recalledIds.size * 100L) / evaluated)
                        if (index < cards.lastIndex) index++
                    },
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                ) {
                    Text("مراجعة لاحقاً")
                }
                Button(
                    onClick = {
                        needsReviewIds = needsReviewIds - card.id
                        recalledIds = recalledIds + card.id
                        val evaluated = (recalledIds + needsReviewIds).size.coerceAtLeast(1)
                        onMasteryUpdated((recalledIds.size * 100L) / evaluated)
                        if (index < cards.lastIndex) index++
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                ) {
                    Text("تذكرتها")
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(
                onClick = { if (index > 0) index-- },
                enabled = index > 0,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
            ) {
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null)
                Spacer(modifier = Modifier.width(4.dp))
                Text("السابق")
            }
            OutlinedButton(
                onClick = { if (index < cards.lastIndex) index++ },
                enabled = index < cards.lastIndex,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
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
    var selectedOption by remember(questions, index) { mutableIntStateOf(-1) }
    var score by remember(questions) { mutableIntStateOf(0) }
    var finished by remember(questions) { mutableStateOf(false) }

    LaunchedEffect(finished, questions) {
        if (finished && questions.isNotEmpty()) {
            onQuizFinished(((score * 100L) / questions.size.coerceAtLeast(1)).coerceIn(0L, 100L))
        }
    }

    if (finished) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(20.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    text = "$score / ${questions.size}",
                    style = MaterialTheme.typography.displaySmall,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "النتيجة النهائية",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = {
                            index = 0
                            score = 0
                            selectedOption = -1
                            finished = false
                        },
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("إعادة المحاولة")
                    }
                    Button(
                        onClick = onRegenerate,
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("اختبار جديد")
                    }
                }
            }
        }
        return
    }

    val q = questions[index.coerceIn(0, questions.lastIndex)]
    val answered = selectedOption != -1
    val correctGreen = Color(0xFF34A853)

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "${index + 1} / ${questions.size}",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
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
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(q.question, style = MaterialTheme.typography.titleMedium)

                q.options.forEachIndexed { optIdx, optionText ->
                    val isSelected = selectedOption == optIdx
                    val isCorrect = optIdx == q.correctIndex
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
                                selectedOption = optIdx
                                if (optIdx == q.correctIndex) score++
                            }
                    ) {
                        Text(
                            text = optionText,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                        )
                    }
                }

                if (answered && q.explanation.isNotBlank()) {
                    Text(
                        text = q.explanation,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        if (answered) {
            Button(
                onClick = {
                    if (index < questions.lastIndex) {
                        index++
                    } else {
                        finished = true
                    }
                },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                Text(if (index < questions.lastIndex) "التالي" else "عرض النتيجة")
            }
        }
    }
}
