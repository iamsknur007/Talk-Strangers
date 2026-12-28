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
    primary = TerracottaDark,
    onPrimary = Color(0xFF190803),
    primaryContainer = TerracottaContainerDark,
    onPrimaryContainer = TerracottaSoft,
    secondary = SageLiveDark,
    onSecondary = Color(0xFF061B12),
    secondaryContainer = SageContainerDark,
    onSecondaryContainer = SageSoftDark,
    tertiary = InkTextPrimary,
    onTertiary = InkBg,
    error = CrimsonDark,
    onError = Color(0xFFFFFFFF),
    errorContainer = CrimsonContainerDark,
    onErrorContainer = CrimsonSoftDark,
    background = InkBg,
    onBackground = InkTextPrimary,
    surface = InkSurface,
    onSurface = InkTextPrimary,
    surfaceVariant = InkSurfaceElevated,
    onSurfaceVariant = InkTextSecondary,
    surfaceContainerLowest = InkBg,
    surfaceContainerLow = InkSurface,
    surfaceContainer = InkSurfaceElevated,
    surfaceContainerHigh = InkSurfaceHigh,
    surfaceContainerHighest = Color(0xFF36322D),
    outline = InkOutline,
    outlineVariant = InkOutlineSubtle,
)

private val LightColorScheme = lightColorScheme(
    primary = TerracottaLight,
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = TerracottaContainerLight,
    onPrimaryContainer = Color(0xFF5A1C0A),
    secondary = SageLiveLight,
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = SageContainerLight,
    onSecondaryContainer = Color(0xFF0E3D29),
    tertiary = PaperTextPrimary,
    onTertiary = PaperSurface,
    error = CrimsonLight,
    onError = Color(0xFFFFFFFF),
    errorContainer = CrimsonContainerLight,
    onErrorContainer = Color(0xFF6E1717),
    background = PaperBg,
    onBackground = PaperTextPrimary,
    surface = PaperSurface,
    onSurface = PaperTextPrimary,
    surfaceVariant = PaperSurfaceElevated,
    onSurfaceVariant = PaperTextSecondary,
    surfaceContainerLowest = PaperSurface,
    surfaceContainerLow = Color(0xFFF6F2EC),
    surfaceContainer = PaperSurfaceElevated,
    surfaceContainerHigh = PaperSurfaceHigh,
    surfaceContainerHighest = Color(0xFFDCD3C7),
    outline = PaperOutline,
    outlineVariant = PaperOutlineSubtle,
)

val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(20.dp),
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
