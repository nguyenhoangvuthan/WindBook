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

    private fun show(state: BackupUiState, onSaveChosen: (Boolean) -> Unit = {}, onRestore: () -> Unit = {}, onDismiss: () -> Unit = {}) =
        compose.setContent { BackupDialogs(state, onSaveChosen, onRestore, onDismiss) }

    @Test fun previewShowsReconnectAndDuplicateCounts() {
        show(BackupUiState.Preview(preview, alreadyRestored = false))
        compose.onNodeWithText("Books to reconnect (file not included): 8").performScrollTo().assertIsDisplayed()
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

    @Config(qualifiers = "vi")
    @Test fun previewShowsReconnectAndDuplicateCountsInVietnamese() {
        show(BackupUiState.Preview(preview, alreadyRestored = false))
        compose.onNodeWithText("Sách cần nối lại tệp (không có tệp kèm): 8").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Synthetic duplicate", substring = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Sách mới: 2").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Khôi phục").assertIsDisplayed()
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
