package dev.kent.windbook.core.data.db

import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.sqlite.execSQL
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

@RunWith(RobolectricTestRunner::class)
class CoverMissMigrationTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun tenToElevenPreservesRowsAndAddsCoverMisses() = runTest {
        val path = tmp.root.resolve("old.db").path
        val schema = JSONObject(File("schemas/dev.kent.windbook.core.data.db.WindBookDatabase/10.json").readText()).getJSONObject("database")
        AndroidSQLiteDriver().open(path).use { c ->
            val entities = schema.getJSONArray("entities")
            for (i in 0 until entities.length()) {
                val e = entities.getJSONObject(i); val name = e.getString("tableName")
                c.execSQL(e.getString("createSql").replace("\${TABLE_NAME}", name))
                val indices = e.optJSONArray("indices") ?: continue
                for (j in 0 until indices.length()) c.execSQL(indices.getJSONObject(j).getString("createSql").replace("\${TABLE_NAME}", name))
            }
            val setup = schema.getJSONArray("setupQueries")
            for (i in 0 until setup.length()) c.execSQL(setup.getString(i))
            c.execSQL("INSERT INTO books VALUES ('b','Synthetic',NULL,'EPUB',NULL,10,'sha',NULL,NULL,'READING',1,2,3,NULL,NULL)")
            c.execSQL("INSERT INTO book_sources VALUES ('s','b','EXTERNAL',NULL,'content://t/document/s','t','s',10,20,'sha','AVAILABLE',NULL)")
            c.execSQL("INSERT INTO annotations VALUES ('a','b','sha','{}','quote','GOLD',NULL,4,5,'EPUB_TEXT')")
            c.execSQL("INSERT INTO learning_answers VALUES ('ans','a','sha','m',1,'passage-only','{\"x\":1}',7)")
            c.execSQL("PRAGMA user_version=10")
        }
        val db = WindBookDatabase.open(ApplicationProvider.getApplicationContext(), path, AndroidSQLiteDriver())
        try {
            assertEquals("Synthetic", db.libraryDao().findById("b")!!.title)
            assertEquals(20L, db.sourceDao().findDocument("t", "s")!!.mtime)
            assertEquals("{\"x\":1}", db.learningDao().answer("ans")!!.payload)
            val miss = CoverMissEntity("s", 10, 20, 1)
            db.sourceDao().upsertCoverMiss(miss)
            assertEquals(miss, db.sourceDao().coverMiss("s"))
            db.sourceDao().deleteCoverMiss("s")
            assertNull(db.sourceDao().coverMiss("s"))
            db.sourceDao().upsertCoverMiss(miss)
        } finally { db.close() }
        AndroidSQLiteDriver().open(path).use { c ->
            c.execSQL("PRAGMA foreign_keys=ON")
            c.execSQL("DELETE FROM book_sources WHERE id='s'")
            c.prepare("SELECT COUNT(*) FROM cover_misses").use { assertTrue(it.step()); assertEquals(0L, it.getLong(0)) }
        }
    }
}
