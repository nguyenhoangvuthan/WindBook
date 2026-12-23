package dev.kent.windbook.core.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.intPreferencesKey
import dev.kent.windbook.core.model.speakingFamily
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import dev.kent.windbook.core.model.BookFormat
import dev.kent.windbook.core.data.folders.availableFormats
import androidx.datastore.preferences.preferencesDataStore
import dev.kent.windbook.core.model.ReaderBrightness
import dev.kent.windbook.core.model.ScanOptions
import dev.kent.windbook.core.model.backup.PreferenceType
import dev.kent.windbook.core.model.LibraryLayout
import dev.kent.windbook.core.model.LibrarySort
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

val Context.libraryDataStore: DataStore<Preferences> by preferencesDataStore(name = "library")

class LibraryPreferences(private val dataStore: DataStore<Preferences>) {

    val sort: Flow<LibrarySort> = dataStore.data.map { prefs ->
        prefs[SORT]?.let { runCatching { LibrarySort.valueOf(it) }.getOrNull() } ?: LibrarySort.RECENT
    }

    val layout: Flow<LibraryLayout> = dataStore.data.map { prefs ->
        prefs[LAYOUT]?.let { runCatching { LibraryLayout.valueOf(it) }.getOrNull() } ?: LibraryLayout.GRID
    }

    suspend fun setSort(sort: LibrarySort) {
        dataStore.edit { it[SORT] = sort.name }
    }

    suspend fun setLayout(layout: LibraryLayout) {
        dataStore.edit { it[LAYOUT] = layout.name }
    }

    val scanOptions: Flow<ScanOptions> = dataStore.data.map { prefs ->
        val extensions = prefs[SCAN_EXTENSIONS]?.mapNotNull { name ->
            BookFormat.entries.firstOrNull { it.name == name }
        }?.toSet() ?: ScanOptions().extensions
        ScanOptions(extensions, prefs[SCAN_RECURSIVE] ?: true).availableFormats()
    }

    suspend fun setScanOptions(options: ScanOptions) {
        val available = options.availableFormats()
        dataStore.edit {
            it[SCAN_EXTENSIONS] = available.extensions.map { format -> format.name }.toSet()
            it[SCAN_RECURSIVE] = available.recursive
        }
    }

    /** The one-time "tap the edges to turn pages" hint in the reader. */
    val tapHintSeen: Flow<Boolean> = dataStore.data.map { prefs -> prefs[TAP_HINT_SEEN] ?: false }

    suspend fun setTapHintSeen() {
        dataStore.edit { it[TAP_HINT_SEEN] = true }
    }

    val accent: Flow<dev.kent.windbook.core.model.Accent> = dataStore.data.map { prefs ->
        dev.kent.windbook.core.model.Accent.entries.firstOrNull { it.name == prefs[ACCENT] } ?: dev.kent.windbook.core.model.Accent.BRITISH
    }

    suspend fun setAccent(accent: dev.kent.windbook.core.model.Accent) {
        dataStore.edit { it[ACCENT] = accent.name }
    }

    val speakingTarget: Flow<Int?> = dataStore.data.map { prefs ->
        prefs[SPEAKING_TARGET]?.takeIf { speakingFamily(it) != null }
    }

    suspend fun setSpeakingTarget(halfBands: Int) {
        require(speakingFamily(halfBands) != null)
        dataStore.edit { it[SPEAKING_TARGET] = halfBands }
    }

    /** The line with the pages left at the foot of a book page. */
    val showPagesLeft: Flow<Boolean> = dataStore.data.map { prefs -> prefs[SHOW_PAGES_LEFT] ?: true }

    suspend fun setShowPagesLeft(show: Boolean) {
        dataStore.edit { it[SHOW_PAGES_LEFT] = show }
    }

    /** The reader window's light. It fits this screen and this room: never backed up, never restored. */
    val brightness: Flow<ReaderBrightness> = dataStore.data.map { prefs ->
        ReaderBrightness(prefs[BRIGHTNESS_FOLLOWS_PHONE] ?: true, prefs[BRIGHTNESS_LEVEL] ?: ReaderBrightness().level)
    }

    suspend fun setBrightness(value: ReaderBrightness) {
        dataStore.edit {
            it[BRIGHTNESS_FOLLOWS_PHONE] = value.followPhone
            it[BRIGHTNESS_LEVEL] = value.level
        }
    }

    /** Ids of backup archives already restored on this device. Device-local: never backed up, never restored. */
    val restoredArchives: Flow<Set<String>> = dataStore.data.map { prefs -> prefs[RESTORED_ARCHIVES].orEmpty() }

    suspend fun markRestored(id: String) {
        dataStore.edit { it[RESTORED_ARCHIVES] = it[RESTORED_ARCHIVES].orEmpty() + id }
    }

    /** The cover reader that last looked for every missing cover; see [dev.kent.windbook.core.data.folders.renewCovers]. */
    val coverReaderVersion: Flow<Int?> = dataStore.data.map { prefs -> prefs[COVER_READER_VERSION] }

    suspend fun setCoverReaderVersion(version: Int) {
        dataStore.edit { it[COVER_READER_VERSION] = version }
    }

    companion object {
        internal val RESTORED_ARCHIVES = stringSetPreferencesKey("restored_archives")
        private val BRIGHTNESS_FOLLOWS_PHONE = booleanPreferencesKey("reader_brightness_follow_phone")
        private val BRIGHTNESS_LEVEL = intPreferencesKey("reader_brightness_level")

        /** Keys that describe this device only: a backup leaves them out and a restore ignores them. */
        internal val DEVICE_KEYS: Set<String> = setOf(RESTORED_ARCHIVES.name, BRIGHTNESS_FOLLOWS_PHONE.name, BRIGHTNESS_LEVEL.name)

        /** The type each key this class reads is stored with; a restore must never write one of them with another type. */
        internal val KEY_TYPES: Map<String, PreferenceType> by lazy {
            mapOf(
                RESTORED_ARCHIVES.name to PreferenceType.STRING_SET,
                SPEAKING_TARGET.name to PreferenceType.INT,
                SCAN_EXTENSIONS.name to PreferenceType.STRING_SET,
                SCAN_RECURSIVE.name to PreferenceType.BOOLEAN,
                SORT.name to PreferenceType.STRING,
                LAYOUT.name to PreferenceType.STRING,
                TAP_HINT_SEEN.name to PreferenceType.BOOLEAN,
                ACCENT.name to PreferenceType.STRING,
                BRIGHTNESS_FOLLOWS_PHONE.name to PreferenceType.BOOLEAN,
                BRIGHTNESS_LEVEL.name to PreferenceType.INT,
                SHOW_PAGES_LEFT.name to PreferenceType.BOOLEAN,
                COVER_READER_VERSION.name to PreferenceType.INT,
            )
        }
        private val SHOW_PAGES_LEFT = booleanPreferencesKey("reader_pages_left")
        private val COVER_READER_VERSION = intPreferencesKey("cover_reader_version")
        private val SPEAKING_TARGET = intPreferencesKey("speaking_target_half_bands")
        private val SCAN_EXTENSIONS = stringSetPreferencesKey("scan_extensions")
        private val SCAN_RECURSIVE = booleanPreferencesKey("scan_recursive")
        private val SORT = stringPreferencesKey("sort")
        private val LAYOUT = stringPreferencesKey("layout")
        private val TAP_HINT_SEEN = booleanPreferencesKey("tap_hint_seen")
        private val ACCENT = stringPreferencesKey("pronunciation_accent")
    }
}
