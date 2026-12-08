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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.platform.LocalContext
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

/** Animation length in ms; the system "remove animations" setting always wins. */
@Composable
fun animationMillis(store: Store): Int {
    val scale = Settings.Global.getFloat(LocalContext.current.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
    return if (scale == 0f) 0 else listOf(0, 120, 220, 340, 480)[store.animation]
}

/** Dark grid with a moving light sweep. Still when animations are off. */
@Composable
private fun TechBackdrop(store: Store) {
    val accent = Accents[store.accent].second
    val base = if (store.black) Color.Black else Color(0xFF0A0C14)
    var sweep = 0.35f
    if (animationMillis(store) > 0) {
        val moving by rememberInfiniteTransition(label = "bg").animateFloat(
            0f, 1f,
            infiniteRepeatable(tween(14000 - store.animation * 2200, easing = LinearEasing)),
            label = "sweep",
        )
        sweep = moving
    }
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
        val centre = sweep * (size.width + size.height) - size.height / 2
        drawRect(
            Brush.linearGradient(
                listOf(Color.Transparent, accent.copy(alpha = 0.14f), Color.Transparent),
                start = Offset(centre - 400f, 0f), end = Offset(centre + 400f, 500f),
            ),
        )
    }
}

@Composable
fun GameCoreTheme(store: Store, content: @Composable () -> Unit) {
    val colors = darkColorScheme(
        primary = Accents[store.accent].second,
        onPrimary = Color.White,
        background = Color(0xFF0A0C14),
        surface = Color(0xFF121624),
        surfaceVariant = Color(0xFF181D2E),
        secondaryContainer = Accents[store.accent].second.copy(alpha = 0.35f),
    )
    MaterialTheme(colorScheme = colors) {
        Box(Modifier.fillMaxSize()) {
            TechBackdrop(store)
            CompositionLocalProvider(LocalContentColor provides Color.White, content = content)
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
