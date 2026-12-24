package dev.kent.windbook.reader

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.delay

/**
 * The state of a bottom sheet that surely opens. With "Remove animations" on in Android, Material
 * 1.4.0 opens a sheet in a single frame, often before its window has settled. The sheet then rests
 * hidden behind an unseen layer that takes the reader's touches, so it is opened again here.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun rememberOpeningSheetState(confirmValueChange: (SheetValue) -> Boolean = { true }): SheetState {
    val sheet = rememberModalBottomSheetState(confirmValueChange = confirmValueChange)
    LaunchedEffect(sheet) {
        while (!sheet.isVisible) {
            delay(100)
            // An opening still under way already has a target other than hidden.
            if (sheet.hasExpandedState && !sheet.isVisible && sheet.targetValue == SheetValue.Hidden) sheet.show()
        }
    }
    return sheet
}
