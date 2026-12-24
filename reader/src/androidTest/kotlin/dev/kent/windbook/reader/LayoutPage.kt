package dev.kent.windbook.reader

import android.graphics.Bitmap
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import androidx.core.view.children
import androidx.fragment.app.testing.FragmentScenario
import androidx.fragment.app.testing.launchFragmentInContainer
import androidx.lifecycle.lifecycleScope
import androidx.test.platform.app.InstrumentationRegistry
import dev.kent.windbook.core.model.BookFormat
import dev.kent.windbook.core.model.ReaderTypography
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.json.JSONTokener
import org.junit.Assert.assertTrue
import org.readium.r2.navigator.epub.EpubNavigatorFragment

/** A one-chapter book with its own stylesheet, opened in the real reader and measured from inside the page. */
class LayoutPage(
    css: String,
    body: String,
    typography: ReaderTypography = ReaderTypography(),
    images: Map<String, ByteArray> = emptyMap(),
    head: String = "",
) : AutoCloseable {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val session = runBlocking { ReaderEngine(ReadiumServices(context)).open(book(css, body, images, head), BookFormat.EPUB).getOrThrow() }
    private val scenario: FragmentScenario<ReaderHostFragment> = launchFragmentInContainer(
        fragmentArgs = ReaderHostFragment.arguments(NavigationSurface.PUBLICATION),
        themeResId = androidx.appcompat.R.style.Theme_AppCompat_DayNight_NoActionBar,
    )
    private val locator = AtomicReference<String?>()

    init {
        val seen = CountDownLatch(1)
        scenario.onFragment { it.bind(session, null, object : ReaderHostFragment.Callbacks {
            override fun onLocatorChanged(locatorJson: String, progression: Double, chapterTitle: String?) {
                locator.set(locatorJson)
                seen.countDown()
            }
            override fun onCenterTap() = Unit
        }, false, typography) }
        assertTrue("the chapter never opened", seen.await(30, TimeUnit.SECONDS))
        Thread.sleep(SETTLE_MS)
    }

    /** Runs [script] in the page; a string result comes back without its JSON quotes. */
    fun eval(script: String): String {
        val result = AtomicReference<String?>()
        val done = CountDownLatch(1)
        scenario.onFragment { fragment ->
            fragment.lifecycleScope.launch {
                result.set(fragment.childFragmentManager.fragments.filterIsInstance<EpubNavigatorFragment>().single().evaluateJavascript(script))
                done.countDown()
            }
        }
        assertTrue("the page did not answer", done.await(15, TimeUnit.SECONDS))
        return JSONTokener(result.get() ?: "null").nextValue().toString()
    }

    fun apply(typography: ReaderTypography) {
        scenario.onFragment { it.applyTypography(typography, false) }
        Thread.sleep(500)
    }

    /** Left and top of the visible page on the screen, in pixels, for tests that send real touches. */
    fun origin(): Pair<Int, Int> {
        val at = IntArray(2)
        scenario.onFragment { fragment ->
            fun find(view: View): WebView? = view as? WebView ?: (view as? ViewGroup)?.children?.firstNotNullOfOrNull(::find)
            checkNotNull(find(fragment.requireView())).getLocationOnScreen(at)
        }
        return at[0] to at[1]
    }

    fun recordedLocator(): String = checkNotNull(locator.get())

    override fun close() {
        scenario.close()
        session.close()
    }

    private fun book(css: String, body: String, images: Map<String, ByteArray>, head: String): File {
        val file = File.createTempFile("layout", ".epub", context.cacheDir).apply { deleteOnExit() }
        ZipOutputStream(file.outputStream()).use { zip ->
            val mime = "application/epub+zip".toByteArray()
            zip.putNextEntry(ZipEntry("mimetype").apply {
                method = ZipEntry.STORED; size = mime.size.toLong(); compressedSize = size; crc = CRC32().apply { update(mime) }.value
            })
            zip.write(mime); zip.closeEntry()
            fun put(path: String, content: ByteArray) { zip.putNextEntry(ZipEntry(path)); zip.write(content); zip.closeEntry() }
            fun text(path: String, content: String) = put(path, content.toByteArray())
            text("META-INF/container.xml", """<?xml version="1.0"?><container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container"><rootfiles><rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/></rootfiles></container>""")
            text("OEBPS/content.opf", """<?xml version="1.0" encoding="UTF-8"?><package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="uid"><metadata xmlns:dc="http://purl.org/dc/elements/1.1/"><dc:identifier id="uid">urn:uuid:${file.name}</dc:identifier><dc:title>Layout</dc:title><dc:language>en</dc:language><meta property="dcterms:modified">2026-01-01T00:00:00Z</meta></metadata><manifest><item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/><item id="c1" href="c1.xhtml" media-type="application/xhtml+xml"/><item id="css" href="s.css" media-type="text/css"/></manifest><spine><itemref idref="c1"/></spine></package>""")
            text("OEBPS/nav.xhtml", """<?xml version="1.0" encoding="UTF-8"?><html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops"><head><title>Nav</title></head><body><nav epub:type="toc"><ol><li><a href="c1.xhtml">One</a></li></ol></nav></body></html>""")
            text("OEBPS/s.css", css)
            text("OEBPS/c1.xhtml", """<?xml version="1.0" encoding="UTF-8"?><html xmlns="http://www.w3.org/1999/xhtml"><head><title>One</title><link href="s.css" rel="stylesheet" type="text/css"/>$head</head><body>$body</body></html>""")
            images.forEach { (path, bytes) -> put("OEBPS/$path", bytes) }
        }
        return file
    }

    companion object {
        private const val SETTLE_MS = 1500L

        /** Thirty ordinary paragraphs `#b1`…`#b30` of about 200 characters. */
        val PROSE = (1..30).joinToString("") { "<p id=\"b$it\">Paragraph $it. ${"The garden was still wet from the night rain and the water ran on. ".repeat(3)}</p>" }

        fun png(width: Int = 40, height: Int = 20): ByteArray = ByteArrayOutputStream().also {
            Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it)
        }.toByteArray()
    }
}
