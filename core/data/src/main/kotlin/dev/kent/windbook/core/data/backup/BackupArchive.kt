package dev.kent.windbook.core.data.backup

import dev.kent.windbook.core.model.backup.BackupSnapshot
import dev.kent.windbook.core.model.backup.BackupTables
import dev.kent.windbook.core.model.backup.CellValue
import dev.kent.windbook.core.model.backup.SNAPSHOT_FORMAT_VERSION
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.FilterOutputStream
import java.io.IOException
import java.io.OutputStream
import java.security.MessageDigest
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

data class ArchiveLimits(
    val maxEntries: Int = 20_000,
    val maxSnapshotBytes: Long = 64L shl 20,
    val maxBookBytes: Long = 2L shl 30,
    val maxCoverBytes: Long = 4L shl 20,
)

enum class ArchiveProblem { NOT_A_BACKUP, FUTURE_VERSION, CORRUPT, UNSAFE_ENTRY, TOO_LARGE, NOT_ENOUGH_SPACE, HASH_MISMATCH }

/** A backup file was refused, or an archive would break the configured limits. [reason] says why. */
class InvalidArchiveException(val reason: ArchiveProblem, message: String = reason.name) : IOException(message)

/**
 * A validated archive extracted under [scratch]. [bookFiles] and [coverFiles] map book id to the extracted
 * file; the caller owns [scratch] from here on and must delete it when done.
 */
data class InspectedArchive(
    val snapshot: BackupSnapshot,
    val bookFiles: Map<String, File>,
    val coverFiles: Map<String, File>,
    val scratch: File,
)

/**
 * Writes and validates the backup ZIP: `snapshot.json`, `books/<id>.<ext>`, `covers/<id>.webp`, then
 * `manifest.json` last. The manifest lists every other entry with its size and SHA-256, computed while streaming.
 */
class BackupArchive(private val limits: ArchiveLimits = ArchiveLimits()) {

    /**
     * Streams the archive into [out]. [books] and [covers] map book id to the file to store; a book's extension
     * (epub, pdf or txt) comes from its file name. Throws [IOException] on any stream failure, never swallowing it;
     * throws [InvalidArchiveException] (an [IOException]) when a limit would be exceeded.
     *
     * The caller owns [out]: it is flushed but never closed, so a failure leaves the caller to discard its target.
     */
    fun write(out: OutputStream, snapshot: BackupSnapshot, books: Map<String, File>, covers: Map<String, File>) {
        if (books.size + covers.size + 2 > limits.maxEntries) throw InvalidArchiveException(ArchiveProblem.TOO_LARGE, "Too many entries")
        val snapshotBytes = SnapshotJson.encode(snapshot).toByteArray(Charsets.UTF_8)
        if (snapshotBytes.size > limits.maxSnapshotBytes) throw InvalidArchiveException(ArchiveProblem.TOO_LARGE, "Snapshot is too large")
        val bookEntries = books.entries.map { (id, file) ->
            require(ID.matches(id)) { "Unsafe book id" }
            val ext = file.extension.lowercase()
            require(ext in BOOK_EXTENSIONS) { "Unsupported book extension .$ext" }
            Triple("books/$id.$ext", file, limits.maxBookBytes)
        }
        val coverEntries = covers.entries.map { (id, file) ->
            require(ID.matches(id)) { "Unsafe book id" }
            Triple("covers/$id.webp", file, limits.maxCoverBytes)
        }

        val zip = ZipOutputStream(object : FilterOutputStream(out) {
            override fun write(b: ByteArray, off: Int, len: Int) = out.write(b, off, len)
            override fun close() = out.flush()
        })
        var finished = false
        try {
            val manifestEntries = JSONArray()
            zip.setLevel(Deflater.DEFAULT_COMPRESSION)
            manifestEntries.put(writeBytes(zip, "snapshot.json", snapshotBytes, snapshot.createdAt))
            zip.setLevel(Deflater.NO_COMPRESSION)
            for ((name, file, max) in bookEntries + coverEntries) {
                manifestEntries.put(writeFile(zip, name, file, max, snapshot.createdAt))
            }
            zip.setLevel(Deflater.DEFAULT_COMPRESSION)
            val manifest = JSONObject()
                .put("format", FORMAT)
                .put("formatVersion", SNAPSHOT_FORMAT_VERSION)
                .put("archiveId", snapshot.archiveId)
                .put("createdAt", snapshot.createdAt)
                .put("appVersion", snapshot.appVersion)
                .put("databaseVersion", snapshot.databaseVersion)
                .put("includesBooks", books.isNotEmpty())
                .put("entries", manifestEntries)
            writeBytes(zip, MANIFEST, manifest.toString().toByteArray(Charsets.UTF_8), snapshot.createdAt)
            zip.finish()
            finished = true
        } finally {
            if (finished) {
                zip.close()
            } else {
                // The original failure is already propagating; a broken deflater may throw IllegalStateException here.
                try { zip.close() } catch (_: Exception) { }
            }
        }
    }

