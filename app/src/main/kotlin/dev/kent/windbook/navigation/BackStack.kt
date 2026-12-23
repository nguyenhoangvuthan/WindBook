package dev.kent.windbook.navigation

import androidx.navigation3.runtime.NavKey

/**
 * Opens a book without stacking duplicate readers: a double tap must not create two reader
 * entries, because the lower one would later re-save its stale position over the newer one.
 */
fun MutableList<NavKey>.openReader(bookId: String, annotationId: String? = null) {
    val key = ReaderKey(bookId, annotationId, if(annotationId!=null) java.util.UUID.randomUUID().toString() else null)
    if (lastOrNull() == key) return
    removeAll { it is ReaderKey && it.bookId==bookId }
    add(key)
}

/**
 * Switches tabs. Library is always the root and at most one other tab sits above it, so
 * back from any tab returns to Library (Material guidance) and the stack never grows.
 */
fun MutableList<NavKey>.selectTab(tab: TopLevelTab) {
    if (lastOrNull()?.topLevelTab() == tab) return
    while (size > 1) removeAt(lastIndex)
    if (tab != TopLevelTab.LIBRARY) add(tab.key)
}

/** The shortcut in Notes: the Learn tab, showing saved words. */
fun MutableList<NavKey>.openSavedWords() {
    selectTab(TopLevelTab.LIBRARY)
    add(LearnWordsKey)
}

/** Replaces a submitted attempt by its result, so back returns to the Learn tab and not into the closed test. */
fun MutableList<NavKey>.showResult(attemptId: String) {
    removeAll { it == ReadingAttemptKey(attemptId) }
    if (lastOrNull() != ReadingResultKey(attemptId)) add(ReadingResultKey(attemptId))
}

/** After the exercises: back to the list of lessons, past the lesson itself. */
fun MutableList<NavKey>.closeLesson(lessonId: String) {
    removeAll { it == GrammarPracticeKey(lessonId) || it == GrammarLessonKey(lessonId) }
}

/** Adds [key] unless a double tap already did. */
fun MutableList<NavKey>.openOnce(key: NavKey) {
    if (lastOrNull() != key) add(key)
}
