package com.example.ui.theme

import androidx.compose.ui.graphics.Color

// Warm Charcoal Ink (Dark Mode — tactile, intimate, zero neon)
val InkBg = Color(0xFF121110)
val InkSurface = Color(0xFF1A1917)
val InkSurfaceElevated = Color(0xFF23211E)
val InkSurfaceHigh = Color(0xFF2D2A26)
val InkOutline = Color(0xFF3A3631)
val InkOutlineSubtle = Color(0xFF272421)

val TerracottaDark = Color(0xFFE26D4B)
val TerracottaSoft = Color(0xFFF6B7A3)
val TerracottaContainerDark = Color(0xFF361D15)

val SageLiveDark = Color(0xFF4CA980)
val SageSoftDark = Color(0xFFA6E3C7)
val SageContainerDark = Color(0xFF162C22)

val CrimsonDark = Color(0xFFE55B5B)
val CrimsonSoftDark = Color(0xFFF9B4B4)
val CrimsonContainerDark = Color(0xFF381717)

val InkTextPrimary = Color(0xFFF4EFE8)
val InkTextSecondary = Color(0xFF9E978E)
val InkTextMuted = Color(0xFF6E6860)

// Warm Alabaster Paper (Light Mode — editorial print feel)
val PaperBg = Color(0xFFFAF7F2)
val PaperSurface = Color(0xFFFFFFFF)
val PaperSurfaceElevated = Color(0xFFF2EDE5)
val PaperSurfaceHigh = Color(0xFFE7E0D6)
val PaperOutline = Color(0xFFD6CEC2)
val PaperOutlineSubtle = Color(0xFFE8E2D8)

val TerracottaLight = Color(0xFFC8502D)
val TerracottaContainerLight = Color(0xFFFCE8E1)

val SageLiveLight = Color(0xFF237A56)
val SageContainerLight = Color(0xFFDDF3E8)

val CrimsonLight = Color(0xFFC93838)
val CrimsonContainerLight = Color(0xFFFCE6E6)

val PaperTextPrimary = Color(0xFF181715)
val PaperTextSecondary = Color(0xFF655F56)
val PaperTextMuted = Color(0xFF8F887E)

// 8-Hue Editorial Member Speaker Palette (Coral, Sage, Amber, Teal, Rose, Indigo, Olive, Mauve)
private val MemberHuesDark = listOf(
    Color(0xFFE26D4B), // 0 Coral
    Color(0xFF4CA980), // 1 Sage
    Color(0xFFD9A441), // 2 Amber
    Color(0xFF4FA3A5), // 3 Teal
    Color(0xFFD96B8A), // 4 Rose
    Color(0xFF7E8CE0), // 5 Indigo
    Color(0xFF9BB059), // 6 Olive
    Color(0xFFB57EDC), // 7 Mauve
)

private val MemberHuesLight = listOf(
    Color(0xFFC8502D), // 0 Coral
    Color(0xFF237A56), // 1 Sage
    Color(0xFFA67314), // 2 Amber
    Color(0xFF1F7478), // 3 Teal
    Color(0xFFB23E61), // 4 Rose
    Color(0xFF4956B8), // 5 Indigo
    Color(0xFF627723), // 6 Olive
    Color(0xFF8347AD), // 7 Mauve
)

fun memberHueColor(colorIndex: Int, darkTheme: Boolean): Color {
    val palette = if (darkTheme) MemberHuesDark else MemberHuesLight
    val idx = ((colorIndex % palette.size) + palette.size) % palette.size
    return palette[idx]
}
