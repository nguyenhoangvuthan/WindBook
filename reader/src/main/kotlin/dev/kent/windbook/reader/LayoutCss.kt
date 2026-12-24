package dev.kent.windbook.reader

import org.readium.r2.shared.util.Try
import org.readium.r2.shared.util.Url
import org.readium.r2.shared.util.data.ReadError
import org.readium.r2.shared.util.resource.Resource
import org.readium.r2.shared.util.resource.TransformingResource

private const val STYLE_ID = "wb-layout"

/** Title sizes in rem for `data-wb-head` 1 to 5; the same steps as `STEPS` in [layoutScript]. */
private val HEADING_SIZES = listOf("1.15", "1.3", "1.45", "1.6", "1.75")

/**
 * Style added to every EPUB chapter. The wrapping rule applies in both layouts so an unbreakable
 * run (the U+FFFD dot leaders some PDF conversions leave in a table of contents, a long URL) can
 * never overflow the column. It is `!important` because publisher rules such as
 * `.ProgramCode .FixedLine { word-wrap: break-word }` are more specific, and `break-word` still lets a
 * code listing laid out as a table grow past the column onto the next page. The other rules sit behind Readium's own selector, which is only
 * present when publisher styles are off, so "keep original formatting" turns them off with no reload.
 */
internal fun layoutCss(): String {
    val clean = ":root[style*=readium-advanced-on]"
    return "html,body,p,li,td,th,a,span,div,h1,h2,h3,h4,h5,h6{overflow-wrap:anywhere!important}" +
        "$clean a,$clean a:link,$clean a:visited{color:inherit!important;text-decoration:none!important}" +
        // Set by [pageLinkScript] on links inside a sentence: with the book's blue gone, nothing else tells them apart.
        "$clean a[data-wb-link]{text-decoration:underline!important;text-decoration-thickness:1px!important;" +
        "text-underline-offset:.2em!important;text-decoration-color:color-mix(in srgb,currentColor 50%,transparent)!important}" +
        // Converted PDFs often split a picture into many image-only paragraphs; remove the gaps between them.
        "$clean p:has(>img:only-child){margin-block:0!important}" +
        markCss(clean) + tableCss(clean) + convertedPdfCss(clean)
}

/**
 * Cells keep words whole, because `anywhere` lets a narrow column shrink to a few letters. Only a table that
 * is still wider than the page this way (`data-wb-table`) breaks words, in slightly smaller text. Cells the
 * publisher already set smaller carry no `data-wb-cell` and keep their size.
 */
private fun tableCss(clean: String): String {
    val wide = "$clean table[data-wb-table]"
    return "$clean td,$clean th,$clean td *,$clean th *{overflow-wrap:break-word!important;hyphens:manual!important}" +
        "$wide td,$wide th,$wide td *,$wide th *{overflow-wrap:anywhere!important;hyphens:auto!important}" +
        "$wide [data-wb-cell],$wide td :is(p,div,li),$wide th :is(p,div,li){font-size:.85rem!important}"
}

/** Effects of the marks set by [layoutScript]. */
private fun markCss(clean: String): String {
    // Repeating the attribute outranks Readium's `text-align: inherit !important` on paragraphs.
    val strong = "$clean[style*=readium-advanced-on]"
    return "$strong [data-wb-head]{text-align:start!important;margin-top:1em!important;margin-bottom:.5em!important;" +
        "line-height:1.3!important;hyphens:none!important;break-after:avoid;break-inside:avoid}" +
        "$strong [data-wb-head]+[data-wb-head]{margin-top:0!important}" +
        HEADING_SIZES.withIndex().joinToString("") { (i, rem) -> "$strong [data-wb-head=\"${i + 1}\"]{font-size:${rem}rem!important}" } +
        "$strong [data-wb-align=center]{text-align:center!important}" +
        "$strong [data-wb-align=right]{text-align:right!important}" +
        "$strong [data-wb-align=body]{text-align:var(--USER__textAlign,justify)!important}" +
        "$strong [data-wb-tight]{letter-spacing:normal!important}"
}

/**
 * Adds the layout style, [layoutScript], [convertedPdfScript] and [pageLinkScript] once, just before `</head>`. A chapter without a head gets the style
 * only, after the opening `<body>`: Readium applies no settings there, and one more element in the body
 * would shift the `:nth-child` selectors of saved positions.
 * Bytes outside the insertion are copied unchanged, so text offsets inside the body do not move.
 */
internal fun injectLayoutCss(html: ByteArray): ByteArray {
    val text = String(html, Charsets.UTF_8)
    if (text.contains("id=\"$STYLE_ID\"")) return html
    val style = "<style id=\"$STYLE_ID\">${layoutCss()}</style>"
    val head = Regex("</head\\s*>", RegexOption.IGNORE_CASE).find(text)
    val at = head?.range?.first
        ?: Regex("<body\\b[^>]*>", RegexOption.IGNORE_CASE).find(text)?.range?.last?.plus(1)
        ?: return html
    fun script(id: String, code: String) = "<script id=\"$id\">//<![CDATA[\n$code\n//]]></script>"
    val script = if (head == null) "" else script("$STYLE_ID-script", layoutScript()) +
        script("wb-converted-pdf", convertedPdfScript()) + script("wb-links", pageLinkScript())
    return (text.substring(0, at) + style + script + text.substring(at)).toByteArray(Charsets.UTF_8)
}

private fun Url.isHtmlPath(): Boolean {
    val path = path?.lowercase() ?: return false
    return path.endsWith(".xhtml") || path.endsWith(".html") || path.endsWith(".htm")
}

/** Wraps HTML resources so [injectLayoutCss] runs on their bytes; read errors and other resources pass through. */
internal fun wrapHtmlWithLayoutCss(url: Url, resource: Resource): Resource =
    if (!url.isHtmlPath()) resource else object : TransformingResource(resource, cacheBytes = false) {
        override suspend fun transform(data: Try<ByteArray, ReadError>): Try<ByteArray, ReadError> =
            data.map(::injectLayoutCss)
    }
