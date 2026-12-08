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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
        ThemeChoices(store)
        Button({ store.onboarded = true }) { Text("Start") }
    }
}

@Composable
private fun Choices(title: String, options: List<String>, selected: Int, pick: (Int) -> Unit) {
    Text(title, fontWeight = FontWeight.Bold)
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEachIndexed { i, label -> FilterChip(selected == i, { pick(i) }, { Text(label) }) }
    }
}

@Composable
private fun ThemeChoices(store: Store) {
    Choices("Accent colour", Accents.map { it.first }, store.accent) { store.accent = it }
    Choices("Background", listOf("Midnight", "Black"), if (store.black) 1 else 0) { store.black = it == 1 }
    Choices("Animations", Animations, store.animation) { store.animation = it }
}

@Composable
fun SettingsScreen(store: Store, go: (Screen) -> Unit) = Page("Settings", go) {
    val context = LocalContext.current
    ThemeChoices(store)
    Choices("Tile size", listOf("Small", "Medium", "Large"), store.tile) { store.tile = it }
    Choices("Rotation", listOf("Automatic", "Portrait", "Landscape"), store.rotation) { store.rotation = it }
    Button({ context.startActivity(Intent(Settings.ACTION_HOME_SETTINGS)) }) { Text("Choose Home app") }
    OutlinedButton({ store.onboarded = false }) { Text("Replay introduction") }
    Text("Version ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.bodySmall)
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
    Text("Turn access off in the same screens at any time.")
}

@Composable
fun FeaturesScreen(store: Store, resumes: Int, go: (Screen) -> Unit) = Page("Features", go) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var list by remember { mutableStateOf<List<ModuleInfo>>(emptyList()) }
    var message by remember { mutableStateOf("Checking for modules...") }
    var busy by remember { mutableStateOf(false) }
    var attempt by remember { mutableStateOf(0) }
    var changed by remember { mutableStateOf(0) }

    LaunchedEffect(attempt) {
        runCatching { withContext(Dispatchers.IO) { Modules.fetchList() } }
            .onSuccess { list = it; message = "" }
            .onFailure { message = it.message ?: "Could not load the module list" }
    }

    if (message.isNotEmpty()) Text(message)
    OutlinedButton({ message = "Checking for modules..."; attempt++ }) { Text("Refresh") }

    // An installed module stays manageable even when the list cannot be downloaded.
    val shown = list.ifEmpty {
        if (Modules.installed(context, Modules.TEST_ID) != null) {
            listOf(ModuleInfo(Modules.TEST_ID, "Test module", "Checks that modules work.", "", 0, "", 0))
        } else emptyList()
    }

    shown.forEach { module ->
        val info = remember(resumes, module) { Modules.installed(context, module.id) }
        val enabled = remember(changed, module) { store.moduleEnabled(module.id) }
        val reply = remember(resumes, changed, module) {
            if (info == null) "" else Modules.setState(context, module.id, store.moduleEnabled(module.id))
        }
        val update = info != null && module.versionCode > Modules.versionOf(info)
        Panel {
            Text(module.name, fontWeight = FontWeight.Bold)
            Text(module.description)
            if (module.size > 0) Text("Download size: %.2f MB".format(module.size / 1_048_576.0))
            Text(
                "Status: " + when {
                    info == null -> "Not downloaded"
                    !enabled -> "Disabled"
                    update -> "Update available"
                    else -> "Enabled"
                },
            )
            if (reply.isNotEmpty()) Text("Module says: $reply", style = MaterialTheme.typography.bodySmall)
            if (info == null || update) {
                Button(
                    enabled = !busy,
                    onClick = {
                        busy = true
                        message = "Downloading..."
                        scope.launch {
                            runCatching {
                                withContext(Dispatchers.IO) { Modules.install(context, Modules.download(context, module)) }
                            }
                                .onSuccess { message = "" }
                                .onFailure { message = it.message ?: "Install failed" }
                            busy = false
                        }
                    },
                ) { Text(if (update) "Update" else "Download and install") }
            }
            if (info != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton({ store.setModuleEnabled(module.id, !enabled); changed++ }) {
                        Text(if (enabled) "Disable" else "Enable")
                    }
                    OutlinedButton({ Modules.uninstall(context, module.id) }) { Text("Uninstall") }
                }
                Text(
                    "Uninstalling deletes the module and its own data. GameCore settings stay.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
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
