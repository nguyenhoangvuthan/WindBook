package dev.kent.windbook.reader

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import dev.kent.windbook.R
import dev.kent.windbook.ui.components.Pill
import dev.kent.windbook.ui.icons.WindBookIcons

/**
 * Lives in the blank band below the text of a reflowable page: Readium pads every page by 40 dp (20 dp in
 * landscape) and [ReaderSurface] adds 16 dp. Nothing is reserved, so showing or hiding it never moves the text.
 */
@Composable
internal fun ReaderFooter(linkReturn: Boolean, onReturn: () -> Unit, modifier: Modifier = Modifier) {
    if (linkReturn) Box(modifier.fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
        Pill(
            stringResource(R.string.reader_link_return), onReturn, leadingIcon = WindBookIcons.Back,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
    }
}
