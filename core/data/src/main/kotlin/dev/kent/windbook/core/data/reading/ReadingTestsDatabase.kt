package dev.kent.windbook.core.data.reading

import android.content.Context
import androidx.room3.ColumnInfo
import androidx.room3.Dao
import androidx.room3.Database
import androidx.room3.Embedded
import androidx.room3.Entity
import androidx.room3.ForeignKey
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.PrimaryKey
import androidx.room3.Query
import androidx.room3.Relation
import androidx.room3.Room
import androidx.room3.RoomDatabase
import androidx.room3.Transaction
import androidx.room3.Upsert
import androidx.sqlite.SQLiteDriver
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow

/** [payload] is the whole test as JSON, see [ReadingTestJson]. */
@Entity(tableName = "tests")
data class TestEntity(
    @PrimaryKey val id: String,
    val revision: Int,
    val title: String,
    val payload: String,
    @ColumnInfo(name = "imported_at") val importedAt: Long,
)

/** [testPayload] is the test as it was at the start, so later revisions and deletions leave results alone. */
@Entity(tableName = "attempts")
data class AttemptEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "test_id") val testId: String,
    val scope: String,
    @ColumnInfo(name = "test_payload") val testPayload: String,
    @ColumnInfo(name = "started_at") val startedAt: Long,
    @ColumnInfo(name = "submitted_at") val submittedAt: Long?,
    @ColumnInfo(name = "used_millis") val usedMillis: Long,
)

@Entity(
    tableName = "attempt_answers",
    primaryKeys = ["attempt_id", "question_id"],
    foreignKeys = [ForeignKey(entity = AttemptEntity::class, parentColumns = ["id"], childColumns = ["attempt_id"], onDelete = ForeignKey.CASCADE)],
)
data class AnswerEntity(
    @ColumnInfo(name = "attempt_id") val attemptId: String,
    @ColumnInfo(name = "question_id") val questionId: String,
    val value: String,
)

/** A question whose key the reader called wrong. It belongs to one revision: a corrected test starts clean. */
@Entity(tableName = "excluded_questions", primaryKeys = ["test_id", "revision", "question_id"])
data class ExcludedQuestionEntity(
    @ColumnInfo(name = "test_id") val testId: String,
    val revision: Int,
    @ColumnInfo(name = "question_id") val questionId: String,
)

data class AttemptRow(
    @Embedded val attempt: AttemptEntity,
    @Relation(parentColumns = ["id"], entityColumns = ["attempt_id"]) val answers: List<AnswerEntity>,
)

@Dao
interface ReadingTestsDao {
    @Query("SELECT * FROM tests ORDER BY title, id") fun tests(): Flow<List<TestEntity>>
    @Query("SELECT * FROM tests WHERE id = :id") suspend fun test(id: String): TestEntity?
    @Upsert suspend fun upsertTest(test: TestEntity)
    @Query("DELETE FROM tests WHERE id = :id") suspend fun deleteTest(id: String)

    @Transaction @Query("SELECT * FROM attempts ORDER BY started_at DESC, id") fun attempts(): Flow<List<AttemptRow>>
    @Transaction @Query("SELECT * FROM attempts WHERE id = :id") fun attempt(id: String): Flow<AttemptRow?>
    @Query("SELECT * FROM attempts WHERE id = :id") suspend fun findAttempt(id: String): AttemptEntity?
    @Query("SELECT id FROM attempts WHERE test_id = :testId AND scope = :scope AND submitted_at IS NULL LIMIT 1")
    suspend fun unfinished(testId: String, scope: String): String?
    @Insert suspend fun insertAttempt(attempt: AttemptEntity)
    @Query("DELETE FROM attempts WHERE id = :id") suspend fun deleteAttempt(id: String)
    @Query("UPDATE attempts SET submitted_at = :at WHERE id = :id AND submitted_at IS NULL") suspend fun submit(id: String, at: Long)
    @Query("UPDATE attempts SET submitted_at = started_at + :hour WHERE scope = 'full' AND submitted_at IS NULL " +
        "AND (started_at + :hour <= :now OR used_millis >= :hour)")
    suspend fun submitExpired(now: Long, hour: Long)
    @Query("UPDATE attempts SET used_millis = used_millis + :millis WHERE id = :id AND submitted_at IS NULL")
    suspend fun addTime(id: String, millis: Long)

    @Upsert suspend fun upsertAnswer(answer: AnswerEntity)
    @Query("DELETE FROM attempt_answers WHERE attempt_id = :attemptId AND question_id = :questionId")
    suspend fun deleteAnswer(attemptId: String, questionId: String)

    @Query("SELECT * FROM tests ORDER BY id") suspend fun allTests(): List<TestEntity>
    @Query("SELECT * FROM attempts ORDER BY id") suspend fun allAttempts(): List<AttemptEntity>
    @Query("SELECT * FROM attempt_answers ORDER BY attempt_id, question_id") suspend fun allAnswers(): List<AnswerEntity>
    @Query("SELECT * FROM excluded_questions ORDER BY test_id, revision, question_id") suspend fun allExcluded(): List<ExcludedQuestionEntity>
    /** Returns -1 when a test with this id is already here. */
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun addTest(test: TestEntity): Long
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun addAttempt(attempt: AttemptEntity): Long

    @Query("SELECT * FROM excluded_questions") fun excluded(): Flow<List<ExcludedQuestionEntity>>
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun exclude(question: ExcludedQuestionEntity)
    @Query("DELETE FROM excluded_questions WHERE test_id = :testId AND revision = :revision AND question_id = :questionId")
    suspend fun include(testId: String, revision: Int, questionId: String)
}

/** Reading tests live outside windbook.db: another branch already uses the next versions of that file. */
@Database(
    entities = [TestEntity::class, AttemptEntity::class, AnswerEntity::class, ExcludedQuestionEntity::class],
    version = 1,
    exportSchema = true,
)
abstract class ReadingTestsDatabase : RoomDatabase() {
    abstract fun dao(): ReadingTestsDao

    companion object {
        const val FILE_NAME = "reading_tests.db"

        fun create(context: Context): ReadingTestsDatabase =
            open(context, context.getDatabasePath(FILE_NAME).absolutePath, BundledSQLiteDriver())

        /** Tests pass the framework driver. */
        fun open(context: Context, path: String, driver: SQLiteDriver): ReadingTestsDatabase =
            Room.databaseBuilder<ReadingTestsDatabase>(context = context, name = path)
                .setDriver(driver)
                .setQueryCoroutineContext(Dispatchers.IO)
                .build()
    }
}
