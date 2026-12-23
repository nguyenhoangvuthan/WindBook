package dev.kent.windbook.core.data.backup

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.room3.useReaderConnection
import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.test.core.app.ApplicationProvider
import dev.kent.windbook.core.data.db.*
import dev.kent.windbook.core.model.backup.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

@RunWith(RobolectricTestRunner::class)
class SnapshotCaptureTest {
    @get:Rule val tmp = TemporaryFolder()
    private lateinit var db: WindBookDatabase

    @Before fun setup() {
        db = WindBookDatabase.inMemory(ApplicationProvider.getApplicationContext(), AndroidSQLiteDriver())
    }
    @After fun close() = db.close()

    private fun capture(scope: kotlinx.coroutines.CoroutineScope, name: String = "p.preferences_pb") =
        SnapshotCapture(db, PreferenceDataStoreFactory.create(scope = scope) { File(tmp.root, name) })

    private fun book(id: String) = BookEntity(id, "Synthetic $id", null, "PDF", null, 1, "sha-$id", null, null, "TO_READ", 1, null, 1, null)
    private fun annotation(id: String, bookId: String, body: String? = null, anchor: String = "{}") =
        AnnotationEntity(id, bookId, "sha-$bookId", anchor, "quote", "GOLD", body, 1, 1)

    @Test fun everyDatabaseTableIsDurableOrDeliberatelyOmitted() = runTest {
        val tables = mutableSetOf<String>()
        db.useReaderConnection { c ->
            c.usePrepared("SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%' AND name NOT IN ('room_master_table','android_metadata')") { s ->
                while (s.step()) tables += s.getText(0)
            }
        }
        assertEquals(tables.toSet(), BackupTables.DURABLE.map { it.name }.toSet() + BackupTables.OMITTED)
    }

    @Test fun captureKeepsEveryColumnAndRawJsonByteExact() = runTest {
        val prefsJson = """{"pdfZoom":1.5,"futureKey":{"x":[1]}}"""
        val anchor = """{"page":2,"futureField":{"n":[1,2,3]},"quote":"Tiếng Việt"}"""
        val body = "Tiếng Việt 🌿 " + "x".repeat(65_536 - 13)
        db.libraryDao().insert(book("b1"))
        db.bookPreferencesDao().upsert(BookPreferencesEntity("b1", prefsJson, 5))
        db.annotationDao().upsert(annotation("a1", "b1", body, anchor))

        val snapshot = capture(backgroundScope).capture("arch", "0.1.18", "vi", 99L)

        assertEquals(SNAPSHOT_FORMAT_VERSION, snapshot.formatVersion)
        assertEquals("arch", snapshot.archiveId)
        assertEquals(99L, snapshot.createdAt)
        assertEquals("0.1.18", snapshot.appVersion)
        assertEquals("vi", snapshot.appLanguageTag)
        assertEquals(BackupTables.SUPPORTED_DATABASE_VERSION, snapshot.databaseVersion)
        assertEquals(prefsJson, (snapshot.tables.getValue("book_preferences").single()["json"] as CellValue.Text).v)
        val a = snapshot.tables.getValue("annotations").single()
        assertEquals(anchor, (a["anchor_json"] as CellValue.Text).v)
        assertEquals(body, (a["body"] as CellValue.Text).v)
        val b = snapshot.tables.getValue("books").single()
        assertEquals(setOf("id", "title", "author", "format", "file_path", "file_size", "sha256", "cover_path", "source_uri", "status",
            "added_at", "last_opened_at", "updated_at", "deleted_at", "active_text_encoding"), b.keys)
        assertEquals(CellValue.Null, b["author"])
        assertEquals(CellValue.Integer(1), b["file_size"])
        // every durable table is present in the snapshot, empty or not
        assertEquals(BackupTables.DURABLE.map { it.name }.toSet(), snapshot.tables.keys)
        // and the whole thing survives the codec
        assertEquals(snapshot, SnapshotJson.decode(SnapshotJson.encode(snapshot)))
    }

