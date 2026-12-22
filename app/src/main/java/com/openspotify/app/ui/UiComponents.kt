@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)

package com.openspotify.app.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.media.MediaRouter2
import android.os.Build
import android.provider.Settings
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DownloadForOffline
import androidx.compose.material.icons.rounded.ElectricBolt
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.NightlightRound
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Piano
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Podcasts
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.foundation.LocalIndication
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import androidx.navigation.NavController
import coil.compose.AsyncImage
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.openspotify.app.R
import com.openspotify.app.player.PlaybackStatusPolicy
import com.openspotify.app.player.PlayerController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Collections
import java.util.Locale
import kotlin.math.min
import kotlin.math.roundToInt

// ---------------------------------------------------------------------------
// Dynamic artwork accent color extraction (lightweight, cached, off-main)
// ---------------------------------------------------------------------------

private val artworkColorCache: MutableMap<String, Color> = Collections.synchronizedMap(
    object : LinkedHashMap<String, Color>(48, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Color>?): Boolean = size > 64
    }
)

/**
 * Extracts and caches a vibrant, dark-UI-friendly seed color from [url] (local path or remote URL)
 * using Coil's shared loader and a small downsampled software bitmap.
 */
@Composable
fun rememberArtworkAccentColor(
    url: String?,
    fallback: Color = OpenfyColors.PrimaryAccent
): Color {
    val context = LocalContext.current
    val key = url?.trim().orEmpty()
    var rawColor by remember(key) {
        mutableStateOf(
            if (key.isEmpty()) fallback else artworkColorCache[key] ?: fallback
        )
    }

    LaunchedEffect(key, context) {
        if (key.isEmpty()) {
            rawColor = fallback
            return@LaunchedEffect
        }
        artworkColorCache[key]?.let {
            rawColor = it
            return@LaunchedEffect
        }
        val extracted = withContext(Dispatchers.IO) {
            runCatching {
                val model: Any = if (key.startsWith("/")) File(key) else (artworkForSize(key, 120) ?: key)
                val request = ImageRequest.Builder(context)
                    .data(model)
                    .size(48)
                    .allowHardware(false)
                    .build()
                val result = context.imageLoader.execute(request)
                if (result is SuccessResult) {
                    val bmp = result.drawable.toBitmap(width = 24, height = 24, config = Bitmap.Config.ARGB_8888)
                    withContext(Dispatchers.Default) {
                        extractVibrantSeed(bmp)
                    }
                } else null
            }.getOrNull()
        }
        if (extracted != null) {
            artworkColorCache[key] = extracted
            rawColor = extracted
        } else {
            rawColor = fallback
        }
    }

    val animated by animateColorAsState(
        targetValue = rawColor,
        animationSpec = tween(durationMillis = 520, easing = FastOutSlowInEasing),
        label = "artwork-accent"
    )
    return animated
}

private fun extractVibrantSeed(bitmap: Bitmap): Color? {
    val width = bitmap.width
    val height = bitmap.height
    val pixels = IntArray(width * height)
    bitmap.getPixels(pixels, 0, width, 0, 0, width, height)

    val hsv = FloatArray(3)
    // 18 hue buckets (20 deg each) + neutral fallback accumulator
    val bucketWeight = FloatArray(18)
    val bucketR = FloatArray(18)
    val bucketG = FloatArray(18)
    val bucketB = FloatArray(18)
    var neutralWeight = 0f
    var nR = 0f
    var nG = 0f
    var nB = 0f

    for (pixel in pixels) {
        val alpha = AndroidColor.alpha(pixel)
        if (alpha < 128) continue
        val r = AndroidColor.red(pixel)
        val g = AndroidColor.green(pixel)
        val b = AndroidColor.blue(pixel)
        AndroidColor.RGBToHSV(r, g, b, hsv)
        val s = hsv[1]
        val v = hsv[2]
        if (v < 0.08f) continue
        if (s < 0.14f) {
            val w = 0.25f * (1f - kotlin.math.abs(v - 0.45f))
            if (w > 0f) {
                neutralWeight += w
                nR += r * w
                nG += g * w
                nB += b * w
            }
            continue
        }
        val bucket = ((hsv[0] / 20f).toInt()).coerceIn(0, 17)
        val valueScore = 1f - kotlin.math.abs(v - 0.62f).coerceAtMost(0.55f)
        val weight = (0.35f + s * 1.45f) * valueScore
        bucketWeight[bucket] += weight
        bucketR[bucket] += r * weight
        bucketG[bucket] += g * weight
        bucketB[bucket] += b * weight
    }

    var bestIdx = -1
    var bestW = 0f
    for (i in bucketWeight.indices) {
        if (bucketWeight[i] > bestW) {
            bestW = bucketWeight[i]
            bestIdx = i
        }
    }
    return when {
        bestIdx >= 0 && bestW > 2.5f -> {
            val r = (bucketR[bestIdx] / bestW).roundToInt().coerceIn(0, 255)
            val g = (bucketG[bestIdx] / bestW).roundToInt().coerceIn(0, 255)
            val b = (bucketB[bestIdx] / bestW).roundToInt().coerceIn(0, 255)
            val outHsv = FloatArray(3)
            AndroidColor.RGBToHSV(r, g, b, outHsv)
            outHsv[1] = outHsv[1].coerceIn(0.30f, 0.80f)
            outHsv[2] = outHsv[2].coerceIn(0.42f, 0.78f)
            Color(AndroidColor.HSVToColor(outHsv))
        }
        neutralWeight > 1f -> {
            val r = (nR / neutralWeight).roundToInt().coerceIn(48, 120)
            val g = (nG / neutralWeight).roundToInt().coerceIn(48, 120)
            val b = (nB / neutralWeight).roundToInt().coerceIn(54, 130)
            Color(r, g, b)
        }
        else -> null
    }
}

fun Color.toDarkSurfaceTint(amount: Float = 0.28f): Color =
    lerp(Color(0xFF1A1A20), this, amount.coerceIn(0f, 0.7f))

