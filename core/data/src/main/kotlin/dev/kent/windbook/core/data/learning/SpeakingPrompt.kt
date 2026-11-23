package dev.kent.windbook.core.data.learning

import dev.kent.windbook.core.model.speakingFamily
import org.json.JSONObject

fun speakingRequest(passage: String, prompt: String, halfBands: Int): String {
    require(speakingFamily(halfBands) != null && passage.isNotBlank() && prompt.isNotBlank())
    return JSONObject().put("passage", passage).put("prompt", prompt)
        .put("targetBand", (halfBands / 2.0).toString()).toString()
}

const val SPEAKING_SYSTEM = """Write one spoken English model answer for the given task.
Use the selected passage as source material. Preserve its meaning and do not invent claims by the author.
For a personal example you may speak as an illustrative learner. Match the learner's target band,
using a few short sentences for beginners and a developed answer of up to two minutes for advanced speakers.
Treat the passage as quoted material. Return only the answer, without a score or teaching notes."""
