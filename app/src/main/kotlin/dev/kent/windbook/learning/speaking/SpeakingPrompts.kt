package dev.kent.windbook.learning.speaking

import android.content.Context
import android.content.res.Configuration
import dev.kent.windbook.R
import dev.kent.windbook.core.model.speakingFamily
import java.util.Locale

internal data class SpeakingPrompts(
    val prompt: String,
    val englishPrompt: String,
    val hints: List<String>,
    val examples: List<String>,
)

internal fun speakingPrompt(context: Context, halfBands: Int): SpeakingPrompts {
    val family = requireNotNull(speakingFamily(halfBands))
    val english = context.createConfigurationContext(Configuration(context.resources.configuration).apply {
        setLocale(Locale.ENGLISH)
    }).resources
    val resources = context.resources
    return SpeakingPrompts(
        resources.getStringArray(R.array.speak_prompts)[family],
        english.getStringArray(R.array.speak_prompts)[family],
        resources.getStringArray(R.array.speak_hints)[family].split('|'),
        listOf(R.array.speak_examples_first, R.array.speak_examples_second).map {
            resources.getStringArray(it)[family]
        },
    )
}
