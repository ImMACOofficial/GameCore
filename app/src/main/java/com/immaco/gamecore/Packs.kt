package com.immaco.gamecore

import android.content.Context
import androidx.compose.ui.graphics.Color
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.URL
import java.security.MessageDigest
import javax.net.ssl.HttpsURLConnection

/** A feature pack is a small data file only GameCore reads. It is never installed and holds no code. */
data class Pack(
    val id: String, val name: String, val description: String, val version: Long,
    val accent: Color, val effect: Color, val base: Color,
)

data class PackInfo(
    val id: String, val name: String, val description: String,
    val file: String, val size: Long, val sha256: String, val version: Long,
)

object Packs {
    private const val MAX_BYTES = 256 * 1024L
    private val ID = Regex("[a-z0-9-]{1,40}")

    private fun folder(context: Context) = File(context.filesDir, "packs").apply { mkdirs() }

    private fun color(text: String): Color {
        require(text.matches(Regex("#[0-9A-Fa-f]{6}"))) { "Bad colour in pack" }
        return Color(0xFF000000L or text.substring(1).toLong(16))
    }

    private fun parse(text: String): Pack {
        val o = JSONObject(text)
        val id = o.getString("id")
        require(id.matches(ID)) { "Bad pack name" }
        return Pack(
            id, o.getString("name").take(40), o.getString("description").take(200), o.getLong("version"),
            color(o.getString("accent")), color(o.getString("effect")), color(o.getString("base")),
        )
    }

    fun load(context: Context, id: String): Pack? =
        if (!id.matches(ID)) null else runCatching { parse(File(folder(context), "$id.gcpack").readText()) }.getOrNull()

    fun installed(context: Context): List<Pack> =
        folder(context).listFiles().orEmpty()
            .filter { it.name.endsWith(".gcpack") }
            .mapNotNull { load(context, it.name.removeSuffix(".gcpack")) }
            .sortedBy { it.name }

    fun delete(context: Context, id: String) {
        if (id.matches(ID)) File(folder(context), "$id.gcpack").delete()
    }

    private fun open(url: String): HttpsURLConnection {
        val c = URL(url).openConnection() as HttpsURLConnection
        c.connectTimeout = 15000
        c.readTimeout = 30000
        check(c.responseCode == 200) { "Download failed (HTTP ${c.responseCode})." }
        return c
    }

    fun fetchList(): List<PackInfo> {
        val text = open(BuildConfig.RELEASE_BASE + "packs.json").inputStream.bufferedReader().use { it.readText() }
        val array = JSONArray(text)
        return (0 until array.length()).map { i ->
            val o = array.getJSONObject(i)
            PackInfo(
                o.getString("id"), o.getString("name"), o.getString("description"),
                o.getString("file"), o.getLong("size"), o.getString("sha256"), o.getLong("version"),
            )
        }
    }

    /** Saves the pack only after size, checksum and contents all check out. Call off the main thread. */
    fun download(context: Context, info: PackInfo, progress: (Long) -> Unit) {
        require(info.id.matches(ID) && info.file == "${info.id}.json") { "Bad entry in pack list" }
        require(info.size in 1..MAX_BYTES) { "Pack is too large" }
        val bytes = ByteArrayOutputStream()
        open(BuildConfig.RELEASE_BASE + info.file).inputStream.use { input ->
            val buffer = ByteArray(4096)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                bytes.write(buffer, 0, n)
                check(bytes.size() <= info.size) { "Download is larger than listed" }
                progress(bytes.size().toLong())
            }
        }
        val data = bytes.toByteArray()
        val hash = MessageDigest.getInstance("SHA-256").digest(data).joinToString("") { "%02x".format(it) }
        check(hash.equals(info.sha256, ignoreCase = true)) { "Checksum does not match. Nothing was saved." }
        check(parse(data.decodeToString()).id == info.id) { "Unexpected pack. Nothing was saved." }
        val part = File(folder(context), "${info.id}.part")
        part.writeBytes(data)
        check(part.renameTo(File(folder(context), "${info.id}.gcpack"))) { "Could not save the pack" }
    }
}
