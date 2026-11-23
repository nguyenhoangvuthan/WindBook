package dev.kent.windbook.core.model

/** Targets are stored in half bands, so 13 represents 6.5. */
fun speakingFamily(halfBands: Int): Int? = when (halfBands) {
    in 1..7 -> 0
    in 8..9 -> 1
    in 10..11 -> 2
    in 12..13 -> 3
    in 14..15 -> 4
    in 16..18 -> 5
    else -> null
}

enum class PracticePhase { PREPARE, SPEAK, REVIEW }

data class SpeakingPractice(
    val phase: PracticePhase = PracticePhase.PREPARE,
    val completed: Int = 0,
) {
    val canOpenExamples get() = phase == PracticePhase.REVIEW && completed > 0
    fun startTurn() = copy(phase = PracticePhase.SPEAK)
    fun finishTurn() = if (phase == PracticePhase.SPEAK)
        SpeakingPractice(PracticePhase.REVIEW, completed + 1) else this
    fun cancelTurn() = copy(phase = if (completed > 0) PracticePhase.REVIEW else PracticePhase.PREPARE)
}
