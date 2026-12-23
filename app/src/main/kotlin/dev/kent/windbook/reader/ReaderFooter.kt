package dev.kent.windbook.reader

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.kent.windbook.R
import dev.kent.windbook.ui.components.Pill
import dev.kent.windbook.ui.components.formatPercent
import dev.kent.windbook.ui.icons.WindBookIcons

/** Pages [left] in this file of the book, null while unknown, and the [fraction] of the whole book. */
internal data class FooterPages(val left: Int?, val fraction: Double, val color: Color)

/**
 * Lives in the blank band below the text of a reflowable page: Readium pads every page by 40 dp (20 dp in
 * landscape) and [ReaderSurface] adds 16 dp. Nothing is reserved, so showing or hiding it never moves the text.
 * The line has no touch handling of its own: taps on it reach the page.
 */
@Composable
internal fun ReaderFooter(linkReturn: Boolean, onReturn: () -> Unit, modifier: Modifier = Modifier, pages: FooterPages? = null) {
    if (linkReturn) Box(modifier.fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
        Pill(
            stringResource(R.string.reader_link_return), onReturn, leadingIcon = WindBookIcons.Back,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
    } else if (pages != null) Row(
        modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        val style = MaterialTheme.typography.labelMedium
        Text(
            pages.left?.let { pluralStringResource(R.plurals.reader_pages_left, it, it) }.orEmpty(),
            Modifier.weight(1f), pages.color, style = style, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        Text(formatPercent(pages.fraction), Modifier.padding(start = 12.dp), pages.color, style = style, maxLines = 1)
    }
}