fun Color.toMiniPlayerTopTint(): Color {
    val hsv = FloatArray(3)
    AndroidColor.colorToHSV(this.toArgb(), hsv)
    hsv[1] = hsv[1].coerceAtMost(0.58f)
    hsv[2] = hsv[2].coerceIn(0.24f, 0.34f)
    return Color(AndroidColor.HSVToColor(hsv))
}

fun Color.toMiniPlayerBottomTint(): Color {
    val hsv = FloatArray(3)
    AndroidColor.colorToHSV(this.toArgb(), hsv)
    hsv[1] = hsv[1].coerceAtMost(0.55f)
    hsv[2] = hsv[2].coerceIn(0.16f, 0.24f)
    return Color(AndroidColor.HSVToColor(hsv))
}

fun Color.toPlayerBackdropTop(): Color {
    val hsv = FloatArray(3)
    AndroidColor.colorToHSV(this.toArgb(), hsv)
    hsv[1] = hsv[1].coerceIn(0.28f, 0.68f)
    hsv[2] = hsv[2].coerceIn(0.28f, 0.44f)
    return Color(AndroidColor.HSVToColor(hsv))
}

fun Color.toPlayerBackdropMid(): Color {
    val hsv = FloatArray(3)
    AndroidColor.colorToHSV(this.toArgb(), hsv)
    hsv[1] = hsv[1].coerceIn(0.20f, 0.56f)
    hsv[2] = hsv[2].coerceIn(0.11f, 0.20f)
    return Color(AndroidColor.HSVToColor(hsv))
}

fun Color.toLyricsCardTint(): Color {
    val hsv = FloatArray(3)
    AndroidColor.colorToHSV(this.toArgb(), hsv)
    hsv[1] = hsv[1].coerceIn(0.32f, 0.72f)
    hsv[2] = hsv[2].coerceIn(0.32f, 0.46f)
    return Color(AndroidColor.HSVToColor(hsv))
}

// ---------------------------------------------------------------------------
// Tactile press-scale modifier
// ---------------------------------------------------------------------------

fun Modifier.pressableScale(
    pressedScale: Float = 0.96f,
    enabled: Boolean = true,
    onClick: () -> Unit
): Modifier = composed {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) pressedScale else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "press-scale"
    )
    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .clickable(
            enabled = enabled,
            interactionSource = interactionSource,
            indication = null,
            role = Role.Button,
            onClick = onClick
        )
}

// ---------------------------------------------------------------------------
// Modern Spotify-style shared headers, buttons, chips, fields, sliders
// ---------------------------------------------------------------------------

@Composable
fun OpenfyAmbientBackground(
    accent: Color = OpenfyColors.PrimaryAccent,
    accentAlpha: Float = 0.22f,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(OpenfyColors.Background)
            .drawBehind {
                drawRect(
                    brush = Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.0f to accent.copy(alpha = accentAlpha),
                            0.28f to accent.copy(alpha = accentAlpha * 0.35f),
                            0.55f to Color.Transparent
                        ),
                        startY = 0f,
                        endY = size.height * 0.65f
                    )
                )
            }
    ) {
        content()
    }
}

@Composable
fun OpenfyScreenHeader(
    title: String,
    modifier: Modifier = Modifier,
    leading: (@Composable () -> Unit)? = null,
    subtitle: String? = null,
    titleStyle: androidx.compose.ui.text.TextStyle = MaterialTheme.typography.headlineLarge,
    actions: @Composable RowScope.() -> Unit = {}
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (leading != null) {
            leading()
            Spacer(Modifier.width(10.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = titleStyle,
                color = OpenfyColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = OpenfyColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            content = actions
        )
    }
}

@Composable
fun OpenfyCircleIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 38.dp,
    iconSize: Dp = 20.dp,
    containerColor: Color = OpenfyColors.SubtleGlass,
    contentColor: Color = OpenfyColors.TextPrimary,
    enabled: Boolean = true,
    showActiveDot: Boolean = false
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.90f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
        label = "circle-btn-scale"
    )
    Box(
        modifier = modifier
            .size(size)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                alpha = if (enabled) 1f else 0.38f
            }
            .clip(CircleShape)
            .background(containerColor)
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                role = Role.Button,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = contentColor,
            modifier = Modifier.size(iconSize)
        )
        if (showActiveDot) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 4.dp)
                    .size(4.dp)
                    .clip(CircleShape)
                    .background(OpenfyColors.BrightHighlight)
            )
        }
    }
}

@Composable
fun OpenfyBackButton(onClick: () -> Unit, overMedia: Boolean = false, modifier: Modifier = Modifier) {
    OpenfyCircleIconButton(
        icon = Icons.AutoMirrored.Rounded.ArrowBack,
        contentDescription = "Back",
        onClick = onClick,
        containerColor = if (overMedia) Color.Black.copy(alpha = 0.48f) else OpenfyColors.SubtleGlass,
        contentColor = Color.White,
        modifier = modifier
    )
}

@Composable
fun OpenfyPlayFab(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    playing: Boolean = false,
    loading: Boolean = false,
    size: Dp = 52.dp,
    containerColor: Color = OpenfyColors.BrightHighlight,
    contentColor: Color = Color(0xFF040905),
    enabled: Boolean = true,
    elevation: Dp = 14.dp,
    contentDescription: String = if (playing) "Pause" else "Play"
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.91f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "play-fab-scale"
    )
    Box(
        modifier = modifier
            .size(size)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                alpha = if (enabled) 1f else 0.35f
            }
            .shadow(
                elevation = if (enabled) elevation else 0.dp,
                shape = CircleShape,
                ambientColor = containerColor.copy(alpha = 0.4f),
                spotColor = Color.Black.copy(alpha = 0.65f)
            )
            .clip(CircleShape)
            .background(containerColor)
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                role = Role.Button,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        if (loading && !playing) {
            CircularProgressIndicator(
                color = contentColor,
                strokeWidth = 2.6.dp,
                modifier = Modifier.size(size * 0.42f)
            )
        } else {
            Icon(
                imageVector = if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                contentDescription = contentDescription,
                tint = contentColor,
                modifier = Modifier.size(size * 0.56f)
            )
        }
    }
}

