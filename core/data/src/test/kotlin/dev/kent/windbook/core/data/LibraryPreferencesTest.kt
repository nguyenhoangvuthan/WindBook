package dev.kent.windbook.core.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import dev.kent.windbook.core.model.LibraryLayout
import dev.kent.windbook.core.model.LibrarySort
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LibraryPreferencesTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun scanDefaultsPersistIndependentlyOfLibraryLayoutAndSort() = runTest {
        val store = PreferenceDataStoreFactory.create(scope = backgroundScope) { java.io.File(tmp.root, "scan.preferences_pb") }
        val prefs = LibraryPreferences(store)
        assertEquals(dev.kent.windbook.core.model.ScanOptions(), prefs.scanOptions.first())
        prefs.setScanOptions(dev.kent.windbook.core.model.ScanOptions(setOf(dev.kent.windbook.core.model.BookFormat.TXT), false))
        prefs.setSort(LibrarySort.TITLE)
        prefs.setLayout(LibraryLayout.LIST)
        val reopened = LibraryPreferences(store)
        assertEquals(dev.kent.windbook.core.model.ScanOptions(setOf(dev.kent.windbook.core.model.BookFormat.TXT), false), reopened.scanOptions.first())
        assertEquals(LibrarySort.TITLE, reopened.sort.first())
        reopened.setScanOptions(dev.kent.windbook.core.model.ScanOptions(emptySet(), true))
        assertEquals(emptySet<dev.kent.windbook.core.model.BookFormat>(), prefs.scanOptions.first().extensions)
    }

    @Test fun tapHintIsUnseenUntilMarkedAndStaysSeenAfterReopening() = runTest {
        val store = PreferenceDataStoreFactory.create(scope = backgroundScope) { java.io.File(tmp.root, "hint.preferences_pb") }
        val prefs = LibraryPreferences(store)
        assertEquals(false, prefs.tapHintSeen.first())
        prefs.setTapHintSeen()
        assertEquals(true, prefs.tapHintSeen.first())
        assertEquals(true, LibraryPreferences(store).tapHintSeen.first())
    }

    @Test fun coverReaderVersionIsUnsetUntilStored() = runTest {
        val store = PreferenceDataStoreFactory.create(scope = backgroundScope) { java.io.File(tmp.root, "covers.preferences_pb") }
        assertEquals(null, LibraryPreferences(store).coverReaderVersion.first())
        LibraryPreferences(store).setCoverReaderVersion(2)
        assertEquals(2, LibraryPreferences(store).coverReaderVersion.first())
    }

    @Test fun speakingTargetIsOptionalAndPersistsExactHalfBand() = runTest {
        val store = PreferenceDataStoreFactory.create(scope = backgroundScope) { java.io.File(tmp.root, "speaking.preferences_pb") }
        val prefs = LibraryPreferences(store)
        assertEquals(null, prefs.speakingTarget.first())
        prefs.setSpeakingTarget(13)
        assertEquals(13, LibraryPreferences(store).speakingTarget.first())
    }

    @Test fun accentDefaultsToBritishAndPersists() = runTest {
        val store = PreferenceDataStoreFactory.create(scope = backgroundScope) { java.io.File(tmp.root, "accent.preferences_pb") }
        val prefs = LibraryPreferences(store)
        assertEquals(dev.kent.windbook.core.model.Accent.BRITISH, prefs.accent.first())
        prefs.setAccent(dev.kent.windbook.core.model.Accent.AMERICAN)
        assertEquals(dev.kent.windbook.core.model.Accent.AMERICAN, LibraryPreferences(store).accent.first())
    }

    @Test fun pausedFormatsCannotLeakIntoPersistedDefaults() = runTest {
        val store = PreferenceDataStoreFactory.create(scope = backgroundScope) { java.io.File(tmp.root, "paused.preferences_pb") }
        val prefs = LibraryPreferences(store)
        prefs.setScanOptions(dev.kent.windbook.core.model.ScanOptions(setOf(
            dev.kent.windbook.core.model.BookFormat.PDF, dev.kent.windbook.core.model.BookFormat.CBZ), false))
        assertEquals(dev.kent.windbook.core.model.ScanOptions(setOf(dev.kent.windbook.core.model.BookFormat.PDF), false), prefs.scanOptions.first())
    }

    @Test fun defaultsThenPersistedValues() = runTest {
        val store = PreferenceDataStoreFactory.create(scope = backgroundScope) { java.io.File(tmp.root, "library.preferences_pb") }
        val prefs = LibraryPreferences(store)

        assertEquals(LibrarySort.RECENT, prefs.sort.first())
        assertEquals(LibraryLayout.GRID, prefs.layout.first())

        prefs.setSort(LibrarySort.TITLE)
        prefs.setLayout(LibraryLayout.LIST)

        assertEquals(LibrarySort.TITLE, prefs.sort.first())
        assertEquals(LibraryLayout.LIST, prefs.layout.first())
    }

    @Test fun pagesLeftAreShownUntilTurnedOff() = runTest {
        val store = PreferenceDataStoreFactory.create(scope = backgroundScope) { java.io.File(tmp.root, "pages.preferences_pb") }
        val prefs = LibraryPreferences(store)
        assertEquals(true, prefs.showPagesLeft.first())
        prefs.setShowPagesLeft(false)
        assertEquals(false, LibraryPreferences(store).showPagesLeft.first())
        assertEquals(dev.kent.windbook.core.model.backup.PreferenceType.BOOLEAN, LibraryPreferences.KEY_TYPES["reader_pages_left"])
    }

    @Test fun brightnessFollowsThePhoneAndKeepsTheLevel() = runTest {
        val store = PreferenceDataStoreFactory.create(scope = backgroundScope) { java.io.File(tmp.root, "light.preferences_pb") }
        val prefs = LibraryPreferences(store)
        assertEquals(dev.kent.windbook.core.model.ReaderBrightness(), prefs.brightness.first())
        val dark = dev.kent.windbook.core.model.ReaderBrightness(followPhone = false, level = 12)
        prefs.setBrightness(dark)
        assertEquals(dark, LibraryPreferences(store).brightness.first())
    }
}
