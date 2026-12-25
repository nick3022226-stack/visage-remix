package com.nixpix.visage.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.nixpix.visage.model.FaceColor

object VisageColors {
    val Ink = Color(0xFF04060C)
    val PureBlack = Color(0xFF000000)
    val Blue = Color(0xFF4D86FF)
    val BlueBright = Color(0xFF6FA0FF)
    val BlueLight = Color(0xFF8FB6FF)
    val BlueDeep = Color(0xFF2C5CE0)
    val BlueGlow = Color(0xFF3B6FF5)
    val Coral = Color(0xFFFF8A73)
    val CoralDeep = Color(0xFFF0664F)
    val Lavender = Color(0xFFB49CFF)
    val Mint = Color(0xFF7CE8C5)
    val Sunny = Color(0xFFFFD166)
    val Glass = Color(0xCC121827)
    val GlassSolid = Color(0xFF121827)
    val GlassLight = Color(0xFF1B2439)
    val GlassBorder = Color(0x26FFFFFF)
    val TextPrimary = Color(0xFFF2F6FF)
    val TextSecondary = Color(0xFF9AA8C7)
    val TextDim = Color(0xFF6B7896)
    val Warning = Color(0xFFFFC66B)
    val Danger = Color(0xFFFF6B7A)
    val UserBubble = Color(0xFF1E2C4E)
    val VisageBubble = Color(0xFF131B2F)
    val Scrim = Color(0xB3000000)
}

data class FacePalette(val core: Color, val glow: Color, val bright: Color)

fun facePalette(color: FaceColor): FacePalette = when (color) {
    FaceColor.BLUE -> FacePalette(Color(0xFF4D86FF), Color(0xFF3B6FF5), Color(0xFF8FB6FF))
    FaceColor.MINT -> FacePalette(Color(0xFF43D6A8), Color(0xFF26B98E), Color(0xFF9AF2D4))
    FaceColor.PURPLE -> FacePalette(Color(0xFF9A72FF), Color(0xFF7650E8), Color(0xFFC1A9FF))
    FaceColor.PINK -> FacePalette(Color(0xFFFF6FA7), Color(0xFFE84E88), Color(0xFFFFB0CE))
    FaceColor.GOLD -> FacePalette(Color(0xFFFFB83F), Color(0xFFE79A22), Color(0xFFFFD889))
}

fun faceColorLabel(color: FaceColor): String = when (color) {
    FaceColor.BLUE -> "Blue"
    FaceColor.MINT -> "Mint"
    FaceColor.PURPLE -> "Purple"
    FaceColor.PINK -> "Pink"
    FaceColor.GOLD -> "Gold"
}

private val VisageDarkColors = darkColorScheme(
    primary = VisageColors.Blue,
    onPrimary = Color.White,
    primaryContainer = VisageColors.UserBubble,
    onPrimaryContainer = VisageColors.TextPrimary,
    secondary = VisageColors.Coral,
    onSecondary = VisageColors.Ink,
    tertiary = VisageColors.Mint,
    onTertiary = VisageColors.Ink,
    background = VisageColors.Ink,
    onBackground = VisageColors.TextPrimary,
    surface = VisageColors.GlassSolid,
    onSurface = VisageColors.TextPrimary,
    surfaceVariant = VisageColors.GlassLight,
    onSurfaceVariant = VisageColors.TextSecondary,
    outline = VisageColors.GlassBorder,
    error = VisageColors.Danger,
    onError = Color.White
)

private val VisageTypography = Typography(
    displayLarge = TextStyle(
        fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Light,
        fontSize = 42.sp, letterSpacing = 8.sp
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold,
        fontSize = 21.sp, letterSpacing = 0.2.sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp, letterSpacing = 0.2.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Normal,
        fontSize = 15.5.sp, lineHeight = 22.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Normal,
        fontSize = 13.5.sp, lineHeight = 19.sp
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Normal,
        fontSize = 12.sp, lineHeight = 16.sp
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp, letterSpacing = 0.4.sp
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium,
        fontSize = 11.5.sp, letterSpacing = 0.6.sp
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold,
        fontSize = 10.sp, letterSpacing = 1.6.sp
    )
)

@Composable
fun VisageTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = VisageDarkColors,
        typography = VisageTypography,
        content = content
    )
}
