package dev.kent.windbook.navigation

import androidx.annotation.StringRes
import androidx.navigation3.runtime.NavKey
import dev.kent.windbook.R

/** The bottom-bar destinations. Order here is the order on screen. */
enum class TopLevelTab(val key: NavKey, @StringRes val label: Int) {
    LIBRARY(LibraryKey, R.string.tab_library),
    READING(ReadingKey, R.string.tab_reading),
    NOTES(NotesKey, R.string.tab_notes),
    LEARN(LearnKey, R.string.tab_learn),
    SETTINGS(SettingsKey, R.string.tab_settings),
}

/** The tab this key is the root of, or null for screens that hide the tab bar (the reader). */
fun NavKey.topLevelTab(): TopLevelTab? =
    if (this == LearnWordsKey) TopLevelTab.LEARN else TopLevelTab.entries.firstOrNull { it.key == this }
