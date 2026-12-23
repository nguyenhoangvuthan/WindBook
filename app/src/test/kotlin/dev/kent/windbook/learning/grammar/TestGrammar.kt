package dev.kent.windbook.learning.grammar

import dev.kent.windbook.core.model.grammar.BLANK
import dev.kent.windbook.core.model.grammar.Bilingual
import dev.kent.windbook.core.model.grammar.Example
import dev.kent.windbook.core.model.grammar.Exercise
import dev.kent.windbook.core.model.grammar.ExerciseKind
import dev.kent.windbook.core.model.grammar.GrammarLevel
import dev.kent.windbook.core.model.grammar.Lesson
import dev.kent.windbook.core.model.grammar.Mistake

/** An invented lesson: one GAP, one CORRECT and six CHOICE exercises. */
internal object TestGrammar {
    private val both = Bilingual("Because of the tense.", "Vì thì của động từ.")
    private val gap = Exercise("g", ExerciseKind.GAP, "If she $BLANK, tell me.", "", "call", emptyList(), listOf("calls", "phones"), both)
    private val correct = Exercise("k", ExerciseKind.CORRECT, "He go home early.", "go", "", emptyList(), listOf("goes"), both)
    private val choice = List(6) { Exercise("c$it", ExerciseKind.CHOICE, "Number $it is $BLANK.", "", "", listOf("right $it", "wrong $it", "false $it"), listOf("right $it"), both) }

    val lesson = Lesson(
        "b1-01-present", GrammarLevel.B1, Bilingual("Present simple", "Hiện tại đơn"), "S + V(s)",
        listOf(Bilingual("Use it for habits.", "Dùng cho thói quen.")), List(4) { Example("Example $it.", "Ví dụ $it.") },
        listOf(Mistake("She work.", "She works.", Bilingual("Add s.", "Thêm s.")), Mistake("He have.", "He has.", Bilingual("Irregular.", "Bất quy tắc."))),
        listOf(gap, correct) + choice,
    )
    val second = lesson.copy(id = "b1-02-past", title = Bilingual("Past simple", "Quá khứ đơn"))
    val higher = lesson.copy(id = "c1-01-inversion", level = GrammarLevel.C1, title = Bilingual("Inversion", "Đảo ngữ"))
}
