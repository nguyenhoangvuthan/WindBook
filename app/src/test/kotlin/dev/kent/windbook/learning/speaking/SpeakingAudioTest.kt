package dev.kent.windbook.learning.speaking

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class SpeakingAudioTest {
    @get:Rule val tmp = TemporaryFolder()
    @Test fun failedReplacementAndInterruptionPreserveCompletedTakes() {
        val files = SpeakingTakes(tmp.newFolder())
        fun take(text: String): File = files.begin().also { it.writeText(text) }
        take("first")
        files.finish(true)
        take("second")
        files.finish(true)
        val failed = take("partial")
        files.finish(false)
        assertFalse(failed.exists())
        assertEquals(listOf("first","second"), files.saved.map { it.readText() })
        take("third")
        files.finish(true)
        assertEquals(listOf("first","third"), files.saved.map { it.readText() })
        files.clear()
        assertTrue(files.saved.isEmpty())
        assertEquals(0, tmp.root.walk().count { it.isFile })
    }
}
