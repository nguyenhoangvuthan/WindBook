package dev.kent.windbook.core.model.backup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RestorePlannerTest {
    private val none = IncludedFiles(emptySet(), emptySet())

    private fun t(s: String) = CellValue.Text(s)
    private fun i(n: Long) = CellValue.Integer(n)
    private fun row(vararg p: Pair<String, CellValue>): Row = linkedMapOf(*p)

    private fun book(id: String, sha: String?, title: String = "T-$id", filePath: String? = null, coverPath: String? = null): Row = row(
        "id" to t(id), "title" to t(title), "format" to t("EPUB"),
        "file_path" to (filePath?.let { t(it) } ?: CellValue.Null),
        "sha256" to (sha?.let { t(it) } ?: CellValue.Null),
        "cover_path" to (coverPath?.let { t(it) } ?: CellValue.Null),
    )

    private fun progress(bookId: String, p: Double): Row =
        row("book_id" to t(bookId), "locator_json" to t("{}"), "progression" to CellValue.Real(p))

    private fun prefs(bookId: String, json: String): Row = row("book_id" to t(bookId), "json" to t(json))
    private fun annotation(id: String, bookId: String): Row = row("id" to t(id), "book_id" to t(bookId), "note" to t("n-$id"))
    private fun bookmark(id: String, bookId: String): Row = row("id" to t(id), "book_id" to t(bookId), "label" to t("l-$id"))
    private fun answer(id: String, annotationId: String): Row = row("id" to t(id), "annotation_id" to t(annotationId), "text" to t("a-$id"))
    private fun word(id: String, answerId: String): Row = row("id" to t(id), "answer_id" to t(answerId), "term" to t("w-$id"))

    private fun folder(id: String, tree: String): Row = row(
        "id" to t(id), "tree_uri" to t(tree), "display_location" to t("Docs"), "disconnected_at" to CellValue.Null,
        "last_scan_at" to i(5),
    )

    private fun external(id: String, bookId: String, authority: String, doc: String): Row = row(
        "id" to t(id), "book_id" to t(bookId), "kind" to t("EXTERNAL"), "local_path" to CellValue.Null,
        "authority" to t(authority), "document_id" to t(doc), "availability" to t("AVAILABLE"),
    )

    private fun owned(id: String, bookId: String, path: String): Row = row(
        "id" to t(id), "book_id" to t(bookId), "kind" to t("OWNED"), "local_path" to t(path),
        "authority" to CellValue.Null, "document_id" to CellValue.Null, "availability" to t("AVAILABLE"),
    )

    private fun membership(folderId: String, sourceId: String): Row = row(
        "folder_id" to t(folderId), "source_id" to t(sourceId), "relative_path" to t("a.epub"), "present" to i(1),
    )

    private fun snapshot(vararg tables: Pair<String, List<Row>>) = BackupSnapshot(
        formatVersion = 1, archiveId = "arch-1", createdAt = 0, appVersion = "0.1.18", databaseVersion = 11,
        tables = tables.toMap(), preferences = emptyList(), appLanguageTag = null,
    )

    private class FakeLocal(private val rows: Map<String, List<Row>> = emptyMap()) : LocalState {
        override fun row(table: String, key: List<CellValue>): Row? {
            val spec = BackupTables.DURABLE.first { it.name == table }
            return rows[table].orEmpty().firstOrNull { r -> spec.primaryKey.map { r[it] ?: CellValue.Null } == key }
        }

        override fun bookIdsWithSha(sha: String): List<String> =
            rows["books"].orEmpty().filter { it["sha256"] == CellValue.Text(sha) }.map { (it["id"] as CellValue.Text).v }

        override fun folderIdForTree(treeUri: String): String? =
            rows["folders"].orEmpty().firstOrNull { it["tree_uri"] == CellValue.Text(treeUri) }?.let { (it["id"] as CellValue.Text).v }

        override fun sourceExists(authority: String, documentId: String): Boolean =
            rows["book_sources"].orEmpty().any {
                it["authority"] == CellValue.Text(authority) && it["document_id"] == CellValue.Text(documentId)
            }

        override fun bookHasSource(bookId: String): Boolean =
            rows["book_sources"].orEmpty().any { it["book_id"] == CellValue.Text(bookId) }
    }

    private fun RestorePlan.of(table: String): List<Row> = inserts.filter { it.first == table }.map { it.second }

    @Test fun emptyDeviceInsertsEverythingAsIs() {
        val rows = listOf(
            "books" to listOf(book("b1", "S1")),
            "reading_progress" to listOf(progress("b1", 0.4)),
            "annotations" to listOf(annotation("a1", "b1")),
            "bookmarks" to listOf(bookmark("k1", "b1")),
            "learning_answers" to listOf(answer("ans1", "a1")),
            "vocabulary" to listOf(word("v1", "ans1")),
        )
        // Supplied child-first on purpose: output order must follow the table order, not the map order.
        val plan = planRestore(snapshot(*rows.reversed().toTypedArray()), FakeLocal(), none, now = 99)

        assertEquals(
            listOf(
                "books" to book("b1", "S1"),
                "reading_progress" to progress("b1", 0.4),
                "annotations" to annotation("a1", "b1"),
                "bookmarks" to bookmark("k1", "b1"),
                "learning_answers" to answer("ans1", "a1"),
                "vocabulary" to word("v1", "ans1"),
            ),
            plan.inserts,
        )
        assertTrue(plan.files.isEmpty())
        assertEquals(RestorePreview(1, 0, 1, 1, 1, 0, 0, 1, emptyList(), 0, 0), plan.preview)
    }

    @Test fun sameIdSameShaReusesLocalBookAndAttachesNewNotes() {
        val local = FakeLocal(mapOf("books" to listOf(book("b1", "S1", filePath = "/local/b1.epub"))))
        val plan = planRestore(
            snapshot(
                "books" to listOf(book("b1", "S1")),
                "annotations" to listOf(annotation("a1", "b1")),
            ),
            local, none, now = 1,
        )

        assertEquals(listOf("annotations" to annotation("a1", "b1")), plan.inserts)
        assertEquals(RestorePreview(0, 1, 1, 0, 0, 0, 0, 0, emptyList(), 0, 0), plan.preview)
        assertTrue(plan.files.isEmpty())
    }

    @Test fun sameIdDifferentShaImportsUnderDerivedIdAndRemapsAllChildren() {
        val local = FakeLocal(
            mapOf(
                "books" to listOf(book("b1", "OTHER")),
                "annotations" to listOf(annotation("a1", "b1").plus("note" to t("local"))),
            ),
        )
        val plan = planRestore(
            snapshot(
                "books" to listOf(book("b1", "S1")),
                "reading_progress" to listOf(progress("b1", 0.5)),
                "annotations" to listOf(annotation("a1", "b1")),
                "bookmarks" to listOf(bookmark("k1", "b1")),
                "learning_answers" to listOf(answer("ans1", "a1")),
                "vocabulary" to listOf(word("v1", "ans1")),
            ),
            local, none, now = 1,
        )

        val newBook = derivedId("arch-1", "books", "b1")
        val newNote = derivedId("arch-1", "annotations", "a1")
        assertEquals(book("b1", "S1").plus("id" to t(newBook)), plan.of("books").single())
        assertEquals(progress(newBook, 0.5), plan.of("reading_progress").single())
        assertEquals(annotation("a1", newBook).plus("id" to t(newNote)), plan.of("annotations").single())
        assertEquals(bookmark("k1", newBook), plan.of("bookmarks").single())
        assertEquals(answer("ans1", newNote), plan.of("learning_answers").single())
        assertEquals(word("v1", "ans1"), plan.of("vocabulary").single())
        assertEquals(RestorePreview(1, 0, 1, 1, 1, 2, 0, 1, emptyList(), 0, 0), plan.preview)
    }

    @Test fun sameShaDifferentIdIsReportedAsPossibleDuplicateNotMerged() {
        val local = FakeLocal(mapOf("books" to listOf(book("L1", "S1"))))
        val plan = planRestore(
            snapshot(
                "books" to listOf(book("b9", "S1", title = "Dup title")),
                "annotations" to listOf(annotation("a1", "b9")),
            ),
            local, none, now = 1,
        )

        assertEquals(listOf("b9"), plan.of("books").map { (it["id"] as CellValue.Text).v })
        assertEquals(annotation("a1", "b9"), plan.of("annotations").single())
        assertEquals(listOf("Dup title"), plan.preview.possibleDuplicates)
        assertEquals(1, plan.preview.newBooks)
        assertEquals(0, plan.preview.reusedBooks)
    }

    @Test fun conflictingProgressAndPreferencesKeepLocal() {
        val local = FakeLocal(
            mapOf(
                "books" to listOf(book("b1", "S1")),
                "reading_progress" to listOf(progress("b1", 0.9)),
                "book_preferences" to listOf(prefs("b1", "{\"local\":1}")),
            ),
        )
        val plan = planRestore(
            snapshot(
                "books" to listOf(book("b1", "S1")),
                "reading_progress" to listOf(progress("b1", 0.1)),
                "book_preferences" to listOf(prefs("b1", "{\"backup\":1}")),
            ),
            local, none, now = 1,
        )

        assertTrue(plan.inserts.isEmpty())
        assertEquals(2, plan.preview.keptLocal)
        assertEquals(1, plan.preview.reusedBooks)
    }

    @Test fun derivedIdIsDeterministicAcrossRuns() {
        assertEquals("r4c0f9a5b5c1bb32a17d9bade", derivedId("arch-1", "books", "b1"))
        assertEquals(derivedId("arch-1", "books", "b1"), derivedId("arch-1", "books", "b1"))
        assertNotEquals(derivedId("arch-1", "books", "b1"), derivedId("arch-2", "books", "b1"))
        assertNotEquals(derivedId("arch-1", "books", "b1"), derivedId("arch-1", "annotations", "b1"))

        val local = FakeLocal(mapOf("books" to listOf(book("b1", "OTHER"))))
        val snap = snapshot("books" to listOf(book("b1", "S1")), "annotations" to listOf(annotation("a1", "b1")))
        assertEquals(planRestore(snap, local, none, 1), planRestore(snap, local, none, 1))
    }

    @Test fun restoredFolderIsDisconnectedAndSourcesNeedReconnect() {
        val plan = planRestore(
            snapshot(
                "books" to listOf(book("b1", "S1")),
                "folders" to listOf(folder("f1", "content://tree/docs")),
                "book_sources" to listOf(external("s1", "b1", "com.android.externalstorage.documents", "primary:Docs/a.epub")),
                "folder_memberships" to listOf(membership("f1", "s1")),
            ),
            FakeLocal(), none, now = 4242,
        )

        assertEquals(i(4242), plan.of("folders").single()["disconnected_at"])
        assertEquals(t("content://tree/docs"), plan.of("folders").single()["tree_uri"])
        assertEquals(t("DISCONNECTED"), plan.of("book_sources").single()["availability"])
        assertEquals(membership("f1", "s1"), plan.of("folder_memberships").single())
        // A folder book comes back by choosing its folder again, not by reconnecting a single file.
        assertEquals(0, plan.preview.needReconnect)
        assertEquals(1, plan.preview.folderBooksToReconnect)
    }

    @Test fun existingFolderTreeMapsToLocalFolderAndKeepsItsConnection() {
        val localFolder = folder("LOCALF", "content://tree/docs").plus("disconnected_at" to CellValue.Null)
        val plan = planRestore(
            snapshot(
                "books" to listOf(book("b1", "S1")),
                "folders" to listOf(folder("f1", "content://tree/docs")),
                "book_sources" to listOf(external("s1", "b1", "auth", "doc1")),
                "folder_memberships" to listOf(membership("f1", "s1")),
            ),
            FakeLocal(mapOf("folders" to listOf(localFolder))), none, now = 7,
        )

        assertTrue(plan.of("folders").isEmpty())
        assertEquals(membership("LOCALF", "s1"), plan.of("folder_memberships").single())
    }

    @Test fun takenExternalSourceDropsItsMemberships() {
        val local = FakeLocal(
            mapOf(
                "books" to listOf(book("LB", "S1")),
                "book_sources" to listOf(external("LS", "LB", "auth", "doc1")),
            ),
        )
        val plan = planRestore(
            snapshot(
                "books" to listOf(book("b1", "S1")),
                "folders" to listOf(folder("f1", "content://tree/docs")),
                "book_sources" to listOf(external("s1", "b1", "auth", "doc1"), external("s2", "b1", "auth", "doc2")),
                "folder_memberships" to listOf(membership("f1", "s1"), membership("f1", "s2")),
            ),
            local, none, now = 7,
        )

        assertEquals(listOf("s2"), plan.of("book_sources").map { (it["id"] as CellValue.Text).v })
        assertEquals(listOf(membership("f1", "s2")), plan.of("folder_memberships"))
    }

    @Test fun missingOwnedFileInsertsNoOwnedSourceAndLeavesBookPathNull() {
        val plan = planRestore(
            snapshot(
                "books" to listOf(book("b1", "S1", filePath = "/old/b1.epub", coverPath = "/old/b1.webp")),
                "book_sources" to listOf(owned("s1", "b1", "/old/b1.epub")),
            ),
            FakeLocal(), none, now = 1,
        )

        val b = plan.of("books").single()
        assertEquals(CellValue.Null, b["file_path"])
        assertEquals(CellValue.Null, b["cover_path"])
        assertTrue(plan.of("book_sources").isEmpty())
        assertTrue(plan.files.isEmpty())
        assertEquals(1, plan.preview.needReconnect)
        assertEquals(0, plan.preview.keptLocal)
        assertEquals(0, plan.preview.renamed)
    }

    @Test fun ownedSourceWhoseLocalRowChangedIsNotDuplicatedOnRepeat() {
        val localSource = owned("s1", "b1", "/data/books/b1.epub")
        val local = FakeLocal(
            mapOf(
                "books" to listOf(book("b1", "S1", filePath = "/data/books/b1.epub")),
                "book_sources" to listOf(localSource),
            ),
        )
        val plan = planRestore(
            snapshot(
                "books" to listOf(book("b1", "S1", filePath = "/old/b1.epub")),
                "book_sources" to listOf(owned("s1", "b1", "/old/b1.epub").plus("availability" to t("MISSING"))),
            ),
            local, IncludedFiles(setOf("b1"), setOf("b1")), now = 1,
        )

        assertTrue(plan.inserts.isEmpty())
        assertTrue(plan.files.isEmpty())
        assertEquals(RestorePreview(0, 1, 0, 0, 0, 0, 0, 0, emptyList(), 0, 0), plan.preview)
    }

    @Test fun reusedBookThatHasItsFileGetsNoOwnedSourceOrPlannedFile() {
        val local = FakeLocal(mapOf("books" to listOf(book("b1", "S1", filePath = "/data/b1.epub"))))
        val plan = planRestore(
            snapshot(
                "books" to listOf(book("b1", "S1")),
                "book_sources" to listOf(owned("s9", "b1", "/old/b1.epub")),
            ),
            local, IncludedFiles(setOf("b1"), setOf("b1")), now = 1,
        )

        assertTrue(plan.inserts.isEmpty())
        assertTrue(plan.files.isEmpty())
        assertTrue(plan.fills.isEmpty())
        assertEquals(0, plan.preview.filesAttached)
    }

    @Test fun reusedBookLeftWithoutFileGetsTheIncludedFileAndItsOwnedSource() {
        // An earlier data-only restore left b1 without its file and without any source.
        val local = FakeLocal(mapOf("books" to listOf(book("b1", "S1"))))
        val plan = planRestore(
            snapshot(
                "books" to listOf(book("b1", "S1", filePath = "/old/b1.epub")),
                "book_sources" to listOf(owned("s1", "b1", "/old/b1.epub").plus("availability" to t("MISSING"))),
                "annotations" to listOf(annotation("a1", "b1")),
            ),
            local, IncludedFiles(setOf("b1"), setOf("b1")), now = 1,
        )

        assertEquals(listOf(PlannedFile(FileKind.BOOK, "b1", "b1")), plan.files)
        assertEquals(listOf("b1"), plan.fills)
        assertTrue(plan.of("books").isEmpty()) // the local row is only filled, never replaced
        val source = plan.of("book_sources").single()
        assertEquals(t("s1"), source["id"])
        assertEquals(t("b1"), source["book_id"])
        assertEquals(CellValue.Null, source["local_path"]) // the coordinator fills it after the move
        assertEquals(t("AVAILABLE"), source["availability"])
        assertEquals(listOf(annotation("a1", "b1")), plan.of("annotations"))
        assertEquals(RestorePreview(0, 1, 1, 0, 0, 0, 0, 0, emptyList(), 1, 0), plan.preview)
    }

    @Test fun reusedCopyUnderDerivedIdIsFilledUnderThatId() {
        val derived = derivedId("arch-1", "books", "b1")
        val local = FakeLocal(mapOf("books" to listOf(book("b1", "OTHER"), book(derived, "S1"))))
        val plan = planRestore(
            snapshot(
                "books" to listOf(book("b1", "S1", filePath = "/old/b1.epub")),
                "book_sources" to listOf(owned("s1", "b1", "/old/b1.epub")),
            ),
            local, IncludedFiles(setOf("b1"), emptySet()), now = 1,
        )

        assertEquals(listOf(PlannedFile(FileKind.BOOK, "b1", derived)), plan.files)
        assertEquals(listOf(derived), plan.fills)
        assertEquals(t(derived), plan.of("book_sources").single()["book_id"])
        assertEquals(1, plan.preview.filesAttached)
    }

    @Test fun filledBookWithoutOwnedSourceInArchiveGetsOne() {
        val local = FakeLocal(mapOf("books" to listOf(book("b1", "S1"))))
        val plan = planRestore(
            snapshot("books" to listOf(book("b1", "S1", filePath = "/old/b1.epub").plus("file_size" to i(42)))),
            local, IncludedFiles(setOf("b1"), emptySet()), now = 1,
        )

        assertEquals(listOf("b1"), plan.fills)
        val source = plan.of("book_sources").single()
        assertEquals(t("owned:b1"), source["id"])
        assertEquals(t("b1"), source["book_id"])
        assertEquals(t("OWNED"), source["kind"])
        assertEquals(CellValue.Null, source["local_path"])
        assertEquals(i(42), source["size"])
        assertEquals(t("S1"), source["verified_sha256"])
        assertEquals(t("AVAILABLE"), source["availability"])
    }

    @Test fun reusedBookWithoutFileButWithSourceOrHiddenIsNotFilled() {
        val local = FakeLocal(
            mapOf(
                "books" to listOf(book("b1", "S1"), book("b2", "S2").plus("deleted_at" to i(9))),
                "book_sources" to listOf(external("LS", "b1", "auth", "doc1")),
            ),
        )
        val plan = planRestore(
            snapshot(
                "books" to listOf(book("b1", "S1"), book("b2", "S2")),
                "book_sources" to listOf(owned("s1", "b1", "/old/b1.epub"), owned("s2", "b2", "/old/b2.epub")),
            ),
            local, IncludedFiles(setOf("b1", "b2"), emptySet()), now = 1,
        )

        assertTrue(plan.inserts.isEmpty())
        assertTrue(plan.files.isEmpty())
        assertTrue(plan.fills.isEmpty())
        assertEquals(0, plan.preview.filesAttached)
    }

    @Test fun insertedBooksWithoutFileAreSplitIntoImportedAndFolderBooks() {
        val plan = planRestore(
            snapshot(
                "books" to listOf(book("own", "S1"), book("fold", "S2"), book("bare", "S3")),
                "folders" to listOf(folder("f1", "content://tree/docs")),
                "book_sources" to listOf(owned("so", "own", "/old/own.epub"), external("se", "fold", "auth", "doc")),
                "folder_memberships" to listOf(membership("f1", "se")),
            ),
            FakeLocal(), none, now = 1,
        )

        assertEquals(2, plan.preview.needReconnect) // "own" and "bare" (no source at all)
        assertEquals(1, plan.preview.folderBooksToReconnect)
    }

    @Test fun includedFilesProducePlannedMoves() {
        val local = FakeLocal(mapOf("books" to listOf(book("b2", "OTHER"))))
        val plan = planRestore(
            snapshot(
                "books" to listOf(
                    book("b1", "S1", filePath = "/old/b1.epub", coverPath = "/old/b1.webp"),
                    book("b2", "S2", filePath = "/old/b2.epub"),
                    book("b3", "S3", filePath = "/old/b3.epub"),
                ),
                "book_sources" to listOf(owned("s1", "b1", "/old/b1.epub"), owned("s3", "b3", "/old/b3.epub")),
            ),
            local,
            IncludedFiles(bookFileFor = setOf("b1", "b2"), coverFor = setOf("b1")),
            now = 1,
        )

        val b2 = derivedId("arch-1", "books", "b2")
        assertEquals(
            listOf(
                PlannedFile(FileKind.BOOK, "b1", "b1"),
                PlannedFile(FileKind.COVER, "b1", "b1"),
                PlannedFile(FileKind.BOOK, "b2", b2),
            ),
            plan.files,
        )
        // Paths from the old device are never kept; the coordinator fills them after the move.
        assertTrue(plan.of("books").all { it["file_path"] == CellValue.Null && it["cover_path"] == CellValue.Null })
        val sources = plan.of("book_sources").associateBy { (it["id"] as CellValue.Text).v }
        assertEquals(setOf("s1"), sources.keys) // b3 has no file, so no owned source is inserted for it
        assertEquals(CellValue.Null, sources.getValue("s1")["local_path"]) // the coordinator fills it after the move
        assertEquals(t("AVAILABLE"), sources.getValue("s1")["availability"])
        assertEquals(1, plan.preview.needReconnect) // only b3 has no file
    }

    @Test fun takenDerivedIdKeepsLocalAndDropsDescendants() {
        val derived = derivedId("arch-1", "books", "b1")
        val local = FakeLocal(
            mapOf(
                "books" to listOf(book("b1", "OTHER"), book(derived, "ALSO-OTHER")),
            ),
        )
        val plan = planRestore(
            snapshot(
                "books" to listOf(book("b1", "S1"), book("b2", "S2")),
                "reading_progress" to listOf(progress("b1", 0.5), progress("b2", 0.2)),
                "annotations" to listOf(annotation("a1", "b1"), annotation("a2", "b2")),
                "learning_answers" to listOf(answer("ans1", "a1")),
                "vocabulary" to listOf(word("v1", "ans1")),
            ),
            local, none, now = 1,
        )

        assertEquals(listOf("b2"), plan.of("books").map { (it["id"] as CellValue.Text).v })
        assertEquals(listOf(progress("b2", 0.2)), plan.of("reading_progress"))
        assertEquals(listOf(annotation("a2", "b2")), plan.of("annotations"))
        assertTrue(plan.of("learning_answers").isEmpty())
        assertTrue(plan.of("vocabulary").isEmpty())
        assertEquals(1, plan.preview.keptLocal)
        assertEquals(1, plan.preview.newBooks)
        assertEquals(1, plan.preview.notes)
        assertEquals(0, plan.preview.words)
    }

    @Test fun restoringTwiceIsIdempotentWhenTheCopyIsAlreadyThere() {
        val derived = derivedId("arch-1", "books", "b1")
        val local = FakeLocal(
            mapOf(
                "books" to listOf(book("b1", "OTHER"), book(derived, "S1")),
                "annotations" to listOf(annotation("a1", derived)),
            ),
        )
        val plan = planRestore(
            snapshot("books" to listOf(book("b1", "S1")), "annotations" to listOf(annotation("a1", "b1"))),
            local, none, now = 1,
        )

        assertTrue(plan.inserts.isEmpty())
        assertEquals(1, plan.preview.reusedBooks)
        assertEquals(0, plan.preview.keptLocal)
    }
}
