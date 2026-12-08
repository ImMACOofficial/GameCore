package com.immaco.gamecore

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.view.InputDevice
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

@Composable
fun Onboarding(store: Store) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("Welcome to GameCore", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Black)
        Text("Your games in one console-style place. Games open as their own apps.")
        Text("Optional features are separate downloads. You can remove them at any time.")
        Text("No account, ads or analytics. No permission is asked until a feature needs it.")
        Choices("How do you want to play?", listOf("Automatic", "Portrait", "Landscape"), store.rotation) { store.rotation = it }
        ThemeChoices(store)
        Button({ store.onboarded = true }) { Text("Start") }
    }
}

@Composable
fun Choices(title: String, options: List<String>, selected: Int, pick: (Int) -> Unit) {
    Text(title, fontWeight = FontWeight.Bold)
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEachIndexed { i, label -> FilterChip(selected == i, { pick(i) }, { Text(label) }) }
    }
}

@Composable
fun ThemeChoices(store: Store) {
    Choices("Accent colour", Accents.map { it.first }, store.accent) { store.accent = it }
    Choices("Background", listOf("Midnight", "Black"), if (store.black) 1 else 0) { store.black = it == 1 }
    Choices("Animations", Animations, store.animation) { store.animation = it }
}

@Composable
fun AllAppsScreen(store: Store, apps: List<AppEntry>, go: (Screen) -> Unit) = Page("All apps", go) {
    val context = LocalContext.current
    Text("Tap a name to open it. Add puts it in your game library.")
    apps.forEach { app ->
        val data = store.game(app.pkg)
        val inLibrary = (app.isGame || data.added) && !data.hidden
        Row(verticalAlignment = Alignment.CenterVertically) {
            AppIcon(app, Modifier.size(40.dp))
            Text(app.label, Modifier.weight(1f).clickable { launchGame(context, store, app.pkg) }.padding(12.dp))
            TextButton({ store.save(data.copy(added = !inLibrary, hidden = inLibrary)) }) {
                Text(if (inLibrary) "Remove" else "Add")
            }
        }
    }
}

@Composable
fun SafetyScreen(resumes: Int, go: (Screen) -> Unit) = Page("Safety and permissions", go) {
    val context = LocalContext.current
    val usage = remember(resumes) { hasUsageAccess(context) }
    val installs = remember(resumes) { context.packageManager.canRequestPackageInstalls() }
    Panel {
        Text("Usage access: ${if (usage) "On" else "Off"}", fontWeight = FontWeight.Bold)
        Text("Used for playtime. It shows which apps you used and for how long, never what you did in them.")
        Button({ context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }) { Text("Open settings") }
    }
    Panel {
        Text("Install unknown apps: ${if (installs) "On" else "Off"}", fontWeight = FontWeight.Bold)
        Text("Needed only to install modules. Android still asks you to confirm each one.")
        Button({
            context.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}")),
            )
        }) { Text("Open settings") }
    }
    val extra = listOf(
        Triple("Display over other apps", "Needed for the game sidebar.", Settings.ACTION_MANAGE_OVERLAY_PERMISSION),
        Triple("Change system settings", "Needed only to set brightness for a game.", Settings.ACTION_MANAGE_WRITE_SETTINGS),
        Triple("Do Not Disturb access", "Needed only to silence notifications during a game.", Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS),
    )
    extra.forEach { (title, why, action) ->
        Panel {
            Text(title, fontWeight = FontWeight.Bold)
            Text(why)
            Button({
                val intent = Intent(action)
                if (action != Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS) {
                    intent.data = Uri.parse("package:${context.packageName}")
                }
                context.startActivity(intent)
            }) { Text("Open settings") }
        }
    }
    Text("Turn access off in the same screens at any time.")
}

@Composable
fun TesterScreen(go: (Screen) -> Unit) {
    DisposableEffect(Unit) {
        InputLog.active = true
        onDispose { InputLog.active = false }
    }
    var devices by remember { mutableStateOf(emptyList<String>()) }
    LaunchedEffect(Unit) {
        while (true) {
            devices = InputDevice.getDeviceIds().toList()
                .mapNotNull { InputDevice.getDevice(it) }
                .filter { !it.isVirtual }
                .mapNotNull { d ->
                    val types = listOfNotNull(
                        "controller".takeIf { d.supportsSource(InputDevice.SOURCE_GAMEPAD) },
                        "mouse".takeIf { d.supportsSource(InputDevice.SOURCE_MOUSE) },
                        "keyboard".takeIf { d.keyboardType == InputDevice.KEYBOARD_TYPE_ALPHABETIC },
                    )
                    if (types.isEmpty()) null else "${d.name} (${types.joinToString()})"
                }
            delay(2000)
        }
    }
    Page("Input tester", go) {
        Panel {
            Text("Connected devices", fontWeight = FontWeight.Bold)
            if (devices.isEmpty()) Text("No controller, mouse or keyboard found")
            devices.forEach { Text(it) }
        }
        Panel {
            Text("Last button or key", fontWeight = FontWeight.Bold)
            Text(InputLog.lastKey)
        }
        Panel {
            Text("Axes and pointer", fontWeight = FontWeight.Bold)
            Text(InputLog.axes)
        }
        Text("Use the arrow at the top or your phone's Back gesture to leave.")
    }
}
