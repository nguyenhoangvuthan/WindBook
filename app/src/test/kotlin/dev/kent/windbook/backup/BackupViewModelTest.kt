package dev.kent.windbook.backup

import android.net.Uri
import dev.kent.windbook.R
import dev.kent.windbook.core.data.backup.ArchiveProblem
import dev.kent.windbook.core.data.backup.BackupResult
import dev.kent.windbook.core.data.backup.InspectResult
import dev.kent.windbook.core.data.backup.InspectedArchive
import dev.kent.windbook.core.data.backup.RestoreResult
import dev.kent.windbook.core.model.backup.BackupSnapshot
import dev.kent.windbook.core.model.backup.RestorePreview
import dev.kent.windbook.settings.AppInfo
import dev.kent.windbook.settings.AppLanguage
import dev.kent.windbook.settings.AppLocaleController
import dev.kent.windbook.testing.MainDispatcherRule
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

private val PREVIEW = RestorePreview(2, 1, 3, 4, 5, 1, 1, 1, listOf("Synthetic title"), 0, 0)

private fun ready(alreadyRestored: Boolean = false) = InspectResult.Ready(
    InspectedArchive(BackupSnapshot(1, "a", 0, "0", 1, emptyMap(), emptyList(), null), emptyMap(), emptyMap(), File("scratch")),
    PREVIEW, alreadyRestored,
)

private class FakeService : BackupService {
    var writeResult: () -> BackupResult = { BackupResult.Saved(10, 2, 1) }
    var inspectResult: InspectResult = ready()
    var restoreResult: RestoreResult = RestoreResult.Restored(PREVIEW, "vi")
    var estimateBytes = 1234L
    val discards = mutableListOf<InspectResult.Ready>()
    var restores = 0
    var restoreGate: kotlinx.coroutines.CompletableDeferred<Unit>? = null
    var lastLanguageTag: String? = "unset"
    var lastVersion: String? = null
    override suspend fun estimate(includeBooks: Boolean) = estimateBytes
    override suspend fun write(out: OutputStream, includeBooks: Boolean, appVersion: String, languageTag: String?): BackupResult {
        lastLanguageTag = languageTag; lastVersion = appVersion
        out.write(1)
        return writeResult()
    }
    override suspend fun inspect(input: InputStream) = inspectResult
    override suspend fun restore(ready: InspectResult.Ready): RestoreResult { restores++; restoreGate?.await(); return restoreResult }
    override fun discard(ready: InspectResult.Ready) { discards += ready }
}

private class FakeDocuments : BackupDocuments {
    val deleted = mutableListOf<Uri>()
    override fun openOutput(uri: Uri): OutputStream? = java.io.ByteArrayOutputStream()
    override fun openInput(uri: Uri): InputStream? = java.io.ByteArrayInputStream(ByteArray(0))
    override fun delete(uri: Uri) { deleted += uri }
}

private class FakeLocales(var language: AppLanguage) : AppLocaleController {
    override fun current() = language
    override fun set(language: AppLanguage) { this.language = language }
}

@RunWith(RobolectricTestRunner::class)
class BackupViewModelTest {
    @get:Rule val main = MainDispatcherRule()
    private val service = FakeService()
    private val documents = FakeDocuments()
    private val uri = Uri.parse("content://docs/backup.zip")

    private fun vm(language: AppLanguage = AppLanguage.SYSTEM, locales: FakeLocales = FakeLocales(language)) =
        BackupViewModel(service, documents, locales, AppInfo("9.9.9"))

    @Test fun failedWriteDeletesTheCreatedDocumentAndShowsError() = runTest {
        service.writeResult = { BackupResult.Failed(java.io.IOException("disk full")) }
        val vm = vm()
        vm.write(uri, includeBooks = false)
        val state = vm.state.first { it !is BackupUiState.Writing }
        assertEquals(BackupUiState.Error(R.string.backup_error_write), state)
        assertEquals(listOf(uri), documents.deleted)
    }

    @Test fun thrownWriteAlsoDeletesTheDocumentAndNeverShowsSaved() = runTest {
        service.writeResult = { throw IllegalStateException("boom") }
        val vm = vm()
        vm.write(uri, includeBooks = true)
        val state = vm.state.first { it !is BackupUiState.Writing }
        assertEquals(BackupUiState.Error(R.string.backup_error_write), state)
        assertEquals(listOf(uri), documents.deleted)
    }

    @Test fun successfulWriteKeepsTheDocumentAndPassesVersionAndLanguage() = runTest {
        val vm = vm(AppLanguage.VIETNAMESE)
        vm.write(uri, includeBooks = true)
        assertEquals(BackupUiState.Saved(10, 2, 1), vm.state.first { it !is BackupUiState.Writing })
        assertTrue(documents.deleted.isEmpty())
        assertEquals("9.9.9", service.lastVersion)
        assertEquals("vi", service.lastLanguageTag)
    }

    @Test fun systemLanguageIsWrittenAsNull() = runTest {
        val vm = vm(AppLanguage.SYSTEM)
        vm.write(uri, includeBooks = false)
        vm.state.first { it !is BackupUiState.Writing }
        assertNull(service.lastLanguageTag)
    }

