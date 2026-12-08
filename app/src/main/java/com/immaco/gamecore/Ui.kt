package com.immaco.gamecore

import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

val Accents = listOf(
    "Teal" to Color(0xFF35E0C2), "Blue" to Color(0xFF5B9DFF),
    "Violet" to Color(0xFFB388FF), "Orange" to Color(0xFFFFA45B),
)
val Animations = listOf("Off", "Low", "Medium", "High", "Extreme")

/** Animation length in ms; the system "remove animations" setting always wins. */
@Composable
fun animationMillis(store: Store): Int {
    val scale = Settings.Global.getFloat(LocalContext.current.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
    return if (scale == 0f) 0 else listOf(0, 100, 180, 280, 400)[store.animation]
}

@Composable
fun GameCoreTheme(store: Store, content: @Composable () -> Unit) {
    val background = if (store.black) Color.Black else Color(0xFF0B0F1A)
    val colors = darkColorScheme(
        primary = Accents[store.accent].second,
        onPrimary = Color(0xFF06120F),
        background = background,
        surface = background,
        surfaceVariant = Color(0xFF182033),
    )
    MaterialTheme(colorScheme = colors) {
        Surface(Modifier.fillMaxSize(), color = colors.background, content = content)
    }
}

@Composable
fun Page(title: String, go: (Screen) -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { go(Screen.HOME) }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        }
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content,
        )
    }
}

@Composable
fun Panel(content: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
}
