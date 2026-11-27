package dev.kent.windbook.core.model.backup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupTablesTest {
    @Test fun durableTablesAreListedParentFirst() {
        val seen = mutableSetOf<String>()
        for (spec in BackupTables.DURABLE) {
            for (fk in spec.foreignKeys) assertTrue("${spec.name} precedes its parent ${fk.table}", fk.table in seen)
            seen += spec.name
        }
    }

    @Test fun namesAreUniqueAndNeverBothDurableAndOmitted() {
        val names = BackupTables.DURABLE.map { it.name }
        assertEquals(names.size, names.toSet().size)
        assertTrue(names.none { it in BackupTables.OMITTED })
        assertEquals(setOf("cover_misses", "pdf_contents", "scan_runs"), BackupTables.OMITTED)
    }

    @Test fun inventoryMatchesTheDocumentedOrder() {
        assertEquals(
            listOf(
                "books", "reading_progress", "book_preferences", "text_reading_states", "folders", "book_sources",
                "folder_memberships", "annotations", "bookmarks", "learning_answers", "vocabulary",
                "learning_preparations", "learning_summaries",
            ),
            BackupTables.DURABLE.map { it.name },
        )
    }

    @Test fun remappableIdIsAlwaysAPrimaryKeyColumnOfASinglePartKey() {
        for (spec in BackupTables.DURABLE) {
            val id = spec.remappableId ?: continue
            assertEquals(spec.name, listOf(id), spec.primaryKey)
        }
        assertEquals("id", BackupTables.DURABLE.first { it.name == "books" }.remappableId)
        assertEquals(null, BackupTables.DURABLE.first { it.name == "reading_progress" }.remappableId)
    }

    @Test fun learningSummariesReferenceThePreparationByBookId() {
        val summaries = BackupTables.DURABLE.first { it.name == "learning_summaries" }
        assertEquals(listOf("book_id", "section_index"), summaries.primaryKey)
        val fk = summaries.foreignKeys.single()
        assertEquals(ForeignRef("book_id", "learning_preparations", "book_id"), fk)
        assertNotNull(BackupTables.DURABLE.firstOrNull { it.name == fk.table })
    }

    @Test fun blobCellsCompareByContent() {
        assertEquals(CellValue.Blob(byteArrayOf(1, 2)), CellValue.Blob(byteArrayOf(1, 2)))
        assertEquals(CellValue.Blob(byteArrayOf(1, 2)).hashCode(), CellValue.Blob(byteArrayOf(1, 2)).hashCode())
        assertTrue(CellValue.Blob(byteArrayOf(1)) != CellValue.Blob(byteArrayOf(2)))
    }
}
