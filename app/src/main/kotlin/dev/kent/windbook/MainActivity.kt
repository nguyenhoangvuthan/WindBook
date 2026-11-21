package dev.kent.windbook

import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.CompositionLocalProvider
import dagger.hilt.android.AndroidEntryPoint
import dev.kent.windbook.core.data.folders.CoverResumer
import dev.kent.windbook.input.KeyEventDispatcher
import dev.kent.windbook.input.LocalKeyEventDispatcher
import dev.kent.windbook.navigation.WindBookNavHost
import dev.kent.windbook.ui.theme.WindBookTheme
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

@AndroidEntryPoint
class MainActivity : AppCompatActivity() {

    @Inject lateinit var keyEventDispatcher: KeyEventDispatcher
    @Inject lateinit var coverResumer: CoverResumer
    @Inject lateinit var appScope: CoroutineScope

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            WindBookTheme {
                CompositionLocalProvider(LocalKeyEventDispatcher provides keyEventDispatcher) {
                    WindBookNavHost()
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        // Finish covers left missing by an interrupted scan; the app scope outlives this activity.
        appScope.launch {
            try { coverResumer.resume() }
            catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
            catch (_: Exception) { /* Covers are optional; the next app open tries again. */ }
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean =
        keyEventDispatcher.dispatch(event) || super.dispatchKeyEvent(event)
}
