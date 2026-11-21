package dev.kent.windbook.core.model

/** English accent used for word and phrase pronunciation (owner choice in Settings, default British). */
enum class Accent(val languageTag: String) { BRITISH("en-GB"), AMERICAN("en-US") }

private const val MAX_CHARS = 80
private const val MAX_WORDS = 8
private const val SLOW_WINDOW_MILLIS = 4_000L
const val SLOW_SPEECH_RATE = 0.6f

/** Only a word or a short phrase: at most [MAX_WORDS] words and [MAX_CHARS] characters, with at least one letter. */
fun isPronounceable(text: String): Boolean {
    val trimmed = text.trim()
    if (trimmed.isEmpty() || trimmed.length > MAX_CHARS || trimmed.none { it.isLetter() }) return false
    return trimmed.split(Regex("\\s+")).size <= MAX_WORDS
}

/** A second tap on the same text within four seconds of a normal-speed play repeats it slowly. */
fun nextSpeechRate(previousText: String?, previousRate: Float?, previousAtMillis: Long?, text: String, nowMillis: Long): Float =
    if (previousText == text && previousRate == 1.0f && previousAtMillis != null && nowMillis - previousAtMillis <= SLOW_WINDOW_MILLIS)
        SLOW_SPEECH_RATE else 1.0f
