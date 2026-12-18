@file:OptIn(ExperimentalMaterial3Api::class)

package com.openspotify.app.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.openspotify.app.R

/**
 * Bundled Plus Jakarta Sans family (SIL OFL 1.1) for crisp geometric-humanist display and body
 * typography without runtime Google Fonts latency or offline fallback to stock Roboto.
 */
val PlusJakartaSans = FontFamily(
    Font(R.font.plus_jakarta_sans_regular, FontWeight.Normal),
    Font(R.font.plus_jakarta_sans_medium, FontWeight.Medium),
    Font(R.font.plus_jakarta_sans_semibold, FontWeight.SemiBold),
    Font(R.font.plus_jakarta_sans_bold, FontWeight.Bold),
    Font(R.font.plus_jakarta_sans_extrabold, FontWeight.ExtraBold)
)

/**
 * Bottom clearance required so scrollable content passes smoothly beneath the floating
 * MiniPlayer + BottomNav overlay while letting the final item rest fully visible above it.
 */
val LocalBottomOverlayPadding = staticCompositionLocalOf<Dp> { 96.dp }

object OpenfyColors {
    val Background = Color(0xFF0A0A0C)
    val ElevatedSurface = Color(0xFF131317)
    val SheetSurface = Color(0xFF16161B)
    val CardSurface = Color(0xFF1B1B21)
    val InteractiveSurface = Color(0xFF25252D)
    val InteractiveSurfaceBright = Color(0xFF32323D)
    val BottomNavBar = Color(0xFF0A0A0C)
    val MiniPlayerTop = Color(0xFF222A25)
    val MiniPlayerBottom = Color(0xFF181E1B)
    val HairlineDivider = Color.White.copy(alpha = 0.06f)
    val SubtleGlass = Color.White.copy(alpha = 0.08f)
    val SubtleGlassStrong = Color.White.copy(alpha = 0.14f)
    val PrimaryAccent = Color(0xFF1DB954)
    val BrightHighlight = Color(0xFF1ED760)
    val SoftAccentContainer = Color(0xFF123320)
    val DeepEmerald = Color(0xFF0D2818)
    val TextPrimary = Color(0xFFFFFFFF)
    val TextSecondary = Color(0xFFA7A7B4)
    val TextMuted = Color(0xFFA7A7B4)
    val TextTertiary = Color(0xFF6F6F7C)
    val ErrorRed = Color(0xFFFF5C5C)
    val WarningAmber = Color(0xFFFFB74D)
}

private val SpotifyColors = darkColorScheme(
    primary = OpenfyColors.PrimaryAccent,
    onPrimary = Color(0xFF050A06),
    primaryContainer = OpenfyColors.SoftAccentContainer,
    onPrimaryContainer = OpenfyColors.BrightHighlight,
    secondary = OpenfyColors.BrightHighlight,
    onSecondary = Color(0xFF050A06),
    secondaryContainer = OpenfyColors.InteractiveSurface,
    onSecondaryContainer = Color(0xFFE8E8EE),
    background = OpenfyColors.Background,
    onBackground = OpenfyColors.TextPrimary,
    surface = OpenfyColors.ElevatedSurface,
    onSurface = OpenfyColors.TextPrimary,
    surfaceVariant = OpenfyColors.CardSurface,
    onSurfaceVariant = OpenfyColors.TextSecondary,
    surfaceContainerLowest = OpenfyColors.Background,
    surfaceContainerLow = OpenfyColors.ElevatedSurface,
    surfaceContainer = OpenfyColors.SheetSurface,
    surfaceContainerHigh = OpenfyColors.CardSurface,
    surfaceContainerHighest = OpenfyColors.InteractiveSurface,
    outline = Color(0xFF3A3A45),
    outlineVariant = OpenfyColors.HairlineDivider,
    error = OpenfyColors.ErrorRed,
    onError = Color(0xFF000000)
)

val SpotifyTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = PlusJakartaSans,
        fontSize = 34.sp,
        fontWeight = FontWeight.ExtraBold,
        letterSpacing = (-1.1).sp,
        lineHeight = 39.sp
    ),
    headlineLarge = TextStyle(
        fontFamily = PlusJakartaSans,
        fontSize = 27.sp,
        fontWeight = FontWeight.ExtraBold,
        letterSpacing = (-0.8).sp,
        lineHeight = 33.sp
    ),
    headlineMedium = TextStyle(
        fontFamily = PlusJakartaSans,
        fontSize = 23.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.6).sp,
        lineHeight = 29.sp
    ),
    headlineSmall = TextStyle(
        fontFamily = PlusJakartaSans,
        fontSize = 20.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.4).sp,
        lineHeight = 25.sp
    ),
    titleLarge = TextStyle(
        fontFamily = PlusJakartaSans,
        fontSize = 18.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.3).sp,
        lineHeight = 23.sp
    ),
    titleMedium = TextStyle(
        fontFamily = PlusJakartaSans,
        fontSize = 15.5.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.2).sp,
        lineHeight = 20.sp
    ),
    titleSmall = TextStyle(
        fontFamily = PlusJakartaSans,
        fontSize = 14.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.1).sp,
        lineHeight = 19.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = PlusJakartaSans,
        fontSize = 15.sp,
        fontWeight = FontWeight.Normal,
        letterSpacing = 0.sp,
        lineHeight = 21.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = PlusJakartaSans,
        fontSize = 14.sp,
        fontWeight = FontWeight.Normal,
        letterSpacing = 0.sp,
        lineHeight = 19.sp
    ),
    bodySmall = TextStyle(
        fontFamily = PlusJakartaSans,
        fontSize = 12.5.sp,
        fontWeight = FontWeight.Normal,
        letterSpacing = 0.sp,
        lineHeight = 17.sp
    ),
    labelLarge = TextStyle(
        fontFamily = PlusJakartaSans,
        fontSize = 13.5.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.sp,
        lineHeight = 18.sp
    ),
    labelMedium = TextStyle(
        fontFamily = PlusJakartaSans,
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = 0.1.sp,
        lineHeight = 15.sp,
        fontFeatureSettings = "tnum"
    ),
    labelSmall = TextStyle(
        fontFamily = PlusJakartaSans,
        fontSize = 10.5.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.25.sp,
        lineHeight = 13.sp,
        fontFeatureSettings = "tnum"
    )
)

val SpotifyShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp)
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
