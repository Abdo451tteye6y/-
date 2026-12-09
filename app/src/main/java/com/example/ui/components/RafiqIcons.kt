package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

private val EaseOutQuartic = CubicBezierEasing(0.0f, 0.0f, 0.2f, 1.0f)

/**
 * Smooth entrance animation for AI replies, summaries, and cards:
 * opacity 0 -> 1 and translateY 6.dp -> 0.dp over 300ms ease-out.
 */
@Composable
fun RafiqAiEntrance(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val density = LocalDensity.current
    val initialOffsetPx = with(density) { 6.dp.toPx() }
    val alphaAnim = remember { Animatable(0f) }
    val offsetAnim = remember { Animatable(initialOffsetPx) }

    LaunchedEffect(Unit) {
        alphaAnim.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 300, easing = EaseOutQuartic)
        )
    }
    LaunchedEffect(Unit) {
        offsetAnim.animateTo(
            targetValue = 0f,
            animationSpec = tween(durationMillis = 300, easing = EaseOutQuartic)
        )
    }

    Box(
        modifier = modifier.graphicsLayer {
            alpha = alphaAnim.value
            translationY = offsetAnim.value
        }
    ) {
        content()
    }
}

/**
 * Rafiq flagship monogram:
 * Sleek geometric "R" / open-page curve in Warm Ivory Cream (#F4EFE6)
 * paired with a soft Calm Periwinkle (#6E85F7) accent dot, rendered directly
 * without a boxy frame.
 * - Idle state: calm breathing scale & gentle dot pulse.
 * - Thinking state: periwinkle dot scales 1.0 -> 1.35 with soft glow opacity + curve shimmer.
 */
@Composable
fun RafiqLogoMark(
    modifier: Modifier = Modifier,
    isThinking: Boolean = false,
    showContainer: Boolean = false,
    strokeWidth: Dp = 4.dp
) {
    val curveColor = if (showContainer) {
        Color(0xFFF4EFE6)
    } else {
        MaterialTheme.colorScheme.onBackground
    }
    val dotColor = if (showContainer) {
        Color(0xFF6E85F7)
    } else {
        MaterialTheme.colorScheme.primary
    }

    val infiniteTransition = rememberInfiniteTransition(label = "rafiq_monogram_mark")
    val idleScale by infiniteTransition.animateFloat(
        initialValue = 1.0f,
        targetValue = 1.025f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "idle_scale"
    )
    val idleAlpha by infiniteTransition.animateFloat(
        initialValue = 0.86f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "idle_alpha"
    )
    val dashProgress by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "think_dash"
    )
    val dotPulseScale by infiniteTransition.animateFloat(
        initialValue = 1.0f,
        targetValue = 1.35f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "dot_pulse_scale"
    )
    val dotGlowAlpha by infiniteTransition.animateFloat(
        initialValue = 0.14f,
        targetValue = 0.36f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "dot_glow_alpha"
    )

    val pathMeasure = remember { PathMeasure() }

    Canvas(modifier = modifier) {
        val s = size.minDimension
        val u = s / 56f

        if (showContainer) {
            val radius = 14f * u
            drawRoundRect(
                color = Color(0xFF1F1F23),
                size = size,
                cornerRadius = CornerRadius(radius, radius)
            )
            val rimPx = (1.5f * u).coerceAtLeast(1f)
            val inset = 0.75f * u
            drawRoundRect(
                color = Color(0xFFF4EFE6).copy(alpha = 0.08f),
                topLeft = Offset(inset, inset),
                size = Size(
                    width = (size.width - inset * 2f).coerceAtLeast(0f),
                    height = (size.height - inset * 2f).coerceAtLeast(0f)
                ),
                cornerRadius = CornerRadius(
                    (13.25f * u).coerceAtLeast(0f),
                    (13.25f * u).coerceAtLeast(0f)
                ),
                style = Stroke(width = rimPx)
            )
        }

        val monogramPath = Path().apply {
            moveTo(18f * u, 40f * u)
            lineTo(18f * u, 22f * u)
            cubicTo(
                18f * u, 16.4772f * u,
                22.4772f * u, 12f * u,
                28f * u, 12f * u
            )
            lineTo(32f * u, 12f * u)
            cubicTo(
                36.4183f * u, 12f * u,
                40f * u, 15.5817f * u,
                40f * u, 20f * u
            )
            cubicTo(
                40f * u, 24.4183f * u,
                36.4183f * u, 28f * u,
                32f * u, 28f * u
            )
            lineTo(24f * u, 28f * u)
            lineTo(37f * u, 40f * u)
        }

        val strokePx = if (s >= 40f) {
            (4f * u).coerceAtLeast(1.8f)
        } else {
            (4.4f * u).coerceAtLeast(strokeWidth.toPx().coerceAtMost(4.5f))
        }

        val activeScale = if (isThinking) 1.0f else idleScale
        scale(scale = activeScale, pivot = center) {
            if (isThinking) {
                pathMeasure.setPath(monogramPath, false)
                val len = pathMeasure.length.coerceAtLeast(1f)
                drawPath(
                    path = monogramPath,
                    color = curveColor.copy(alpha = 0.28f),
                    style = Stroke(
                        width = strokePx,
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round
                    )
                )
                drawPath(
                    path = monogramPath,
                    color = curveColor,
                    style = Stroke(
                        width = strokePx,
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round,
                        pathEffect = PathEffect.dashPathEffect(
                            intervals = floatArrayOf(len * 0.62f, len * 0.38f),
                            phase = -dashProgress * len
                        )
                    )
                )
            } else {
                drawPath(
                    path = monogramPath,
                    color = curveColor,
                    style = Stroke(
                        width = strokePx,
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round
                    )
                )
            }

            val dotCenter = Offset(18f * u, 40f * u)
            val baseDotRadius = 3.5f * u
            if (isThinking) {
                // Soft periwinkle glow aura + 1.0 -> 1.35 breathing scale
                drawCircle(
                    color = dotColor.copy(alpha = dotGlowAlpha),
                    radius = baseDotRadius * dotPulseScale * 1.65f,
                    center = dotCenter
                )
                drawCircle(
                    color = dotColor,
                    radius = baseDotRadius * dotPulseScale,
                    center = dotCenter
                )
            } else {
                drawCircle(
                    color = dotColor.copy(alpha = idleAlpha),
                    radius = baseDotRadius,
                    center = dotCenter
                )
            }
        }
    }
}

