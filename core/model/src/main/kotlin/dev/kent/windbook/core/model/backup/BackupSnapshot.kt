package dev.kent.windbook.core.model.backup

/** One SQLite value, kept lossless so a snapshot can be restored byte for byte. */
sealed interface CellValue {
    data object Null : CellValue
    data class Integer(val v: Long) : CellValue
    data class Real(val v: Double) : CellValue
    data class Text(val v: String) : CellValue

    class Blob(val v: ByteArray) : CellValue {
        override fun equals(other: Any?): Boolean = other is Blob && v.contentEquals(other.v)
        override fun hashCode(): Int = v.contentHashCode()
        override fun toString(): String = "Blob(${v.size} bytes)"
    }
}

/** A table row keyed by column name. */
typealias Row = Map<String, CellValue>

enum class PreferenceType { STRING, INT, LONG, BOOLEAN, FLOAT, DOUBLE, STRING_SET }

/** One DataStore entry. [value] is the plain text of the value; a STRING_SET is a JSON array of strings. */
data class PreferenceEntry(val key: String, val type: PreferenceType, val value: String)

data class ForeignRef(val column: String, val table: String, val parentColumn: String = "id")

/**
 * [remappableId] names the single TEXT primary-key column a restore may rewrite when an id collides,
 * or is null when the key is a foreign key or has several parts.
 */
data class TableSpec(
    val name: String,
    val primaryKey: List<String>,
    val foreignKeys: List<ForeignRef>,
    val remappableId: String?,
)

object BackupTables {
    /** Highest database schema version this build can read from a snapshot. */
    const val SUPPORTED_DATABASE_VERSION = 11

    /** Tables that hold the owner's own data, parents before children. */
    val DURABLE: List<TableSpec> = listOf(
        TableSpec("books", listOf("id"), emptyList(), "id"),
        TableSpec("reading_progress", listOf("book_id"), listOf(ForeignRef("book_id", "books")), null),
        TableSpec("book_preferences", listOf("book_id"), listOf(ForeignRef("book_id", "books")), null),
        TableSpec("text_reading_states", listOf("book_id", "encoding"), listOf(ForeignRef("book_id", "books")), null),
        TableSpec("folders", listOf("id"), emptyList(), "id"),
        TableSpec("book_sources", listOf("id"), listOf(ForeignRef("book_id", "books")), "id"),
        TableSpec(
            "folder_memberships", listOf("folder_id", "source_id"),
            listOf(ForeignRef("folder_id", "folders"), ForeignRef("source_id", "book_sources")), null,
        ),
        TableSpec("annotations", listOf("id"), listOf(ForeignRef("book_id", "books")), "id"),
        TableSpec("bookmarks", listOf("id"), listOf(ForeignRef("book_id", "books")), "id"),
        TableSpec("learning_answers", listOf("id"), listOf(ForeignRef("annotation_id", "annotations")), "id"),
        TableSpec("vocabulary", listOf("id"), listOf(ForeignRef("answer_id", "learning_answers")), "id"),
        TableSpec("learning_preparations", listOf("book_id"), listOf(ForeignRef("book_id", "books")), null),
        TableSpec(
            "learning_summaries", listOf("book_id", "section_index"),
            listOf(ForeignRef("book_id", "learning_preparations", "book_id")), null,
        ),
    )

    /** Tables deliberately left out: they are derived or describe transient work and rebuild themselves. */
    val OMITTED: Set<String> = setOf("cover_misses", "pdf_contents", "scan_runs")
}

/** Version 2 added [BackupSnapshot.readingTests]; version 1 snapshots still restore. */
const val SNAPSHOT_FORMAT_VERSION = 2

data class BackupSnapshot(
    val formatVersion: Int,
    val archiveId: String,
    val createdAt: Long,
    val appVersion: String,
    val databaseVersion: Int,
    val tables: Map<String, List<Row>>,
    val preferences: List<PreferenceEntry>,
    val appLanguageTag: String?,
    /** Reading tests and attempts, in the form their own repository writes and checks. */
    val readingTests: String? = null,
)