    @Test fun beginSaveEstimatesThenOffersOptions() = runTest {
        val vm = vm()
        vm.beginSave()
        assertEquals(BackupUiState.Options(1234L), vm.state.first { it !is BackupUiState.Estimating })
    }

    @Test fun cancelInPreviewDiscardsScratchAndWritesNothing() = runTest {
        val ready = ready()
        service.inspectResult = ready
        val vm = vm()
        vm.inspect(uri)
        assertEquals(BackupUiState.Preview(PREVIEW, false), vm.state.first { it !is BackupUiState.Inspecting })
        vm.dismiss()
        assertEquals(listOf(ready), service.discards)
        assertEquals(0, service.restores)
        assertEquals(BackupUiState.Idle, vm.state.value)
        assertTrue(documents.deleted.isEmpty())
    }

    @Test fun alreadyRestoredArchiveShowsThatAndOffersNoRestoreButton() = runTest {
        service.inspectResult = ready(alreadyRestored = true)
        val vm = vm()
        vm.inspect(uri)
        val state = vm.state.first { it !is BackupUiState.Inspecting }
        assertEquals(BackupUiState.Preview(PREVIEW, true), state)
        vm.restore()
        assertEquals(0, service.restores)
        assertTrue(vm.state.value is BackupUiState.Preview)
    }

    @Test fun invalidArchiveShowsItsProblem() = runTest {
        service.inspectResult = InspectResult.Invalid(ArchiveProblem.FUTURE_VERSION)
        val vm = vm()
        vm.inspect(uri)
        assertEquals(BackupUiState.Error(R.string.backup_problem_future_version), vm.state.first { it !is BackupUiState.Inspecting })
    }

    @Test fun restoreShowsRestoringThenRestoredAndNeedsNoDiscard() = runTest {
        val vm = vm()
        vm.inspect(uri); vm.state.first { it is BackupUiState.Preview }
        vm.restore()
        assertEquals(BackupUiState.Restored(PREVIEW), vm.state.first { it !is BackupUiState.Restoring })
        vm.dismiss()
        assertTrue(service.discards.isEmpty())
    }

    @Test fun clearingTheViewModelDuringRestoreNeverDiscardsTheArchiveBeingRestored() = runTest {
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        service.restoreGate = gate
        val vm = vm()
        vm.inspect(uri); vm.state.first { it is BackupUiState.Preview }
        vm.restore()
        vm.state.first { it is BackupUiState.Restoring }

        // The screen goes away while the coordinator is still moving files out of the scratch directory.
        BackupViewModel::class.java.getDeclaredMethod("onCleared").apply { isAccessible = true }.invoke(vm)

        assertTrue(service.discards.isEmpty())
        gate.complete(Unit)
        assertEquals(BackupUiState.Restored(PREVIEW), vm.state.first { it !is BackupUiState.Restoring })
        assertTrue(service.discards.isEmpty())
    }

    @Test fun languageAppliesOnlyWhenCurrentIsSystem() = runTest {
        val system = FakeLocales(AppLanguage.SYSTEM)
        val first = vm(locales = system)
        first.inspect(uri); first.state.first { it is BackupUiState.Preview }
        first.restore(); first.state.first { it is BackupUiState.Restored }
        assertEquals(AppLanguage.VIETNAMESE, system.language)

        val chosen = FakeLocales(AppLanguage.ENGLISH)
        val second = vm(locales = chosen)
        second.inspect(uri); second.state.first { it is BackupUiState.Preview }
        second.restore(); second.state.first { it is BackupUiState.Restored }
        assertEquals(AppLanguage.ENGLISH, chosen.language)
    }

    @Test fun blankLanguageTagChangesNothing() = runTest {
        service.restoreResult = RestoreResult.Restored(PREVIEW, "")
        val locales = FakeLocales(AppLanguage.SYSTEM)
        val vm = vm(locales = locales)
        vm.inspect(uri); vm.state.first { it is BackupUiState.Preview }
        vm.restore(); vm.state.first { it is BackupUiState.Restored }
        assertEquals(AppLanguage.SYSTEM, locales.language)
    }

    @Test fun failedRestoreShowsErrorAndAlreadyRestoredResultShowsItsMessage() = runTest {
        service.restoreResult = RestoreResult.Failed(java.io.IOException("x"))
        val vm = vm()
        vm.inspect(uri); vm.state.first { it is BackupUiState.Preview }
        vm.restore()
        assertEquals(BackupUiState.Error(R.string.backup_error_restore), vm.state.first { it !is BackupUiState.Restoring })
        assertFalse(documents.deleted.isNotEmpty())

        service.restoreResult = RestoreResult.AlreadyRestored
        val other = vm()
        other.inspect(uri); other.state.first { it is BackupUiState.Preview }
        other.restore()
        assertEquals(BackupUiState.Error(R.string.backup_error_already_restored), other.state.first { it !is BackupUiState.Restoring })
    }
}
