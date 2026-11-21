package dev.kent.windbook.core.model

/** The sentence holding a selection: the text before it, the selection itself and the text after it. */
data class SentenceSpan(val prefix: String, val quote: String, val suffix: String)

private const val SIDE_LIMIT = 200
private val WHITESPACE = Regex("\\s+")
private val LAST_END = Regex("(?:[.!?…](?=\\s))|\\n")
private val FIRST_END = Regex("[.!?…](?=\\s|$)|\\n")

/**
 * Trims [before] and [after] (an EPUB anchor's surrounding text) to the sentence around [quote]. A sentence ends at
 * `.`, `!`, `?` or `…` followed by whitespace, or at a line break. Without a boundary, the nearest
 * [SIDE_LIMIT] characters of that side are kept.
 */
fun sentenceAround(before: String, quote: String, after: String): SentenceSpan {
    val start = LAST_END.findAll(before).lastOrNull()?.let { it.range.last + 1 } ?: 0
    val prefix = before.substring(start).replace(WHITESPACE, " ").trim().takeLast(SIDE_LIMIT).trimStart()
    val end = FIRST_END.find(after)?.let { if (it.value == "\n") it.range.first else it.range.last + 1 } ?: after.length
    val suffix = after.substring(0, end).replace(WHITESPACE, " ").trim().take(SIDE_LIMIT).trimEnd()
    return SentenceSpan(prefix, quote, suffix)
}
