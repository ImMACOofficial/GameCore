package com.immaco.gamecore

import android.content.Context
import android.content.res.Configuration
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
    var finished by mutableStateOf(0)
    val errors = mutableStateListOf<String>()

    fun start(context: Context, info: PackInfo, store: Store) {
        if (id.isNotEmpty()) return
        if (!online(context)) {
            errors.add(0, "${info.name}: $OFFLINE")
            return
        }
        id = info.id
        done = 0
        scope.launch {
            runCatching { withContext(Dispatchers.IO) { Packs.download(context, info) { done = it } } }
                .onSuccess { store.usePack(info.id) }
                .onFailure {
                    // Our own safety checks explain themselves; network errors get plain wording.
                    val text = if (it is IllegalStateException || it is IllegalArgumentException) it.message else friendly(context)
                    errors.add(0, "${info.name}: $text")
                }
            finished++
            id = ""
        }
    }
}

@Composable
fun FeaturesScreen(store: Store, go: (Screen) -> Unit) {
    val context = LocalContext.current
    val portrait = LocalConfiguration.current.orientation == Configuration.ORIENTATION_PORTRAIT
    var list by remember { mutableStateOf<List<PackInfo>>(emptyList()) }
    var message by remember { mutableStateOf("Checking for features...") }
    var attempt by remember { mutableStateOf(0) }
    var changed by remember { mutableStateOf(0) }
    var tab by remember { mutableStateOf(0) }

    LaunchedEffect(attempt) {
        if (!online(context)) {
            message = OFFLINE
        } else {
            runCatching { withContext(Dispatchers.IO) { Packs.fetchList() } }
                .onSuccess { list = it; message = "" }
                .onFailure { message = friendly(context) }
        }
    }

    val installed = remember(changed, Active.finished) { Packs.installed(context) }
    val available = list.filter { info -> installed.none { it.id == info.id && it.version >= info.version } }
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
        when (tab) {
            0 -> {
                if (message.isNotEmpty()) Panel { Text(message) }
                else if (available.isEmpty()) Text("You have everything.")
                available.forEach { info ->
                    Panel {
                        Text(info.name, fontWeight = FontWeight.Bold)
                        Text(info.description, style = MaterialTheme.typography.bodySmall)
                        if (Active.id == info.id) {
                            val part = (Active.done.toFloat() / info.size).coerceIn(0f, 1f)
                            LinearProgressIndicator(progress = { part }, modifier = Modifier.fillMaxWidth())
                            Text(
                                "${Active.done} / ${info.size} bytes",
                                fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall,
                            )
                        } else {
                            Button({ Active.start(context.applicationContext, info, store) }, shape = TechShape) {
                                Text("Download %.1f KB".format(info.size / 1024.0))
                            }
                        }
                    }
                }
            }
            1 -> {
                if (installed.isEmpty()) Text("Nothing downloaded yet.")
                installed.forEach { pack ->
                    val used = store.pack?.id == pack.id
                    Panel {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(40.dp).background(Brush.linearGradient(listOf(pack.accent, pack.effect)), TechShape))
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Text(pack.name + if (used) "  (in use)" else "", fontWeight = FontWeight.Bold)
                                Text(pack.description, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button({ store.usePack(if (used) "" else pack.id) }, shape = TechShape) {
                                Text(if (used) "Stop using" else "Use")
                            }
                            OutlinedButton({
                                if (used) store.usePack("")
                                Packs.delete(context, pack.id)
                                changed++
                            }) { Text("Delete") }
                        }
                    }
                }
                Text("Packs are files kept inside GameCore. No apps are installed.", style = MaterialTheme.typography.bodySmall)
            }
            else -> {
                if (Active.errors.isEmpty()) Text("No errors.")
                Active.errors.forEach { Panel { Text(it) } }
                if (Active.errors.isNotEmpty()) TextButton({ Active.errors.clear() }) { Text("Clear errors") }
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
            Row(Modifier.horizontalScroll(rememberScrollState())) { categories() }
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
