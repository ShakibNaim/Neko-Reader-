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
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

val LocalGlassPalette = compositionLocalOf { DarkGlassPalette }

val NekoShapes = Shapes(
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(22.dp),
    large = RoundedCornerShape(26.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

@Composable
fun NekoReaderTheme(
    themeMode: AppThemeMode = AppThemeMode.DARK,
    forceDarkSystemBars: Boolean = false,
    content: @Composable () -> Unit
) {
    val palette = when (themeMode) {
        AppThemeMode.DARK -> DarkGlassPalette
        AppThemeMode.AMOLED -> AmoledGlassPalette
        AppThemeMode.LIGHT -> LightGlassPalette
    }

    val colorScheme = if (palette.isDark) {
        darkColorScheme(
            primary = palette.accent,
            onPrimary = palette.pillSelectedText,
            secondary = palette.secondaryAccent,
            background = palette.backgroundBase,
            onBackground = palette.textPrimary,
            surface = palette.glassElevatedFillTop,
            onSurface = palette.textPrimary,
            surfaceVariant = palette.glassFillTop,
            onSurfaceVariant = palette.textSecondary,
            error = palette.danger
        )
    } else {
        lightColorScheme(
            primary = palette.accent,
            onPrimary = palette.pillSelectedText,
            secondary = palette.secondaryAccent,
            background = palette.backgroundBase,
            onBackground = palette.textPrimary,
            surface = palette.glassElevatedFillTop,
            onSurface = palette.textPrimary,
            surfaceVariant = palette.glassFillTop,
            onSurfaceVariant = palette.textSecondary,
            error = palette.danger
        )
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val useDarkIcons = !palette.isDark && !forceDarkSystemBars
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = useDarkIcons
                isAppearanceLightNavigationBars = useDarkIcons
            }
        }
    }

    CompositionLocalProvider(LocalGlassPalette provides palette) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = NekoTypography,
            shapes = NekoShapes,
            content = content
        )
    }
}