/**
 * Consistent thin-stroke (1.5f) Lucide-style vector icons.
 */
object ThinIcons {
    private val black = SolidColor(Color.Black)

    val Sidebar: ImageVector by lazy {
        thinIcon("Sidebar") {
            path(stroke = black, strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(5f, 3f); lineTo(19f, 3f)
                quadTo(21f, 3f, 21f, 5f); lineTo(21f, 19f)
                quadTo(21f, 21f, 19f, 21f); lineTo(5f, 21f)
                quadTo(3f, 21f, 3f, 19f); lineTo(3f, 5f)
                quadTo(3f, 3f, 5f, 3f); close()
                moveTo(15f, 3f); lineTo(15f, 21f)
            }
        }
    }

    val Plus: ImageVector by lazy {
        thinIcon("Plus") {
            path(stroke = black, strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round) {
                moveTo(12f, 5f); lineTo(12f, 19f)
                moveTo(5f, 12f); lineTo(19f, 12f)
            }
        }
    }

    val Mic: ImageVector by lazy {
        thinIcon("Mic") {
            path(stroke = black, strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(12f, 2f)
                curveTo(10.34f, 2f, 9f, 3.34f, 9f, 5f)
                lineTo(9f, 11f)
                curveTo(9f, 12.66f, 10.34f, 14f, 12f, 14f)
                curveTo(13.66f, 14f, 15f, 12.66f, 15f, 11f)
                lineTo(15f, 5f)
                curveTo(15f, 3.34f, 13.66f, 2f, 12f, 2f); close()
                moveTo(19f, 10f); lineTo(19f, 11f)
                curveTo(19f, 14.87f, 15.87f, 18f, 12f, 18f)
                curveTo(8.13f, 18f, 5f, 14.87f, 5f, 11f)
                lineTo(5f, 10f)
                moveTo(12f, 18f); lineTo(12f, 22f)
            }
        }
    }

    val AudioWave: ImageVector by lazy {
        thinIcon("AudioWave") {
            path(stroke = black, strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round) {
                moveTo(4f, 10f); lineTo(4f, 14f)
                moveTo(8f, 6f); lineTo(8f, 18f)
                moveTo(12f, 3f); lineTo(12f, 21f)
                moveTo(16f, 7f); lineTo(16f, 17f)
                moveTo(20f, 10f); lineTo(20f, 14f)
            }
        }
    }

