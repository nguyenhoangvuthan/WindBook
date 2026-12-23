package dev.kent.windbook.navigation

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import dev.kent.windbook.core.model.reading.QuestionType
import dev.kent.windbook.learning.LearnRoute
import dev.kent.windbook.learning.grammar.GrammarHomeRoute
import dev.kent.windbook.learning.grammar.GrammarLessonRoute
import dev.kent.windbook.learning.grammar.GrammarPracticeRoute
import dev.kent.windbook.learning.reading.ReadingAttemptRoute
import dev.kent.windbook.learning.reading.ReadingHomeRoute
import dev.kent.windbook.learning.reading.ReadingLessonRoute
import dev.kent.windbook.learning.reading.ReadingNotesRoute
import dev.kent.windbook.learning.reading.ReadingResultRoute
import dev.kent.windbook.library.LibraryRoute
import dev.kent.windbook.notes.NotesRoute
import dev.kent.windbook.reader.ReaderRoute
import dev.kent.windbook.reading.ReadingRoute
import dev.kent.windbook.settings.SettingsRoute

@Composable
fun WindBookNavHost() {
    val backStack = rememberNavBackStack(LibraryKey)
    val currentTab = backStack.lastOrNull()?.topLevelTab()
    Scaffold(
        bottomBar = {
            if (currentTab != null) WindBookTabBar(selected = currentTab, onSelect = { backStack.selectTab(it) })
        },
        // Screens handle their own insets, including the reader's shared safe viewport.
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { padding ->
        NavDisplay(
            backStack = backStack,
            onBack = { backStack.removeLastOrNull() },
            modifier = Modifier.padding(padding).consumeWindowInsets(padding),
            entryDecorators = listOf(
                rememberSaveableStateHolderNavEntryDecorator(),
                rememberViewModelStoreNavEntryDecorator(),
            ),
            entryProvider = entryProvider {
                entry<LibraryKey> {
                    LibraryRoute(onOpenBook = { id -> backStack.openReader(id) },
                        onFoldersClick = { backStack.add(FolderKey(pickNewFolder = true)) },
                        onFolderManagerClick = { backStack.add(FolderKey()) })
                }
                entry<ReadingKey> {
                    ReadingRoute(
                        onOpenBook = { id -> backStack.openReader(id) },
                        onBrowseLibrary = { backStack.selectTab(TopLevelTab.LIBRARY) },
                    )
                }
                entry<NotesKey> {
                    NotesRoute(
                        onOpen = { bookId, annotationId -> backStack.openReader(bookId, annotationId) },
                        onVocabulary = { backStack.openSavedWords() },
                    )
                }
                entry<LearnKey> { LearnEntry(backStack, startWithWords = false) }
                entry<LearnWordsKey> { LearnEntry(backStack, startWithWords = true) }
                entry<ReadingLessonKey> { key -> ReadingLessonRoute(QuestionType.valueOf(key.type), onBack = { backStack.removeLastOrNull() }) }
                entry<ReadingNotesKey> { key ->
                    ReadingNotesRoute(key.testId, key.passageId, onBack = { backStack.removeLastOrNull() })
                }
                entry<ReadingAttemptKey> { key ->
                    ReadingAttemptRoute(key.attemptId, onBack = { backStack.removeAll { it == key } }, onFinished = { backStack.showResult(key.attemptId) })
                }
                entry<ReadingResultKey> { key ->
                    ReadingResultRoute(key.attemptId, onResult = { backStack.openOnce(ReadingResultKey(it)) }, onBack = { backStack.removeLastOrNull() })
                }
                entry<GrammarLessonKey> { key ->
                    GrammarLessonRoute(key.lessonId, onPractise = { backStack.openOnce(GrammarPracticeKey(key.lessonId)) }, onBack = { backStack.removeLastOrNull() })
                }
                entry<GrammarPracticeKey> { key ->
                    GrammarPracticeRoute(key.lessonId, onDone = { backStack.closeLesson(key.lessonId) }, onBack = { backStack.removeLastOrNull() })
                }
                entry<SettingsKey> { SettingsRoute(onFolders = { backStack.add(FolderKey()) }) }
                entry<FolderKey> { key ->
                    dev.kent.windbook.folders.FolderRoute(key.folderId, pickNewFolder = key.pickNewFolder,
                        onOpenBook = { id -> backStack.openReader(id) },
                        onBack = { backStack.removeLastOrNull() })
                }
                entry<ReaderKey> { key ->
                    ReaderRoute(bookId = key.bookId, onBack = { backStack.removeLastOrNull() },
                        annotationId = key.annotationId, revealRequestId = key.revealRequestId,
                        onReplaceReader = { id ->
                            backStack.removeLastOrNull()
                            backStack.openReader(id)
                        })
                }
            },
        )
    }
}

@Composable
private fun LearnEntry(backStack: MutableList<NavKey>, startWithWords: Boolean) = LearnRoute(
    onOpen = { bookId, annotationId -> backStack.openReader(bookId, annotationId) },
    startWithWords = startWithWords,
    grammar = { GrammarHomeRoute(onLesson = { backStack.openOnce(GrammarLessonKey(it)) }) },
    reading = {
        ReadingHomeRoute(
            onLesson = { backStack.openOnce(ReadingLessonKey(it.name)) },
            onNotes = { testId, passageId -> backStack.openOnce(ReadingNotesKey(testId, passageId)) },
            onAttempt = { backStack.openOnce(ReadingAttemptKey(it)) },
            onResult = { backStack.openOnce(ReadingResultKey(it)) },
        )
    },
)
