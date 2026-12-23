package dev.kent.windbook.core.model

import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * The light of the reader's own window. While [followPhone] is on, the phone decides and [level] (0 to 100) only
 * remembers where the slider was.
 */
data class ReaderBrightness(val followPhone: Boolean = true, val level: Int = DEFAULT_LEVEL) {
    private val clean get() = level.coerceIn(0, 100)

    /** The window's brightness from [MIN_WINDOW] to 1, or null to leave it to the phone. Squared, as eyes see it. */
    val window: Float?
        get() = if (followPhone) null else ((clean - DIM_BELOW).coerceAtLeast(0) / (100f - DIM_BELOW)).let { MIN_WINDOW + (1 - MIN_WINDOW) * it * it }

    /** Opacity of a black layer that takes over where the phone cannot get any darker. */
    val dim: Float
        get() = if (followPhone) 0f else MAX_DIM * (DIM_BELOW - clean).coerceAtLeast(0) / DIM_BELOW

    companion object {
        /** The slider place that gives the window this brightness; the reverse of [window]. */
        fun levelOf(window: Float): Int {
            val light = ((window - MIN_WINDOW) / (1 - MIN_WINDOW)).coerceIn(0f, 1f)
            return (DIM_BELOW + (100 - DIM_BELOW) * sqrt(light)).roundToInt()
        }

        /** Not 0, which turns some screens off. */
        const val MIN_WINDOW = 0.01f
        private const val MAX_DIM = 0.6f
        private const val DIM_BELOW = 25
        private const val DEFAULT_LEVEL = 50
    }
}
