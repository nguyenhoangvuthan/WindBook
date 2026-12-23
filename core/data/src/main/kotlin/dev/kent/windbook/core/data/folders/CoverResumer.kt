package dev.kent.windbook.core.data.folders

import dev.kent.windbook.core.data.LibraryPreferences
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex

/**
 * Reruns the normal folder scan, one folder at a time, for folders that still need covers (owner decision
 * 2026-11-21, approach A1). Any scan the owner starts takes priority: the resume never starts while a scan is
 * running, and an interrupted automatic run ends the whole resume until the next app open. Each folder is resumed
 * at most once per process, so returning to the app or rotating the screen does not rescan it again. [renew] runs first
 * and may turn earlier misses into folders that need a resume.
 */
class CoverResumer(
    private val folders: FolderRepository,
    private val scans: FolderScanCoordinator,
    private val renew: suspend () -> Unit = {},
) {
    private val busy = Mutex()
    /** Folders already resumed in this process; a scan that cannot satisfy a folder is not repeated on every start. */
    private val attempted = mutableSetOf<String>()

    suspend fun resume() {
        if (!busy.tryLock()) return
        try {
            renew()
            for (folderId in folders.foldersNeedingCovers()) {
                if (folderId in attempted) continue
                val run = try { scans.startIfIdle(folderId) ?: return }
                    catch (cancelled: CancellationException) { throw cancelled }
                    catch (_: Exception) { attempted += folderId; continue }
                attempted += folderId
                // The state turns final before the job's cleanup ends; join so the next check sees no active scan.
                scans.join(run)
                if (folders.runState(run) == "INTERRUPTED") return
            }
        } finally { busy.unlock() }
    }
}

/**
 * Looks again for every missing cover once after an update brings a better cover reader. Without this a folder book
 * recorded as having no cover stays that way until its file changes or the learner opens it. [fillImported] does the
 * same for imported books, which no scan covers. The version is stored last, so an interrupted renewal is repeated.
 */
suspend fun renewCovers(version: Int, prefs: LibraryPreferences, folders: FolderRepository, fillImported: suspend () -> Unit) {
    if (prefs.coverReaderVersion.first() == version) return
    folders.forgetCoverMisses()
    fillImported()
    prefs.setCoverReaderVersion(version)
}