    private fun entryDescription(name: String, size: Long, sha: String) =
        JSONObject().put("name", name).put("size", size).put("sha256", sha)

    private fun writeBytes(zip: ZipOutputStream, name: String, bytes: ByteArray, time: Long): JSONObject {
        zip.putNextEntry(ZipEntry(name).apply { this.time = time })
        zip.write(bytes)
        zip.closeEntry()
        return entryDescription(name, bytes.size.toLong(), hex(MessageDigest.getInstance("SHA-256").digest(bytes)))
    }

    private fun writeFile(zip: ZipOutputStream, name: String, file: File, maxBytes: Long, time: Long): JSONObject {
        val digest = MessageDigest.getInstance("SHA-256")
        var total = 0L
        zip.putNextEntry(ZipEntry(name).apply { this.time = time })
        file.inputStream().use { input ->
            val buffer = ByteArray(BUFFER)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                total += read
                if (total > maxBytes) throw InvalidArchiveException(ArchiveProblem.TOO_LARGE, "$name exceeds $maxBytes bytes")
                digest.update(buffer, 0, read)
                zip.write(buffer, 0, read)
            }
        }
        zip.closeEntry()
        return entryDescription(name, total, hex(digest.digest()))
    }

    /**
     * Validates [zip] and extracts its books and covers under [scratch]. [usableBytes] is the free space of the
     * volume holding [scratch]. Version and size checks run on the manifest before any book is extracted. On any
     * failure everything this call created under [scratch] is deleted (the directory itself too when it did not
     * exist before) and an [InvalidArchiveException] is thrown; read or write errors of the file system itself
     * surface as plain [IOException] after the same cleanup.
     */
    fun inspect(zip: File, scratch: File, usableBytes: Long): InspectedArchive {
        val created = ArrayList<File>()
        try {
            return inspectInto(zip, scratch, usableBytes, created)
        } catch (t: Throwable) {
            for (file in created.asReversed()) file.deleteRecursively()
            throw t
        }
    }

    private class Declared(val name: String, val size: Long, val sha256: String)
    private class Manifest(val archiveId: String, val entries: List<Declared>)

    private fun inspectInto(zip: File, scratch: File, usableBytes: Long, created: MutableList<File>): InspectedArchive {
        val zipFile = try {
            ZipFile(zip)
        } catch (e: ZipException) {
            throw InvalidArchiveException(ArchiveProblem.CORRUPT, "Not a readable ZIP: ${e.message}")
        } catch (e: IllegalArgumentException) {
            throw InvalidArchiveException(ArchiveProblem.CORRUPT, "Not a readable ZIP: ${e.message}")
        }
        zipFile.use { z ->
            // Names: every entry once, within the entry limit.
            val names = LinkedHashSet<String>()
            var count = 0
            val all = try { z.entries().asSequence().map { it.name }.toList() } catch (e: ZipException) {
                throw InvalidArchiveException(ArchiveProblem.CORRUPT, "Damaged directory: ${e.message}")
            }
            for (name in all) {
                if (++count > limits.maxEntries) throw InvalidArchiveException(ArchiveProblem.TOO_LARGE, "Too many entries")
                if (!names.add(name)) throw InvalidArchiveException(ArchiveProblem.CORRUPT, "Duplicate entry")
            }
            if (MANIFEST !in names) throw InvalidArchiveException(ArchiveProblem.NOT_A_BACKUP, "No manifest")
            // Format and version come first: a newer archive may add entry kinds this build does not know.
            val manifest = readManifest(z, z.getEntry(MANIFEST))
            for (name in names) if (!isAllowedName(name)) throw InvalidArchiveException(ArchiveProblem.UNSAFE_ENTRY, "Unexpected entry")
            val declared = manifest.entries
            val declaredNames = declared.map { it.name }
            if (declaredNames.toSet().size != declaredNames.size) throw InvalidArchiveException(ArchiveProblem.CORRUPT, "Duplicate manifest entry")
            for (name in declaredNames) if (!isAllowedName(name) || name == MANIFEST) throw InvalidArchiveException(ArchiveProblem.UNSAFE_ENTRY, "Unexpected manifest entry")
            for (name in names) if (name != MANIFEST && name !in declaredNames) throw InvalidArchiveException(ArchiveProblem.UNSAFE_ENTRY, "Entry not in manifest")
            for (name in declaredNames) if (name !in names) throw InvalidArchiveException(ArchiveProblem.CORRUPT, "Manifest entry missing")

            for (d in declared) {
                if (d.size > limitFor(d.name)) throw InvalidArchiveException(ArchiveProblem.TOO_LARGE, "${d.name} is too large")
            }
            val snapshotDeclared = declared.firstOrNull { it.name == SNAPSHOT } ?: throw InvalidArchiveException(ArchiveProblem.CORRUPT, "No snapshot")
            if (declared.sumOf { it.size } + RESERVE_BYTES > usableBytes) throw InvalidArchiveException(ArchiveProblem.NOT_ENOUGH_SPACE, "Not enough free space")

            val snapshotBytes = readBounded(z, snapshotDeclared)
            if (hex(MessageDigest.getInstance("SHA-256").digest(snapshotBytes)) != snapshotDeclared.sha256) {
                throw InvalidArchiveException(ArchiveProblem.HASH_MISMATCH, "Snapshot hash differs")
            }
            val snapshot = try {
                SnapshotJson.decode(snapshotBytes.toString(Charsets.UTF_8))
            } catch (e: UnsupportedSnapshotException) {
                throw InvalidArchiveException(ArchiveProblem.FUTURE_VERSION, e.message ?: "Newer snapshot")
            } catch (e: InvalidSnapshotException) {
                throw InvalidArchiveException(ArchiveProblem.CORRUPT, e.message ?: "Bad snapshot")
            }
            if (snapshot.archiveId != manifest.archiveId) throw InvalidArchiveException(ArchiveProblem.CORRUPT, "Snapshot and manifest disagree")

            val rowShaById = snapshot.tables["books"].orEmpty().associate { row ->
                (row["id"] as? CellValue.Text)?.v.orEmpty() to (row["sha256"] as? CellValue.Text)?.v?.lowercase()
            }
            val ids = declared.filter { it.name != SNAPSHOT }.map { it.name.substringBefore('/') to bookIdOf(it.name) }
            if (ids.toSet().size != ids.size) throw InvalidArchiveException(ArchiveProblem.CORRUPT, "Two files for one book")
            val bookDeclared = declared.filter { it.name.startsWith("books/") }
            for (d in bookDeclared) {
                val id = bookIdOf(d.name)
                if (id !in rowShaById) throw InvalidArchiveException(ArchiveProblem.UNSAFE_ENTRY, "Book file has no book row")
                if (rowShaById[id] != d.sha256) throw InvalidArchiveException(ArchiveProblem.HASH_MISMATCH, "Book hash differs from its row")
            }

            if (!scratch.exists()) {
                if (!scratch.mkdirs() && !scratch.isDirectory) throw IOException("Cannot create scratch directory")
                created += scratch
            }
            val bookFiles = LinkedHashMap<String, File>()
            val coverFiles = LinkedHashMap<String, File>()
            for (d in declared) {
                if (d.name == SNAPSHOT) continue
                val isBook = d.name.startsWith("books/")
                val dir = File(scratch, if (isBook) "books" else "covers")
                if (!dir.exists()) { dir.mkdirs(); created += dir }
                val target = File(dir, d.name.substringAfter('/'))
                check(target.canonicalFile.parentFile == dir.canonicalFile) { "Extraction path escaped scratch" }
                created += target
                extract(z, d, target)
                (if (isBook) bookFiles else coverFiles)[bookIdOf(d.name)] = target
            }
            return InspectedArchive(snapshot, bookFiles, coverFiles, scratch)
        }
    }

    private fun readManifest(z: ZipFile, entry: ZipEntry): Manifest {
        val bytes = readCounted(z, entry, MAX_MANIFEST_BYTES, ArchiveProblem.TOO_LARGE)
        try {
            val root = JSONObject(bytes.toString(Charsets.UTF_8))
            if (root.optString("format") != FORMAT) throw InvalidArchiveException(ArchiveProblem.NOT_A_BACKUP, "Not an Updraft backup")
            val formatVersion = root.getInt("formatVersion")
            val databaseVersion = root.getInt("databaseVersion")
            if (formatVersion > SNAPSHOT_FORMAT_VERSION || databaseVersion > BackupTables.SUPPORTED_DATABASE_VERSION) {
                throw InvalidArchiveException(ArchiveProblem.FUTURE_VERSION, "Backup was made by a newer app")
            }
            if (formatVersion < 1 || databaseVersion < 1) throw InvalidArchiveException(ArchiveProblem.CORRUPT, "Bad version")
            val archiveId = root.getString("archiveId")
            val array = root.getJSONArray("entries")
            val entries = (0 until array.length()).map {
                val o = array.getJSONObject(it)
                val size = o.getLong("size")
                val sha = o.getString("sha256").lowercase()
                if (size < 0 || !SHA256.matches(sha)) throw InvalidArchiveException(ArchiveProblem.CORRUPT, "Bad manifest entry")
                Declared(o.getString("name"), size, sha)
            }
            return Manifest(archiveId, entries)
        } catch (e: JSONException) {
            throw InvalidArchiveException(ArchiveProblem.CORRUPT, "Manifest is malformed: ${e.message}")
        }
    }

    private fun limitFor(name: String): Long = when {
        name == SNAPSHOT -> limits.maxSnapshotBytes
        name.startsWith("books/") -> limits.maxBookBytes
        else -> limits.maxCoverBytes
    }

    private fun bookIdOf(name: String): String = name.substringAfter('/').substringBeforeLast('.')

    private fun isAllowedName(name: String): Boolean =
        name == MANIFEST || name == SNAPSHOT || BOOK_NAME.matches(name) || COVER_NAME.matches(name)

    /** Reads [d] fully into memory; the declared size is a hard ceiling. */
    private fun readBounded(z: ZipFile, d: Declared): ByteArray {
        val bytes = readCounted(z, z.getEntry(d.name), d.size, ArchiveProblem.TOO_LARGE)
        if (bytes.size.toLong() != d.size) throw InvalidArchiveException(ArchiveProblem.CORRUPT, "${d.name} is shorter than declared")
        return bytes
    }

    private fun readCounted(z: ZipFile, entry: ZipEntry, max: Long, overflow: ArchiveProblem): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        try {
            z.getInputStream(entry).use { input ->
                val buffer = ByteArray(BUFFER)
                var total = 0L
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    total += read
                    if (total > max) throw InvalidArchiveException(overflow, "${entry.name} is larger than declared")
                    out.write(buffer, 0, read)
                }
            }
        } catch (e: ZipException) {
            throw InvalidArchiveException(ArchiveProblem.CORRUPT, "Damaged entry: ${e.message}")
        } catch (e: java.io.EOFException) {
            throw InvalidArchiveException(ArchiveProblem.CORRUPT, "Damaged entry: ${e.message}")
        }
        return out.toByteArray()
    }

    /** Copies [d] to [target] with counted reads and SHA-256; the declared size is a hard ceiling. */
    private fun extract(z: ZipFile, d: Declared, target: File) {
        val digest = MessageDigest.getInstance("SHA-256")
        var total = 0L
        val input = try { z.getInputStream(z.getEntry(d.name)) } catch (e: ZipException) {
            throw InvalidArchiveException(ArchiveProblem.CORRUPT, "Damaged entry: ${e.message}")
        }
        input.use { source ->
            target.outputStream().buffered().use { sink ->
                val buffer = ByteArray(BUFFER)
                while (true) {
                    val read = try { source.read(buffer) } catch (e: ZipException) {
                        throw InvalidArchiveException(ArchiveProblem.CORRUPT, "Damaged entry: ${e.message}")
                    } catch (e: java.io.EOFException) {
                        throw InvalidArchiveException(ArchiveProblem.CORRUPT, "Damaged entry: ${e.message}")
                    }
                    if (read < 0) break
                    total += read
                    if (total > d.size) throw InvalidArchiveException(ArchiveProblem.TOO_LARGE, "${d.name} is larger than declared")
                    digest.update(buffer, 0, read)
                    sink.write(buffer, 0, read)
                }
            }
        }
        if (total != d.size) throw InvalidArchiveException(ArchiveProblem.CORRUPT, "${d.name} is shorter than declared")
        if (hex(digest.digest()) != d.sha256) throw InvalidArchiveException(ArchiveProblem.HASH_MISMATCH, "${d.name} hash differs")
    }

    private fun hex(bytes: ByteArray) = bytes.joinToString("") { "%02x".format(it) }

    private companion object {
        const val FORMAT = "updraft-backup"
        const val MANIFEST = "manifest.json"
        const val SNAPSHOT = "snapshot.json"
        const val BUFFER = 64 * 1024
        const val RESERVE_BYTES = 64L shl 20
        const val MAX_MANIFEST_BYTES = 8L shl 20
        val BOOK_EXTENSIONS = setOf("epub", "pdf", "txt")
        val ID = Regex("[A-Za-z0-9_-]+")
        val BOOK_NAME = Regex("books/[A-Za-z0-9_-]+\\.(epub|pdf|txt)")
        val COVER_NAME = Regex("covers/[A-Za-z0-9_-]+\\.webp")
        val SHA256 = Regex("[0-9a-f]{64}")
    }
}
