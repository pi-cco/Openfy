@file:OptIn(ExperimentalMaterial3Api::class)

package com.openspotify.app.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

object OpenfyColors {
    val Background = Color(0xFF09090B)
    val ElevatedSurface = Color(0xFF121212)
    val CardSurface = Color(0xFF1C1C1F)
    val InteractiveSurface = Color(0xFF28282E)
    val BottomNavBar = Color(0xFF0D0D10)
    val MiniPlayerTop = Color(0xFF242428)
    val MiniPlayerBottom = Color(0xFF1A1A1E)
    val HairlineDivider = Color.White.copy(alpha = 0.08f)
    val PrimaryAccent = Color(0xFF1DB954)
    val BrightHighlight = Color(0xFF1ED760)
    val SoftAccentContainer = Color(0xFF163824)
    val TextPrimary = Color(0xFFFFFFFF)
    val TextMuted = Color(0xFFB3B3BC)
    val ErrorRed = Color(0xFFEF5350)
}

private val SpotifyColors = darkColorScheme(
    primary = OpenfyColors.PrimaryAccent,
    onPrimary = Color(0xFF000000),
    primaryContainer = OpenfyColors.SoftAccentContainer,
    onPrimaryContainer = OpenfyColors.BrightHighlight,
    secondary = OpenfyColors.BrightHighlight,
    onSecondary = Color(0xFF000000),
    secondaryContainer = OpenfyColors.InteractiveSurface,
    onSecondaryContainer = Color(0xFFE4E4E7),
    background = OpenfyColors.Background,
    onBackground = OpenfyColors.TextPrimary,
    surface = OpenfyColors.ElevatedSurface,
    onSurface = OpenfyColors.TextPrimary,
    surfaceVariant = OpenfyColors.CardSurface,
    onSurfaceVariant = OpenfyColors.TextMuted,
    surfaceContainerLowest = OpenfyColors.Background,
    surfaceContainerLow = OpenfyColors.ElevatedSurface,
    surfaceContainer = OpenfyColors.CardSurface,
    surfaceContainerHigh = OpenfyColors.InteractiveSurface,
    surfaceContainerHighest = Color(0xFF32323A),
    outline = Color(0xFF3A3A42),
    outlineVariant = OpenfyColors.HairlineDivider,
    error = OpenfyColors.ErrorRed,
    onError = Color(0xFF000000)
)

val SpotifyTypography = Typography(
    headlineMedium = TextStyle(
        fontSize = 24.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.4).sp,
        lineHeight = 30.sp
    ),
    headlineSmall = TextStyle(
        fontSize = 21.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.3).sp,
        lineHeight = 27.sp
    ),
    titleLarge = TextStyle(
        fontSize = 19.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.2).sp,
        lineHeight = 25.sp
    ),
    titleMedium = TextStyle(
        fontSize = 16.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.1).sp,
        lineHeight = 22.sp
    ),
    titleSmall = TextStyle(
        fontSize = 14.sp,
        fontWeight = FontWeight.SemiBold,
        lineHeight = 20.sp
    ),
    bodyLarge = TextStyle(
        fontSize = 15.sp,
        fontWeight = FontWeight.Normal,
        lineHeight = 22.sp
    ),
    bodyMedium = TextStyle(
        fontSize = 14.sp,
        fontWeight = FontWeight.Normal,
        lineHeight = 20.sp
    ),
    bodySmall = TextStyle(
        fontSize = 12.5.sp,
        fontWeight = FontWeight.Normal,
        lineHeight = 17.sp
    ),
    labelLarge = TextStyle(
        fontSize = 13.5.sp,
        fontWeight = FontWeight.SemiBold,
        lineHeight = 18.sp
    ),
    labelMedium = TextStyle(
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium,
        lineHeight = 16.sp,
        fontFeatureSettings = "tnum"
    ),
    labelSmall = TextStyle(
        fontSize = 11.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = 0.2.sp,
        lineHeight = 14.sp,
        fontFeatureSettings = "tnum"
    )
)

val SpotifyShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = SpotifyColors,
        typography = SpotifyTypography,
        shapes = SpotifyShapes,
        content = content
    )
}
