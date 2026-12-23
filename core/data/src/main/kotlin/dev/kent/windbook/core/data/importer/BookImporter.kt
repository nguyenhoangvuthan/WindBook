package dev.kent.windbook.core.data.importer

import dev.kent.windbook.core.data.db.BookEntity
import dev.kent.windbook.core.data.db.LibraryDao
import dev.kent.windbook.core.data.files.BookFileStore
import dev.kent.windbook.core.data.files.FileTooLargeException
import dev.kent.windbook.core.model.BookFormat
import dev.kent.windbook.core.model.FileSignature
import dev.kent.windbook.core.model.FormatSniffer
import dev.kent.windbook.core.model.MetadataExtractor
import dev.kent.windbook.core.model.ReadingStatus
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class BookImporter(
    private val dao: LibraryDao,
    private val files: BookFileStore,
    private val metadata: MetadataExtractor,
    private val zipGuard: ZipGuard = ZipGuard(),
    private val clock: () -> Long = System::currentTimeMillis,
    private val newId: () -> String = { UUID.randomUUID().toString() },
    private val maxBytes: Long = 500L * 1024 * 1024,
    private val contents: dev.kent.windbook.core.data.PdfContentsRepository? = null,
) {
    suspend fun import(source: ImportSource): ImportResult = withContext(Dispatchers.IO) {
        val copied = try {
            source.open().use { files.copyToTemp(it, maxBytes) }
        } catch (e: FileTooLargeException) {
            return@withContext ImportResult.Failed(ImportError.TOO_LARGE)
        } catch (e: IOException) {
            return@withContext ImportResult.Failed(ioError())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // e.g. SecurityException when a provider revokes access mid-import.
            return@withContext ImportResult.Failed(ImportError.READ_FAILED)
        }

        try {
            val format = when (FormatSniffer.signature(files.readHeader(copied.file))) {
                FileSignature.PDF -> BookFormat.PDF
                FileSignature.ZIP -> {
                    zipGuard.inspectEpub(copied.file)?.let { return@withContext ImportResult.Failed(it) }
                    BookFormat.EPUB
                }
                FileSignature.UNKNOWN -> return@withContext ImportResult.Failed(ImportError.UNSUPPORTED_FORMAT)
            }

            val existing = dao.findBySha(copied.sha256)
            // A live book with neither a file nor a source was restored from a backup without its file: adding the
            // same file again gives it to that book, keeping its notes and progress, instead of reporting a duplicate.
            val attachTo = existing?.takeIf { it.deletedAt == null }
            if (attachTo != null && (attachTo.filePath != null || dao.hasSources(attachTo.id))) {
                return@withContext ImportResult.Duplicate(attachTo.id)
            }

            val id = existing?.id ?: newId()
            val bookFile = files.commit(copied.file, id, format)
            var coverPath: String? = null
            var published = false
            try {
                val meta = metadata.extract(bookFile, format).getOrElse {
                    bookFile.delete()
                    return@withContext ImportResult.Failed(ImportError.UNREADABLE)
                }
                // A restored book keeps the cover it already has.
                if (attachTo?.coverPath == null) coverPath = meta.coverWebp?.let { files.writeCover(id, it).absolutePath }
                val now = clock()
                val entity = BookEntity(
                    id = id,
                    title = meta.title?.takeIf { it.isNotBlank() }?.trim()
                        ?: source.displayName?.substringBeforeLast('.')?.takeIf { it.isNotBlank() }
                        ?: "Untitled",
                    author = meta.author?.takeIf { it.isNotBlank() }?.trim(),
                    format = format.name,
                    filePath = bookFile.absolutePath,
                    fileSize = copied.size,
                    sha256 = copied.sha256,
                    coverPath = coverPath,
                    sourceUri = source.sourceUri,
                    status = ReadingStatus.TO_READ.name,
                    addedAt = now,
                    lastOpenedAt = null,
                    updatedAt = now,
                    deletedAt = null,
                )
                val result = when {
                    attachTo != null ->
                        if (dao.attachOwnedFile(attachTo, bookFile.absolutePath, copied.size, coverPath, now)) ImportResult.Imported(id)
                        else {
                            // The book gained a file or source meanwhile: this copy is a duplicate after all. A parallel
                            // import of the same file may have attached this very path, which then stays.
                            val winner = dao.findIncludingHidden(id)
                            if (winner?.filePath != bookFile.absolutePath) bookFile.delete()
                            if (winner?.coverPath != coverPath) files.delete(coverPath)
                            ImportResult.Duplicate(id)
                        }
                    existing != null -> {
                        // Re-import of a tombstoned book: revive the same row.
                        dao.updateOwned(entity)
                        ImportResult.Imported(id)
                    }
                    else -> insertOrDuplicate(entity, bookFile, coverPath)
                }
                published = result is ImportResult.Imported
                if (published) meta.pdfContents?.let { outline ->
                    try { contents?.save(id,copied.sha256,outline) }
                    catch (e: CancellationException) { throw e }
                    catch (_: Exception) { /* Derived contents can be rebuilt without losing the imported book. */ }
                }
                result
            } catch (e: CancellationException) {
                if (!published) { bookFile.delete(); files.delete(coverPath) }
                throw e
            } catch (e: Exception) {
                // Disk full while writing the cover, database errors…: never leave orphaned files.
                bookFile.delete()
                files.delete(coverPath)
                ImportResult.Failed(if (e is IOException) ioError() else ImportError.UNREADABLE)
            }
        } finally {
            copied.file.delete() // no-op once committed (renamed away)
        }
    }

    /** Reads the cover of every imported book that has none. Changes nothing else, and a bad book does not stop the rest. */
    suspend fun fillMissingCovers() = withContext(Dispatchers.IO) {
        for (book in dao.importedWithoutCover()) try {
            val webp = metadata.extract(File(requireNotNull(book.filePath)), BookFormat.valueOf(book.format)).getOrNull()?.coverWebp ?: continue
            val path = files.writeCover(book.id, webp).absolutePath
            // The book was deleted, or got this very cover file from elsewhere, while it was being read.
            if (dao.fillMissingCover(book.id, path, clock()) == 0 && dao.findIncludingHidden(book.id)?.coverPath != path) files.delete(path)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) { /* Covers are optional. */ }
    }

    /** Canonical lookup and source registration are atomic even with shared revision hashes. */
    private suspend fun insertOrDuplicate(entity: BookEntity, bookFile: File, coverPath: String?): ImportResult {
        val winner = dao.insertOwnedUnlessDuplicate(entity) ?: return ImportResult.Imported(entity.id)
        bookFile.delete()
        files.delete(coverPath)
        return ImportResult.Duplicate(winner)
    }

    private fun ioError(): ImportError =
        if (files.usableBytes() < LOW_SPACE_BYTES) ImportError.NO_SPACE else ImportError.READ_FAILED

    private companion object {
        const val LOW_SPACE_BYTES = 50L * 1024 * 1024
    }
}
