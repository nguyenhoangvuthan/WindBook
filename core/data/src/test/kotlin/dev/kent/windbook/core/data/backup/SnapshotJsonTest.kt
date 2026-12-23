package dev.kent.windbook.core.data.backup

import dev.kent.windbook.core.model.backup.*
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SnapshotJsonTest {
    private fun book(id: String, extra: Map<String, CellValue> = emptyMap()): Row =
        mapOf("id" to CellValue.Text(id), "title" to CellValue.Text("Tiếng Việt 🌿"), "file_size" to CellValue.Integer(Long.MAX_VALUE),
            "author" to CellValue.Null) + extra

    private fun annotation(id: String, bookId: String): Row =
        mapOf("id" to CellValue.Text(id), "book_id" to CellValue.Text(bookId), "created_at" to CellValue.Integer(1))

    private fun snapshot(tables: Map<String, List<Row>>, formatVersion: Int = SNAPSHOT_FORMAT_VERSION, databaseVersion: Int = BackupTables.SUPPORTED_DATABASE_VERSION) =
        BackupSnapshot(formatVersion, "archive-1", 1_700_000_000_000L, "0.1.18", databaseVersion, tables,
            listOf(PreferenceEntry("scan_extensions", PreferenceType.STRING_SET, "[\"EPUB\",\"PDF\"]")), "vi")

    @Test fun roundTripIsLossless() {
        val original = snapshot(mapOf(
            "books" to listOf(book("b1", mapOf("real" to CellValue.Real(0.1), "whole" to CellValue.Real(2.0), "blob" to CellValue.Blob(byteArrayOf(0, -1, 127)))), book("b2")),
            "annotations" to listOf(annotation("a1", "b1")),
        ))
        val decoded = SnapshotJson.decode(SnapshotJson.encode(original))
        assertEquals(original, decoded)
        val row = decoded.tables.getValue("books").first()
        assertEquals(CellValue.Real(2.0), row["whole"])
        assertEquals(CellValue.Integer(Long.MAX_VALUE), row["file_size"])
        assertEquals(CellValue.Null, row["author"])
    }

    @Test fun nullableSnapshotFieldsSurviveTheRoundTrip() {
        val original = snapshot(emptyMap()).copy(appLanguageTag = null, preferences = emptyList())
        assertEquals(original, SnapshotJson.decode(SnapshotJson.encode(original)))
    }

    @Test fun readingTestsTravelAsTextAndAnOlderSnapshotHasNone() {
        val original = snapshot(emptyMap()).copy(readingTests = "{\"tests\":[]}")
        val text = SnapshotJson.encode(original)
        assertEquals(original, SnapshotJson.decode(text))
        val older = org.json.JSONObject(text).put("formatVersion", 1).also { it.remove("readingTests") }.toString()
        assertEquals(original.copy(formatVersion = 1, readingTests = null), SnapshotJson.decode(older))
    }

    @Test fun futureFormatVersionIsRejected() {
        val text = SnapshotJson.encode(snapshot(emptyMap(), formatVersion = 3))
        assertThrows(UnsupportedSnapshotException::class.java) { SnapshotJson.decode(text) }
    }

    @Test fun futureDatabaseVersionIsRejected() {
        val text = SnapshotJson.encode(snapshot(emptyMap(), databaseVersion = 12))
        assertThrows(UnsupportedSnapshotException::class.java) { SnapshotJson.decode(text) }
    }

    @Test fun unknownTableIsRejected() {
        val text = SnapshotJson.encode(snapshot(mapOf("mystery" to listOf(mapOf("id" to CellValue.Text("x"))))))
        assertThrows(InvalidSnapshotException::class.java) { SnapshotJson.decode(text) }
    }

    @Test fun orphanRowIsRejected() {
        val text = SnapshotJson.encode(snapshot(mapOf(
            "books" to listOf(book("b1")),
            "annotations" to listOf(annotation("a1", "missing")),
        )))
        assertThrows(InvalidSnapshotException::class.java) { SnapshotJson.decode(text) }
    }

    @Test fun nullForeignKeyIsNotAnOrphan() {
        val row = mapOf("id" to CellValue.Text("a1"), "book_id" to CellValue.Null)
        val s = snapshot(mapOf("annotations" to listOf(row)))
        assertEquals(s, SnapshotJson.decode(SnapshotJson.encode(s)))
    }

    @Test fun garbageIsInvalidNotACrash() {
        assertThrows(InvalidSnapshotException::class.java) { SnapshotJson.decode("not json") }
        assertThrows(InvalidSnapshotException::class.java) { SnapshotJson.decode("{}") }
        val tampered = JSONObject(SnapshotJson.encode(snapshot(emptyMap()))).put("preferences", "oops").toString()
        assertThrows(InvalidSnapshotException::class.java) { SnapshotJson.decode(tampered) }
    }

    @Test fun duplicatePrimaryKeyIsRejected() {
        val text = SnapshotJson.encode(snapshot(mapOf("books" to listOf(book("b1"), book("b1")))))
        assertThrows(InvalidSnapshotException::class.java) { SnapshotJson.decode(text) }
    }
}
