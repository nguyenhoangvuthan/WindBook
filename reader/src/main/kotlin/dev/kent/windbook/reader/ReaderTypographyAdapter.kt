package dev.kent.windbook.reader

import dev.kent.windbook.core.model.*
import org.readium.r2.navigator.epub.EpubPreferences
import org.readium.r2.navigator.preferences.Color
import org.readium.r2.navigator.preferences.FontFamily
import org.readium.r2.navigator.preferences.TextAlign
import org.readium.r2.navigator.preferences.Theme

/** The softer dark page: warm and light on dark, about 10.7:1, without the hard edge of white on black. */
private const val SOFT_DARK_PAGE=0xFF211D19.toInt()
private const val SOFT_DARK_TEXT=0xFFD9CEBC.toInt()

/** Highlight colours in the order of `AnnotationColor`. */
internal val HIGHLIGHT_COLORS=listOf("#E7B63D","#78B77B","#70A8D9","#E891B1","#B28BD4")

/** Opacity of a highlight as two hex digits. Half opacity on the soft dark page would take the text below 4.5:1. */
internal fun highlightAlpha(colors: ReaderColors?): String = if(colors==ReaderColors.SOFT_DARK) "4D" else "80"

internal fun readingTheme(value: ReaderTypography,darkTheme: Boolean): Theme = when(value.colors) {
    ReaderColors.PAPER -> Theme.LIGHT
    ReaderColors.SEPIA -> Theme.SEPIA
    ReaderColors.DARK,ReaderColors.SOFT_DARK -> Theme.DARK
    ReaderColors.SYSTEM,null -> if(darkTheme) Theme.DARK else Theme.SEPIA
}

internal fun typographyPreferences(value: ReaderTypography,darkTheme: Boolean): EpubPreferences {
    val clean=value.normalized()
    // Clean layout (the default) turns publisher styles off so the app's spacing, alignment and
    // line height apply; "keep original formatting" leaves the book's own styles in charge.
    val appLayout=clean.originalLayout!=true
    val softDark=clean.colors==ReaderColors.SOFT_DARK
    return EpubPreferences(
        theme=readingTheme(clean,darkTheme),
        backgroundColor=if(softDark) Color(SOFT_DARK_PAGE) else null,
        textColor=if(softDark) Color(SOFT_DARK_TEXT) else null,
        fontFamily=when(clean.font) {
            ReaderFont.LITERATA -> FontFamily("Literata")
            ReaderFont.SERIF -> FontFamily.SERIF
            ReaderFont.SANS -> FontFamily.SANS_SERIF
            ReaderFont.PUBLISHER,null -> null
        },
        fontSize=clean.size?.let {it / 100.0},
        lineHeight=clean.lineHeight?.takeIf {it>0} ?: if(appLayout) DEFAULT_LINE_HEIGHT else null,
        pageMargins=clean.margin?.let {listOf(.5,1.0,1.5)[it]},
        publisherStyles=if(appLayout) false else null,
        textAlign=if(!appLayout) null else if(clean.align==ReaderAlign.LEFT) TextAlign.START else TextAlign.JUSTIFY,
        paragraphSpacing=if(appLayout) PARAGRAPH_SPACING else null,
        paragraphIndent=if(appLayout) 0.0 else null,
        hyphens=if(appLayout) true else null,
    )
}

private const val DEFAULT_LINE_HEIGHT=1.5
private const val PARAGRAPH_SPACING=0.5

/** Keeps the app's small print quieter than the book's text and still above 4.5:1 on every page colour. */
const val SMALL_PRINT_ALPHA=0.7f

/** The colour of the book's text, for small print the app writes on the same page. */
fun readerPageText(value: ReaderTypography,darkTheme: Boolean): Int =
    if(value.colors==ReaderColors.SOFT_DARK) SOFT_DARK_TEXT else readingTheme(value,darkTheme).contentColor

fun readerPageBackground(value: ReaderTypography,darkTheme: Boolean): Int =
    if(value.colors==ReaderColors.SOFT_DARK) SOFT_DARK_PAGE else readingTheme(value,darkTheme).backgroundColor
