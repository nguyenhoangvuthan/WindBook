package dev.kent.windbook.reader

import android.view.Window
import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.kent.windbook.R
import dev.kent.windbook.core.model.ReaderBrightness
import kotlin.math.roundToInt

internal const val READER_DIM_TAG = "reader-dim"

/**
 * The reader whose light the window has now. While one book replaces another both are composed for a moment, and
 * the one that leaves must not undo the light of the one that stays. Main thread only.
 */
private var lightOwner: Any? = null

/**
 * Gives the window the reader's own brightness and takes it back on leaving. Belongs outside the reader's insets,
 * above everything else: the black layer also darkens the status bar area, and touches pass through it.
 * [value] is null until the stored choice is known; the window is left alone until then.
 */
@Composable
internal fun ReaderLight(value: ReaderBrightness?) {
    val window = LocalActivity.current?.window ?: return
    val token = remember { Any() }
    DisposableEffect(window) {
        lightOwner = token
        onDispose {
            if (lightOwner === token) {
                window.setLight(null)
                lightOwner = null
            }
        }
    }
    LaunchedEffect(window, value) { if (value != null && lightOwner === token) window.setLight(value.window) }
    val dim = value?.dim ?: 0f
    if (dim > 0f) Box(Modifier.fillMaxSize().testTag(READER_DIM_TAG).background(Color.Black.copy(alpha = dim)))
}

private fun Window.setLight(value: Float?) {
    attributes = attributes.apply { screenBrightness = value ?: WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE }
}

/** [onChange] gets every step of a drag with `false`, and `true` once the choice is to be kept. */
@Composable
internal fun ReaderBrightnessControls(value: ReaderBrightness, onChange: (ReaderBrightness, Boolean) -> Unit) {
    val label = stringResource(R.string.reader_brightness)
    // The end of a drag can arrive before the last step has been composed.
    val last = remember { arrayOf(value) }
    Column {
        Text(label, style = MaterialTheme.typography.titleSmall)
        Slider(
            value = value.level.toFloat(), valueRange = 0f..100f,
            onValueChange = {
                last[0] = ReaderBrightness(followPhone = false, level = it.roundToInt())
                onChange(last[0], false)
            },
            onValueChangeFinished = { onChange(last[0], true) },
            modifier = Modifier.semantics { contentDescription = label },
        )
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(value.followPhone, role = Role.Switch) { onChange(value.copy(followPhone = it), true) },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.reader_brightness_phone), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            Switch(checked = value.followPhone, onCheckedChange = null)
        }
    }
}
