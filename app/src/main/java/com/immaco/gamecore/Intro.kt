package com.immaco.gamecore

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import android.content.res.Configuration
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Settings as GearIcon
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

private class Step(
    val icon: ImageVector,
    val title: String,
    val text: String,
    val control: (@Composable () -> Unit)? = null,
)

/** First launch: one setting per scene, then a tour of the icons, features and downloads. */
@Composable
fun Onboarding(store: Store, done: (Screen) -> Unit) {
    val context = LocalContext.current
    var launch by remember { mutableStateOf(LaunchSettings.load(context, LaunchSettings.DEFAULT)) }
    val change: (LaunchSettings) -> Unit = {
        launch = it
        it.save(context, LaunchSettings.DEFAULT)
    }
    var index by remember { mutableStateOf(0) }

    val setup = listOf(
        Step(Icons.Default.Star, "Welcome to GameCore", "Your games in one console-style place. Let's set it up together, one thing at a time."),
        Step(AppsGlyph, "Screen layout", "Portrait and landscape each have their own home screen. Automatic follows how you hold the phone.") {
            Choices("Layout", listOf("Automatic", "Portrait", "Landscape"), store.rotation) { store.rotation = it }
        },
        Step(Icons.Default.Star, "Accent colour", "The glow used on buttons, tiles, effects and the game sidebar.") {
            Choices("Colour", Accents.map { it.first }, store.accent) { store.accent = it }
        },
        Step(Icons.Default.Star, "Background", "Midnight is deep blue. Black is darkest and easiest on an OLED screen.") {
            Choices("Background", listOf("Midnight", "Black"), if (store.black) 1 else 0) { store.black = it == 1 }
        },
        Step(Icons.Default.Star, "Animation quality", "Low is small and light. Medium adds particles. High adds 3D shapes and shadows. Extreme turns everything up and uses the most battery. Pick one and watch the background change.") {
            Choices("Quality", Animations, store.animation) { store.animation = it }
        },
        Step(Icons.Default.PlayArrow, "Animation speed", "How fast things move. This does not change how detailed they look.") {
            Choices("Speed", Speeds, store.speed) { store.speed = it }
        },
        Step(Icons.Default.PlayArrow, "Game start animation", "Plays when you press START. Tap it to skip. Try each one with the preview.") {
            LaunchStylePicker(store)
        },
        Step(AppsGlyph, "Game sidebar", "A small tab at the screen edge while you play. Drag the tab to move it. Open it to move or resize the panel.") {
            Toggle("Game sidebar", launch.sidebar) { change(launch.copy(sidebar = it)) }
            if (!Settings.canDrawOverlays(context)) {
                OutlinedButton({
                    context.startActivity(
                        Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}")),
                    )
                }) { Text("Allow \"Display over other apps\"") }
            }
        },
        Step(Icons.Default.GearIcon, "Live graphs", "Choose what the sidebar shows. Ping is measured to 1.1.1.1, not to the game server.") {
            Toggle("RAM graph", launch.ram) { change(launch.copy(ram = it)) }
            Toggle("CPU clock graph", launch.cpu) { change(launch.copy(cpu = it)) }
            Toggle("Ping graph", launch.ping) { change(launch.copy(ping = it)) }
            Toggle("Battery temperature graph", launch.temp) { change(launch.copy(temp = it)) }
        },
    )
    val tour = listOf(
        Step(Icons.Default.Search, "Search", "Find a game, sort by recent or most played, and filter favourites and categories."),
        Step(AppsGlyph, "Apps", "APPS at the top, or the grid tile, shows every app. Add any game Android missed."),
        Step(Icons.Default.PlayArrow, "Play", "Tap a tile to select it, then PLAY. You can choose that game's settings before it starts."),
        Step(Icons.Default.MoreVert, "Game options", "The three dots rename a game, set its cover and background, or remove it from the library."),
        Step(DownloadGlyph, "Downloads", "Feature packs add new looks. Download one and GameCore uses it straight away. They are files inside GameCore, never separate apps."),
        Step(AndroidGlyph, "Android settings", "The Android tile next to your games opens your phone's settings."),
        Step(Icons.Default.GearIcon, "GameCore settings", "The Settings tile: wallpaper, music, animations, sidebar, permissions and the input tester. You can replay this tour there."),
        Step(Icons.Default.Person, "Player badge", "Tap the letter in the corner for your name, picture, playtime and stats."),
        Step(Icons.Default.Home, "Home app", "To make GameCore your Home screen, choose it in Settings, then Choose Home app."),
        Step(Icons.Default.Lock, "Your privacy", "No account, ads or analytics. Permissions are asked only for the features that need them."),
    )
    val steps = setup + tour
    val step = steps[index]
    val last = index == steps.lastIndex
    val finish: (Screen) -> Unit = {
        store.onboarded = true
        done(it)
    }
    if (index > 0) BackHandler { index-- }

    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (index < setup.size) "SETUP ${index + 1} / ${setup.size}" else "TOUR ${index - setup.size + 1} / ${tour.size}",
                Modifier.weight(1f), fontWeight = FontWeight.Bold,
            )
            TextButton({ finish(Screen.HOME) }) { Text("Skip") }
        }
        LinearProgressIndicator(progress = { (index + 1f) / steps.size }, modifier = Modifier.fillMaxWidth())
        val wide = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
        val heading: @Composable () -> Unit = {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Emblem(store, step.icon)
                Text(
                    step.title.uppercase(), style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Black, textAlign = TextAlign.Center,
                )
                Typed(store, step.text)
            }
        }
        key(index) {
            Entrance(store, Modifier.weight(1f).fillMaxWidth()) {
                FitHeight(Modifier.fillMaxSize().padding(vertical = 6.dp)) {
                    val control = step.control
                    if (wide && control != null) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(20.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(Modifier.weight(1f)) { heading() }
                            Box(Modifier.weight(1f)) { Panel { control() } }
                        }
                    } else {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            heading()
                            control?.let { Panel { it() } }
                        }
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally)) {
            if (index > 0) OutlinedButton({ index-- }) { Text("Back") }
            if (last) OutlinedButton({ finish(Screen.FEATURES) }) { Text("Open downloads") }
            Button({ if (last) finish(Screen.HOME) else index++ }, shape = TechShape) {
                Text(if (last) "START PLAYING" else "NEXT", fontWeight = FontWeight.Black)
            }
        }
    }
}