@Composable
fun OpenfyPillChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null,
    height: Dp = 34.dp,
    horizontalPadding: Dp = if (leadingIcon != null) 12.dp else 15.dp
) {
    val bg by animateColorAsState(
        targetValue = if (selected) OpenfyColors.BrightHighlight else OpenfyColors.InteractiveSurface,
        animationSpec = tween(180),
        label = "chip-bg"
    )
    val fg by animateColorAsState(
        targetValue = if (selected) Color(0xFF050A06) else OpenfyColors.TextPrimary,
        animationSpec = tween(180),
        label = "chip-fg"
    )
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.94f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
        label = "chip-scale"
    )
    Row(
        modifier = modifier
            .height(height)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(CircleShape)
            .background(bg)
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                role = Role.Tab,
                onClick = onClick
            )
            .padding(horizontal = horizontalPadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        if (leadingIcon != null) {
            Icon(
                imageVector = leadingIcon,
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size(15.dp)
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = fg,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun OpenfyPrimaryPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    containerColor: Color = OpenfyColors.BrightHighlight,
    contentColor: Color = Color(0xFF050A06)
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.height(46.dp),
        shape = CircleShape,
        colors = ButtonDefaults.buttonColors(
            containerColor = containerColor,
            contentColor = contentColor,
            disabledContainerColor = containerColor.copy(alpha = 0.30f),
            disabledContentColor = contentColor.copy(alpha = 0.55f)
        ),
        contentPadding = PaddingValues(horizontal = 20.dp)
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(19.dp))
            Spacer(Modifier.width(7.dp))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
    }
}

@Composable
fun OpenfyTonalPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    containerColor: Color = OpenfyColors.InteractiveSurface,
    contentColor: Color = OpenfyColors.TextPrimary
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.height(44.dp),
        shape = CircleShape,
        colors = ButtonDefaults.buttonColors(
            containerColor = containerColor,
            contentColor = contentColor,
            disabledContainerColor = containerColor.copy(alpha = 0.45f),
            disabledContentColor = contentColor.copy(alpha = 0.4f)
        ),
        contentPadding = PaddingValues(horizontal = 18.dp)
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(7.dp))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}

@Composable
fun OpenfyPillSearchBar(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    onSubmit: (() -> Unit)? = null,
    onClear: () -> Unit = { onValueChange("") },
    onFocusChanged: (Boolean) -> Unit = {},
    showSubmitButton: Boolean = false,
    fieldModifier: Modifier = Modifier
) {
    var focused by remember { mutableStateOf(false) }
    val borderColor by animateColorAsState(
        targetValue = if (focused) OpenfyColors.PrimaryAccent.copy(alpha = 0.75f) else Color.Transparent,
        animationSpec = tween(180),
        label = "search-border"
    )
    val bgColor by animateColorAsState(
        targetValue = if (focused) Color(0xFF22222A) else OpenfyColors.CardSurface,
        animationSpec = tween(180),
        label = "search-bg"
    )
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(bgColor)
            .border(1.2.dp, borderColor, RoundedCornerShape(14.dp))
            .padding(start = 14.dp, end = if (value.isNotEmpty() || showSubmitButton) 6.dp else 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Rounded.Search,
            contentDescription = null,
            tint = if (focused) OpenfyColors.TextPrimary else OpenfyColors.TextSecondary,
            modifier = Modifier.size(20.dp)
        )
        Spacer(Modifier.width(10.dp))
        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (value.isEmpty()) {
                Text(
                    text = placeholder,
                    style = MaterialTheme.typography.bodyMedium,
                    color = OpenfyColors.TextTertiary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(
                    color = OpenfyColors.TextPrimary,
                    fontWeight = FontWeight.Medium
                ),
                cursorBrush = SolidColor(OpenfyColors.BrightHighlight),
                keyboardOptions = KeyboardOptions(
                    imeAction = if (onSubmit != null) ImeAction.Search else ImeAction.Done
                ),
                keyboardActions = KeyboardActions(
                    onSearch = { onSubmit?.invoke() },
                    onDone = { onSubmit?.invoke() }
                ),
                modifier = fieldModifier
                    .fillMaxWidth()
                    .onFocusChanged {
                        focused = it.isFocused
                        onFocusChanged(it.isFocused)
                    }
            )
        }
        AnimatedVisibility(
            visible = value.isNotEmpty(),
            enter = fadeIn(tween(140)) + scaleIn(initialScale = 0.8f, animationSpec = tween(140)),
            exit = fadeOut(tween(120)) + scaleOut(targetScale = 0.8f, animationSpec = tween(120))
        ) {
            IconButton(onClick = onClear, modifier = Modifier.size(34.dp)) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Clear",
                    tint = OpenfyColors.TextSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
        if (showSubmitButton && onSubmit != null && value.isNotEmpty()) {
            Spacer(Modifier.width(2.dp))
            OpenfyCircleIconButton(
                icon = Icons.AutoMirrored.Rounded.ArrowForward,
                contentDescription = "Search",
                onClick = onSubmit,
                size = 34.dp,
                iconSize = 18.dp,
                containerColor = OpenfyColors.BrightHighlight,
                contentColor = Color(0xFF040905)
            )
        }
    }
}

