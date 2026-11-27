package dev.kent.windbook.notes

import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.test.core.app.ApplicationProvider
import dev.kent.windbook.core.data.db.*
import dev.kent.windbook.core.model.*
import dev.kent.windbook.testing.MainDispatcherRule
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.advanceUntilIdle
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class NotesViewModelTest {
    @get:Rule val main=MainDispatcherRule()
    private lateinit var db: WindBookDatabase
    private lateinit var vm: NotesViewModel
    private val anchor=PdfTextAnchor(page=0,width=400f,height=600f,rects=listOf(PdfTextRect(.1f,.2f,.5f,.3f)),quote="Quote")
    @Before fun setup()=runTest {
        db=WindBookDatabase.inMemory(ApplicationProvider.getApplicationContext(),AndroidSQLiteDriver())
        db.libraryDao().insert(BookEntity("b","Book",null,"PDF",null,1,"sha",null,null,"TO_READ",1,null,1,null))
        vm=NotesViewModel(db)
    }
    @After fun close()=db.close()
    @Test fun failedWriteKeepsDraftAndRetrySavesItExactlyOnce()=runTest {
        vm.begin("b","wrong",anchor)
        vm.changeBody("Draft body")
        vm.save(); vm.saving.first { !it }
        assertEquals("Draft body",vm.editor.value!!.body)
        assertTrue(vm.failed.value)
        assertFalse(vm.saving.value)
        vm.cancel()
        vm.begin("b","sha",anchor); vm.changeBody("Draft body")
        vm.save(); vm.save(); vm.saving.first { !it }
        assertNull(vm.editor.value)
        assertEquals(1,db.annotationDao().observe(null).first().size)
    }
    @Test fun cancelAndBlankNotesNeverWrite()=runTest {
        vm.begin("b","sha",anchor); vm.changeBody(" "); vm.save(); vm.saving.first { !it }
        assertNotNull(vm.editor.value)
        vm.cancel()
        assertNull(vm.editor.value)
        assertFalse(db.annotationDao().hasAnnotations("b"))
    }
    @Test fun epubDraftSavesOnceAndRemainsEditable()=runTest {
        db.libraryDao().insert(BookEntity("e","Book",null,"EPUB",null,1,"sha",null,null,"TO_READ",1,null,1,null))
        val a=EpubTextAnchor(href="c.xhtml",locatorJson="""{"href":"c.xhtml","type":"application/xhtml+xml","text":{"highlight":"Quote"}}""",quote="Quote")
        vm.beginEpub("e","sha",a); vm.changeBody("EPUB note")
        vm.save();vm.save();vm.saving.first {!it}
        val saved=dev.kent.windbook.core.data.AnnotationRepository(db).observe("e").first().single()
        assertEquals(a,saved.epubAnchor)
        vm.edit(saved);assertEquals(a,vm.editor.value!!.epubAnchor)
        vm.changeBody("Edited");vm.save();vm.saving.first {!it}
        assertEquals("Edited",dev.kent.windbook.core.data.AnnotationRepository(db).find(saved.id)!!.body)
    }

    @Test fun existingEpubHighlightColorCanChangeWithoutBody()=runTest {
        db.libraryDao().insert(BookEntity("e","Book",null,"EPUB",null,1,"sha",null,null,"TO_READ",1,null,1,null))
        val a=EpubTextAnchor(href="c.xhtml",locatorJson="""{"href":"c.xhtml","type":"application/xhtml+xml","text":{"highlight":"Quote"}}""",quote="Quote")
        val repo=dev.kent.windbook.core.data.AnnotationRepository(db)
        val id=repo.saveEpub("e","sha",a,AnnotationColor.GOLD,null)
        vm.edit(repo.find(id)!!);vm.changeColor(AnnotationColor.BLUE);vm.save();vm.saving.first {!it}
        assertEquals(AnnotationColor.BLUE,repo.find(id)!!.color);assertNull(repo.find(id)!!.body)
    }

    @Test fun exportMarkdownCoversOneBookOrAllWithAuthor()=runTest {
        db.libraryDao().insert(BookEntity("e","Epub Book","Tác giả","EPUB",null,1,"sha",null,null,"TO_READ",1,null,1,null))
        val repo=dev.kent.windbook.core.data.AnnotationRepository(db)
        repo.saveEpub("e","sha",EpubTextAnchor(href="c.xhtml",locatorJson="""{"href":"c.xhtml","type":"application/xhtml+xml","locations":{"totalProgression":0.4},"text":{"highlight":"Epub quote"}}""",quote="Epub quote"),AnnotationColor.GREEN,"Epub body")
        repo.save("b","sha",anchor,AnnotationColor.GOLD,null)
        val zone=java.time.ZoneId.of("UTC")
        val one=vm.exportMarkdown("e",0L,zone)
        assertTrue(one,one.contains("# Epub Book\n\nTác giả\n"))
        assertTrue(one,one.contains("> Epub quote\n\nc.xhtml · 40% · green\n\nEpub body\n"))
        assertFalse(one,one.contains("Quote"))
        val all=vm.exportMarkdown(null,0L,zone)
        assertTrue(all,all.contains("# Book\n") && all.contains("# Epub Book\n") && all.contains("Page 1 · gold"))
    }
}
