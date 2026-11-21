package dev.kent.windbook.core.data.folders

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex

/**
 * Reruns the normal folder scan, one folder at a time, for folders that still need covers (owner decision
 * 2026-11-21, approach A1). Any scan the owner starts takes priority: the resume never starts while a scan is
 * running, and an interrupted automatic run ends the whole resume until the next app open.
 */
class CoverResumer(private val folders: FolderRepository, private val scans: FolderScanCoordinator) {
    private val busy = Mutex()

    suspend fun resume() {
        if (!busy.tryLock()) return
        try {
            for (folderId in folders.foldersNeedingCovers()) {
                if (scans.activeRunId() != null) return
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
