package dev.kent.windbook.reader

import java.util.Locale
import org.readium.r2.shared.util.Url
import org.readium.r2.shared.util.data.Container
import org.readium.r2.shared.util.resource.Resource

private val IMAGE_EXTENSIONS = setOf("png", "jpg", "jpeg", "gif", "svg", "webp")

/**
 * Some books link `images/pic.jpg` but contain `Images/Pic.JPG`. An image that is not found by its exact
 * name is looked up again ignoring case, and served only when exactly one file matches.
 */
internal class CaseInsensitiveImages(private val inner: Container<Resource>) : Container<Resource> by inner {
    /** Lower-case path to the only file with that path; null when several files share it. */
    private val byLowerCasePath: Map<String, Url?> by lazy {
        inner.entries.mapNotNull { url -> url.imageKey()?.let { it to url } }
            .groupBy({ it.first }, { it.second })
            .mapValues { it.value.singleOrNull() }
    }

    override fun get(url: Url): Resource? =
        inner[url] ?: url.imageKey()?.let(byLowerCasePath::get)?.let { inner[it] }

    private fun Url.imageKey(): String? =
        path?.lowercase(Locale.ROOT)?.takeIf { it.substringAfterLast('.', "") in IMAGE_EXTENSIONS }
}
