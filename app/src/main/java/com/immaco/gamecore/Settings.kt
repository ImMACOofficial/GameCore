package com.immaco.gamecore

import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** One line of the settings list, outlined while focused or pressed. */
@Composable
private fun Line(icon: ImageVector, title: String, click: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val pressed by source.collectIsPressedAsState()
    val active = focused || pressed
    Row(
        Modifier.fillMaxWidth()
            .background(if (active) Color(0x33FFFFFF) else Color.Transparent, TechShape)
            .border(1.dp, if (active) MaterialTheme.colorScheme.primary else Color(0x14FFFFFF), TechShape)
            .clickable(source, null, onClick = click)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null)
        Spacer(Modifier.width(16.dp))
        Text(title)
    }
}

@Composable
fun SettingsScreen(store: Store, go: (Screen) -> Unit) {
    var section by remember { mutableStateOf("") }
    if (section.isNotEmpty()) BackHandler { section = "" }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var memory by remember { mutableStateOf("") }
    val up: (Screen) -> Unit = { if (section.isEmpty()) go(it) else section = "" }

    Page(section.ifEmpty { "Settings" }, up) {
        when (section) {
            "Appearance" -> {
                ThemeChoices(store)
                AnimationChoices(store)
                Choices("Tile size", listOf("Small", "Medium", "Large"), store.tile) { store.tile = it }
            }
            "Screen layout" -> {
                Choices("Layout", listOf("Automatic", "Portrait", "Landscape"), store.rotation) { store.rotation = it }
                Text("Portrait and landscape each have their own home screen.")
            }
            "Game defaults and sidebar" -> {
                var value by remember { mutableStateOf(LaunchSettings.load(context, LaunchSettings.DEFAULT)) }
                val change: (LaunchSettings) -> Unit = {
                    value = it
                    it.save(context, LaunchSettings.DEFAULT)
                }
                Text("Used for games you have not set up yet.")
                LaunchChoices(value, change)
                Toggle("Ask before each launch", value.ask) { change(value.copy(ask = it)) }
            }
            "Sidebar size and position" -> SidebarChoices()
            "Wallpaper" -> WallpaperChoices(store)
            "Background music" -> MusicChoices()
            "About" -> {
                Text("GameCore beta, version ${BuildConfig.VERSION_NAME}")
                Text("No account, ads or analytics. Your library stays on this phone.")
            }
            else -> {
                Line(Icons.Default.Star, "Appearance and animations") { section = "Appearance" }
                Line(Icons.Default.Star, "Wallpaper") { section = "Wallpaper" }
                Line(Icons.Default.PlayArrow, "Background music") { section = "Background music" }
                Line(AppsGlyph, "Screen layout") { section = "Screen layout" }
                Line(Icons.Default.PlayArrow, "Game defaults and sidebar") { section = "Game defaults and sidebar" }
                Line(AppsGlyph, "Sidebar size and position") { section = "Sidebar size and position" }
                Line(DownloadGlyph, "Downloads and features") { go(Screen.FEATURES) }
                Line(Icons.Default.Lock, "Safety and permissions") { go(Screen.SAFETY) }
                Line(Icons.Default.Build, "Input tester") { go(Screen.TESTER) }
                Line(Icons.Default.Refresh, if (Stats.canClearMemory) "Memory clear" else "Memory clear (blocked by Android)") {
                    memory = "Working..."
                    scope.launch { memory = withContext(Dispatchers.IO) { Stats.clearMemory(context) } }
                }
                if (memory.isNotEmpty()) Text(memory)
                Line(Icons.Default.Home, "Choose Home app") { context.startActivity(Intent(Settings.ACTION_HOME_SETTINGS)) }
                Line(AndroidGlyph, "Android settings") { context.startActivity(Intent(Settings.ACTION_SETTINGS)) }
                Line(Icons.Default.Refresh, "Replay introduction and tour") { store.onboarded = false }
                Line(Icons.Default.Info, "About") { section = "About" }
            }
        }
    }
}
