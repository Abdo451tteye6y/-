package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

private val RafiqDarkColors = darkColorScheme(
    primary = PeriwinkleDark,
    onPrimary = DeepCharcoalInk,
    primaryContainer = PeriwinkleDarkSoft,
    onPrimaryContainer = WarmCreamText,
    secondary = WarmCreamText,
    onSecondary = DeepCharcoalInk,
    secondaryContainer = SlateHover,
    onSecondaryContainer = WarmCreamText,
    tertiary = WarmSandText,
    background = SlateBackground,
    onBackground = WarmCreamText,
    surface = SlateElevated,
    onSurface = WarmCreamText,
    surfaceVariant = SlateHover,
    onSurfaceVariant = WarmSandText,
    outline = SlateHairline,
    outlineVariant = SlateHairline,
    error = Color(0xFFE57373),
    onError = SlateBackground
)

private val RafiqLightColors = lightColorScheme(
    primary = PeriwinkleLight,
    onPrimary = PaperBackground,
    primaryContainer = PeriwinkleLightSoft,
    onPrimaryContainer = PaperTextPrimary,
    secondary = PaperTextPrimary,
    onSecondary = PaperBackground,
    secondaryContainer = PaperElevated,
    onSecondaryContainer = PaperTextPrimary,
    tertiary = PaperTextSecondary,
    background = PaperBackground,
    onBackground = PaperTextPrimary,
    surface = PaperSurface,
    onSurface = PaperTextPrimary,
    surfaceVariant = PaperElevated,
    onSurfaceVariant = PaperTextSecondary,
    outline = PaperHairline,
    outlineVariant = PaperHairline,
    error = Color(0xFFB91C1C),
    onError = PaperBackground
)

private val RafiqShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun RafiqTheme(
    nightReadingMode: Boolean = true,
    readingFontScale: Float = 1.0f,
    content: @Composable () -> Unit
) {
    val colorScheme = if (nightReadingMode) RafiqDarkColors else RafiqLightColors
    val typography = buildRafiqTypography(readingFontScale)
    val view = LocalView.current

    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val bgColorInt = if (nightReadingMode) 0xFF161618.toInt() else 0xFFFAF6EE.toInt()
            window.decorView.setBackgroundColor(bgColorInt)
            val insetsController = WindowCompat.getInsetsController(window, view)
            insetsController.isAppearanceLightStatusBars = !nightReadingMode
            insetsController.isAppearanceLightNavigationBars = !nightReadingMode
        }
    }

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = typography,
            shapes = RafiqShapes,
            content = content
        )
    }
}
