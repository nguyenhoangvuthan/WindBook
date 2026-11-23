package dev.kent.windbook.learning.speaking

import android.content.Context
import dev.kent.windbook.R
import dev.kent.windbook.core.model.speakingFamily

internal data class SpeakingPrompts(
    val prompt: String,
    val englishPrompt: String,
    val hints: List<String>,
    val examples: List<String>,
)

internal fun speakingPrompt(context: Context, halfBands: Int): SpeakingPrompts {
    val family = requireNotNull(speakingFamily(halfBands))
    val resources = context.resources
    return SpeakingPrompts(
        resources.getStringArray(R.array.speak_prompts)[family],
        resources.getStringArray(R.array.speak_english_prompts)[family],
        resources.getStringArray(R.array.speak_hints)[family].split('|'),
        listOf(R.array.speak_examples_first, R.array.speak_examples_second).map {
            resources.getStringArray(it)[family]
        },
    )
}
