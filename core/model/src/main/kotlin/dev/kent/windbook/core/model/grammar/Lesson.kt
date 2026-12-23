package dev.kent.windbook.core.model.grammar

data class Bilingual(val en: String, val vi: String) {
    val isBlank: Boolean get() = en.isBlank() || vi.isBlank()
}

enum class GrammarLevel { B1, B2, C1 }

enum class ExerciseKind { CHOICE, GAP, CORRECT }

/** The place of the missing words in the prompt of a GAP exercise. */
const val BLANK = "____"

/**
 * A CHOICE has [options] and its one right option in [answers]. A GAP has one [BLANK] in its [prompt], a [hint] that
 * narrows down what fits (the base verb, or the words to choose from), and every accepted wording in [answers].
 * A CORRECT exercise is a sentence with one mistake, the words [wrong]; [answers] are what may stand in their place.
 */
data class Exercise(
    val id: String,
    val kind: ExerciseKind,
    val prompt: String,
    val wrong: String,
    val hint: String,
    val options: List<String>,
    val answers: List<String>,
    val explain: Bilingual,
)

data class Example(val text: String, val vi: String)

/** A mistake Vietnamese learners often make. */
data class Mistake(val wrong: String, val right: String, val why: Bilingual)

/** [id] is the level, a number and a name, like `b1-01-present-perfect`. Results are kept under it, so it never changes. */
data class Lesson(
    val id: String,
    val level: GrammarLevel,
    val title: Bilingual,
    val pattern: String,
    val rule: List<Bilingual>,
    val examples: List<Example>,
    val mistakes: List<Mistake>,
    val exercises: List<Exercise>,
)

const val LESSON_EXAMPLES = 4
const val LESSON_EXERCISES = 8

/** Why [lesson] cannot be used, or null when it is sound. */
fun validate(lesson: Lesson): String? = with(lesson) {
    when {
        !Regex("${level.name.lowercase()}-\\d{2}-[a-z0-9-]+").matches(id) -> "$id: id does not fit level $level"
        title.isBlank || pattern.isBlank() -> "$id: no title or pattern"
        rule.isEmpty() || rule.any { it.isBlank } -> "$id: no rule"
        examples.size != LESSON_EXAMPLES || examples.any { it.text.isBlank() || it.vi.isBlank() } -> "$id: needs $LESSON_EXAMPLES examples"
        mistakes.size !in 2..3 || mistakes.any { it.wrong.isBlank() || it.right.isBlank() || it.wrong == it.right || it.why.isBlank } ->
            "$id: needs 2 or 3 mistakes"
        exercises.size != LESSON_EXERCISES || exercises.distinctBy { it.id }.size != exercises.size -> "$id: needs $LESSON_EXERCISES exercises"
        else -> exercises.firstNotNullOfOrNull { exercise -> problem(exercise)?.let { "${exercise.id}: $it" } }
    }
}

private fun problem(exercise: Exercise): String? = with(exercise) {
    if (id.isBlank() || prompt.isBlank()) return "no id or prompt"
    if (explain.isBlank) return "no explanation"
    if (kind != ExerciseKind.CHOICE && (answers.isEmpty() || answers.any { forms(it).all(String::isEmpty) })) return "blank answer"
    when (kind) {
        ExerciseKind.CHOICE -> when {
            options.size !in 3..4 || options.any { it.isBlank() } || options.distinct().size != options.size -> "unusable options"
            answers.singleOrNull() !in options -> "needs one key among its options"
            else -> null
        }
        ExerciseKind.GAP -> if (prompt.split(BLANK).size != 2) "needs one gap" else if (hint.isBlank()) "no hint" else null
        ExerciseKind.CORRECT -> when {
            wrong.isBlank() || Regex("(?<!\\w)${Regex.escape(wrong)}(?!\\w)").findAll(prompt).count() != 1 -> "the mistake must stand in the sentence once"
            isRight(exercise, wrong) || isRight(exercise, prompt) -> "accepts its own mistake"
            else -> null
        }
    }
}

const val REVIEW_AFTER_MILLIS = 3 * 86_400_000L

/** LEARNED turns into REVIEW_DUE after three days; passing the lesson again then makes it REVIEWED. */
enum class LessonStatus { NEW, LEARNED, REVIEW_DUE, REVIEWED }

fun isPassed(correct: Int, total: Int): Boolean = correct >= total - 1

fun lessonStatus(learnedAt: Long?, reviewedAt: Long?, now: Long): LessonStatus = when {
    learnedAt == null -> LessonStatus.NEW
    reviewedAt != null -> LessonStatus.REVIEWED
    now - learnedAt >= REVIEW_AFTER_MILLIS -> LessonStatus.REVIEW_DUE
    else -> LessonStatus.LEARNED
}

/** What to do now: the first lesson due for review, or else the first new one. */
fun nextLesson(lessons: List<Lesson>, status: (String) -> LessonStatus): Lesson? =
    lessons.firstOrNull { status(it.id) == LessonStatus.REVIEW_DUE } ?: lessons.firstOrNull { status(it.id) == LessonStatus.NEW }
