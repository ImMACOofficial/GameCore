package com.immaco.gamecore

import android.provider.Settings
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

val Accents = listOf(
    "Crimson" to Color(0xFFFF2D55), "Cyan" to Color(0xFF35D6FF), "Teal" to Color(0xFF35E0C2),
    "Violet" to Color(0xFFB388FF), "Orange" to Color(0xFFFFA45B),
)
val Animations = listOf("Off", "Low", "Medium", "High", "Extreme")
val TechShape = CutCornerShape(topStart = 14.dp, bottomEnd = 14.dp)

private fun glyph(path: String): ImageVector =
    ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
        .addPath(addPathNodes(path), fill = SolidColor(Color.White))
        .build()

val DownloadGlyph = glyph("M11,3h2v10l4,-4 1.4,1.4L12,16.8 5.6,10.4 7,9l4,4z M5,19h14v2H5z")
val AndroidGlyph = glyph("M7,10h10v8H7z M7,9c0,-6 10,-6 10,0z M4,10h2v6H4z M18,10h2v6h-2z M9,18h2v4H9z M13,18h2v4h-2z")
val AppsGlyph = glyph("M4,4h4v4H4z M10,4h4v4h-4z M16,4h4v4h-4z M4,10h4v4H4z M10,10h4v4h-4z M16,10h4v4h-4z M4,16h4v4H4z M10,16h4v4h-4z M16,16h4v4h-4z")

val Speeds = listOf("Slow", "Normal", "Fast")

/** Multiplier for durations. Speed is separate from how rich the animations are. */
fun speedFactor(store: Store) = listOf(1.6f, 1f, 0.6f)[store.speed]

/** The animation level in force; the system "remove animations" setting always wins. */
@Composable
fun motionLevel(store: Store): Int {
    val scale = Settings.Global.getFloat(LocalContext.current.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
    return if (scale == 0f) 0 else store.animation
}

/** Length of a transition in ms. */
@Composable
fun animationMillis(store: Store): Int = if (motionLevel(store) == 0) 0 else (260 * speedFactor(store)).toInt()

/** Seconds of animation at normal speed. Read it while drawing so only the drawing repeats. */
@Composable
fun sceneTime(store: Store): State<Float> {
    val moving = motionLevel(store) > 0
    val rate by rememberUpdatedState(1f / speedFactor(store))
    val time = remember { mutableStateOf(0f) }
    LaunchedEffect(moving) {
        var last = withFrameMillis { it }
        while (moving) {
            withFrameMillis {
                time.value += (it - last) / 1000f * rate
                last = it
            }
        }
    }
    return time
}

val Smooth = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)

/** Brings a step in: fade, a small rise and a slight zoom. */
@Composable
fun Entrance(store: Store, modifier: Modifier, content: @Composable () -> Unit) {
    val level = motionLevel(store)
    val progress = remember { Animatable(if (level == 0) 1f else 0f) }
    val millis = animationMillis(store)
    LaunchedEffect(Unit) { progress.animateTo(1f, tween(millis * 2, easing = Smooth)) }
    Box(
        modifier.graphicsLayer {
            val left = 1f - progress.value
            alpha = progress.value
            if (level >= 2) {
                scaleX = 1f - 0.04f * left
                scaleY = 1f - 0.04f * left
                translationY = left * 24.dp.toPx()
            }
        },
    ) { content() }
}

/** Dark grid with scenery that grows with the animation level. */
@Composable
private fun TechBackdrop(store: Store) {
    val level = motionLevel(store)
    val accent = store.accentColor
    val effect = store.effectColor
    val base = if (store.black) Color.Black else store.pack?.base ?: Color(0xFF0A0C14)
    val time = sceneTime(store)
    Canvas(Modifier.fillMaxSize().background(base)) {
        val step = 48.dp.toPx()
        var x = 0f
        while (x < size.width) {
            drawLine(Color.White.copy(alpha = 0.035f), Offset(x, 0f), Offset(x, size.height))
            x += step
        }
        var y = 0f
        while (y < size.height) {
            drawLine(Color.White.copy(alpha = 0.035f), Offset(0f, y), Offset(size.width, y))
            y += step
        }
        scenery(level, time.value, accent, effect)
    }
}

@Composable
fun GameCoreTheme(store: Store, content: @Composable () -> Unit) {
    val colors = darkColorScheme(
        primary = store.accentColor,
        onPrimary = Color.White,
        background = Color(0xFF0A0C14),
        surface = Color(0xFF121624),
        surfaceVariant = Color(0xFF181D2E),
        secondaryContainer = store.accentColor.copy(alpha = 0.35f),
    )
    // Console-style sizing: the whole interface is drawn smaller than Android's default.
    val density = LocalDensity.current
    val configuration = LocalConfiguration.current
    val shortSide = minOf(configuration.screenWidthDp, configuration.screenHeightDp)
    val shrink = (shortSide / 480f).coerceIn(0.74f, 0.85f)
    val compact = Density(density.density * shrink, density.fontScale)
    MaterialTheme(colorScheme = colors) {
        CompositionLocalProvider(LocalDensity provides compact, LocalContentColor provides Color.White) {
            Box(Modifier.fillMaxSize()) {
                if (store.wallpaper == 0) TechBackdrop(store) else Wallpaper(store)
                content()
            }
        }
    }
}

@Composable
fun Page(title: String, go: (Screen) -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { go(Screen.HOME) }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
            Text(title.uppercase(), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black)
        }
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content,
        )
    }
}

@Composable
fun Panel(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth()
            .background(Color(0xCC141928), TechShape)
            .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f), TechShape)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        content = content,
    )
}
