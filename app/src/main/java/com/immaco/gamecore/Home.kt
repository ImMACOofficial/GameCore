package com.immaco.gamecore

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings as GearIcon
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val Sorts = listOf("Recent", "Name", "Most played")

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

private fun picture(path: String) = if (path.isEmpty() || !File(path).exists()) null else {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, bounds)
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 1600) sample *= 2
    BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })?.asImageBitmap()
}

private fun backgroundFile(context: Context, pkg: String) = File(context.filesDir, "bg_$pkg")

/** A colour taken from the app icon, used when no background picture is set. */
private fun iconColor(app: AppEntry): Color {
    val bitmap = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
    app.icon.setBounds(0, 0, 8, 8)
    app.icon.draw(android.graphics.Canvas(bitmap))
    return Color(bitmap.getPixel(4, 2)).copy(alpha = 1f)
}

@Composable
private fun Hero(app: AppEntry, version: Int, modifier: Modifier) {
    val context = LocalContext.current
    val image = remember(app.pkg, version) { picture(backgroundFile(context, app.pkg).path) }
    val color = remember(app.pkg) { iconColor(app) }
    Box(modifier) {
        if (image != null) Image(image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color.Transparent, color.copy(alpha = 0.45f)))))
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0x66000000), Color(0x22000000), Color(0xE6070910)))))
    }
}

@Composable
private fun TopBar(go: (Screen) -> Unit, portrait: Boolean, search: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("profile", Context.MODE_PRIVATE) }
    var name by remember { mutableStateOf(prefs.getString("name", "") ?: "") }
    var editName by remember { mutableStateOf(false) }
    var time by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        while (true) {
            time = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
            delay(5000)
        }
    }
    val tabs: @Composable RowScope.() -> Unit = {
        Text("GAMES", fontWeight = FontWeight.Black, style = MaterialTheme.typography.titleMedium)
        TextButton({ go(Screen.APPS) }) { Text("APPS", color = Color(0xFF9AA0B4)) }
    }
    val icons: @Composable RowScope.() -> Unit = {
        IconButton(search) { Icon(Icons.Default.Search, "Search games") }
        IconButton({ go(Screen.FEATURES) }) { Icon(DownloadGlyph, "Downloads") }
        IconButton({ context.startActivity(Intent(Settings.ACTION_SETTINGS)) }) {
            Icon(AndroidGlyph, "Android settings", Modifier.size(20.dp))
        }
        IconButton({ go(Screen.SETTINGS) }) { Icon(Icons.Default.GearIcon, "GameCore settings") }
        Box(
            Modifier.size(32.dp).background(MaterialTheme.colorScheme.primary, TechShape).clickable { editName = true },
            contentAlignment = Alignment.Center,
        ) { Text(name.take(1).uppercase().ifEmpty { "P" }, fontWeight = FontWeight.Bold) }
    }
    if (portrait) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                tabs()
                Spacer(Modifier.weight(1f))
                Text(time, fontFamily = FontFamily.Monospace)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                icons()
            }
        }
    } else {
        Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            tabs()
            Spacer(Modifier.weight(1f))
            icons()
            Spacer(Modifier.width(16.dp))
            Text(time, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.titleMedium)
        }
    }
    if (editName) {
        var text by remember { mutableStateOf(name) }
        AlertDialog(
            onDismissRequest = { editName = false },
            title = { Text("Player name") },
            text = { OutlinedTextField(text, { text = it.take(20) }, singleLine = true) },
            confirmButton = {
                TextButton({
                    name = text.trim()
                    prefs.edit().putString("name", name).apply()
                    editName = false
                }) { Text("Save") }
            },
        )
    }
}