@Composable
fun OpenfyTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String? = null,
    placeholder: String = "",
    modifier: Modifier = Modifier,
    keyboardType: KeyboardType = KeyboardType.Text,
    imeAction: ImeAction = ImeAction.Done,
    onDone: () -> Unit = {}
) {
    var focused by remember { mutableStateOf(false) }
    val borderColor by animateColorAsState(
        targetValue = if (focused) OpenfyColors.PrimaryAccent.copy(alpha = 0.8f) else Color.Transparent,
        animationSpec = tween(160),
        label = "field-border"
    )
    Column(modifier = modifier) {
        if (!label.isNullOrBlank()) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = OpenfyColors.TextSecondary,
                modifier = Modifier.padding(start = 2.dp, bottom = 6.dp)
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(OpenfyColors.InteractiveSurface)
                .border(1.2.dp, borderColor, RoundedCornerShape(14.dp))
                .padding(horizontal = 14.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            if (value.isEmpty() && placeholder.isNotEmpty()) {
                Text(
                    text = placeholder,
                    style = MaterialTheme.typography.bodyMedium,
                    color = OpenfyColors.TextTertiary,
                    maxLines = 1
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(
                    color = OpenfyColors.TextPrimary,
                    fontWeight = FontWeight.Medium
                ),
                cursorBrush = SolidColor(OpenfyColors.BrightHighlight),
                keyboardOptions = KeyboardOptions(
                    keyboardType = keyboardType,
                    imeAction = imeAction
                ),
                keyboardActions = KeyboardActions(onDone = { onDone() }),
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { focused = it.isFocused }
            )
        }
    }
}

/** Slim modern Spotify-style scrubber built atop Material3 Slider for full accessibility. */
@Composable
fun OpenfySlimSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    onValueChangeFinished: (() -> Unit)? = null,
    activeTrackColor: Color = Color.White,
    inactiveTrackColor: Color = Color.White.copy(alpha = 0.22f),
    thumbColor: Color = Color.White,
    trackHeight: Dp = 4.dp
) {
    val interactionSource = remember { MutableInteractionSource() }
    val dragged by interactionSource.collectIsDraggedAsState()
    val pressed by interactionSource.collectIsPressedAsState()
    val active = dragged || pressed
    val thumbSize by animateDpAsState(
        targetValue = if (active) 16.dp else 11.dp,
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
        label = "slider-thumb"
    )
    val animatedTrackHeight by animateDpAsState(
        targetValue = if (active) trackHeight + 1.5.dp else trackHeight,
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
        label = "slider-track"
    )
    val span = (valueRange.endInclusive - valueRange.start).coerceAtLeast(0.0001f)
    val fraction = ((value - valueRange.start) / span).coerceIn(0f, 1f)

    Slider(
        value = value.coerceIn(valueRange.start, valueRange.endInclusive),
        onValueChange = onValueChange,
        onValueChangeFinished = onValueChangeFinished,
        enabled = enabled,
        valueRange = valueRange,
        steps = steps,
        interactionSource = interactionSource,
        colors = SliderDefaults.colors(
            thumbColor = thumbColor,
            activeTrackColor = activeTrackColor,
            inactiveTrackColor = inactiveTrackColor
        ),
        thumb = {
            Box(
                modifier = Modifier.size(18.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(thumbSize)
                        .shadow(4.dp, CircleShape)
                        .clip(CircleShape)
                        .background(if (active && thumbColor == Color.White) OpenfyColors.BrightHighlight else thumbColor)
                )
            }
        },
        track = {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(animatedTrackHeight)
                    .clip(CircleShape)
                    .background(inactiveTrackColor)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(fraction)
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .background(if (active && activeTrackColor == Color.White) OpenfyColors.BrightHighlight else activeTrackColor)
                )
            }
        },
        modifier = modifier.height(30.dp)
    )
}

@Composable
fun OpenfyModalSheet(
    onDismissRequest: () -> Unit,
    skipPartiallyExpanded: Boolean = true,
    containerColor: Color = OpenfyColors.SheetSurface,
    content: @Composable ColumnScope.() -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = skipPartiallyExpanded)
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = containerColor,
        contentColor = OpenfyColors.TextPrimary,
        tonalElevation = 0.dp,
        scrimColor = Color.Black.copy(alpha = 0.68f),
        windowInsets = WindowInsets(0, 0, 0, 0),
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 12.dp, bottom = 6.dp)
                    .width(38.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.22f))
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding(),
            content = content
        )
    }
}

data class SheetAction(
    val label: String,
    val icon: ImageVector,
    val subtitle: String? = null,
    val destructive: Boolean = false,
    val enabled: Boolean = true,
    val tint: Color? = null,
    val onClick: () -> Unit
)

@Composable
fun SheetActionRow(action: SheetAction) {
    val color = when {
        !action.enabled -> OpenfyColors.TextTertiary
        action.destructive -> OpenfyColors.ErrorRed
        action.tint != null -> action.tint
        else -> OpenfyColors.TextPrimary
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = action.enabled, onClick = action.onClick)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(
                    if (action.destructive) OpenfyColors.ErrorRed.copy(alpha = 0.12f)
                    else OpenfyColors.SubtleGlass
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = action.icon,
                contentDescription = null,
                tint = color,
                modifier = Modifier.size(20.dp)
            )
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = action.label,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = color,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!action.subtitle.isNullOrBlank()) {
                Text(
                    text = action.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = OpenfyColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun TrackOptionsSheet(
    title: String,
    subtitle: String,
    artworkUrl: String?,
    actions: List<SheetAction>,
    onDismiss: () -> Unit
) {
    OpenfyModalSheet(onDismissRequest = onDismiss) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TrackArtwork(url = artworkUrl, size = 50.dp, corner = 10.dp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = OpenfyColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = OpenfyColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        HorizontalDivider(
            color = OpenfyColors.HairlineDivider,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
        )
        actions.forEach { action ->
            SheetActionRow(
                action = action.copy(onClick = {
                    onDismiss()
                    action.onClick()
                })
            )
        }
        Spacer(Modifier.height(10.dp))
    }
}

@Composable
fun OpenfyEmptyState(
    icon: ImageVector,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 32.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.radialGradient(
                            listOf(
                                OpenfyColors.PrimaryAccent.copy(alpha = 0.28f),
                                OpenfyColors.SoftAccentContainer.copy(alpha = 0.55f)
                            )
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = OpenfyColors.BrightHighlight,
                    modifier = Modifier.size(32.dp)
                )
            }
            Spacer(Modifier.height(18.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall,
                color = OpenfyColors.TextPrimary,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = OpenfyColors.TextSecondary,
                textAlign = TextAlign.Center
            )
            if (actionLabel != null && onAction != null) {
                Spacer(Modifier.height(22.dp))
                OpenfyPrimaryPillButton(text = actionLabel, onClick = onAction)
            }
        }
    }
}

