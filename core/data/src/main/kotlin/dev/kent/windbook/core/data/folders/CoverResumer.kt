package dev.kent.windbook.core.data.folders

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex

/**
 * Reruns the normal folder scan, one folder at a time, for folders that still need covers (owner decision
 * 2026-11-21, approach A1). Any scan the owner starts takes priority: the resume never starts while a scan is
 * running, and an interrupted automatic run ends the whole resume until the next app open. Each folder is resumed
 * at most once per process, so returning to the app or rotating the screen does not rescan it again.
 */
class CoverResumer(private val folders: FolderRepository, private val scans: FolderScanCoordinator) {
    private val busy = Mutex()
    /** Folders already resumed in this process; a scan that cannot satisfy a folder is not repeated on every start. */
    private val attempted = mutableSetOf<String>()

    suspend fun resume() {
        if (!busy.tryLock()) return
        try {
            for (folderId in folders.foldersNeedingCovers()) {
                if (folderId in attempted) continue
                if (scans.activeRunId() != null) return
                attempted += folderId
                val run = try { scans.start(folderId) }
                    catch (cancelled: CancellationException) { throw cancelled }
                    catch (_: Exception) { continue }
                // The state turns final before the job's cleanup ends; join so the next check sees no active scan.
                scans.join(run)
                if (folders.runState(run) == "INTERRUPTED") return
            }
        } finally { busy.unlock() }
    }
}
