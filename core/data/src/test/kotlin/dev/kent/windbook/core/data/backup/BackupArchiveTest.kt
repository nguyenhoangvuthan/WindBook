package dev.kent.windbook.core.data.backup

import dev.kent.windbook.core.model.backup.BackupSnapshot
import dev.kent.windbook.core.model.backup.BackupTables
import dev.kent.windbook.core.model.backup.CellValue
import dev.kent.windbook.core.model.backup.Row
import dev.kent.windbook.core.model.backup.SNAPSHOT_FORMAT_VERSION
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
class BackupArchiveTest {
    @get:Rule val tmp = TemporaryFolder()

    private val plenty = 10L shl 30

    private fun sha(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun bookRow(id: String, sha: String?): Row =
        mapOf("id" to CellValue.Text(id), "title" to CellValue.Text("Tiếng Việt"), "sha256" to (sha?.let { CellValue.Text(it) } ?: CellValue.Null))

    private fun snapshot(rows: List<Row>, formatVersion: Int = SNAPSHOT_FORMAT_VERSION, databaseVersion: Int = BackupTables.SUPPORTED_DATABASE_VERSION) =
        BackupSnapshot(formatVersion, "archive-1", 1_700_000_000_000L, "0.1.18", databaseVersion, mapOf("books" to rows), emptyList(), "vi")

    private fun file(name: String, bytes: ByteArray): File = File(tmp.root, name).also { it.parentFile.mkdirs(); it.writeBytes(bytes) }

    private fun archiveOf(snapshot: BackupSnapshot, books: Map<String, File> = emptyMap(), covers: Map<String, File> = emptyMap()): File {
        val out = ByteArrayOutputStream()
        BackupArchive().write(out, snapshot, books, covers)
        return File(tmp.root, "backup-${System.nanoTime()}.zip").also { it.writeBytes(out.toByteArray()) }
    }

    private fun scratchDir() = File(tmp.root, "scratch")

    /** Builds a zip by hand: [entries] in order, then a manifest that lists [listed] (default: every entry). */
    private fun crafted(
        entries: List<Pair<String, ByteArray>>,
        listed: List<JSONObject>? = null,
        manifestExtras: Map<String, Any> = emptyMap(),
        manifestEntry: Boolean = true,
    ): File {
        val file = File(tmp.root, "crafted-${System.nanoTime()}.zip")
        ZipOutputStream(file.outputStream()).use { zip ->
            for ((name, bytes) in entries) {
                zip.putNextEntry(ZipEntry(name)); zip.write(bytes); zip.closeEntry()
            }
            if (manifestEntry) {
                val list = JSONArray()
                (listed ?: entries.map { (n, b) -> JSONObject().put("name", n).put("size", b.size.toLong()).put("sha256", sha(b)) }).forEach { list.put(it) }
                val manifest = JSONObject()
                    .put("format", "updraft-backup").put("formatVersion", 1).put("archiveId", "archive-1")
                    .put("createdAt", 1L).put("appVersion", "0.1.18").put("databaseVersion", 11)
                    .put("includesBooks", true).put("entries", list)
                manifestExtras.forEach { (k, v) -> manifest.put(k, v) }
                zip.putNextEntry(ZipEntry("manifest.json")); zip.write(manifest.toString().toByteArray()); zip.closeEntry()
            }
        }
        return file
    }

    private fun snapshotBytes(s: BackupSnapshot) = SnapshotJson.encode(s).toByteArray()

    private fun problemOf(block: () -> Unit): ArchiveProblem =
        assertThrows(InvalidArchiveException::class.java) { block() }.reason

    @Test fun writtenArchiveInspectsBackToTheSameSnapshotAndFiles() {
        val epub = ByteArray(300_000) { (it * 31).toByte() }
        val pdf = "pdf bytes".toByteArray()
        val cover = byteArrayOf(1, 2, 3, 4)
        val snap = snapshot(listOf(bookRow("b1", sha(epub)), bookRow("b-2_x", sha(pdf))))
        val zip = archiveOf(
            snap,
            books = mapOf("b1" to file("src/a.epub", epub), "b-2_x" to file("src/b.pdf", pdf)),
            covers = mapOf("b1" to file("src/c.webp", cover)),
        )
        val inspected = BackupArchive().inspect(zip, scratchDir(), plenty)
        assertEquals(snap, inspected.snapshot)
        assertEquals(setOf("b1", "b-2_x"), inspected.bookFiles.keys)
        assertArrayEquals(epub, inspected.bookFiles.getValue("b1").readBytes())
        assertArrayEquals(pdf, inspected.bookFiles.getValue("b-2_x").readBytes())
        assertEquals("epub", inspected.bookFiles.getValue("b1").extension)
        assertEquals(setOf("b1"), inspected.coverFiles.keys)
        assertArrayEquals(cover, inspected.coverFiles.getValue("b1").readBytes())
        assertEquals(scratchDir(), inspected.scratch)
        assertTrue(inspected.bookFiles.values.all { it.canonicalPath.startsWith(scratchDir().canonicalPath + File.separator) })
    }

    @Test fun writtenArchiveListsSnapshotThenBooksThenCoversThenManifestLast() {
        val epub = byteArrayOf(9)
        val zip = archiveOf(snapshot(listOf(bookRow("b1", sha(epub)))), mapOf("b1" to file("a.epub", epub)), mapOf("b1" to file("c.webp", byteArrayOf(1))))
        val names = java.util.zip.ZipFile(zip).use { z -> z.entries().asSequence().map { it.name }.toList() }
        assertEquals(listOf("snapshot.json", "books/b1.epub", "covers/b1.webp", "manifest.json"), names)
        val manifest = java.util.zip.ZipFile(zip).use { z -> JSONObject(z.getInputStream(z.getEntry("manifest.json")).readBytes().decodeToString()) }
        assertEquals("updraft-backup", manifest.getString("format"))
        assertEquals(1, manifest.getInt("formatVersion"))
        assertEquals(11, manifest.getInt("databaseVersion"))
        assertTrue(manifest.getBoolean("includesBooks"))
        assertEquals(3, manifest.getJSONArray("entries").length())
    }

    @Test fun pathTraversalEntryIsUnsafe() {
        for (name in listOf("../x", "/abs", "books/../../x.epub", "books/..\\x.epub", "books/a/b.epub")) {
            val payload = byteArrayOf(1)
            val zip = crafted(listOf("snapshot.json" to snapshotBytes(snapshot(emptyList())), name to payload))
            assertEquals(name, ArchiveProblem.UNSAFE_ENTRY, problemOf { BackupArchive().inspect(zip, scratchDir(), plenty) })
            assertFalse(File(tmp.root, "x").exists())
        }
    }

    @Test fun badBookIdCharactersAreUnsafe() {
        val zip = crafted(listOf("snapshot.json" to snapshotBytes(snapshot(emptyList())), "books/a b.epub" to byteArrayOf(1)))
        assertEquals(ArchiveProblem.UNSAFE_ENTRY, problemOf { BackupArchive().inspect(zip, scratchDir(), plenty) })
    }

    @Test fun duplicateEntryIsCorrupt() {
        val snap = snapshotBytes(snapshot(emptyList()))
        val a = byteArrayOf(1, 2, 3)
        // Same-length names, then rewrite one name in the raw bytes so the archive really holds two "books/a.epub".
        val zip = crafted(listOf("snapshot.json" to snap, "books/a.epub" to a, "books/b.epub" to a))
        val raw = zip.readBytes()
        val from = "books/b.epub".toByteArray(); val to = "books/a.epub".toByteArray()
        var replaced = 0
        var i = 0
        while (i <= raw.size - from.size) {
            if (from.indices.all { raw[i + it] == from[it] }) { to.copyInto(raw, i); replaced++; i += from.size } else i++
        }
        assertTrue(replaced >= 2)
        zip.writeBytes(raw)
        assertEquals(ArchiveProblem.CORRUPT, problemOf { BackupArchive().inspect(zip, scratchDir(), plenty) })
    }

    @Test fun truncatedZipIsCorrupt() {
        val epub = ByteArray(5000) { it.toByte() }
        val zip = archiveOf(snapshot(listOf(bookRow("b1", sha(epub)))), mapOf("b1" to file("a.epub", epub)))
        val bytes = zip.readBytes()
        val cut = File(tmp.root, "cut.zip").also { it.writeBytes(bytes.copyOf(bytes.size / 2)) }
        assertEquals(ArchiveProblem.CORRUPT, problemOf { BackupArchive().inspect(cut, scratchDir(), plenty) })
        assertFalse(scratchDir().exists())
    }

    @Test fun notAZipAtAllIsCorrupt() {
        val junk = file("junk.zip", ByteArray(100) { 7 })
        assertEquals(ArchiveProblem.CORRUPT, problemOf { BackupArchive().inspect(junk, scratchDir(), plenty) })
    }

    @Test fun zipWithoutManifestIsNotABackup() {
        val zip = crafted(listOf("hello.txt" to byteArrayOf(1)), manifestEntry = false)
        assertEquals(ArchiveProblem.NOT_A_BACKUP, problemOf { BackupArchive().inspect(zip, scratchDir(), plenty) })
    }

    @Test fun manifestWithAnotherFormatIsNotABackup() {
        val zip = crafted(listOf("snapshot.json" to snapshotBytes(snapshot(emptyList()))), manifestExtras = mapOf("format" to "other"))
        assertEquals(ArchiveProblem.NOT_A_BACKUP, problemOf { BackupArchive().inspect(zip, scratchDir(), plenty) })
    }

    @Test fun entryLargerThanDeclaredIsTooLarge() {
        val big = ByteArray(10 shl 20)
        val snap = snapshotBytes(snapshot(listOf(bookRow("a", sha(big.copyOf(10))))))
        val declared = JSONObject().put("name", "books/a.epub").put("size", 10L).put("sha256", sha(big.copyOf(10)))
        val snapEntry = JSONObject().put("name", "snapshot.json").put("size", snap.size.toLong()).put("sha256", sha(snap))
        val zip = crafted(listOf("snapshot.json" to snap, "books/a.epub" to big), listed = listOf(snapEntry, declared))
        assertEquals(ArchiveProblem.TOO_LARGE, problemOf { BackupArchive().inspect(zip, scratchDir(), plenty) })
        assertFalse(scratchDir().exists())
    }

    @Test fun entryBeyondTheConfiguredLimitIsTooLarge() {
        val epub = ByteArray(2000) { 5 }
        val zip = archiveOf(snapshot(listOf(bookRow("b1", sha(epub)))), mapOf("b1" to file("a.epub", epub)))
        val tight = BackupArchive(ArchiveLimits(maxBookBytes = 1000))
        assertEquals(ArchiveProblem.TOO_LARGE, problemOf { tight.inspect(zip, scratchDir(), plenty) })
    }

    @Test fun tooManyEntriesIsTooLarge() {
        val epub = byteArrayOf(1)
        val zip = archiveOf(snapshot(listOf(bookRow("b1", sha(epub)))), mapOf("b1" to file("a.epub", epub)))
        assertEquals(ArchiveProblem.TOO_LARGE, problemOf { BackupArchive(ArchiveLimits(maxEntries = 2)).inspect(zip, scratchDir(), plenty) })
    }

    @Test fun writingBeyondTheLimitIsRefused() {
        val epub = ByteArray(2000)
        val ex = assertThrows(InvalidArchiveException::class.java) {
            BackupArchive(ArchiveLimits(maxBookBytes = 1000)).write(ByteArrayOutputStream(), snapshot(listOf(bookRow("b1", sha(epub)))), mapOf("b1" to file("a.epub", epub)), emptyMap())
        }
        assertEquals(ArchiveProblem.TOO_LARGE, ex.reason)
    }

    @Test fun unknownEntryIsUnsafe() {
        val zip = crafted(listOf("snapshot.json" to snapshotBytes(snapshot(emptyList())), "notes.txt" to byteArrayOf(1)))
        assertEquals(ArchiveProblem.UNSAFE_ENTRY, problemOf { BackupArchive().inspect(zip, scratchDir(), plenty) })
    }

    @Test fun entryMissingFromTheManifestIsUnsafe() {
        val snap = snapshotBytes(snapshot(emptyList()))
        val listed = listOf(JSONObject().put("name", "snapshot.json").put("size", snap.size.toLong()).put("sha256", sha(snap)))
        val zip = crafted(listOf("snapshot.json" to snap, "books/a.epub" to byteArrayOf(1)), listed = listed)
        assertEquals(ArchiveProblem.UNSAFE_ENTRY, problemOf { BackupArchive().inspect(zip, scratchDir(), plenty) })
    }

    @Test fun manifestEntryMissingFromTheZipIsCorrupt() {
        val snap = snapshotBytes(snapshot(emptyList()))
        val listed = listOf(
            JSONObject().put("name", "snapshot.json").put("size", snap.size.toLong()).put("sha256", sha(snap)),
            JSONObject().put("name", "books/a.epub").put("size", 1L).put("sha256", sha(byteArrayOf(1))),
        )
        val zip = crafted(listOf("snapshot.json" to snap), listed = listed)
        assertEquals(ArchiveProblem.CORRUPT, problemOf { BackupArchive().inspect(zip, scratchDir(), plenty) })
    }

    @Test fun entryShorterThanDeclaredIsCorrupt() {
        val snap = snapshotBytes(snapshot(emptyList()))
        val listed = listOf(
            JSONObject().put("name", "snapshot.json").put("size", snap.size.toLong()).put("sha256", sha(snap)),
            JSONObject().put("name", "covers/a.webp").put("size", 50L).put("sha256", sha(byteArrayOf(1))),
        )
        val zip = crafted(listOf("snapshot.json" to snap, "covers/a.webp" to byteArrayOf(1)), listed = listed)
        assertEquals(ArchiveProblem.CORRUPT, problemOf { BackupArchive().inspect(zip, scratchDir(), plenty) })
    }

    @Test fun bookHashMismatchIsRejected() {
        val epub = byteArrayOf(1, 2, 3)
        val snap = snapshotBytes(snapshot(listOf(bookRow("b1", sha(epub)))))
        val listed = listOf(
            JSONObject().put("name", "snapshot.json").put("size", snap.size.toLong()).put("sha256", sha(snap)),
            JSONObject().put("name", "books/b1.epub").put("size", 3L).put("sha256", sha(byteArrayOf(9, 9, 9))),
        )
        val zip = crafted(listOf("snapshot.json" to snap, "books/b1.epub" to epub), listed = listed)
        assertEquals(ArchiveProblem.HASH_MISMATCH, problemOf { BackupArchive().inspect(zip, scratchDir(), plenty) })
        assertFalse(scratchDir().exists())
    }

    @Test fun coverHashMismatchIsRejected() {
        val snap = snapshotBytes(snapshot(emptyList()))
        val listed = listOf(
            JSONObject().put("name", "snapshot.json").put("size", snap.size.toLong()).put("sha256", sha(snap)),
            JSONObject().put("name", "covers/b1.webp").put("size", 1L).put("sha256", sha(byteArrayOf(2))),
        )
        val zip = crafted(listOf("snapshot.json" to snap, "covers/b1.webp" to byteArrayOf(1)), listed = listed)
        assertEquals(ArchiveProblem.HASH_MISMATCH, problemOf { BackupArchive().inspect(zip, scratchDir(), plenty) })
        assertFalse(scratchDir().exists())
    }

    @Test fun snapshotHashMismatchIsRejected() {
        val snap = snapshotBytes(snapshot(emptyList()))
        val listed = listOf(JSONObject().put("name", "snapshot.json").put("size", snap.size.toLong()).put("sha256", sha(byteArrayOf(1))))
        val zip = crafted(listOf("snapshot.json" to snap), listed = listed)
        assertEquals(ArchiveProblem.HASH_MISMATCH, problemOf { BackupArchive().inspect(zip, scratchDir(), plenty) })
    }

    @Test fun bookShaMustMatchItsBookRow() {
        val epub = byteArrayOf(1, 2, 3)
        // The archive is self-consistent (manifest hash == file hash) but the row says another sha.
        val zip = archiveOf(snapshot(listOf(bookRow("b1", sha(byteArrayOf(7))))), mapOf("b1" to file("a.epub", epub)))
        assertEquals(ArchiveProblem.HASH_MISMATCH, problemOf { BackupArchive().inspect(zip, scratchDir(), plenty) })
        assertFalse(scratchDir().exists())
    }

    @Test fun bookRowWithoutShaCannotBeTrusted() {
        val epub = byteArrayOf(1, 2, 3)
        val zip = archiveOf(snapshot(listOf(bookRow("b1", null))), mapOf("b1" to file("a.epub", epub)))
        assertEquals(ArchiveProblem.HASH_MISMATCH, problemOf { BackupArchive().inspect(zip, scratchDir(), plenty) })
    }

    @Test fun bookFileWithoutABookRowIsUnsafe() {
        val epub = byteArrayOf(1, 2, 3)
        val zip = archiveOf(snapshot(listOf(bookRow("other", sha(epub)))), mapOf("b1" to file("a.epub", epub)))
        assertEquals(ArchiveProblem.UNSAFE_ENTRY, problemOf { BackupArchive().inspect(zip, scratchDir(), plenty) })
    }

    @Test fun futureFormatIsRejectedBeforeExtractingBooks() {
        val epub = ByteArray(1000) { 3 }
        val zip = archiveOf(snapshot(listOf(bookRow("b1", sha(epub)))), mapOf("b1" to file("a.epub", epub)))
        val rewritten = rewriteManifest(zip) { it.put("formatVersion", 2) }
        assertEquals(ArchiveProblem.FUTURE_VERSION, problemOf { BackupArchive().inspect(rewritten, scratchDir(), plenty) })
        assertTrue(!scratchDir().exists() || scratchDir().list().isNullOrEmpty())
    }

    @Test fun futureDatabaseVersionIsRejectedBeforeExtractingBooks() {
        val epub = ByteArray(1000) { 3 }
        val zip = archiveOf(snapshot(listOf(bookRow("b1", sha(epub)))), mapOf("b1" to file("a.epub", epub)))
        val rewritten = rewriteManifest(zip) { it.put("databaseVersion", 12) }
        assertEquals(ArchiveProblem.FUTURE_VERSION, problemOf { BackupArchive().inspect(rewritten, scratchDir(), plenty) })
        assertTrue(!scratchDir().exists() || scratchDir().list().isNullOrEmpty())
    }

    @Test fun snapshotFromANewerDatabaseIsAFutureVersion() {
        val snap = snapshotBytes(snapshot(emptyList())).decodeToString().replace("\"databaseVersion\":11", "\"databaseVersion\":99").toByteArray()
        val zip = crafted(listOf("snapshot.json" to snap))
        assertEquals(ArchiveProblem.FUTURE_VERSION, problemOf { BackupArchive().inspect(zip, scratchDir(), plenty) })
    }

    @Test fun malformedSnapshotIsCorrupt() {
        val zip = crafted(listOf("snapshot.json" to "not json".toByteArray()))
        assertEquals(ArchiveProblem.CORRUPT, problemOf { BackupArchive().inspect(zip, scratchDir(), plenty) })
    }

    @Test fun unparsableManifestIsCorrupt() {
        val file = File(tmp.root, "badmanifest.zip")
        ZipOutputStream(file.outputStream()).use { z -> z.putNextEntry(ZipEntry("manifest.json")); z.write("{".toByteArray()); z.closeEntry() }
        assertEquals(ArchiveProblem.CORRUPT, problemOf { BackupArchive().inspect(file, scratchDir(), plenty) })
    }

    @Test fun insufficientSpaceIsReportedBeforeExtracting() {
        val epub = ByteArray(1000) { 3 }
        val zip = archiveOf(snapshot(listOf(bookRow("b1", sha(epub)))), mapOf("b1" to file("a.epub", epub)))
        val sixtyFourMib = 64L shl 20
        assertEquals(ArchiveProblem.NOT_ENOUGH_SPACE, problemOf { BackupArchive().inspect(zip, scratchDir(), sixtyFourMib) })
        assertTrue(!scratchDir().exists() || scratchDir().list().isNullOrEmpty())
        // Exactly the declared total plus the reserve is enough.
        val total = java.util.zip.ZipFile(zip).use { z -> z.entries().asSequence().filter { it.name != "manifest.json" }.sumOf { it.size } }
        BackupArchive().inspect(zip, scratchDir(), total + sixtyFourMib)
    }

    @Test fun failingOutputStreamThrowsAndLeavesNoSuccess() {
        val big = ByteArray(3 shl 20) { (it * 7).toByte() }
        val failing = object : OutputStream() {
            var written = 0L
            override fun write(b: Int) { write(byteArrayOf(b.toByte()), 0, 1) }
            override fun write(b: ByteArray, off: Int, len: Int) {
                if (written + len > (1 shl 20)) throw IOException("disk full")
                written += len
            }
        }
        val ex = assertThrows(IOException::class.java) {
            BackupArchive().write(failing, snapshot(listOf(bookRow("b1", sha(big)))), mapOf("b1" to file("a.epub", big)), emptyMap())
        }
        assertEquals("disk full", ex.message)
    }

    @Test fun writeLeavesTheCallersStreamOpen() {
        var closed = false
        val sink = object : ByteArrayOutputStream() { override fun close() { closed = true; super.close() } }
        BackupArchive().write(sink, snapshot(emptyList()), emptyMap(), emptyMap())
        assertFalse(closed)
        assertTrue(sink.size() > 0)
    }

    /** Two books whose manifest and row hashes agree, but whose stored second file differs: fails during extraction. */
    private fun midExtractionFailure(): File {
        val b1 = ByteArray(2000) { 3 }
        val b2 = ByteArray(2000) { 4 }
        val snap = snapshotBytes(snapshot(listOf(bookRow("b1", sha(b1)), bookRow("b2", sha(b2)))))
        val listed = listOf(
            JSONObject().put("name", "snapshot.json").put("size", snap.size.toLong()).put("sha256", sha(snap)),
            JSONObject().put("name", "books/b1.epub").put("size", 2000L).put("sha256", sha(b1)),
            JSONObject().put("name", "books/b2.epub").put("size", 2000L).put("sha256", sha(b2)),
        )
        return crafted(listOf("snapshot.json" to snap, "books/b1.epub" to b1, "books/b2.epub" to ByteArray(2000) { 5 }), listed = listed)
    }

    @Test fun failureAfterExtractionStartedRemovesScratchThatDidNotExist() {
        val zip = midExtractionFailure()
        assertEquals(ArchiveProblem.HASH_MISMATCH, problemOf { BackupArchive().inspect(zip, scratchDir(), plenty) })
        assertFalse(scratchDir().exists())
    }

    @Test fun failureAfterExtractionStartedKeepsOnlyTheCallersFilesInAnExistingScratch() {
        val zip = midExtractionFailure()
        val existing = scratchDir().also { it.mkdirs() }
        File(existing, "keep.txt").writeText("mine")
        assertEquals(ArchiveProblem.HASH_MISMATCH, problemOf { BackupArchive().inspect(zip, existing, plenty) })
        assertEquals(listOf("keep.txt"), existing.list()!!.toList())
    }

    @Test fun futureArchiveWithNewEntryKindsIsAFutureVersionNotUnsafe() {
        val snap = snapshotBytes(snapshot(emptyList()))
        val zip = crafted(listOf("snapshot.json" to snap, "audio/b1.ogg" to byteArrayOf(1)), manifestExtras = mapOf("formatVersion" to 2))
        assertEquals(ArchiveProblem.FUTURE_VERSION, problemOf { BackupArchive().inspect(zip, scratchDir(), plenty) })
        assertFalse(scratchDir().exists())
    }

    @Test fun foreignZipWithItsOwnManifestIsNotABackupEvenWithOtherEntries() {
        val zip = crafted(listOf("readme.md" to byteArrayOf(1)), manifestExtras = mapOf("format" to "someone-else"))
        assertEquals(ArchiveProblem.NOT_A_BACKUP, problemOf { BackupArchive().inspect(zip, scratchDir(), plenty) })
    }

    @Test fun anyFailureDeletesScratch() {
        val epub = ByteArray(2000) { 3 }
        val ok = file("ok.epub", epub)
        val second = ByteArray(2000) { 4 }
        val snap = snapshotBytes(snapshot(listOf(bookRow("b1", sha(epub)), bookRow("b2", sha(second)))))
        val listed = listOf(
            JSONObject().put("name", "snapshot.json").put("size", snap.size.toLong()).put("sha256", sha(snap)),
            JSONObject().put("name", "books/b1.epub").put("size", 2000L).put("sha256", sha(epub)),
            JSONObject().put("name", "books/b2.epub").put("size", 2000L).put("sha256", sha(byteArrayOf(0))),
        )
        val zip = crafted(listOf("snapshot.json" to snap, "books/b1.epub" to ok.readBytes(), "books/b2.epub" to second), listed = listed)
        // First, scratch does not exist yet: it must not survive.
        assertEquals(ArchiveProblem.HASH_MISMATCH, problemOf { BackupArchive().inspect(zip, scratchDir(), plenty) })
        assertFalse(scratchDir().exists())
        // Second, scratch already exists with the caller's file: only what inspect created disappears.
        val existing = scratchDir().also { it.mkdirs() }
        val keep = File(existing, "keep.txt").also { it.writeText("mine") }
        assertEquals(ArchiveProblem.HASH_MISMATCH, problemOf { BackupArchive().inspect(zip, existing, plenty) })
        assertTrue(keep.exists())
        assertEquals(listOf("keep.txt"), existing.list()!!.toList())
    }

    private fun rewriteManifest(zip: File, edit: (JSONObject) -> Unit): File {
        val out = File(tmp.root, "rewritten-${System.nanoTime()}.zip")
        java.util.zip.ZipFile(zip).use { src ->
            ZipOutputStream(out.outputStream()).use { dst ->
                for (e in src.entries()) {
                    val bytes = src.getInputStream(e).readBytes()
                    val payload = if (e.name == "manifest.json") JSONObject(bytes.decodeToString()).also(edit).toString().toByteArray() else bytes
                    dst.putNextEntry(ZipEntry(e.name)); dst.write(payload); dst.closeEntry()
                }
            }
        }
        return out
    }
}
