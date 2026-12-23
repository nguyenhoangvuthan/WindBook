package dev.kent.windbook.backup

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import dev.kent.windbook.core.model.backup.RestorePreview
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
class BackupSectionTest {
    @get:Rule val compose = createComposeRule()
    private val preview = RestorePreview(2, 1, 3, 4, 5, 6, 7, 8, listOf("Synthetic duplicate"), 9, 10)
    private val reconnectHint = "Open each one and tap Reconnect file, or restore a backup that includes imported books."
    private val folderHint = "Choose the same folder again in Settings → Book folders."

    private fun show(state: BackupUiState, onSaveChosen: (Boolean) -> Unit = {}, onRestore: () -> Unit = {}, onDismiss: () -> Unit = {}) =
        compose.setContent { BackupDialogs(state, onSaveChosen, onRestore, onDismiss) }

    @Test fun previewShowsReconnectAndDuplicateCounts() {
        show(BackupUiState.Preview(preview, alreadyRestored = false))
        compose.onNodeWithText("Imported books without their file: 8").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText(reconnectHint).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Folder books to reconnect: 10").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText(folderHint).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Books here that get their file back: 9").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Synthetic duplicate", substring = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("New books: 2").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Books already here: 1").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Notes: 3").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Bookmarks: 4").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Words: 5").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Renamed to avoid clashes: 6").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Kept as on this phone: 7").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Restore").assertIsDisplayed()
        compose.onNodeWithText("Cancel").assertIsDisplayed()
    }

    @Test fun previewNamesNewReadingTestsAndResults() {
        show(BackupUiState.Preview(preview.copy(readingTests = 3, readingResults = 2), alreadyRestored = false))
        compose.onNodeWithText("New reading tests: 3, results: 2").performScrollTo().assertIsDisplayed()
    }

    @Config(qualifiers = "vi")
    @Test fun previewShowsReconnectAndDuplicateCountsInVietnamese() {
        show(BackupUiState.Preview(preview, alreadyRestored = false))
        compose.onNodeWithText("Sách đã nhập chưa có tệp: 8").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Mở từng cuốn và chạm Kết nối lại tệp, hoặc khôi phục một bản sao lưu có kèm sách đã nhập.")
            .performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Sách trong thư mục cần nối lại: 10").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Chọn lại đúng thư mục đó trong Cài đặt → Thư mục sách.").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Sách đã có được nhận lại tệp: 9").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Synthetic duplicate", substring = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Sách mới: 2").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Khôi phục").assertIsDisplayed()
    }

    @Test fun restoredMessageGivesTheRightActionForImportedAndFolderBooks() {
        show(BackupUiState.Restored(preview))
        compose.onNodeWithText("Backup restored.", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Imported books without their file: 8", substring = true).assertIsDisplayed()
        compose.onNodeWithText(reconnectHint, substring = true).assertIsDisplayed()
        compose.onNodeWithText("Folder books to reconnect: 10", substring = true).assertIsDisplayed()
        compose.onNodeWithText(folderHint, substring = true).assertIsDisplayed()
        compose.onNodeWithText("Books here that get their file back: 9", substring = true).assertIsDisplayed()
        // Adding the books again is not the instruction any more.
        compose.onNodeWithText("adding the original files again", substring = true).assertDoesNotExist()
    }

    @Test fun restoredMessageOmitsHintsThatDoNotApply() {
        show(BackupUiState.Restored(preview.copy(needReconnect = 0, folderBooksToReconnect = 3, filesAttached = 0)))
        compose.onNodeWithText(folderHint, substring = true).assertIsDisplayed()
        compose.onNodeWithText(reconnectHint, substring = true).assertDoesNotExist()
        compose.onNodeWithText("get their file back", substring = true).assertDoesNotExist()
    }

    @Config(qualifiers = "vi")
    @Test fun restoredMessageInVietnamese() {
        show(BackupUiState.Restored(preview))
        compose.onNodeWithText("Chọn lại đúng thư mục đó trong Cài đặt → Thư mục sách.", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Sách đã nhập chưa có tệp: 8", substring = true).assertIsDisplayed()
    }

    @Test fun alreadyRestoredPreviewOffersNoRestoreButton() {
        var dismissed = 0
        show(BackupUiState.Preview(preview, alreadyRestored = true), onDismiss = { dismissed++ })
        compose.onNodeWithText("This backup was already restored on this phone.").assertIsDisplayed()
        compose.onNodeWithText("Restore").assertDoesNotExist()
        compose.onNodeWithText("Close").performClick()
        assertEquals(1, dismissed)
    }

    @Test fun cancelInPreviewDismisses() {
        var dismissed = 0
        show(BackupUiState.Preview(preview, alreadyRestored = false), onDismiss = { dismissed++ })
        compose.onNodeWithText("Cancel").performClick()
        assertEquals(1, dismissed)
    }

    @Test fun restoreButtonCallsBack() {
        var restored = 0
        show(BackupUiState.Preview(preview, alreadyRestored = false), onRestore = { restored++ })
        compose.onNodeWithText("Restore").performClick()
        assertEquals(1, restored)
    }

    @Test fun dataOnlyWarningIsShownWhenBooksAreNotIncluded() {
        var chosen: Boolean? = null
        show(BackupUiState.Options(2_000_000L), onSaveChosen = { chosen = it })
        compose.onNodeWithText("Book files are not included. Keep your original files to restore them.").assertIsDisplayed()
        compose.onNodeWithText("Include imported books", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Choose where to save").performClick()
        assertEquals(false, chosen)
    }

    @Test fun includingBooksHidesTheDataOnlyWarningAndIsPassedOn() {
        var chosen: Boolean? = null
        show(BackupUiState.Options(2_000_000L), onSaveChosen = { chosen = it })
        compose.onNodeWithText("Include imported books", substring = true).performClick()
        compose.onNodeWithText("Book files are not included. Keep your original files to restore them.").assertDoesNotExist()
        compose.onNodeWithText("Choose where to save").performClick()
        assertEquals(true, chosen)
    }

    @Test fun progressStatesShowTheirMessageAndNoButtons() {
        show(BackupUiState.Restoring)
        compose.onNodeWithText("Restoring", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Cancel").assertDoesNotExist()
        compose.onNodeWithText("Close").assertDoesNotExist()
    }

    @Test fun sectionButtonsAreDisabledWhileBusy() {
        compose.setContent { BackupSection(BackupUiState.Restoring, onSave = {}, onRestore = {}) }
        compose.onNodeWithText("Save backup").assertIsNotEnabled()
        compose.onNodeWithText("Restore backup").assertIsNotEnabled()
    }

    @Test fun sectionButtonsWorkWhenIdle() {
        var saves = 0; var restores = 0
        compose.setContent { BackupSection(BackupUiState.Idle, onSave = { saves++ }, onRestore = { restores++ }) }
        compose.onNodeWithText("Save backup").assertIsEnabled().performClick()
        compose.onNodeWithText("Restore backup").performClick()
        assertEquals(1, saves); assertEquals(1, restores)
    }
}
