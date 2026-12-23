package dev.kent.windbook.reader

import androidx.fragment.app.testing.FragmentScenario
import androidx.fragment.app.testing.launchFragmentInContainer
import androidx.lifecycle.lifecycleScope
import androidx.test.platform.app.InstrumentationRegistry
import dev.kent.windbook.core.model.BookFormat
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.json.JSONTokener
import org.junit.Assert.assertTrue
import org.readium.r2.navigator.epub.EpubNavigatorFragment

/** A synthetic book of several chapter files (`c1.xhtml`, `c2.xhtml`, …) and a table of contents, opened in the real reader. */
class LinkedBook(
    chapters: List<String>,
    contents: List<Pair<String, String>>,
    start: String? = null,
    callbacks: ReaderHostFragment.Callbacks = object : ReaderHostFragment.Callbacks {
        override fun onLocatorChanged(locatorJson: String, progression: Double, chapterTitle: String?) = Unit
        override fun onCenterTap() = Unit
    },
) : AutoCloseable {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    val session = runBlocking { ReaderEngine(ReadiumServices(context)).open(book(chapters, contents), BookFormat.EPUB).getOrThrow() }
    val scenario: FragmentScenario<ReaderHostFragment> = launchFragmentInContainer(
        fragmentArgs = ReaderHostFragment.arguments(NavigationSurface.PUBLICATION),
        themeResId = androidx.appcompat.R.style.Theme_AppCompat_DayNight_NoActionBar,
    )
    private val locator = AtomicReference<String?>()

    init {
        val seen = CountDownLatch(1)
        scenario.onFragment { it.bind(session, start, object : ReaderHostFragment.Callbacks by callbacks {
            override fun onLocatorChanged(locatorJson: String, progression: Double, chapterTitle: String?) {
                locator.set(locatorJson)
                callbacks.onLocatorChanged(locatorJson, progression, chapterTitle)
                seen.countDown()
            }
        }, false) }
        assertTrue("the book never opened", seen.await(30, TimeUnit.SECONDS))
        Thread.sleep(1500)
    }

    fun locator(): String = checkNotNull(locator.get())

    fun <T : Any> run(block: suspend CoroutineScope.(ReaderHostFragment) -> T): T {
        val result = AtomicReference<T>()
        val done = CountDownLatch(1)
        scenario.onFragment { fragment -> fragment.lifecycleScope.launch { result.set(block(fragment)); done.countDown() } }
        assertTrue("the reader did not answer", done.await(20, TimeUnit.SECONDS))
        return result.get()
    }

    /** Runs [script] in the current page; a string result comes back without its JSON quotes. */
    fun eval(script: String): String = run { fragment ->
        val navigator = fragment.childFragmentManager.fragments.filterIsInstance<EpubNavigatorFragment>().single()
        JSONTokener(navigator.evaluateJavascript(script) ?: "null").nextValue().toString()
    }

    /** Waits until [script] evaluates to true. */
    fun awaitTrue(what: String, script: String, timeoutMs: Long = 8000) = await(what, timeoutMs) { eval(script) == "true" }

    fun await(what: String, timeoutMs: Long = 8000, condition: () -> Boolean) {
        val end = System.currentTimeMillis() + timeoutMs
        while (!condition()) {
            assertTrue("timed out: $what", System.currentTimeMillis() < end)
            Thread.sleep(100)
        }
    }

    override fun close() {
        scenario.close()
        session.close()
    }

    private fun book(chapters: List<String>, contents: List<Pair<String, String>>): File {
        val file = File.createTempFile("linked", ".epub", context.cacheDir).apply { deleteOnExit() }
        ZipOutputStream(file.outputStream()).use { zip ->
            val mime = "application/epub+zip".toByteArray()
            zip.putNextEntry(ZipEntry("mimetype").apply {
                method = ZipEntry.STORED; size = mime.size.toLong(); compressedSize = size; crc = CRC32().apply { update(mime) }.value
            })
            zip.write(mime); zip.closeEntry()
            fun text(path: String, content: String) { zip.putNextEntry(ZipEntry(path)); zip.write(content.toByteArray()); zip.closeEntry() }
            val ids = chapters.indices.map { "c${it + 1}" }
            text("META-INF/container.xml", """<?xml version="1.0"?><container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container"><rootfiles><rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/></rootfiles></container>""")
            text("OEBPS/content.opf", """<?xml version="1.0" encoding="UTF-8"?><package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="uid"><metadata xmlns:dc="http://purl.org/dc/elements/1.1/"><dc:identifier id="uid">urn:uuid:${file.name}</dc:identifier><dc:title>Linked</dc:title><dc:language>en</dc:language><meta property="dcterms:modified">2026-01-01T00:00:00Z</meta></metadata><manifest><item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/>${ids.joinToString("") { "<item id=\"$it\" href=\"$it.xhtml\" media-type=\"application/xhtml+xml\"/>" }}</manifest><spine>${ids.joinToString("") { "<itemref idref=\"$it\"/>" }}</spine></package>""")
            text("OEBPS/nav.xhtml", """<?xml version="1.0" encoding="UTF-8"?><html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops"><head><title>Nav</title></head><body><nav epub:type="toc"><ol>${contents.joinToString("") { (title, href) -> "<li><a href=\"$href\">$title</a></li>" }}</ol></nav></body></html>""")
            chapters.forEachIndexed { i, body ->
                text("OEBPS/${ids[i]}.xhtml", """<?xml version="1.0" encoding="UTF-8"?><html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops"><head><title>${ids[i]}</title></head><body>$body</body></html>""")
            }
        }
        return file
    }

    companion object {
        /** [count] ordinary paragraphs with ids `<prefix>1`, `<prefix>2`, … */
        fun prose(prefix: String, count: Int): String = (1..count).joinToString("") {
            "<p id=\"$prefix$it\">Paragraph $prefix $it. ${"The garden was still wet from the night rain and the water ran on. ".repeat(3)}</p>"
        }
    }
}
