package dev.kent.windbook.navigation

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

@Serializable
data object LibraryKey : NavKey

@Serializable
data class ReaderKey(val bookId: String, val annotationId: String? = null, val revealRequestId: String? = null) : NavKey

@Serializable
data object ReadingKey : NavKey

@Serializable
data object NotesKey : NavKey

@Serializable
data object LearnKey : NavKey

/** The Learn tab opened on the saved words. */
@Serializable
data object LearnWordsKey : NavKey

/** [type] is a QuestionType name. */
@Serializable
data class ReadingLessonKey(val type: String) : NavKey

@Serializable
data class ReadingNotesKey(val testId: String, val passageId: String) : NavKey

@Serializable
data class ReadingAttemptKey(val attemptId: String) : NavKey

@Serializable
data class ReadingResultKey(val attemptId: String) : NavKey

@Serializable
data class GrammarLessonKey(val lessonId: String) : NavKey

@Serializable
data class GrammarPracticeKey(val lessonId: String) : NavKey

@Serializable
data object SettingsKey : NavKey

@Serializable
data class FolderKey(val folderId: String? = null, val pickNewFolder: Boolean = false) : NavKey