@Composable
private fun Tile(app: AppEntry, store: Store, selected: Boolean, size: Int, select: () -> Unit, open: () -> Unit) {
    val data = store.game(app.pkg)
    val side by animateDpAsState((if (selected) size + 24 else size).dp, tween(animationMillis(store)), label = "tile")
    val cover = remember(data.cover) { picture(data.cover) }
    val level = motionLevel(store)
    val tilt by animateFloatAsState(if (selected && level >= 3) 1f else 0f, tween(animationMillis(store) * 2), label = "tilt")
    Box(
        Modifier
            .graphicsLayer {
                rotationY = tilt * if (level == 4) -22f else -12f
                rotationX = tilt * if (level == 4) 10f else 5f
                cameraDistance = 8f * density
                shadowElevation = tilt * 24.dp.toPx()
                shape = TechShape
                spotShadowColor = store.accentColor
            }
            .size(side).clip(TechShape).background(Color(0xCC181D2E))
            .border(2.dp, if (selected) MaterialTheme.colorScheme.primary else Color(0x33FFFFFF), TechShape)
            .onFocusChanged { if (it.isFocused) select() }
            .clickable { if (selected) open() else select() },
        contentAlignment = Alignment.Center,
    ) {
        if (cover != null) Image(cover, app.label, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else AppIcon(app, Modifier.size(side * 0.6f))
    }
}

@Composable
private fun Info(app: AppEntry, store: Store, time: Long?, play: () -> Unit, edit: () -> Unit) {
    val data = store.game(app.pkg)
    var menu by remember { mutableStateOf(false) }
    Text(
        data.name.ifBlank { app.label }.uppercase(),
        style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Black,
        maxLines = 2, overflow = TextOverflow.Ellipsis,
    )
    Text(
        if (time != null) "${time / 3_600_000}h ${time / 60_000 % 60}m this week (Android usage data)"
        else "${data.launches} launches from GameCore",
        style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace,
    )
    Spacer(Modifier.height(10.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Button(play, Modifier.width(180.dp).height(50.dp), shape = TechShape) {
            Icon(Icons.Default.PlayArrow, null)
            Text("PLAY", fontWeight = FontWeight.Black)
        }
        Box {
            IconButton({ menu = true }) { Icon(Icons.Default.MoreVert, "Game options") }
            DropdownMenu(menu, { menu = false }) {
                DropdownMenuItem({ Text("Edit") }, { menu = false; edit() })
                DropdownMenuItem(
                    { Text(if (data.favorite) "Remove from favourites" else "Add to favourites") },
                    { menu = false; store.save(data.copy(favorite = !data.favorite)) },
                )
                DropdownMenuItem(
                    { Text("Remove from library") },
                    { menu = false; store.save(data.copy(hidden = true, added = false)) },
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(store: Store, apps: List<AppEntry>, resumes: Int, go: (Screen) -> Unit) {
    val context = LocalContext.current
    val portrait = LocalConfiguration.current.orientation == Configuration.ORIENTATION_PORTRAIT
    var query by remember { mutableStateOf("") }
    var searching by remember { mutableStateOf(false) }
    var sort by remember { mutableStateOf(0) }
    var favouritesOnly by remember { mutableStateOf(false) }
    var category by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf<AppEntry?>(null) }
    var launching by remember { mutableStateOf<AppEntry?>(null) }
    var pictures by remember { mutableStateOf(0) }
    var status by remember { mutableStateOf(deviceStatus(context)) }
    // Coming back to GameCore ends the game session, so the sidebar closes.
    LaunchedEffect(resumes) { SidebarService.stop(context) }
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
        .filter { !favouritesOnly || store.game(it.pkg).favorite }
        .filter { category.isEmpty() || store.game(it.pkg).category == category }
        .sortedWith(
            when (sort) {
                0 -> compareByDescending { store.game(it.pkg).lastPlayed }
                2 -> compareByDescending { times[it.pkg] ?: 0L }
                else -> compareBy { name(it).lowercase() }
            },
        )
    val current = shown.firstOrNull { it.pkg == selected } ?: shown.firstOrNull()
    val categories = library.map { store.game(it.pkg).category }.filter { it.isNotBlank() }.distinct().sorted()
    fun play(app: AppEntry) {
        if (LaunchSettings.load(context, app.pkg).ask) launching = app else playGame(context, store, app)
    }
    val filters: @Composable () -> Unit = {
        if (searching) {
            Column(Modifier.padding(horizontal = 16.dp)) {
                OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), placeholder = { Text("Search games") }, singleLine = true)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Sorts.forEachIndexed { i, label -> FilterChip(sort == i, { sort = i }, { Text(label) }) }
                    FilterChip(favouritesOnly, { favouritesOnly = !favouritesOnly }, { Text("Favourites") })
                    categories.forEach { c ->
                        FilterChip(category == c, { category = if (category == c) "" else c }, { Text(c) })
                    }
                }
            }
        }
    }
    val allApps: @Composable (Int) -> Unit = { size ->
        Box(
            Modifier.size(size.dp).clip(TechShape).background(Color(0xCC181D2E)).clickable { go(Screen.APPS) },
            contentAlignment = Alignment.Center,
        ) { Icon(AppsGlyph, "All apps", Modifier.size(32.dp)) }
    }
    val toggleSearch = {
        searching = !searching
        if (!searching) {
            query = ""
            category = ""
            favouritesOnly = false
        }
    }

    Box(Modifier.fillMaxSize()) {
        if (!portrait && current != null) {
            Crossfade(current, animationSpec = tween(animationMillis(store)), label = "hero") { Hero(it, pictures, Modifier.fillMaxSize()) }
        }
        Column(Modifier.fillMaxSize()) {
            TopBar(go, portrait, toggleSearch)
            filters()
            if (current == null) {
                Column(Modifier.padding(24.dp)) {
                    Text(if (library.isEmpty()) "No games detected. Android does not label every game." else "Nothing matches.")
                    Button({ go(Screen.APPS) }, shape = TechShape) { Text("Add a game") }
                }
            } else if (portrait) {
                Box(Modifier.fillMaxWidth().height(250.dp).padding(horizontal = 12.dp).clip(TechShape)) {
                    Crossfade(current, animationSpec = tween(animationMillis(store)), label = "hero") { Hero(it, pictures, Modifier.fillMaxSize()) }
                    Column(Modifier.align(Alignment.BottomStart).padding(16.dp)) {
                        Info(current, store, times[current.pkg], { play(current) }, { editing = current })
                    }
                }
                LazyVerticalGrid(
                    GridCells.Adaptive((listOf(80, 100, 128)[store.tile] + 24).dp),
                    Modifier.weight(1f).padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(shown, key = { it.pkg }) { app ->
                        Box(contentAlignment = Alignment.Center) {
                            Tile(app, store, app.pkg == current.pkg, listOf(80, 100, 128)[store.tile], { selected = app.pkg }, { play(app) })
                        }
                    }
                    item { Box(contentAlignment = Alignment.Center) { allApps(listOf(80, 100, 128)[store.tile]) } }
                }
            } else {
                val size = listOf(56, 68, 84)[store.tile]
                LazyRow(
                    Modifier.fillMaxWidth().height((size + 32).dp),
                    contentPadding = PaddingValues(horizontal = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(shown, key = { it.pkg }) { app ->
                        Tile(app, store, app.pkg == current.pkg, size, { selected = app.pkg }, { play(app) })
                    }
                    item { allApps(size) }
                }
                Spacer(Modifier.weight(1f))
                Column(Modifier.fillMaxWidth(0.6f).padding(start = 32.dp, bottom = 12.dp)) {
                    Info(current, store, times[current.pkg], { play(current) }, { editing = current })
                }
            }
            Text(
                status, Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
                style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace,
            )
        }
    }

    editing?.let { app -> EditGame(app, store, { pictures++ }) { editing = null } }
    launching?.let { app -> LaunchDialog(app, store) { launching = null } }
}

private fun copyPicture(context: Context, uri: android.net.Uri, file: File) = runCatching {
    context.contentResolver.openInputStream(uri)!!.use { input -> file.outputStream().use { input.copyTo(it) } }
}.isSuccess

@Composable
private fun EditGame(app: AppEntry, store: Store, changed: () -> Unit, close: () -> Unit) {
    val context = LocalContext.current
    val data = store.game(app.pkg)
    var name by remember { mutableStateOf(data.name.ifBlank { app.label }) }
    var category by remember { mutableStateOf(data.category) }
    var notes by remember { mutableStateOf(data.notes) }
    var cover by remember { mutableStateOf(data.cover) }
    var message by remember { mutableStateOf("") }
    val coverPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            val file = File(context.filesDir, "cover_${app.pkg}_${System.currentTimeMillis()}")
            if (copyPicture(context, uri, file)) {
                cover = file.path
                message = "Cover chosen. Tap Save."
            }
        }
    }
    val backgroundPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null && copyPicture(context, uri, backgroundFile(context, app.pkg))) {
            message = "Background set."
            changed()
        }
    }
    val images = PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
    AlertDialog(
        onDismissRequest = close,
        title = { Text(app.label) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true)
                OutlinedTextField(category, { category = it }, label = { Text("Category") }, singleLine = true)
                OutlinedTextField(notes, { notes = it }, label = { Text("Notes (never passwords)") })
                TextButton({ coverPicker.launch(images) }) { Text("Choose cover") }
                TextButton({ backgroundPicker.launch(images) }) { Text("Choose big background") }
                TextButton({
                    cover = ""
                    backgroundFile(context, app.pkg).delete()
                    changed()
                    message = "Pictures removed."
                }) { Text("Remove pictures") }
                if (message.isNotEmpty()) Text(message)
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
