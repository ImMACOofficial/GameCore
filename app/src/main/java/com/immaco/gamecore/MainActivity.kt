package com.immaco.gamecore

import android.content.Intent
import android.content.pm.ActivityInfo
import android.os.Bundle
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext

enum class Screen { HOME, APPS, FEATURES, SAFETY, TESTER, SETTINGS }

/** Live input shown by the tester screen. */
object InputLog {
    var active = false
    var lastKey by mutableStateOf("Press any button or key")
    var axes by mutableStateOf("Move a stick or the mouse")
}

class MainActivity : ComponentActivity() {
    /** Bumped on every return to GameCore so permissions and app lists are re-read. */
    private var resumes by mutableStateOf(0)
    private var homePresses by mutableStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val store = Store(applicationContext)
        setContent {
            LaunchedEffect(store.rotation) {
                requestedOrientation = when (store.rotation) {
                    1 -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                    2 -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                    else -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                }
            }
            GameCoreTheme(store) {
                var screen by remember { mutableStateOf(Screen.HOME) }
                LaunchedEffect(homePresses) { screen = Screen.HOME }
                // As the Home app, Back on the main screen must do nothing rather than close.
                BackHandler { screen = Screen.HOME }
                val context = LocalContext.current
                val apps = remember(resumes) { launchableApps(context) }
                val go: (Screen) -> Unit = { screen = it }
                if (!store.onboarded) Onboarding(store, go) else key(screen) {
                    Entrance(store, Modifier.fillMaxSize()) {
                        when (screen) {
                            Screen.HOME -> HomeScreen(store, apps, resumes, go)
                            Screen.APPS -> AllAppsScreen(store, apps, go)
                            Screen.FEATURES -> FeaturesScreen(store, go)
                            Screen.SAFETY -> SafetyScreen(resumes, go)
                            Screen.TESTER -> TesterScreen(go)
                            Screen.SETTINGS -> SettingsScreen(store, go)
                        }
                    }
                }
                LaunchOverlay(store)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        resumes++
    }

    /** Leaving GameCore cancels a start animation that has not finished. */
    override fun onStop() {
        super.onStop()
        LaunchFx.request = null
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.hasCategory(Intent.CATEGORY_HOME)) {
            LaunchFx.request = null
            homePresses++
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (InputLog.active && event.keyCode != KeyEvent.KEYCODE_BACK) {
            val action = if (event.action == KeyEvent.ACTION_DOWN) "down" else "up"
            InputLog.lastKey = "${KeyEvent.keyCodeToString(event.keyCode)} $action\n${event.device?.name ?: "unknown device"}"
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        if (InputLog.active) {
            InputLog.axes = if (event.isFromSource(InputDevice.SOURCE_JOYSTICK)) {
                "Left stick  %.2f, %.2f\nRight stick  %.2f, %.2f\nTriggers  %.2f, %.2f".format(
                    event.getAxisValue(MotionEvent.AXIS_X), event.getAxisValue(MotionEvent.AXIS_Y),
                    event.getAxisValue(MotionEvent.AXIS_Z), event.getAxisValue(MotionEvent.AXIS_RZ),
                    event.getAxisValue(MotionEvent.AXIS_LTRIGGER), event.getAxisValue(MotionEvent.AXIS_RTRIGGER),
                )
            } else {
                "Pointer  %.0f, %.0f".format(event.x, event.y)
            }
        }
        return super.dispatchGenericMotionEvent(event)
    }
}