/** Shows everything at once: content taller than the space is scaled down instead of scrolled. */
@Composable
private fun FitHeight(modifier: Modifier, content: @Composable () -> Unit) {
    Layout(content, modifier) { measurables, constraints ->
        val placeable = measurables.first().measure(
            constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity),
        )
        val scale = if (placeable.height > constraints.maxHeight) {
            constraints.maxHeight.toFloat() / placeable.height
        } else {
            1f
        }
        layout(constraints.maxWidth, constraints.maxHeight) {
            placeable.placeWithLayer(
                (constraints.maxWidth - placeable.width) / 2,
                ((constraints.maxHeight - placeable.height) / 2).coerceAtLeast(0),
            ) {
                scaleX = scale
                scaleY = scale
                transformOrigin = TransformOrigin(0.5f, 0f)
            }
        }
    }
}

/** The step's icon, circled by 3D cubes on the higher animation levels. */
@Composable
private fun Emblem(store: Store, icon: ImageVector) {
    val level = motionLevel(store)
    val time = sceneTime(store)
    val accent = store.accentColor
    val effect = store.effectColor
    Box(Modifier.size(92.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            if (level >= 3) {
                val count = if (level == 4) 6 else 3
                for (i in 0 until count) {
                    val angle = time.value * 1.2f + i * 6.283f / count
                    val p = center + Offset(kotlin.math.cos(angle) * size.width * 0.42f, kotlin.math.sin(angle) * size.height * 0.2f)
                    cube(p, size.width * 0.06f, time.value + i, time.value * 1.4f, if (i % 2 == 0) accent else effect)
                }
            }
        }
        Icon(icon, null, Modifier.size(40.dp), tint = accent)
    }
}

/** Explanation that types itself in. Shown at once when animations are off or small. */
@Composable
private fun Typed(store: Store, text: String) {
    val animate = motionLevel(store) >= 2
    var count by remember(text) { mutableStateOf(if (animate) 0 else text.length) }
    val wait = (14 * speedFactor(store)).toLong()
    LaunchedEffect(text, animate) {
        if (!animate) count = text.length
        while (count < text.length) {
            delay(wait)
            count++
        }
    }
    // The hidden remainder keeps the layout from jumping while typing.
    Box {
        Text(text, color = androidx.compose.ui.graphics.Color.Transparent, textAlign = TextAlign.Center)
        Text(text.take(count), Modifier.matchParentSize(), textAlign = TextAlign.Center)
    }
}
