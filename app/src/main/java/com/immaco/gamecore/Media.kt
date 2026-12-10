package com.immaco.gamecore

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.view.Surface
import android.view.TextureView
import android.widget.ImageView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private const val MAX_WALLPAPER = 100L * 1024 * 1024

fun wallpaperFile(context: Context) = File(context.filesDir, "wallpaper")

/** A muted, looping video that fills the screen. */
private class VideoWall(context: Context, private val file: File) : TextureView(context), TextureView.SurfaceTextureListener {
    private var player: MediaPlayer? = null
    private var clipWidth = 0
    private var clipHeight = 0

    init {
        surfaceTextureListener = this
    }

    override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
        player = runCatching {
            MediaPlayer().apply {
                setDataSource(file.path)
                setSurface(Surface(surface))
                isLooping = true
                setVolume(0f, 0f)
                setOnVideoSizeChangedListener { _, w, h ->
                    clipWidth = w
                    clipHeight = h
                    crop()
                }
                setOnPreparedListener { it.start() }
                prepareAsync()
            }
        }.getOrNull()
    }

    override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) = crop()

    override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
        player?.release()
        player = null
        return true
    }

    override fun onSurfaceTextureUpdated(surface: SurfaceTexture) {}

    private fun crop() {
        if (clipWidth == 0 || clipHeight == 0 || width == 0 || height == 0) return
        val scale = maxOf(width / clipWidth.toFloat(), height / clipHeight.toFloat())
        val matrix = Matrix()
        matrix.setScale(clipWidth * scale / width, clipHeight * scale / height, width / 2f, height / 2f)
        setTransform(matrix)
    }
}

/** Still pictures stay still; GIF and animated WebP move on Android 9 and newer. */
private fun drawable(context: Context, file: File): Drawable? = runCatching {
    if (Build.VERSION.SDK_INT >= 28) {
        ImageDecoder.decodeDrawable(ImageDecoder.createSource(file)) { decoder, info, _ ->
            val longest = maxOf(info.size.width, info.size.height)
            if (longest > 1920) decoder.setTargetSampleSize(longest / 1920 + 1)
        }
    } else {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 1920) sample *= 2
        BitmapDrawable(context.resources, BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample }))
    }
}.getOrNull()

/** The user's own wallpaper, dimmed a little so text stays readable. */
@Composable
fun Wallpaper(store: Store) {
    val context = LocalContext.current
    val file = wallpaperFile(context)
    key(store.wallpaper, store.wallpaperVersion) {
        if (store.wallpaper == 2) {
            AndroidView({ VideoWall(it, file) }, Modifier.fillMaxSize())
        } else {
            AndroidView({
                ImageView(it).apply {
                    scaleType = ImageView.ScaleType.CENTER_CROP
                    val picture = drawable(it, file)
                    setImageDrawable(picture)
                    if (Build.VERSION.SDK_INT >= 28) (picture as? AnimatedImageDrawable)?.start()
                }
            }, Modifier.fillMaxSize())
        }
    }
    Box(Modifier.fillMaxSize().background(Color(0x73000000)))
}

@Composable
fun WallpaperChoices(store: Store) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf("") }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            message = "Copying..."
            scope.launch {
                val kind = if (context.contentResolver.getType(uri)?.startsWith("video/") == true) 2 else 1
                val ok = withContext(Dispatchers.IO) { copyWallpaper(context, uri) }
                if (ok) {
                    store.wallpaper = kind
                    store.wallpaperVersion++
                }
                message = if (ok) "Wallpaper set." else "Could not use that file. It must be under 100 MB."
            }
        }
    }
    Text("Pick a picture for a still wallpaper, or a GIF or video for an animated one.")
    Button({ picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) }, shape = TechShape) {
        Text("Choose wallpaper")
    }
    OutlinedButton({
        store.wallpaper = 0
        wallpaperFile(context).delete()
        message = "Using the GameCore animated background."
    }) { Text("Use GameCore background") }
    if (message.isNotEmpty()) Text(message)
}

private fun copyWallpaper(context: Context, uri: Uri): Boolean = runCatching {
    val part = File(context.filesDir, "wallpaper.part")
    context.contentResolver.openInputStream(uri)!!.use { input ->
        part.outputStream().use { output ->
            val buffer = ByteArray(65536)
            var total = 0L
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                total += n
                check(total <= MAX_WALLPAPER)
                output.write(buffer, 0, n)
            }
        }
    }
    check(part.renameTo(wallpaperFile(context)))
}.onFailure { File(context.filesDir, "wallpaper.part").delete() }.isSuccess

/** The user's songs, played only while GameCore is on screen. */
object Music {
    private var player: MediaPlayer? = null
    private var index = 0

    private fun prefs(context: Context) = context.getSharedPreferences("music", Context.MODE_PRIVATE)

    fun on(context: Context) = prefs(context).getBoolean("on", true)
    fun volume(context: Context) = prefs(context).getInt("volume", 50)
    fun tracks(context: Context): List<String> =
        (prefs(context).getString("tracks", "") ?: "").split("\n").filter { it.isNotBlank() }

    fun setOn(context: Context, value: Boolean) {
        prefs(context).edit().putBoolean("on", value).apply()
        if (value) play(context) else stop()
    }

    fun setVolume(context: Context, value: Int) {
        prefs(context).edit().putInt("volume", value).apply()
        player?.setVolume(value / 100f, value / 100f)
    }

    fun setTracks(context: Context, list: List<String>) {
        prefs(context).edit().putString("tracks", list.joinToString("\n")).apply()
        stop()
        index = 0
        play(context)
    }

    fun play(context: Context) {
        if (!on(context)) return
        val current = player
        if (current != null) {
            runCatching { current.start() }
        } else {
            open(context.applicationContext, 0)
        }
    }

    private fun open(context: Context, failed: Int) {
        val list = tracks(context)
        if (list.isEmpty() || failed >= list.size) return
        index %= list.size
        val next = MediaPlayer()
        try {
            next.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build(),
            )
            next.setDataSource(context, Uri.parse(list[index]))
            next.prepare()
            val level = volume(context) / 100f
            next.setVolume(level, level)
            next.setOnCompletionListener {
                stop()
                index++
                open(context, 0)
            }
            next.start()
            player = next
        } catch (e: Exception) {
            next.release()
            index++
            open(context, failed + 1)
        }
    }

    fun pause() {
        runCatching { player?.pause() }
    }

    fun stop() {
        player?.release()
        player = null
    }
}

@Composable
fun MusicChoices() {
    val context = LocalContext.current
    var on by remember { mutableStateOf(Music.on(context)) }
    var volume by remember { mutableStateOf(Music.volume(context)) }
    var count by remember { mutableStateOf(Music.tracks(context).size) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) {
            uris.forEach {
                runCatching { context.contentResolver.takePersistableUriPermission(it, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            }
            val list = uris.take(50).map { it.toString() }
            count = list.size
            Music.setTracks(context, list)
        }
    }
    Toggle("Background music", on) {
        on = it
        Music.setOn(context, it)
    }
    Text(if (count == 0) "No songs chosen yet." else "$count song(s) chosen. They play in order and pause when a game starts.")
    Button({ picker.launch(arrayOf("audio/*")) }, shape = TechShape) { Text("Choose songs") }
    Text("Music volume: $volume%")
    Slider(volume / 100f, {
        volume = (it * 100).toInt()
        Music.setVolume(context, volume)
    })
    if (count > 0) OutlinedButton({
        count = 0
        Music.setTracks(context, emptyList())
    }) { Text("Remove songs") }
}
