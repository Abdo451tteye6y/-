package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.automirrored.rounded.Subject
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.ExamQuestionItem
import com.example.data.model.MindMapGraph
import com.example.data.model.MindMapNode
import com.example.ui.components.RafiqLogoMark
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

@Composable
fun MindMapDialog(
    graph: MindMapGraph?,
    isLoading: Boolean,
    error: String?,
    onRegenerate: () -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = MaterialTheme.colorScheme.background,
            shape = RoundedCornerShape(22.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            modifier = Modifier
                .fillMaxSize()
                .padding(14.dp)
        ) {
            var scale by remember(graph) { mutableFloatStateOf(1f) }
            var panOffset by remember(graph) { mutableStateOf(Offset.Zero) }

            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = graph?.title?.ifBlank { "خريطة ذهنية" } ?: "خريطة ذهنية",
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = {
                                scale = 1f
                                panOffset = Offset.Zero
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CenterFocusStrong,
                                contentDescription = "توسيط",
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        IconButton(onClick = onRegenerate, enabled = !isLoading) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "إعادة التوليد",
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.testTag("mind_map_close_button")
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = "إغلاق")
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .clipToBounds()
                        .background(MaterialTheme.colorScheme.background),
                    contentAlignment = Alignment.Center
                ) {
                    when {
                        isLoading -> {
                            RafiqLogoMark(
                                modifier = Modifier.size(44.dp),
                                isThinking = true,
                                showContainer = false
                            )
                        }
                        error != null && graph == null -> {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.padding(24.dp)
                            ) {
                                Text(
                                    text = error,
                                    color = MaterialTheme.colorScheme.error,
                                    textAlign = TextAlign.Center
                                )
                                TextButton(onClick = onRegenerate) { Text("إعادة المحاولة") }
                            }
                        }
                        graph != null && graph.nodes.isNotEmpty() -> {
                            InteractiveMindMapCanvas(
                                graph = graph,
                                scale = scale,
                                panOffset = panOffset,
                                onTransform = { panDelta, zoomFactor ->
                                    scale = (scale * zoomFactor).coerceIn(0.55f, 2.5f)
                                    panOffset += panDelta
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun InteractiveMindMapCanvas(
    graph: MindMapGraph,
    scale: Float,
    panOffset: Offset,
    compact: Boolean = false,
    onTransform: (Offset, Float) -> Unit
) {
    val density = LocalDensity.current
    val r1Px = with(density) { (if (compact) 115.dp else 155.dp).toPx() }
    val r2Px = with(density) { (if (compact) 205.dp else 275.dp).toPx() }
    val lineColor = MaterialTheme.colorScheme.primary

    val layoutPositions = remember(graph, r1Px, r2Px) {
        computeMindMapLayout(graph, r1Px, r2Px)
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(graph) {
                detectTransformGestures { _, pan, zoom, _ ->
                    onTransform(pan, zoom)
                }
            }
    ) {
        val centerX = constraints.maxWidth / 2f
        val centerY = constraints.maxHeight / 2f

        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    translationX = panOffset.x
                    translationY = panOffset.y
                    scaleX = scale
                    scaleY = scale
                }
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                graph.edges.forEach { edge ->
                    val fromRel = layoutPositions[edge.fromId] ?: return@forEach
                    val toRel = layoutPositions[edge.toId] ?: return@forEach
                    val p1 = Offset(centerX + fromRel.x, centerY + fromRel.y)
                    val p2 = Offset(centerX + toRel.x, centerY + toRel.y)
                    val midX = (p1.x + p2.x) / 2f
                    val path = Path().apply {
                        moveTo(p1.x, p1.y)
                        cubicTo(midX, p1.y, midX, p2.y, p2.x, p2.y)
                    }
                    val isRootEdge = graph.nodes.firstOrNull { it.id == edge.fromId }?.level == 0
                    drawPath(
                        path = path,
                        color = if (isRootEdge) lineColor.copy(alpha = 0.85f) else lineColor.copy(alpha = 0.55f),
                        style = Stroke(width = if (isRootEdge) 3.5f else 2.4f, cap = StrokeCap.Round)
                    )
                }
            }

            Layout(
                content = {
                    graph.nodes.forEach { node ->
                        MindMapNodeChip(node = node)
                    }
                },
                modifier = Modifier.fillMaxSize()
            ) { measurables, constraints ->
                val loose = constraints.copy(minWidth = 0, minHeight = 0)
                val placeables = measurables.map { it.measure(loose) }
                layout(constraints.maxWidth, constraints.maxHeight) {
                    placeables.forEachIndexed { idx, placeable ->
                        val node = graph.nodes[idx]
                        val rel = layoutPositions[node.id] ?: Offset.Zero
                        val x = (centerX + rel.x - placeable.width / 2f).roundToInt()
                        val y = (centerY + rel.y - placeable.height / 2f).roundToInt()
                        // Use physical coordinates so RTL direction does not mirror node positions relative to Canvas lines.
                        placeable.place(x, y)
                    }
                }
            }
        }
    }
}

@Composable
private fun MindMapNodeChip(node: MindMapNode) {
    val isRoot = node.level == 0
    val isBranch = node.level == 1

    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(if (isRoot) 16.dp else 12.dp),
        border = BorderStroke(
            width = if (isRoot) 1.5.dp else 1.dp,
            color = when {
                isRoot -> MaterialTheme.colorScheme.primary
                isBranch -> MaterialTheme.colorScheme.primary.copy(alpha = 0.52f)
                else -> MaterialTheme.colorScheme.outline
            }
        ),
        modifier = Modifier.widthIn(min = 68.dp, max = 148.dp)
    ) {
        Text(
            text = node.label,
            style = when {
                isRoot -> MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                isBranch -> MaterialTheme.typography.labelLarge
                else -> MaterialTheme.typography.labelMedium
            },
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
        )
    }
}

private fun computeMindMapLayout(
    graph: MindMapGraph,
    r1Px: Float,
    r2Px: Float
): Map<String, Offset> {
    val positions = mutableMapOf<String, Offset>()
    val root = graph.nodes.firstOrNull { it.level == 0 } ?: graph.nodes.firstOrNull() ?: return positions
    positions[root.id] = Offset.Zero

    val level1 = graph.nodes.filter { it.id != root.id && it.level == 1 }
    val level2 = graph.nodes.filter { it.id != root.id && it.level >= 2 }

    val branchAngles = mutableMapOf<String, Double>()
    val l1Count = level1.size.coerceAtLeast(1)
    level1.forEachIndexed { idx, node ->
        val angle = -PI / 2.0 + (2.0 * PI * idx / l1Count)
        branchAngles[node.id] = angle
        positions[node.id] = Offset(
            x = (r1Px * cos(angle)).toFloat(),
            y = (r1Px * sin(angle)).toFloat()
        )
    }

    val childrenByParent = level2.groupBy { leaf ->
        graph.edges.firstOrNull { it.toId == leaf.id && branchAngles.containsKey(it.fromId) }?.fromId ?: ""
    }

    var orphanCounter = 0
    childrenByParent.forEach { (parentId, leaves) ->
        val parentAngle = branchAngles[parentId]
        if (parentAngle != null) {
            val spread = 0.44
            val start = parentAngle - (spread * (leaves.size - 1) / 2.0)
            leaves.forEachIndexed { i, leaf ->
                val a = start + i * spread
                positions[leaf.id] = Offset(
                    x = (r2Px * cos(a)).toFloat(),
                    y = (r2Px * sin(a)).toFloat()
                )
            }
        } else {
            val totalOrphans = leaves.size.coerceAtLeast(1)
            leaves.forEach { leaf ->
                val a = -PI / 4.0 + (2.0 * PI * orphanCounter / totalOrphans)
                orphanCounter++
                positions[leaf.id] = Offset(
                    x = (r2Px * cos(a)).toFloat(),
                    y = (r2Px * sin(a)).toFloat()
                )
            }
        }
    }

    return positions
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun QuickExamSimulatorDialog(
    questions: List<ExamQuestionItem>,
    isLoading: Boolean,
    error: String?,
    onRegenerate: () -> Unit,
    onDismiss: () -> Unit,
    onExamCompleted: (Long) -> Unit = {}
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = MaterialTheme.colorScheme.background,
            shape = RoundedCornerShape(22.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            modifier = Modifier
                .fillMaxSize()
                .padding(14.dp)
        ) {
            var remainingSeconds by remember(questions) { mutableIntStateOf(300) }
            var currentIndex by remember(questions) { mutableIntStateOf(0) }
            var selectedAnswers by remember(questions) { mutableStateOf<Map<Int, Int>>(emptyMap()) }
            var isSubmitted by remember(questions) { mutableStateOf(false) }
            var masteryReported by remember(questions) { mutableStateOf(false) }

            LaunchedEffect(questions, isSubmitted, isLoading) {
                if (!isLoading && questions.isNotEmpty() && !isSubmitted) {
                    while (remainingSeconds > 0 && !isSubmitted) {
                        delay(1000L)
                        remainingSeconds -= 1
                    }
                    if (remainingSeconds <= 0) {
                        isSubmitted = true
                    }
                }
            }

            LaunchedEffect(isSubmitted, questions) {
                if (isSubmitted && !masteryReported && questions.isNotEmpty()) {
                    masteryReported = true
                    val correctCount = questions.indices.count { idx ->
                        selectedAnswers[idx] == questions[idx].correctIndex
                    }
                    val pct = ((correctCount * 100L) / questions.size.coerceAtLeast(1)).coerceIn(0L, 100L)
                    onExamCompleted(pct)
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Header + Countdown Timer
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("اختبار سريع", style = MaterialTheme.typography.titleMedium)

                    if (!isLoading && questions.isNotEmpty()) {
                        val mins = remainingSeconds / 60
                        val secs = remainingSeconds % 60
                        val timeText = String.format(Locale.US, "%02d:%02d", mins, secs)
                        val lowTime = remainingSeconds < 60 && !isSubmitted

                        Surface(
                            color = if (lowTime) {
                                MaterialTheme.colorScheme.error.copy(alpha = 0.14f)
                            } else {
                                MaterialTheme.colorScheme.surface
                            },
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(
                                1.dp,
                                if (lowTime) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.outline
                            ),
                            modifier = Modifier.testTag("quick_exam_timer")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Timer,
                                    contentDescription = null,
                                    tint = if (lowTime) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = timeText,
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontFeatureSettings = "tnum",
                                        fontWeight = FontWeight.SemiBold
                                    ),
                                    color = if (lowTime) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }

                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "إغلاق")
                    }
                }

                when {
                    isLoading -> {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            contentAlignment = Alignment.Center
                        ) {
                            RafiqLogoMark(
                                modifier = Modifier.size(44.dp),
                                isThinking = true,
                                showContainer = false
                            )
                        }
                    }
                    error != null && questions.isEmpty() -> {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(error, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
                                TextButton(onClick = onRegenerate) { Text("إعادة المحاولة") }
                            }
                        }
                    }
                    questions.isEmpty() -> {
                        Box(modifier = Modifier.weight(1f))
                    }
                    isSubmitted -> {
                        val correctCount = questions.indices.count { idx ->
                            selectedAnswers[idx] == questions[idx].correctIndex
                        }
                        val missedItems = questions.mapIndexedNotNull { idx, q ->
                            val picked = selectedAnswers[idx]
                            if (picked != q.correctIndex) Triple(idx, q, picked) else null
                        }
                        val weakTopics = missedItems.map { it.second.topicTag }.filter { it.isNotBlank() }.distinct()
                        val elapsed = (300 - remainingSeconds).coerceAtLeast(0)
                        val elapsedLabel = String.format(Locale.US, "%02d:%02d", elapsed / 60, elapsed % 60)
                        val correctGreen = Color(0xFF34A853)

                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Surface(
                                color = MaterialTheme.colorScheme.surface,
                                shape = RoundedCornerShape(18.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(20.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = "$correctCount / ${questions.size}",
                                        style = MaterialTheme.typography.displaySmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = "الوقت المستغرق: $elapsedLabel",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    if (weakTopics.isEmpty()) {
                                        Text(
                                            text = "أداء ممتاز في جميع النقاط",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = correctGreen
                                        )
                                    }
                                }
                            }

                            if (weakTopics.isNotEmpty()) {
                                Surface(
                                    color = MaterialTheme.colorScheme.surface,
                                    shape = RoundedCornerShape(18.dp),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Text("نقاط تحتاج مراجعة", style = MaterialTheme.typography.titleSmall)
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            weakTopics.forEach { topic ->
                                                Surface(
                                                    color = MaterialTheme.colorScheme.primaryContainer,
                                                    shape = RoundedCornerShape(8.dp),
                                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f))
                                                ) {
                                                    Text(
                                                        text = topic,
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

                            if (missedItems.isNotEmpty()) {
                                Text("تصحيح الإجابات الخاطئة", style = MaterialTheme.typography.titleSmall)
                                missedItems.forEach { (idx, q, pickedIdx) ->
                                    Surface(
                                        color = MaterialTheme.colorScheme.surface,
                                        shape = RoundedCornerShape(16.dp),
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(16.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Text(
                                                text = "س${idx + 1}: ${q.question}",
                                                style = MaterialTheme.typography.titleSmall
                                            )
                                            Text(
                                                text = "إجابتك: ${pickedIdx?.let { q.options.getOrNull(it) } ?: "لم تتم الإجابة"}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.error
                                            )
                                            Text(
                                                text = "الصحيح: ${q.options.getOrNull(q.correctIndex) ?: ""}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = correctGreen
                                            )
                                            if (q.explanation.isNotBlank()) {
                                                Text(
                                                    text = q.explanation,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    remainingSeconds = 300
                                    selectedAnswers = emptyMap()
                                    currentIndex = 0
                                    isSubmitted = false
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
                    else -> {
                        val q = questions[currentIndex.coerceIn(0, questions.lastIndex)]
                        val picked = selectedAnswers[currentIndex]

                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${currentIndex + 1} / ${questions.size}",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Surface(
                                    color = MaterialTheme.colorScheme.surface,
                                    shape = RoundedCornerShape(8.dp),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                                ) {
                                    Text(
                                        text = q.type.labelAr,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                    )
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

                                    q.options.forEachIndexed { optIdx, optText ->
                                        val isSelected = picked == optIdx
                                        Surface(
                                            color = if (isSelected) {
                                                MaterialTheme.colorScheme.primaryContainer
                                            } else {
                                                MaterialTheme.colorScheme.background
                                            },
                                            shape = RoundedCornerShape(12.dp),
                                            border = BorderStroke(
                                                1.dp,
                                                if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                                            ),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(12.dp))
                                                .clickable {
                                                    selectedAnswers = selectedAnswers + (currentIndex to optIdx)
                                                }
                                        ) {
                                            Text(
                                                text = optText,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = { if (currentIndex > 0) currentIndex-- },
                                enabled = currentIndex > 0,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                            ) {
                                Text("السابق")
                            }
                        Button(
                                onClick = {
                                    if (currentIndex < questions.lastIndex) {
                                        currentIndex++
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
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("quick_exam_next_button")
                            ) {
                                Text(if (currentIndex < questions.lastIndex) "التالي" else "إنهاء الاختبار")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ListenSummaryHeaderButton(
    isLoading: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.background,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(enabled = !isLoading, onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (isLoading) {
                CircularProgressIndicator(
                    strokeWidth = 1.8.dp,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(14.dp)
                )
            } else {
                Icon(
                    imageVector = com.example.ui.components.ThinIcons.AudioWave,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(15.dp)
                )
            }
            Text(
                text = "استماع للملخص",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
        }
    }
}

@Composable
fun SummaryViewModeToggle(
    showMindMap: Boolean,
    onSelectMode: (Boolean) -> Unit,
    textTag: String = "summary_text_mode_button",
    mindMapTag: String = "summary_mindmap_mode_button",
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.background,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            SummaryToggleSegment(
                label = "نص الملخص",
                icon = Icons.AutoMirrored.Rounded.Subject,
                selected = !showMindMap,
                onClick = { onSelectMode(false) },
                modifier = Modifier
                    .weight(1f)
                    .testTag(textTag)
            )
            SummaryToggleSegment(
                label = "خريطة ذهنية",
                icon = com.example.ui.components.ThinIcons.Spark,
                selected = showMindMap,
                onClick = { onSelectMode(true) },
                modifier = Modifier
                    .weight(1f)
                    .testTag(mindMapTag)
            )
        }
    }
}

@Composable
private fun SummaryToggleSegment(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
        shape = RoundedCornerShape(9.dp),
        border = if (selected) {
            BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.65f))
        } else {
            null
        },
        modifier = modifier
            .clip(RoundedCornerShape(9.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 9.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(15.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                ),
                color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun InlineMindMapCanvasCard(
    graph: MindMapGraph?,
    isLoading: Boolean,
    error: String?,
    onRegenerate: () -> Unit,
    onExpandFullscreen: () -> Unit,
    modifier: Modifier = Modifier
) {
    var scale by remember(graph) { mutableFloatStateOf(0.84f) }
    var panOffset by remember(graph) { mutableStateOf(Offset.Zero) }

    Surface(
        color = MaterialTheme.colorScheme.background,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = modifier
            .fillMaxWidth()
            .height(380.dp)
            .clip(RoundedCornerShape(14.dp))
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clipToBounds(),
            contentAlignment = Alignment.Center
        ) {
            when {
                isLoading -> {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.padding(20.dp)
                    ) {
                        RafiqLogoMark(
                            modifier = Modifier.size(40.dp),
                            isThinking = true,
                            showContainer = false
                        )
                        Text(
                            text = "جاري بناء الخريطة الذهنية...",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                error != null && graph == null -> {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(20.dp)
                    ) {
                        Text(
                            text = error,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            textAlign = TextAlign.Center
                        )
                        OutlinedButton(onClick = onRegenerate) {
                            Text("إعادة المحاولة")
                        }
                    }
                }
                graph != null && graph.nodes.isNotEmpty() -> {
                    InteractiveMindMapCanvas(
                        graph = graph,
                        scale = scale,
                        panOffset = panOffset,
                        compact = true,
                        onTransform = { panDelta, zoomFactor ->
                            scale = (scale * zoomFactor).coerceIn(0.5f, 2.6f)
                            panOffset += panDelta
                        }
                    )

                    Surface(
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = {
                                    scale = 0.84f
                                    panOffset = Offset.Zero
                                },
                                modifier = Modifier.size(38.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CenterFocusStrong,
                                    contentDescription = "توسيط",
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            IconButton(
                                onClick = onRegenerate,
                                enabled = !isLoading,
                                modifier = Modifier.size(38.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = "إعادة التوليد",
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            IconButton(
                                onClick = onExpandFullscreen,
                                modifier = Modifier
                                    .size(38.dp)
                                    .testTag("mind_map_expand_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.OpenInFull,
                                    contentDescription = "ملء الشاشة",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }

                    Surface(
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)),
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(10.dp)
                    ) {
                        Text(
                            text = "اسحب للتحريك • قرّب للتكبير",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
                else -> {
                    OutlinedButton(onClick = onRegenerate) {
                        Text("إنشاء خريطة ذهنية")
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StudyAssistActionRow(
    isGeneratingExam: Boolean,
    examTag: String,
    onOpenQuickExam: () -> Unit,
    modifier: Modifier = Modifier
) {
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        AssistChipButton(
            label = "اختبار سريع (٥ دقائق)",
            icon = Icons.Rounded.Timer,
            isLoading = isGeneratingExam,
            onClick = onOpenQuickExam,
            modifier = Modifier.testTag(examTag)
        )
    }
}

@Composable
private fun AssistChipButton(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    isLoading: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.background,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(enabled = !isLoading, onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (isLoading) {
                CircularProgressIndicator(
                    strokeWidth = 1.8.dp,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(14.dp)
                )
            } else {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(15.dp)
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}