    @Test fun captureSkipsOmittedTablesAndNeverReadsTheGeminiKey() = runTest {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val sentinel = "SENTINEL-KEY-BYTES-0123456789"
        File(ctx.noBackupFilesDir, "gemini-key.enc").writeText(sentinel)
        db.libraryDao().insert(book("b1"))
        val snapshot = capture(backgroundScope).capture("arch", "0.1.18", null, 1L)
        assertFalse(snapshot.tables.keys.any { it in BackupTables.OMITTED })
        val encoded = SnapshotJson.encode(snapshot)
        assertFalse(encoded.contains(sentinel))
        assertFalse(encoded.contains("gemini", ignoreCase = true))
    }

    @Test fun captureIsConsistentWhileWritesHappen() = runTest {
        val learning = db.learningDao()
        val cap = capture(backgroundScope)
        val snapshots = mutableListOf<BackupSnapshot>()
        withContext(Dispatchers.IO) {
            val writer = launch {
                for (i in 0 until 150) {
                    db.libraryDao().insert(book("b$i"))
                    db.annotationDao().upsert(annotation("a$i", "b$i"))
                    learning.insertAnswer(LearningAnswerEntity("l$i", "a$i", "f", "m", 1, "c", "{}", 1))
                }
            }
            repeat(15) { snapshots += cap.capture("arch", "0.1.18", null, it.toLong()) }
            writer.join()
        }
        for (s in snapshots) {
            val books = s.tables.getValue("books").map { (it["id"] as CellValue.Text).v }.toSet()
            val annotations = s.tables.getValue("annotations").map { (it["id"] as CellValue.Text).v }.toSet()
            assertTrue(s.tables.getValue("annotations").all { (it["book_id"] as CellValue.Text).v in books })
            assertTrue(s.tables.getValue("learning_answers").all { (it["annotation_id"] as CellValue.Text).v in annotations })
            SnapshotJson.decode(SnapshotJson.encode(s)) // FK closure holds
        }
    }

    @Test fun preferencesKeepTypeForEveryKeyInTheLibraryStore() = runTest {
        val store = PreferenceDataStoreFactory.create(scope = backgroundScope) { File(tmp.root, "types.preferences_pb") }
        store.edit {
            it[intPreferencesKey("speaking_target_half_bands")] = 13
            it[stringSetPreferencesKey("scan_extensions")] = setOf("PDF", "EPUB")
            it[stringPreferencesKey("pronunciation_accent")] = "AMERICAN"
            it[booleanPreferencesKey("tap_hint_seen")] = true
            // The light of this room and this screen says nothing about another phone.
            it[booleanPreferencesKey("reader_brightness_follow_phone")] = false
            it[intPreferencesKey("reader_brightness_level")] = 3
            it[stringSetPreferencesKey("restored_archives")] = setOf("earlier")
            it[stringPreferencesKey("reader_typography")] = """{"size":120,"futureKey":[1]}"""
        }
        val snapshot = SnapshotCapture(db, store).capture("arch", "0.1.18", null, 1L)
        val byKey = snapshot.preferences.associateBy { it.key }
        assertEquals(PreferenceEntry("speaking_target_half_bands", PreferenceType.INT, "13"), byKey["speaking_target_half_bands"])
        assertEquals(PreferenceType.STRING_SET, byKey.getValue("scan_extensions").type)
        assertEquals(listOf("EPUB", "PDF"), org.json.JSONArray(byKey.getValue("scan_extensions").value).let { a -> (0 until a.length()).map(a::getString) }.sorted())
        assertEquals(PreferenceEntry("pronunciation_accent", PreferenceType.STRING, "AMERICAN"), byKey["pronunciation_accent"])
        assertEquals(PreferenceEntry("tap_hint_seen", PreferenceType.BOOLEAN, "true"), byKey["tap_hint_seen"])
        assertEquals(PreferenceEntry("reader_typography", PreferenceType.STRING, """{"size":120,"futureKey":[1]}"""), byKey["reader_typography"])
        assertEquals(5, snapshot.preferences.size)
    }
}
