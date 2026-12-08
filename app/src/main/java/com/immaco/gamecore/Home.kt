package com.immaco.gamecore

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import java.io.File

private val Sorts = listOf("Name", "Recent", "Most played")

fun launchGame(context: Context, store: Store, pkg: String) {
    val intent = context.packageManager.getLaunchIntentForPackage(pkg) ?: return
    val data = store.game(pkg)
    store.save(data.copy(lastPlayed = System.currentTimeMillis(), launches = data.launches + 1))
    context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

@Composable
fun AppIcon(app: AppEntry, modifier: Modifier) {
    androidx.compose.foundation.Canvas(modifier) {
        drawIntoCanvas {
            app.icon.setBounds(0, 0, size.width.toInt(), size.height.toInt())
            app.icon.draw(it.nativeCanvas)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(store: Store, apps: List<AppEntry>, resumes: Int, go: (Screen) -> Unit) {
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    var sort by remember { mutableStateOf(0) }
    var category by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf<AppEntry?>(null) }
    var status by remember { mutableStateOf(deviceStatus(context)) }
    LaunchedEffect(Unit) {
        while (true) {
            status = deviceStatus(context)
            delay(5000)
        }
    }
    val times = remember(resumes) { playtime(context) }

    val library = apps.filter {
        val d = store.game(it.pkg)
        (it.isGame || d.added) && !d.hidden
    }
    fun name(a: AppEntry) = store.game(a.pkg).name.ifBlank { a.label }
    val shown = library
        .filter { name(it).contains(query, ignoreCase = true) }
        .filter { category.isEmpty() || store.game(it.pkg).category == category }
        .sortedWith(
            when (sort) {
                1 -> compareByDescending { store.game(it.pkg).lastPlayed }
                2 -> compareByDescending { times[it.pkg] ?: 0L }
                else -> compareBy { name(it).lowercase() }
            },
        )
    val favorites = shown.filter { store.game(it.pkg).favorite }
    val recent = library.filter { store.game(it.pkg).lastPlayed > 0 }
        .sortedByDescending { store.game(it.pkg).lastPlayed }.take(8)
    val categories = library.map { store.game(it.pkg).category }.filter { it.isNotBlank() }.distinct().sorted()

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Text("GameCore", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Black)
        Text(status, style = MaterialTheme.typography.bodySmall)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton({ go(Screen.APPS) }) { Text("All apps") }
            TextButton({ go(Screen.FEATURES) }) { Text("Features") }
            TextButton({ go(Screen.SAFETY) }) { Text("Safety") }
            TextButton({ go(Screen.TESTER) }) { Text("Input tester") }
            TextButton({ go(Screen.SETTINGS) }) { Text("Settings") }
            TextButton({ context.startActivity(Intent(Settings.ACTION_SETTINGS)) }) { Text("Android settings") }
        }
        OutlinedTextField(
            query, { query = it }, Modifier.fillMaxWidth(),
            placeholder = { Text("Search games") }, singleLine = true,
        )
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Sorts.forEachIndexed { i, label -> FilterChip(sort == i, { sort = i }, { Text(label) }) }
            categories.forEach { c ->
                FilterChip(category == c, { category = if (category == c) "" else c }, { Text(c) })
            }
        }

        if (library.isEmpty()) {
            Spacer(Modifier.height(24.dp))
            Text("No games detected. Android does not label every game.")
            Button({ go(Screen.APPS) }) { Text("Add a game") }
        }
        if (favorites.isNotEmpty()) Shelf("Favourites", favorites, store, times, { editing = it })
        if (recent.isNotEmpty() && query.isEmpty()) Shelf("Recently played", recent, store, times, { editing = it })
        if (shown.isNotEmpty()) Shelf("Library", shown, store, times, { editing = it })
        if (library.isNotEmpty()) {
            Text("Tap Edit under a game to change its name, cover or category.", style = MaterialTheme.typography.bodySmall)
        }
    }

    editing?.let { app -> EditGame(app, store) { editing = null } }
}

@Composable
private fun Shelf(
    title: String, apps: List<AppEntry>, store: Store, times: Map<String, Long>, edit: (AppEntry) -> Unit,
) {
    Spacer(Modifier.height(16.dp))
    Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(8.dp)) {
        items(apps, key = { it.pkg }) { Tile(it, store, times[it.pkg], edit) }
    }
}

@Composable
private fun Tile(app: AppEntry, store: Store, time: Long?, edit: (AppEntry) -> Unit) {
    val context = LocalContext.current
    val data = store.game(app.pkg)
    val width = listOf(104, 136, 176)[store.tile].dp
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val millis = animationMillis(store)
    val scale by animateFloatAsState(if (focused) 1.07f else 1f, tween(millis), label = "focus")
    val cover = remember(data.cover) {
        if (data.cover.isEmpty()) null else BitmapFactory.decodeFile(
            data.cover, BitmapFactory.Options().apply { inSampleSize = 2 },
        )?.asImageBitmap()
    }
    val shape = RoundedCornerShape(18.dp)
    Column(Modifier.width(width).scale(scale)) {
        Box(
            Modifier.size(width).clip(shape).background(MaterialTheme.colorScheme.surfaceVariant)
                .border(2.dp, if (focused) MaterialTheme.colorScheme.primary else Color.Transparent, shape)
                .clickable(interaction, null) { launchGame(context, store, app.pkg) },
            contentAlignment = Alignment.Center,
        ) {
            if (cover != null) Image(cover, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            else AppIcon(app, Modifier.size(width * 0.55f))
        }
        Text(data.name.ifBlank { app.label }, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            if (time != null) "${time / 3_600_000}h ${time / 60_000 % 60}m this week"
            else "${data.launches} launches from GameCore",
            style = MaterialTheme.typography.labelSmall, maxLines = 2,
        )
        TextButton({ edit(app) }) { Text("Edit") }
    }
}

@Composable
private fun EditGame(app: AppEntry, store: Store, close: () -> Unit) {
    val context = LocalContext.current
    val data = store.game(app.pkg)
    var name by remember { mutableStateOf(data.name.ifBlank { app.label }) }
    var category by remember { mutableStateOf(data.category) }
    var notes by remember { mutableStateOf(data.notes) }
    var cover by remember { mutableStateOf(data.cover) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            val file = File(context.filesDir, "cover_${app.pkg}_${System.currentTimeMillis()}")
            val ok = runCatching {
                context.contentResolver.openInputStream(uri)!!.use { input ->
                    file.outputStream().use { input.copyTo(it) }
                }
            }.isSuccess
            if (ok) cover = file.path
        }
    }
    AlertDialog(
        onDismissRequest = close,
        title = { Text(app.label) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true)
                OutlinedTextField(category, { category = it }, label = { Text("Category") }, singleLine = true)
                OutlinedTextField(notes, { notes = it }, label = { Text("Notes (never passwords)") })
                TextButton({
                    picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }) { Text("Choose cover") }
                if (cover.isNotEmpty()) TextButton({ cover = "" }) { Text("Remove cover") }
                TextButton({ store.save(data.copy(favorite = !data.favorite)); close() }) {
                    Text(if (data.favorite) "Remove from favourites" else "Add to favourites")
                }
                TextButton({ store.save(data.copy(hidden = true, added = false)); close() }) {
                    Text("Remove from library")
                }
            }
        },
        confirmButton = {
            TextButton({
                store.save(data.copy(name = name.trim(), category = category.trim(), notes = notes, cover = cover))
                close()
            }) { Text("Save") }
        },
        dismissButton = { TextButton(close) { Text("Cancel") } },
    )
}
