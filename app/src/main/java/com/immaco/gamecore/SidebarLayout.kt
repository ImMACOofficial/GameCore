package com.immaco.gamecore

import android.content.Context
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext

/** Where the sidebar sits and how big it is. Dragging in game and Settings edit the same values. */
class SidebarLayout(context: Context) {
    private val prefs = context.getSharedPreferences("sidebar", Context.MODE_PRIVATE)

    /** Panel width in dp. */
    var width: Int
        get() = prefs.getInt("width", 260)
        set(v) = prefs.edit().putInt("width", v).apply()

    /** Panel height as a percentage of the screen. */
    var height: Int
        get() = prefs.getInt("height", 92)
        set(v) = prefs.edit().putInt("height", v).apply()
    var opacity: Int
        get() = prefs.getInt("opacity", 92)
        set(v) = prefs.edit().putInt("opacity", v).apply()
    /** The full-screen game space in landscape, and how large its controls are (percent). */
    var fullSpace: Boolean
        get() = prefs.getBoolean("space", true)
        set(v) = prefs.edit().putBoolean("space", v).apply()
    var scale: Int
        get() = prefs.getInt("scale", 100)
        set(v) = prefs.edit().putInt("scale", v).apply()
    var right: Boolean
        get() = prefs.getBoolean("right", false)
        set(v) = prefs.edit().putBoolean("right", v).apply()

    /** Positions are fractions of the free space, so they survive rotation. x below 0 means "at the edge". */
    var handle: Float
        get() = prefs.getFloat("handle", 0.5f)
        set(v) = prefs.edit().putFloat("handle", v).apply()
    var x: Float
        get() = prefs.getFloat("x", -1f)
        set(v) = prefs.edit().putFloat("x", v).apply()
    var y: Float
        get() = prefs.getFloat("y", 0.5f)
        set(v) = prefs.edit().putFloat("y", v).apply()

    fun reset() = prefs.edit().clear().apply()
}

@Composable
fun SidebarChoices() {
    val context = LocalContext.current
    val layout = remember { SidebarLayout(context) }
    var width by remember { mutableStateOf(layout.width) }
    var height by remember { mutableStateOf(layout.height) }
    var opacity by remember { mutableStateOf(layout.opacity) }
    var right by remember { mutableStateOf(layout.right) }
    var full by remember { mutableStateOf(layout.fullSpace) }
    var scale by remember { mutableStateOf(layout.scale) }
    Choices("Style in landscape", listOf("Full game space", "Small panel"), if (full) 0 else 1) {
        full = it == 0
        layout.fullSpace = full
    }
    Text("Game space size: $scale%")
    Slider(scale.toFloat(), { scale = it.toInt(); layout.scale = scale }, valueRange = 70f..115f)
    Text("The settings below shape the small panel. Solidness applies to both.")
    Text("Width: $width dp")
    Slider(width.toFloat(), { width = it.toInt(); layout.width = width }, valueRange = 220f..480f)
    Text("Height: $height% of the screen")
    Slider(height.toFloat(), { height = it.toInt(); layout.height = height }, valueRange = 40f..100f)
    Text("Solidness: $opacity%")
    Slider(opacity.toFloat(), { opacity = it.toInt(); layout.opacity = opacity }, valueRange = 50f..100f)
    Choices("Side", listOf("Left", "Right"), if (right) 1 else 0) {
        right = it == 1
        layout.right = right
        layout.x = -1f
    }
    OutlinedButton({
        layout.reset()
        width = layout.width
        height = layout.height
        opacity = layout.opacity
        right = layout.right
        full = layout.fullSpace
        scale = layout.scale
    }) { Text("Reset") }
    Text("In a game, drag the tab to move it, drag the panel's top bar to place it, and drag its bottom corner to resize.")
}
