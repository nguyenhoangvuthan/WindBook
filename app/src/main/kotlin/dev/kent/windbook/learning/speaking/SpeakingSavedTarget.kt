package dev.kent.windbook.learning.speaking

import android.os.Bundle
import dev.kent.windbook.core.model.EpubTextAnchor
import dev.kent.windbook.core.model.PdfTextAnchor
import dev.kent.windbook.core.model.PdfTextRect
import dev.kent.windbook.learning.LearningTarget

/** Only the bounded reader anchor survives task restoration. A new process starts at preparation. */
internal fun LearningTarget.savedAnchor() = Bundle().apply {
    putString("book", bookId)
    putString("revision", fingerprint)
    putString("quote", quote)
    epub?.let {
        require(it.isValid())
        putString("href", it.href)
        putString("locator", it.locatorJson)
        putString("before", it.before)
        putString("after", it.after)
    }
    pdf?.let {
        require(it.isValid())
        putInt("page", it.page)
        putFloat("width", it.width)
        putFloat("height", it.height)
        putFloatArray("rects", it.rects.flatMap { r -> listOf(r.left, r.top, r.right, r.bottom) }.toFloatArray())
    }
}

internal fun Bundle.practiceTarget(): LearningTarget? {
    val book = getString("book") ?: return null
    val revision = getString("revision") ?: return null
    val quote = getString("quote") ?: return null
    val href = getString("href")
    if (href != null) {
        val anchor = EpubTextAnchor(href = href, locatorJson = getString("locator") ?: return null,
            quote = quote, before = getString("before").orEmpty(), after = getString("after").orEmpty())
        return anchor.takeIf { it.isValid() }?.let { LearningTarget(book, revision, epub = it) }
    }
    val coords = getFloatArray("rects") ?: return null
    if (coords.size > PdfTextAnchor.MAX_RECTS * 4 || coords.size % 4 != 0) return null
    val rects = coords.asList().chunked(4).map { (l, t, r, b) -> PdfTextRect(l, t, r, b) }
    val anchor = PdfTextAnchor(page = getInt("page", -1), width = getFloat("width"), height = getFloat("height"),
        rects = rects, quote = quote)
    return anchor.takeIf { it.isValid() }?.let { LearningTarget(book, revision, pdf = it) }
}