    val Document: ImageVector by lazy {
        thinIcon("Document") {
            path(stroke = black, strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(14f, 2f); lineTo(6f, 2f)
                quadTo(4f, 2f, 4f, 4f); lineTo(4f, 20f)
                quadTo(4f, 22f, 6f, 22f); lineTo(18f, 22f)
                quadTo(20f, 22f, 20f, 20f); lineTo(20f, 8f); close()
                moveTo(14f, 2f); lineTo(14f, 8f); lineTo(20f, 8f)
                moveTo(8f, 13f); lineTo(16f, 13f)
                moveTo(8f, 17f); lineTo(13f, 17f)
            }
        }
    }

    val Folder: ImageVector by lazy {
        thinIcon("Folder") {
            path(stroke = black, strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(4f, 20f); lineTo(20f, 20f)
                quadTo(22f, 20f, 22f, 18f); lineTo(22f, 8f)
                quadTo(22f, 6f, 20f, 6f); lineTo(12f, 6f)
                lineTo(10f, 4f); lineTo(4f, 4f)
                quadTo(2f, 4f, 2f, 6f); lineTo(2f, 18f)
                quadTo(2f, 20f, 4f, 20f); close()
            }
        }
    }

    val Calendar: ImageVector by lazy {
        thinIcon("Calendar") {
            path(stroke = black, strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(5f, 4f); lineTo(19f, 4f)
                quadTo(21f, 4f, 21f, 6f); lineTo(21f, 20f)
                quadTo(21f, 22f, 19f, 22f); lineTo(5f, 22f)
                quadTo(3f, 22f, 3f, 20f); lineTo(3f, 6f)
                quadTo(3f, 4f, 5f, 4f); close()
                moveTo(16f, 2f); lineTo(16f, 6f)
                moveTo(8f, 2f); lineTo(8f, 6f)
                moveTo(3f, 10f); lineTo(21f, 10f)
            }
        }
    }

    val News: ImageVector by lazy {
        thinIcon("News") {
            path(stroke = black, strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(4f, 4f); lineTo(16f, 4f); lineTo(16f, 20f); lineTo(6f, 20f)
                quadTo(4f, 20f, 4f, 18f); close()
                moveTo(16f, 8f); lineTo(20f, 8f); lineTo(20f, 18f)
                quadTo(20f, 20f, 18f, 20f); lineTo(16f, 20f)
                moveTo(8f, 9f); lineTo(12f, 9f)
                moveTo(8f, 13f); lineTo(12f, 13f)
            }
        }
    }

    val Search: ImageVector by lazy {
        thinIcon("Search") {
            path(stroke = black, strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(11f, 3f)
                curveTo(15.42f, 3f, 19f, 6.58f, 19f, 11f)
                curveTo(19f, 15.42f, 15.42f, 19f, 11f, 19f)
                curveTo(6.58f, 19f, 3f, 15.42f, 3f, 11f)
                curveTo(3f, 6.58f, 6.58f, 3f, 11f, 3f); close()
                moveTo(21f, 21f); lineTo(16.65f, 16.65f)
            }
        }
    }

    val Spark: ImageVector by lazy {
        thinIcon("Spark") {
            path(stroke = black, strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(12f, 2f); lineTo(14.2f, 9.8f); lineTo(22f, 12f)
                lineTo(14.2f, 14.2f); lineTo(12f, 22f); lineTo(9.8f, 14.2f)
                lineTo(2f, 12f); lineTo(9.8f, 9.8f); close()
            }
        }
    }

    val SendArrow: ImageVector by lazy {
        thinIcon("SendArrow") {
            path(stroke = black, strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(12f, 19f); lineTo(12f, 5f)
                moveTo(6f, 11f); lineTo(12f, 5f); lineTo(18f, 11f)
            }
        }
    }

    val Sliders: ImageVector by lazy {
        thinIcon("Sliders") {
            path(stroke = black, strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round) {
                moveTo(4f, 7f); lineTo(20f, 7f)
                moveTo(4f, 17f); lineTo(20f, 17f)
                moveTo(9f, 4f); lineTo(9f, 10f)
                moveTo(15f, 14f); lineTo(15f, 20f)
            }
        }
    }

    val Lock: ImageVector by lazy {
        thinIcon("Lock") {
            path(stroke = black, strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(5f, 11f); lineTo(19f, 11f); lineTo(19f, 21f); lineTo(5f, 21f); close()
                moveTo(8f, 11f); lineTo(8f, 7f)
                curveTo(8f, 4.79f, 9.79f, 3f, 12f, 3f)
                curveTo(14.21f, 3f, 16f, 4.79f, 16f, 7f)
                lineTo(16f, 11f)
            }
        }
    }

    private inline fun thinIcon(
        name: String,
        block: ImageVector.Builder.() -> Unit
    ): ImageVector = ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply(block).build()
}
