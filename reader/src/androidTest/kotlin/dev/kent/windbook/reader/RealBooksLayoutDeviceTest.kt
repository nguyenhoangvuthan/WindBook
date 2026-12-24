package dev.kent.windbook.reader

import android.graphics.Bitmap
import androidx.fragment.app.testing.launchFragmentInContainer
import androidx.lifecycle.lifecycleScope
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.kent.windbook.core.model.BookFormat
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.readium.r2.navigator.epub.EpubNavigatorFragment

/**
 * Opt-in check on real books, skipped unless the runner argument `wbBooks` names a folder on the device that
 * holds `<n>.epub` and `<n>.href` (the chapter to open, and after a space how far into it, 0 to 1).
 * Reports numbers only, never titles.
 */
@RunWith(AndroidJUnit4::class)
class RealBooksLayoutDeviceTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun realChaptersAreMarkedInTimeAndStayInsideTheColumn() {
        val folder = InstrumentationRegistry.getArguments().getString("wbBooks")
        assumeTrue("no real books given", folder != null)
        val names = File(folder!!, "list").readLines().filter { it.isNotBlank() }
        val problems = names.mapNotNull { name ->
            val report = measure(File(folder, "$name.epub"), File(folder, "$name.href").readText().trim(), name)
            println("WBREAL $name $report")
            InstrumentationRegistry.getInstrumentation().sendStatus(2, android.os.Bundle().apply { putString("wb_$name", report.toString()) })
            name.takeIf { report.optDouble("ms", 0.0) > MAX_MS || report.getInt("spill") > 0 }?.let { "$it $report" }
        }
        assertTrue(problems.joinToString("\n"), problems.isEmpty())
    }

    private fun measure(book: File, href: String, name: String): JSONObject {
        val session = runBlocking { ReaderEngine(ReadiumServices(context)).open(book, BookFormat.EPUB).getOrThrow() }
        val scenario = launchFragmentInContainer<ReaderHostFragment>(
            fragmentArgs = ReaderHostFragment.arguments(NavigationSurface.PUBLICATION),
            themeResId = androidx.appcompat.R.style.Theme_AppCompat_DayNight_NoActionBar,
        )
        try {
            val seen = CountDownLatch(1)
            val start = JSONObject().put("href", href.substringBefore(' ')).put("type", "application/xhtml+xml")
                .put("locations", JSONObject().put("progression", href.substringAfter(' ', "0").toDouble())).toString()
            scenario.onFragment { it.bind(session, start, object : ReaderHostFragment.Callbacks {
                override fun onLocatorChanged(locatorJson: String, progression: Double, chapterTitle: String?) = seen.countDown()
                override fun onCenterTap() = Unit
            }, false) }
            assertTrue("$name never opened", seen.await(30, TimeUnit.SECONDS))
            // Very long chapters are still being drawn for a while; `wbWaitMs` gives screenshots more time.
            Thread.sleep(InstrumentationRegistry.getArguments().getString("wbWaitMs")?.toLong() ?: 1200)
            val result = AtomicReference<String?>()
            val done = CountDownLatch(1)
            scenario.onFragment { fragment -> fragment.lifecycleScope.launch {
                result.set(fragment.childFragmentManager.fragments.filterIsInstance<EpubNavigatorFragment>().single().evaluateJavascript(REPORT))
                done.countDown()
            } }
            assertTrue(done.await(15, TimeUnit.SECONDS))
            InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()?.let { shot ->
                File(context.getExternalFilesDir(null), "$name.png").outputStream().use { shot.compress(Bitmap.CompressFormat.PNG, 90, it) }
            }
            return JSONObject(result.get()!!)
        } finally {
            scenario.close()
            session.close()
        }
    }

    private companion object {
        const val MAX_MS = 150.0

        /** `spill` counts elements wider than one page column. */
        val REPORT = """
            (function(){
              const n=s=>document.querySelectorAll(s).length,m=performance.getEntriesByName('wb-layout')[0];
              const body=getComputedStyle(document.body),wide=document.body.clientWidth-parseFloat(body.paddingLeft)-parseFloat(body.paddingRight);
              const spill=Array.from(document.querySelectorAll('p,div,td,table,h1,h2,h3')).filter(e=>Array.from(e.getClientRects()).some(r=>r.width>wide+1.5));
              return {ms:m?Math.round(m.duration):-1,p:n('p'),center:n('[data-wb-align=center]'),right:n('[data-wb-align=right]'),
                head:n('[data-wb-head]'),tight:n('[data-wb-tight]'),flow:n('[data-wb-flow]'),table:n('table'),wide:n('[data-wb-table]'),spill:spill.length,
                spillTag:spill.length?spill[0].localName:'',
                spillFlow:spill.map(e=>e.getAttribute('data-wb-flow')).slice(0,3).join(' '),
                over:Math.round(Math.max(0,...spill.map(e=>e.getBoundingClientRect().width-wide)))};
            })()
        """.trimIndent()
    }
}