@Composable
fun AudioOutputPickerButton(
    modifier: Modifier = Modifier,
    containerColor: Color = Color.Transparent,
    contentColor: Color = OpenfyColors.TextSecondary
) {
    val context = LocalContext.current
    if (containerColor == Color.Transparent) {
        IconButton(onClick = { openAudioOutputPicker(context) }, modifier = modifier) {
            Icon(
                imageVector = Icons.Rounded.Speaker,
                contentDescription = "Choose audio output",
                tint = contentColor,
                modifier = Modifier.size(22.dp)
            )
        }
    } else {
        OpenfyCircleIconButton(
            icon = Icons.Rounded.Speaker,
            contentDescription = "Choose audio output",
            onClick = { openAudioOutputPicker(context) },
            containerColor = containerColor,
            contentColor = contentColor,
            modifier = modifier
        )
    }
}

fun launchAudioOutputPicker(context: Context) = openAudioOutputPicker(context)

// ---------------------------------------------------------------------------
// Artwork, Avatars, Playing Equalizer & Editorial Genre Tiles
// ---------------------------------------------------------------------------

@Composable
fun TrackArtwork(
    url: String?,
    size: Dp,
    corner: Dp = 10.dp,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(corner),
    fallbackUrl: String? = null,
    contentDescription: String? = null
) {
    val context = LocalContext.current
    val resolvedModel = remember(url, size) {
        val trimmed = url?.trim().orEmpty()
        when {
            trimmed.isEmpty() -> null
            trimmed.startsWith("/") -> File(trimmed)
            else -> artworkForSize(trimmed, (size.value * 3f).roundToInt().coerceAtLeast(300))
        }
    }
    val resolvedFallback = remember(fallbackUrl, url, resolvedModel) {
        val explicit = fallbackUrl?.trim().orEmpty()
        val rawUrl = url?.trim().orEmpty()
        when {
            explicit.isNotEmpty() && explicit != rawUrl ->
                if (explicit.startsWith("/")) File(explicit) else explicit
            rawUrl.isNotEmpty() && !rawUrl.startsWith("/") && resolvedModel is String && resolvedModel != rawUrl ->
                rawUrl
            else -> null
        }
    }
    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(
                Brush.linearGradient(
                    listOf(Color(0xFF282832), Color(0xFF15151A))
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Rounded.MusicNote,
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.28f),
            modifier = Modifier.size((size * 0.40f).coerceIn(16.dp, 64.dp))
        )
        if (resolvedFallback != null) {
            AsyncImage(
                model = remember(resolvedFallback, context) {
                    ImageRequest.Builder(context).data(resolvedFallback).build()
                },
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
        if (resolvedModel != null) {
            val request = remember(resolvedModel, context) {
                ImageRequest.Builder(context)
                    .data(resolvedModel)
                    .crossfade(if (resolvedFallback != null) 180 else 240)
                    .build()
            }
            AsyncImage(
                model = request,
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

@Composable
fun PlayingIndicator(
    playing: Boolean,
    modifier: Modifier = Modifier,
    color: Color = OpenfyColors.BrightHighlight
) {
    val idleHeights = listOf(0.28f, 0.56f, 0.36f)
    val barHeights = if (playing) {
        val infiniteTransition = rememberInfiniteTransition(label = "playing-indicator")
        val bar1 by infiniteTransition.animateFloat(
            initialValue = 0.22f,
            targetValue = 1.0f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 360, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "eq-bar-1"
        )
        val bar2 by infiniteTransition.animateFloat(
            initialValue = 0.96f,
            targetValue = 0.26f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 480, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "eq-bar-2"
        )
        val bar3 by infiniteTransition.animateFloat(
            initialValue = 0.20f,
            targetValue = 0.88f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 420, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "eq-bar-3"
        )
        listOf(bar1, bar2, bar3)
    } else {
        idleHeights
    }
    val barTint = if (playing) color else color.copy(alpha = 0.50f)

    Row(
        modifier = modifier
            .height(13.dp)
            .semantics {
                contentDescription = if (playing) "Playing" else "Paused"
            },
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        for (i in 0..2) {
            Box(
                modifier = Modifier
                    .width(2.5.dp)
                    .fillMaxHeight(barHeights[i].coerceIn(0.2f, 1f))
                    .clip(CircleShape)
                    .background(barTint)
            )
        }
    }
}

@Composable
fun ArtistAvatar(name: String, vm: AppViewModel, size: Dp, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val artistArtworks by vm.artistArtworks.collectAsState()
    LaunchedEffect(name) { vm.preloadArtistArtwork(name) }
    val imageUrl = artistArtworks[name.trim().lowercase(Locale.ROOT)]
    Box(
        modifier
            .size(size)
            .clip(CircleShape)
            .background(
                Brush.linearGradient(
                    listOf(Color(0xFF2B2B36), Color(0xFF17171D))
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            Icons.Rounded.Person,
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.34f),
            modifier = Modifier.size((size * 0.44f).coerceIn(18.dp, 64.dp))
        )
        if (!imageUrl.isNullOrBlank()) {
            val model = remember(imageUrl) {
                if (imageUrl.startsWith("/")) File(imageUrl) else imageUrl
            }
            val request = remember(model, context) {
                ImageRequest.Builder(context)
                    .data(model)
                    .crossfade(240)
                    .build()
            }
            AsyncImage(
                model = request,
                contentDescription = "Artist image for $name",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

private fun openAudioOutputPicker(context: Context) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        val shown = runCatching {
            MediaRouter2.getInstance(context).showSystemOutputSwitcher()
        }.getOrDefault(false)
        if (shown) return
    }
    fun launch(action: String): Boolean = runCatching {
        val intent = Intent(action)
        if (context !is Activity) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        true
    }.getOrDefault(false)
    if (!launch(Settings.ACTION_BLUETOOTH_SETTINGS)) {
        launch(Settings.ACTION_SOUND_SETTINGS)
    }
}

fun formatTime(ms: Long): String {
    if (ms <= 0) return "0:00"
    val total = ms / 1000
    val minutes = total / 60
    val seconds = total % 60
    return "$minutes:${seconds.toString().padStart(2, '0')}"
}

/** Shared visual encoding for activable modes: Spotify green when on, muted when off. */
@Composable
fun ModeTint(active: Boolean): Color =
    if (active) OpenfyColors.BrightHighlight else OpenfyColors.TextSecondary

/** Matching subtle background used with [ModeTint] for activable modes. */
@Composable
fun ModeBackground(active: Boolean): Color =
    if (active) OpenfyColors.PrimaryAccent.copy(alpha = 0.16f) else Color.Transparent

@Composable
fun SectionHeading(
    title: String,
    modifier: Modifier = Modifier,
    horizontalPadding: Dp = 16.dp,
    action: (@Composable () -> Unit)? = null
) {
    Row(
        modifier
            .fillMaxWidth()
            .padding(start = horizontalPadding, end = horizontalPadding, top = 22.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            color = OpenfyColors.TextPrimary,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        action?.invoke()
    }
}

@Composable
fun SleepTimerStatus() {
    val remaining by PlayerController.sleepRemainingSeconds.collectAsState()
    val endOfTrack by PlayerController.sleepEndOfTrack.collectAsState()
    val visible = remaining > 0L || endOfTrack
    val endDescription = stringResource(R.string.cd_sleep_timer_end)

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(180)) + expandHorizontally(tween(180)),
        exit = fadeOut(tween(150)) + shrinkHorizontally(tween(150))
    ) {
        val minutes = remaining / 60
        val seconds = (remaining % 60).toString().padStart(2, '0')
        val label = if (endOfTrack) "End" else "$minutes:$seconds"
        val semanticsText = if (endOfTrack) {
            endDescription
        } else {
            "Sleep timer, $minutes minutes $seconds seconds remaining"
        }
        Surface(
            color = OpenfyColors.PrimaryAccent.copy(alpha = 0.18f),
            shape = CircleShape,
            modifier = Modifier
                .padding(end = 4.dp)
                .semantics { contentDescription = semanticsText }
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.Rounded.Timer,
                    contentDescription = null,
                    tint = OpenfyColors.BrightHighlight,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    label,
                    style = MaterialTheme.typography.labelMedium,
                    color = OpenfyColors.BrightHighlight,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Floating Spotify-style MiniPlayer (dynamically tinted, isolated progress)
// ---------------------------------------------------------------------------

@Composable
fun MiniPlayer(nav: NavController, vm: AppViewModel, modifier: Modifier = Modifier) {
    val current by PlayerController.currentTrack.collectAsState()
    val playing by PlayerController.isPlaying.collectAsState()
    val buffering by PlayerController.isBuffering.collectAsState()
    val resolving by PlayerController.isResolving.collectAsState()
    val playbackError by PlayerController.playbackError.collectAsState()
    val favoriteIds by vm.favoriteIds.collectAsState(initial = emptySet())
    val downloaded by vm.library.collectAsState(initial = emptyList())

    val track = current ?: return
    val isBusy = buffering || resolving
    val showPlaybackError = PlaybackStatusPolicy.shouldShowError(
        error = playbackError,
        isPlaying = playing,
        isBuffering = buffering,
        isResolving = resolving
    )
    val isFavorite = track.id in favoriteIds
    val isDownloaded = remember(track.id, downloaded) {
        downloaded.any { it.id == track.id && it.localPath.isNotBlank() }
    }
    val accent = rememberArtworkAccentColor(track.thumbnailUrl, fallback = OpenfyColors.PrimaryAccent)
    val topTint = accent.toMiniPlayerTopTint()
    val bottomTint = accent.toMiniPlayerBottomTint()

    var slideDirection by remember { mutableIntStateOf(1) }
    var dragOffsetPx by remember { mutableFloatStateOf(0f) }
    val animatedDragOffset by animateFloatAsState(
        targetValue = dragOffsetPx,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "mini-swipe-offset"
    )
    val trackById = remember { mutableStateMapOf(track.id to track) }
    val recentTrackIds = remember { ArrayDeque<String>().apply { addLast(track.id) } }
    LaunchedEffect(track) {
        trackById[track.id] = track
        recentTrackIds.remove(track.id)
        recentTrackIds.addLast(track.id)
        while (recentTrackIds.size > 8) {
            val oldest = recentTrackIds.removeFirst()
            trackById.remove(oldest)
        }
    }

    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp)
            .shadow(
                elevation = 16.dp,
                shape = shape,
                ambientColor = Color.Black.copy(alpha = 0.7f),
                spotColor = Color.Black.copy(alpha = 0.85f)
            )
            .clip(shape)
            .background(Brush.verticalGradient(listOf(topTint, bottomTint)))
            .border(0.75.dp, Color.White.copy(alpha = 0.10f), shape)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .pointerInput(Unit) {
                        var totalDrag = 0f
                        detectHorizontalDragGestures(
                            onDragStart = {
                                totalDrag = 0f
                                dragOffsetPx = 0f
                            },
                            onDragEnd = {
                                when {
                                    totalDrag <= -56f -> {
                                        slideDirection = 1
                                        PlayerController.next()
                                    }
                                    totalDrag >= 56f -> {
                                        slideDirection = -1
                                        PlayerController.previous()
                                    }
                                }
                                totalDrag = 0f
                                dragOffsetPx = 0f
                            },
                            onDragCancel = {
                                totalDrag = 0f
                                dragOffsetPx = 0f
                            }
                        ) { change, dragAmount ->
                            change.consume()
                            totalDrag += dragAmount
                            dragOffsetPx = totalDrag.coerceIn(-110f, 110f)
                        }
                    }
                    .clickable { nav.navigate("player") { launchSingleTop = true } }
                    .padding(start = 10.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AnimatedContent(
                    targetState = track.id,
                    modifier = Modifier
                        .weight(1f)
                        .graphicsLayer { translationX = animatedDragOffset },
                    transitionSpec = {
                        if (slideDirection >= 0) {
                            (slideInHorizontally(initialOffsetX = { it / 2 }, animationSpec = tween(220)) + fadeIn(tween(200))) togetherWith
                                (slideOutHorizontally(targetOffsetX = { -it / 2 }, animationSpec = tween(200)) + fadeOut(tween(180)))
                        } else {
                            (slideInHorizontally(initialOffsetX = { -it / 2 }, animationSpec = tween(220)) + fadeIn(tween(200))) togetherWith
                                (slideOutHorizontally(targetOffsetX = { it / 2 }, animationSpec = tween(200)) + fadeOut(tween(180)))
                        }
                    },
                    label = "mini-track"
                ) { visibleId ->
                    val visibleTrack = trackById[visibleId] ?: track
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        TrackArtwork(
                            url = visibleTrack.thumbnailUrl,
                            size = 44.dp,
                            corner = 8.dp,
                            modifier = Modifier.shadow(6.dp, RoundedCornerShape(8.dp))
                        )
                        Spacer(Modifier.width(11.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = visibleTrack.displayTitle,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                            Spacer(Modifier.height(1.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (playing) {
                                    PlayingIndicator(
                                        playing = true,
                                        modifier = Modifier.padding(end = 6.dp)
                                    )
                                }
                                Text(
                                    text = when {
                                        showPlaybackError -> playbackError.orEmpty()
                                        isBusy && !playing -> "Loading…"
                                        else -> visibleTrack.displayArtist
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (showPlaybackError) OpenfyColors.ErrorRed else Color.White.copy(alpha = 0.74f)
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.width(4.dp))
                if (!isDownloaded && !track.sourceUrl.isNullOrBlank()) {
                    IconButton(
                        onClick = { vm.downloadTrack(track) },
                        modifier = Modifier.size(38.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DownloadForOffline,
                            contentDescription = "Download ${track.displayTitle}",
                            tint = Color.White.copy(alpha = 0.85f),
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
                val favScale by animateFloatAsState(
                    targetValue = if (isFavorite) 1.0f else 0.94f,
                    animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
                    label = "mini-fav"
                )
                IconButton(
                    onClick = { vm.toggleFavorite(track) },
                    modifier = Modifier.size(38.dp)
                ) {
                    Icon(
                        imageVector = if (isFavorite) Icons.Rounded.Favorite else Icons.Outlined.FavoriteBorder,
                        contentDescription = if (isFavorite) "Remove favorite" else "Add favorite",
                        tint = if (isFavorite) OpenfyColors.BrightHighlight else Color.White.copy(alpha = 0.82f),
                        modifier = Modifier
                            .size(22.dp)
                            .graphicsLayer {
                                scaleX = favScale
                                scaleY = favScale
                            }
                    )
                }
                IconButton(
                    onClick = { PlayerController.playPause() },
                    modifier = Modifier.size(42.dp)
                ) {
                    if (isBusy && !playing) {
                        CircularProgressIndicator(
                            color = Color.White,
                            strokeWidth = 2.2.dp,
                            modifier = Modifier.size(22.dp)
                        )
                    } else {
                        Icon(
                            imageVector = if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (playing) "Pause" else "Play",
                            tint = Color.White,
                            modifier = Modifier.size(30.dp)
                        )
                    }
                }
            }
            MiniPlayerProgressBar()
        }
    }
}

@Composable
private fun MiniPlayerProgressBar() {
    val position by PlayerController.positionMs.collectAsState()
    val duration by PlayerController.durationMs.collectAsState()
    val rawProgress = if (duration > 0L) min(position.toFloat() / duration.toFloat(), 1f).coerceIn(0f, 1f) else 0f
    val animatedProgress by animateFloatAsState(
        targetValue = rawProgress,
        animationSpec = tween(durationMillis = 240),
        label = "mini-progress"
    )
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp)
            .padding(bottom = 2.dp)
            .height(2.2.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.18f))
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(animatedProgress)
                .fillMaxHeight()
                .clip(CircleShape)
                .background(Color.White)
        )
    }
}

// ---------------------------------------------------------------------------
// Editorial Spotify-style Genre Artwork (curated gradients + crisp vectors)
// ---------------------------------------------------------------------------

private data class GenreStyle(
    val colors: List<Color>,
    val icon: ImageVector
)

private fun genreStyleFor(name: String, paletteIndex: Int? = null): GenreStyle {
    val key = name.lowercase().trim()
    val icon = when {
        listOf("rock", "metal", "punk", "grunge").any { key.contains(it) } -> Icons.Rounded.GraphicEq
        listOf("pop", "k-pop", "dance", "hits").any { key.contains(it) } -> Icons.Rounded.AutoAwesome
        listOf("hip", "rap", "trap", "drill").any { key.contains(it) } -> Icons.Rounded.Mic
        listOf("jazz", "blues", "soul").any { key.contains(it) } -> Icons.Rounded.Album
        listOf("classical", "piano", "orchestra", "instrumental").any { key.contains(it) } -> Icons.Rounded.Piano
        listOf("electro", "edm", "house", "techno", "trance").any { key.contains(it) } -> Icons.Rounded.ElectricBolt
        listOf("lofi", "lo-fi").any { key.contains(it) } -> Icons.Rounded.NightlightRound
        listOf("chill", "ambient", "relax", "indie", "alternative").any { key.contains(it) } -> Icons.Rounded.Headphones
        listOf("latin", "reggaeton", "salsa").any { key.contains(it) } -> Icons.Rounded.LocalFireDepartment
        listOf("r&b", "rnb").any { key.contains(it) } -> Icons.Rounded.Favorite
        listOf("gaming", "game").any { key.contains(it) } -> Icons.Rounded.SportsEsports
        listOf("podcast", "talk").any { key.contains(it) } -> Icons.Rounded.Podcasts
        listOf("radio", "mix", "playlist", "pinguini").any { key.contains(it) } -> Icons.Rounded.Radio
        else -> Icons.Rounded.MusicNote
    }
    val palettes = listOf(
        listOf(Color(0xFF14833B), Color(0xFF0A3D1D)), // 0 spotify emerald
        listOf(Color(0xFF5438B0), Color(0xFF231750)), // 1 deep indigo
        listOf(Color(0xFF0F6B7A), Color(0xFF07323B)), // 2 deep teal
        listOf(Color(0xFFA8204E), Color(0xFF4D0D25)), // 3 crimson berry
        listOf(Color(0xFFB35318), Color(0xFF4F2108)), // 4 burnt amber
        listOf(Color(0xFF1F5493), Color(0xFF0C2647)), // 5 cobalt
        listOf(Color(0xFF7B2869), Color(0xFF36102F)), // 6 plum
        listOf(Color(0xFF277052), Color(0xFF0E3224)), // 7 pine jade
        listOf(Color(0xFF8C2D2D), Color(0xFF3F1212)), // 8 ruby
        listOf(Color(0xFF3D5A80), Color(0xFF1B2A3E))  // 9 slate blue
    )
    val idx = ((paletteIndex ?: key.hashCode()) and 0x7fffffff) % palettes.size
    return GenreStyle(colors = palettes[idx], icon = icon)
}

@Composable
fun GenreArtwork(
    name: String,
    size: Dp,
    modifier: Modifier = Modifier,
    corner: Dp = 10.dp
) {
    val style = remember(name) { genreStyleFor(name) }
    val shape = RoundedCornerShape(corner)
    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(
                Brush.linearGradient(
                    colors = style.colors,
                    start = Offset.Zero,
                    end = Offset(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY)
                )
            )
    ) {
        // Soft geometric highlight arc in top-left
        Box(
            modifier = Modifier
                .size(size * 0.9f)
                .offset(x = -size * 0.3f, y = -size * 0.35f)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.08f))
        )
        // Tilted Spotify-style glass emblem at bottom-right
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .offset(x = size * 0.08f, y = size * 0.08f)
                .size(size * 0.56f)
                .rotate(22f)
                .shadow(10.dp, RoundedCornerShape((size.value * 0.10f).dp.coerceIn(6.dp, 14.dp)))
                .clip(RoundedCornerShape((size.value * 0.10f).dp.coerceIn(6.dp, 14.dp)))
                .background(Color.White.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = style.icon,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.94f),
                modifier = Modifier.size((size * 0.28f).coerceAtLeast(14.dp))
            )
        }
        if (size >= 96.dp) {
            Text(
                text = name,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.ExtraBold,
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(12.dp)
            )
        }
    }
}

/** Wide Spotify-style "Browse all" category tile for Search empty state. */
@Composable
fun BrowseCategoryTile(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    paletteIndex: Int? = null
) {
    val style = remember(title, paletteIndex) { genreStyleFor(title, paletteIndex) }
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier = modifier
            .height(94.dp)
            .clip(shape)
            .background(
                Brush.linearGradient(
                    colors = style.colors,
                    start = Offset.Zero,
                    end = Offset(400f, 300f)
                )
            )
            .pressableScale(0.96f, onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .size(92.dp)
                .offset(x = (-24).dp, y = (-32).dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.08f))
        )
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .offset(x = 12.dp, y = 10.dp)
                .size(62.dp)
                .rotate(24f)
                .shadow(10.dp, RoundedCornerShape(12.dp))
                .clip(RoundedCornerShape(12.dp))
                .background(Color.White.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = style.icon,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(30.dp)
            )
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium.copy(fontSize = 15.sp),
            fontWeight = FontWeight.ExtraBold,
            color = Color.White,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
            lineHeight = 18.sp,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(start = 13.dp, top = 12.dp, end = 26.dp)
        )
    }
}

/** Shared helper for a borderless row's combined click + press highlight. */
fun Modifier.openfyRowClickable(
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null
): Modifier = if (onLongClick != null) {
    this.combinedClickable(onClick = onClick, onLongClick = onLongClick)
} else {
    this.clickable(onClick = onClick)
}

/** Shared small Spotify-style green "downloaded" check icon for subtitles. */
@Composable
fun DownloadedMiniBadge(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(14.dp)
            .clip(CircleShape)
            .background(OpenfyColors.PrimaryAccent.copy(alpha = 0.22f)),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Rounded.DownloadForOffline,
            contentDescription = "Downloaded",
            tint = OpenfyColors.BrightHighlight,
            modifier = Modifier.size(13.dp)
        )
    }
}

fun artworkForSize(url: String?, size: Int): String? {
    val u = url?.trim().orEmpty()
    if (u.isEmpty()) return null
    if (u.startsWith("/") || u.startsWith("file:") || u.startsWith("content:")) return u
    val sized = Regex("=w\\d+-h\\d+([\\w-]*)").replace(u) { "=w${size}-h${size}${it.groupValues[1]}" }
    if (sized != u) return sized
    return when {
        u.contains("i.ytimg.com/vi/", true) || u.contains("img.youtube.com/vi/", true) ->
            u.replace("/default.jpg", "/hq720.jpg")
                .replace("/mqdefault.jpg", "/hq720.jpg")
                .replace("/hqdefault.jpg", "/hq720.jpg")
                .replace("/sddefault.jpg", "/hq720.jpg")
        else -> u
    }
}
