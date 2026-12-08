package com.immaco.gamecore

import android.content.Context
import android.content.res.Configuration
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private const val OFFLINE = "You're offline. Connect to the internet to download features."

private fun online(context: Context): Boolean {
    val manager = context.getSystemService(ConnectivityManager::class.java)
    val network = manager.getNetworkCapabilities(manager.activeNetwork) ?: return false
    return network.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
}

private fun friendly(context: Context) =
    if (!online(context)) OFFLINE else "Couldn't reach the download server. Please try again."

/** Kept outside the screen so a download continues when you leave it. */
private object Active {
    private val scope = MainScope()
    var id by mutableStateOf("")
    var done by mutableStateOf(0L)
    var secondsLeft by mutableStateOf(-1L)
    val errors = mutableStateListOf<String>()

    fun start(context: Context, module: ModuleInfo) {
        if (id.isNotEmpty()) return
        if (!online(context)) {
            errors.add(0, "${module.name}: $OFFLINE")
            return
        }
        id = module.id
        done = 0
        secondsLeft = -1
        scope.launch {
            val file = File(context.cacheDir, module.file)
            file.delete()
            val started = System.currentTimeMillis()
            val watcher = launch {
                while (true) {
                    delay(200)
                    done = file.length()
                    val spent = System.currentTimeMillis() - started
                    if (done > 0) secondsLeft = spent * (module.size - done) / done / 1000
                }
            }
            runCatching { withContext(Dispatchers.IO) { Modules.install(context, Modules.download(context, module)) } }
                .onFailure {
                    file.delete()
                    // Our own safety checks explain themselves; network errors get plain wording.
                    val text = if (it is IllegalStateException || it is IllegalArgumentException) it.message else friendly(context)
                    errors.add(0, "${module.name}: $text")
                }
            watcher.cancel()
            id = ""
        }
    }
}

@Composable
fun FeaturesScreen(store: Store, resumes: Int, go: (Screen) -> Unit) {
    val context = LocalContext.current
    val portrait = LocalConfiguration.current.orientation == Configuration.ORIENTATION_PORTRAIT
    var list by remember { mutableStateOf<List<ModuleInfo>>(emptyList()) }
    var message by remember { mutableStateOf("Checking for features...") }
    var attempt by remember { mutableStateOf(0) }
    var changed by remember { mutableStateOf(0) }
    var tab by remember { mutableStateOf(0) }

    LaunchedEffect(attempt) {
        if (!online(context)) {
            message = OFFLINE
        } else {
            runCatching { withContext(Dispatchers.IO) { Modules.fetchList() } }
                .onSuccess { list = it; message = "" }
                .onFailure { message = friendly(context) }
        }
    }

    // An installed module stays manageable even when the list cannot be downloaded.
    val modules = list.ifEmpty {
        if (Modules.installed(context, Modules.TEST_ID) != null) {
            listOf(ModuleInfo(Modules.TEST_ID, "Test module", "Checks that modules work.", "", 0, "", 0))
        } else {
            emptyList()
        }
    }
    val installed = remember(resumes, modules, Active.id) { modules.filter { Modules.installed(context, it.id) != null } }
    val available = modules.filter { m ->
        val info = Modules.installed(context, m.id)
        info == null || m.versionCode > Modules.versionOf(info)
    }
    val tabs = listOf("Downloads (${available.size})", "Installed (${installed.size})", "Errors (${Active.errors.size})")

    val categories: @Composable () -> Unit = {
        tabs.forEachIndexed { i, label ->
            TextButton({ tab = i }) {
                Text(
                    label,
                    color = if (tab == i) Color.White else Color(0xFF80869A),
                    fontWeight = if (tab == i) FontWeight.Bold else FontWeight.Normal,
                )
            }
        }
    }
    val cards: @Composable ColumnScope.() -> Unit = {
        if (message.isNotEmpty()) Panel { Text(message) }
        if (tab == 2) {
            if (Active.errors.isEmpty()) Text("No errors.")
            Active.errors.forEach { Panel { Text(it) } }
            if (Active.errors.isNotEmpty()) TextButton({ Active.errors.clear() }) { Text("Clear errors") }
        } else {
            val shown = if (tab == 0) available else installed
            if (shown.isEmpty() && message.isEmpty()) Text("Nothing here.")
            shown.forEach { module ->
                val info = Modules.installed(context, module.id)
                val enabled = remember(changed, module) { store.moduleEnabled(module.id) }
                Column(
                    Modifier.fillMaxWidth()
                        .background(Color(0xCC141928), TechShape)
                        .border(1.dp, Color(0x88FFFFFF), TechShape)
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.size(56.dp).background(MaterialTheme.colorScheme.primary, TechShape),
                            contentAlignment = Alignment.Center,
                        ) { Icon(DownloadGlyph, null) }
                        Spacer(Modifier.width(12.dp))
                        Column {
                            val version = if (module.versionCode > 0) ": version 0.1.${module.versionCode}" else ""
                            Text(module.name + version, fontWeight = FontWeight.Bold)
                            Text(module.description, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    if (Active.id == module.id && module.size > 0) {
                        val part = (Active.done.toFloat() / module.size).coerceIn(0f, 1f)
                        LinearProgressIndicator(progress = { part }, modifier = Modifier.fillMaxWidth())
                        val left = if (Active.secondsLeft >= 0) " (${Active.secondsLeft} s left)" else ""
                        Text(
                            "%.2f MB / %.2f MB".format(Active.done / 1_048_576.0, module.size / 1_048_576.0) + left,
                            fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall,
                        )
                    } else if (tab == 0) {
                        Button({ Active.start(context.applicationContext, module) }, shape = TechShape) {
                            Text(if (info == null) "Download %.2f MB".format(module.size / 1_048_576.0) else "Update")
                        }
                    }
                    if (tab == 1) {
                        val reply = remember(resumes, changed, module) {
                            Modules.setState(context, module.id, store.moduleEnabled(module.id))
                        }
                        Text(if (enabled) "Enabled" else "Disabled")
                        Text("Module says: $reply", style = MaterialTheme.typography.bodySmall)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton({ store.setModuleEnabled(module.id, !enabled); changed++ }) {
                                Text(if (enabled) "Disable" else "Enable")
                            }
                            OutlinedButton({ Modules.uninstall(context, module.id) }) { Text("Uninstall") }
                        }
                        Text("Uninstalling deletes the module and its own data.", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton({ go(Screen.HOME) }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
            Text("DOWNLOADS", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black)
            IconButton({ message = "Checking for features..."; attempt++ }) { Icon(Icons.Default.Refresh, "Refresh") }
        }
        if (portrait) {
            Row { categories() }
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp), content = cards,
            )
        } else {
            Row(Modifier.fillMaxSize()) {
                Column(Modifier.width(190.dp)) { categories() }
                Column(
                    Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp), content = cards,
                )
            }
        }
    }
}
