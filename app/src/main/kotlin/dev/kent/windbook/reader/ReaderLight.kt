package dev.kent.windbook.reader

import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Window
import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.graphics.ColorUtils
import androidx.core.view.WindowCompat
import dev.kent.windbook.R
import dev.kent.windbook.core.model.ReaderBrightness
import kotlin.math.roundToInt

internal const val READER_DIM_TAG = "reader-dim"

/**
 * The reader that a property of the window belongs to now. While one book replaces another both are composed for
 * a moment, and the one that leaves must not undo what the one that stays has set. Main thread only.
 */
private class WindowOwner { var token: Any? = null }
private val lightOwner = WindowOwner()
private val iconsOwner = WindowOwner()

/** Applies [value] to the window while this reader owns it, and [release] once the last reader has left. */
@Composable
private fun <T> WhileReading(owner: WindowOwner, value: T, release: (Window) -> Unit, apply: (Window, T) -> Unit) {
    val window = LocalActivity.current?.window ?: return
    val token = remember { Any() }
    val latestRelease by rememberUpdatedState(release)
    DisposableEffect(window) {
        owner.token = token
        onDispose {
            if (owner.token === token) {
                latestRelease(window)
                owner.token = null
            }
        }
    }
    LaunchedEffect(window, value) { if (owner.token === token) apply(window, value) }
}

/**
 * Gives the window the reader's own brightness and takes it back on leaving. Belongs outside the reader's insets,
 * above everything else: the black layer also darkens the status bar area, and touches pass through it.
 * [value] is null until the stored choice is known; the window is left alone until then.
 */
@Composable
internal fun ReaderLight(value: ReaderBrightness?) {
    WhileReading(lightOwner, value, release = { it.setLight(null) }) { window, light -> if (light != null) window.setLight(light.window) }
    val dim = value?.dim ?: 0f
    if (dim > 0f) Box(Modifier.fillMaxSize().testTag(READER_DIM_TAG).background(Color.Black.copy(alpha = dim)))
}

private fun Window.setLight(value: Float?) {
    attributes = attributes.apply { screenBrightness = value ?: WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE }
}

/** Dark status icons on a light [page] and light ones on a dark page; null keeps the app's own. */
@Composable
internal fun ReaderStatusIcons(page: Int?) {
    val appIsLight = !isSystemInDarkTheme()
    val dark = if (page == null) appIsLight else ColorUtils.calculateLuminance(page) > 0.5
    WhileReading(iconsOwner, dark, release = { it.setDarkIcons(appIsLight) }) { window, value -> window.setDarkIcons(value) }
}

private fun Window.setDarkIcons(value: Boolean) {
    WindowCompat.getInsetsController(this, decorView).isAppearanceLightStatusBars = value
}

/** Where the phone's own brightness is on the slider, also when it is changed from the notification shade. */
@Composable
private fun phoneLevel(): Int {
    val resolver = LocalContext.current.contentResolver
    fun read() = Settings.System.getInt(resolver, Settings.System.SCREEN_BRIGHTNESS, -1)
        .let { if (it < 0) ReaderBrightness().level else ReaderBrightness.levelOf(it / 255f) }
    var level by remember { mutableIntStateOf(read()) }
    DisposableEffect(resolver) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) { level = read() }
        }
        resolver.registerContentObserver(Settings.System.getUriFor(Settings.System.SCREEN_BRIGHTNESS), false, observer)
        onDispose { resolver.unregisterContentObserver(observer) }
    }
    return level
}

/**
 * The slider always shows the light the page has now: the phone's own while the phone decides, so that taking
 * over never makes the page jump. [onChange] gets every step of a drag with `false`, and `true` once the choice
 * is to be kept.
 */
@Composable
internal fun ReaderBrightnessControls(value: ReaderBrightness, onChange: (ReaderBrightness, Boolean) -> Unit) {
    val label = stringResource(R.string.reader_brightness)
    // The end of a drag can arrive before the last step has been composed. Null: this touch has changed nothing.
    val last = remember { arrayOfNulls<ReaderBrightness>(1) }
    val level = if (value.followPhone) phoneLevel() else value.level
    Column {
        Text(label, style = MaterialTheme.typography.titleSmall)
        Slider(
            value = level.toFloat(), valueRange = 0f..100f,
            onValueChange = {
                val next = ReaderBrightness(followPhone = false, level = it.roundToInt())
                last[0] = next
                onChange(next, false)
            },
            onValueChangeFinished = {
                last[0]?.let { onChange(it, true) }
                last[0] = null
            },
            modifier = Modifier.semantics { contentDescription = label },
        )
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(value.followPhone, role = Role.Switch) { onChange(ReaderBrightness(it, level), true) },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.reader_brightness_phone), Modifier.weight(1f).padding(end = 16.dp), style = MaterialTheme.typography.bodyLarge)
            Switch(checked = value.followPhone, onCheckedChange = null)
        }
    }
}
