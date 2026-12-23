package dev.kent.windbook.core.data.backup

import dev.kent.windbook.core.data.reading.ReadingTestJson
import dev.kent.windbook.core.model.reading.Scope
import dev.kent.windbook.testing.TestReading
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
class ReadingBackupTest {
    @get:Rule val tmp = TemporaryFolder()
    private val devices = mutableListOf<Device>()
    private val test = TestReading.test

    private fun device(name: String, scope: CoroutineScope) = Device(File(tmp.root, name), scope).also { devices += it }
    @After fun close() = devices.forEach { it.close() }

    /** One finished full test, one unfinished exercise and one rejected key. */
    private suspend fun fill(device: Device): Pair<String, String> {
        device.reading.import(ReadingTestJson.encodeFile(listOf(test)).byteInputStream())
        val done = device.reading.start(test.id, Scope.Full)!!
        device.reading.answer(done, "h1", "FALSE")
        device.reading.submit(done)
        val open = device.reading.start(test.id, Scope.OnePassage("lamp"))!!
        device.reading.answer(open, "l1", "C")
        device.reading.addTime(open, 90_000)
        device.reading.setExcluded(test, "h2", true)
        return done to open
    }

    /** Rewrites the snapshot of [bytes] and signs the archive again. */
    private fun edited(bytes: ByteArray, version: Int = 2, edit: (JSONObject) -> Unit): ByteArray {
        val entries = ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            generateSequence { zip.nextEntry }.map { it.name to zip.readBytes() }.toList().toMap(LinkedHashMap())
        }
        val snapshot = JSONObject(entries.getValue("snapshot.json").decodeToString()).put("formatVersion", version).also(edit).toString().toByteArray()
        entries["snapshot.json"] = snapshot
        val manifest = JSONObject(entries.remove("manifest.json")!!.decodeToString()).put("formatVersion", version)
        manifest.put("entries", JSONArray(entries.map { (name, content) -> JSONObject().put("name", name).put("size", content.size).put("sha256", sha(content)) }))
        entries["manifest.json"] = manifest.toString().toByteArray()
        return ByteArrayOutputStream().also { out ->
            ZipOutputStream(out).use { zip -> for ((name, content) in entries) { zip.putNextEntry(ZipEntry(name)); zip.write(content); zip.closeEntry() } }
        }.toByteArray()
    }

    @Test fun testsAttemptsAndRejectedKeysMoveToAnotherPhone() = runTest {
        val a = device("a", backgroundScope)
        fill(a)
        val b = device("b", backgroundScope)
        assertTrue(b.repo.restore(b.ready(a.backupBytes(false))) is RestoreResult.Restored)
        assertEquals(listOf(test), b.reading.tests.first())
        assertEquals(a.reading.attempts.first(), b.reading.attempts.first())
        assertEquals(setOf("h2"), b.reading.excluded.first().of(test))
    }

    @Test fun thePreviewCountsWhatIsNewHere() = runTest {
        val a = device("a", backgroundScope)
        fill(a)
        val bytes = a.backupBytes(false)
        val b = device("b", backgroundScope)
        assertEquals(1 to 2, b.ready(bytes).preview.let { it.readingTests to it.readingResults })
        b.reading.import(ReadingTestJson.encodeFile(listOf(test)).byteInputStream())
        assertEquals(0 to 2, b.ready(bytes).preview.let { it.readingTests to it.readingResults })
        assertEquals(0 to 0, a.ready(bytes).preview.let { it.readingTests to it.readingResults })
    }

    @Test fun mergingTwiceChangesNothing() = runTest {
        val a = device("a", backgroundScope)
        fill(a)
        val exported = a.reading.export()
        val b = device("b", backgroundScope)
        b.reading.merge(exported)
        b.reading.merge(exported)
        assertEquals(exported, b.reading.export())
        a.reading.merge(exported)
        assertEquals(exported, a.reading.export())
    }

    @Test fun whatIsOnThisPhoneWins() = runTest {
        val a = device("a", backgroundScope)
        val (_, open) = fill(a)
        val old = a.reading.export()
        a.reading.answer(open, "l1", "A")
        a.reading.answer(open, "l2", "TRUE")
        a.reading.submit(open)
        a.reading.import(ReadingTestJson.encodeFile(listOf(test.copy(revision = 2, title = "Corrected"))).byteInputStream())
        a.reading.merge(old)
        val attempt = a.reading.attempt(open).first()!!
        assertEquals(mapOf("l1" to "A", "l2" to "TRUE"), attempt.answers)
        assertTrue(attempt.submittedAt != null)
        assertEquals("Corrected", a.reading.tests.first().single().title)
    }

    @Test fun anArchiveFromAnOlderVersionStillRestores() = runTest {
        val a = device("a", backgroundScope)
        populate(a)
        val older = edited(a.backupBytes(false), version = 1) { it.remove("readingTests") }
        val b = device("b", backgroundScope)
        fill(b)
        val before = b.reading.export()
        val ready = b.ready(older)
        assertNull(ready.archive.snapshot.readingTests)
        assertTrue(b.repo.restore(ready) is RestoreResult.Restored)
        assertEquals(3, b.counts().getValue("books"))
        assertEquals(before, b.reading.export())
    }

    @Test fun aDamagedSectionIsRefusedBeforeAnythingIsWritten() = runTest {
        val a = device("a", backgroundScope)
        populate(a)
        fill(a)
        val good = a.reading.export()
        val b = device("b", backgroundScope)
        val empty = b.reading.export()
        val damaged = listOf("{", "{}", good.replace("\"full\"", "\"half\""), good.replace("Bad weather", "A ship"))
        for (section in damaged) {
            val bytes = edited(a.backupBytes(false)) { it.put("readingTests", section) }
            assertEquals(section.take(40), InspectResult.Invalid(ArchiveProblem.CORRUPT), b.repo.inspect(bytes.inputStream()))
            assertTrue(runCatching { b.reading.merge(section) }.isFailure)
        }
        assertEquals(empty, b.reading.export())
        assertEquals(0, b.counts().getValue("books"))
    }

    @Test fun manyAttemptsKeepOneCopyOfTheirTest() = runTest {
        val a = device("a", backgroundScope)
        a.reading.import(ReadingTestJson.encodeFile(listOf(test)).byteInputStream())
        val one = a.reading.export().length
        repeat(20) { a.reading.submit(a.reading.start(test.id, Scope.Full)!!) }
        assertTrue(a.reading.export().length < one + 20 * 250)
    }
}
