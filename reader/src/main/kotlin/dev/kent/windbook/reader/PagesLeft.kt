package dev.kent.windbook.reader

import kotlin.math.roundToInt

/** How many screens a chapter file fills now and which one is shown, from 0. */
internal data class PagePlace(val count: Int, val index: Int) {
    val left: Int get() = (count - 1 - index).coerceAtLeast(0)
}

/**
 * Reads the `"scrollWidth,pageWidth,scrollX"` string of [pagePlaceScript]; null when the page could not measure.
 * The width is the exact one Readium lays pages out with: `innerWidth` is rounded to whole CSS pixels, which
 * drifts by a page in very long files.
 */
internal fun parsePagePlace(result: String?): PagePlace? {
    val parts = result?.trim()?.removeSurrounding("\"")?.split(',')?.map { it.toDoubleOrNull() ?: return null } ?: return null
    if (parts.size != 3 || parts.any { !it.isFinite() }) return null
    val (total, width, x) = parts
    if (total <= 0 || width <= 0) return null
    val count = (total / width).roundToInt().coerceAtLeast(1)
    return PagePlace(count, (x / width).roundToInt().coerceIn(0, count - 1))
}

internal const val pagePlaceScript =
    "document.scrollingElement.scrollWidth+','+(window.Android&&Android.getViewportWidth?Android.getViewportWidth()/devicePixelRatio:innerWidth)+','+Math.abs(scrollX)"

internal const val PAGE_SAMPLE_MS = 150L
internal const val PAGE_REST_MS = 1200L
internal const val PAGE_SAMPLING_DEADLINE_MS = 8000L

/** Believes a measurement when two in a row agree, and calls the page at rest once it has held for [restMillis]. */
internal class PageSampling(private val restMillis: Long) {
    private var place: PagePlace? = null
    private var since = 0L

    fun observe(now: Long, sample: PagePlace?): PagePlace? {
        if (sample != null && sample == place) return sample
        place = sample
        since = now
        return null
    }

    fun rested(now: Long): Boolean = place != null && now - since >= restMillis
}
