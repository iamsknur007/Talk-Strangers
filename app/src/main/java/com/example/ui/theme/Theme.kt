package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

private val DarkColorScheme = darkColorScheme(
    primary = BengalEmerald,
    onPrimary = Color(0xFF031A12),
    primaryContainer = BengalEmeraldContainer,
    onPrimaryContainer = BengalEmeraldBright,
    secondary = RickshawAmber,
    onSecondary = Color(0xFF231602),
    secondaryContainer = RickshawAmberContainer,
    onSecondaryContainer = RickshawAmberSoft,
    tertiary = BengalEmeraldBright,
    onTertiary = Color(0xFF022016),
    error = SignalCrimson,
    onError = Color(0xFFFFFFFF),
    errorContainer = SignalCrimsonContainer,
    onErrorContainer = SignalCrimsonSoft,
    background = ObsidianBg,
    onBackground = NightTextPrimary,
    surface = ObsidianSurface,
    onSurface = NightTextPrimary,
    surfaceVariant = ObsidianSurfaceElevated,
    onSurfaceVariant = NightTextSecondary,
    surfaceContainerLowest = ObsidianBg,
    surfaceContainerLow = ObsidianSurface,
    surfaceContainer = ObsidianSurfaceElevated,
    surfaceContainerHigh = ObsidianSurfaceHighest,
    surfaceContainerHighest = Color(0xFF2A354B),
    outline = ObsidianOutline,
    outlineVariant = ObsidianOutlineSubtle,
)

private val LightColorScheme = lightColorScheme(
    primary = PaperEmerald,
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = PaperEmeraldContainer,
    onPrimaryContainer = Color(0xFF064E3B),
    secondary = PaperAmber,
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = PaperAmberContainer,
    onSecondaryContainer = Color(0xFF78350F),
    tertiary = BengalEmeraldDark,
    onTertiary = Color(0xFFFFFFFF),
    error = PaperCrimson,
    onError = Color(0xFFFFFFFF),
    errorContainer = PaperCrimsonContainer,
    onErrorContainer = Color(0xFF7F1D1D),
    background = PaperBg,
    onBackground = PaperTextPrimary,
    surface = PaperSurface,
    onSurface = PaperTextPrimary,
    surfaceVariant = PaperSurfaceElevated,
    onSurfaceVariant = PaperTextSecondary,
    surfaceContainerLowest = PaperSurface,
    surfaceContainerLow = Color(0xFFF8FAFC),
    surfaceContainer = PaperSurfaceElevated,
    surfaceContainerHigh = PaperSurfaceHighest,
    surfaceContainerHighest = Color(0xFFD6DEE9),
    outline = PaperOutline,
    outlineVariant = PaperOutlineSubtle,
)

val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun TwoStrangersTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = !darkTheme
                WindowCompat.getInsetsController(window, view).isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = AppTypography,
        shapes = AppShapes,
        content = content
    )
}
