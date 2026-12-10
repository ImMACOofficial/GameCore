package com.immaco.gamecore

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import org.json.JSONObject

data class GameData(
    val pkg: String,
    val name: String = "",
    val category: String = "",
    val notes: String = "",
    val cover: String = "",
    val favorite: Boolean = false,
    val added: Boolean = false,
    val hidden: Boolean = false,
    val lastPlayed: Long = 0,
    val launches: Int = 0,
)

/** All settings and library edits. Kept on the phone only. */
class Store(context: Context) {
    private val app = context.applicationContext
    private val prefs = context.getSharedPreferences("gamecore", Context.MODE_PRIVATE)

    var games by mutableStateOf(loadGames())
        private set

    private var _accent by mutableStateOf(prefs.getInt("accent", 0))
    private var _black by mutableStateOf(prefs.getBoolean("black", false))
    private var _tile by mutableStateOf(prefs.getInt("tile", 1))
    private var _animation by mutableStateOf(prefs.getInt("animation", 2))
    private var _rotation by mutableStateOf(prefs.getInt("rotation", 0))
    private var _onboarded by mutableStateOf(prefs.getBoolean("intro2", false))

    var accent: Int
        get() = _accent
        set(v) {
            _accent = v
            prefs.edit().putInt("accent", v).apply()
            usePack("")
        }
    var black: Boolean
        get() = _black
        set(v) { _black = v; prefs.edit().putBoolean("black", v).apply() }
    var tile: Int
        get() = _tile
        set(v) { _tile = v; prefs.edit().putInt("tile", v).apply() }
    var animation: Int
        get() = _animation
        set(v) { _animation = v; prefs.edit().putInt("animation", v).apply() }
    var rotation: Int
        get() = _rotation
        set(v) { _rotation = v; prefs.edit().putInt("rotation", v).apply() }
    var onboarded: Boolean
        get() = _onboarded
        set(v) { _onboarded = v; prefs.edit().putBoolean("intro2", v).apply() }

    fun game(pkg: String) = games[pkg] ?: GameData(pkg)

    fun save(data: GameData) {
        games = games + (data.pkg to data)
        val root = JSONObject()
        games.values.forEach { g ->
            root.put(g.pkg, JSONObject()
                .put("name", g.name).put("category", g.category).put("notes", g.notes)
                .put("cover", g.cover).put("favorite", g.favorite).put("added", g.added)
                .put("hidden", g.hidden).put("lastPlayed", g.lastPlayed).put("launches", g.launches))
        }
        prefs.edit().putString("games", root.toString()).apply()
    }

    /** The downloaded look in use, if any. */
    var pack by mutableStateOf(Packs.load(app, prefs.getString("pack", "") ?: ""))
        private set

    fun usePack(id: String) {
        pack = Packs.load(app, id)
        prefs.edit().putString("pack", id).apply()
    }

    val accentColor get() = pack?.accent ?: Accents[accent].second
    val effectColor get() = pack?.effect ?: Color.White

    private var _speed by mutableStateOf(prefs.getInt("speed", 1))
    private var _launchStyle by mutableStateOf(prefs.getInt("launchStyle", 3))

    var speed: Int
        get() = _speed
        set(v) { _speed = v; prefs.edit().putInt("speed", v).apply() }
    var launchStyle: Int
        get() = _launchStyle
        set(v) { _launchStyle = v; prefs.edit().putInt("launchStyle", v).apply() }

    private var _wallpaper by mutableStateOf(prefs.getInt("wallpaper", 0))
    /** 0 GameCore background, 1 picture or GIF, 2 video. */
    var wallpaper: Int
        get() = _wallpaper
        set(v) { _wallpaper = v; prefs.edit().putInt("wallpaper", v).apply() }
    var wallpaperVersion by mutableStateOf(0)

    private fun loadGames(): Map<String, GameData> = runCatching {
        val root = JSONObject(prefs.getString("games", "{}")!!)
        root.keys().asSequence().associateWith { pkg ->
            val o = root.getJSONObject(pkg)
            GameData(
                pkg, o.optString("name"), o.optString("category"), o.optString("notes"),
                o.optString("cover"), o.optBoolean("favorite"), o.optBoolean("added"),
                o.optBoolean("hidden"), o.optLong("lastPlayed"), o.optInt("launches"),
            )
        }
    }.getOrDefault(emptyMap())
}
