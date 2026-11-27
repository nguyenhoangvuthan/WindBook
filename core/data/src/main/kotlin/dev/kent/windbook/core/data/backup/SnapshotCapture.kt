package dev.kent.windbook.core.data.backup

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.room3.PooledConnection
import androidx.room3.Transactor
import androidx.room3.useReaderConnection
import androidx.sqlite.SQLITE_DATA_BLOB
import androidx.sqlite.SQLITE_DATA_FLOAT
import androidx.sqlite.SQLITE_DATA_INTEGER
import androidx.sqlite.SQLITE_DATA_NULL
import androidx.sqlite.SQLITE_DATA_TEXT
import androidx.sqlite.SQLiteStatement
import dev.kent.windbook.core.data.db.WindBookDatabase
import dev.kent.windbook.core.model.backup.BackupSnapshot
import dev.kent.windbook.core.model.backup.BackupTables
import dev.kent.windbook.core.model.backup.CellValue
import dev.kent.windbook.core.model.backup.PreferenceEntry
import dev.kent.windbook.core.model.backup.PreferenceType
import dev.kent.windbook.core.model.backup.Row
import dev.kent.windbook.core.model.backup.SNAPSHOT_FORMAT_VERSION
import kotlinx.coroutines.flow.first
import org.json.JSONArray

/**
 * Reads every durable table and the preference store into one [BackupSnapshot].
 * The tables are read inside a single deferred read transaction on one connection, so
 * the snapshot is internally consistent even while the app keeps writing. It never touches
 * `noBackupFilesDir`, where the Gemini key lives.
 */
class SnapshotCapture(
    private val db: WindBookDatabase,
    private val store: DataStore<Preferences>,
) {
    suspend fun capture(archiveId: String, appVersion: String, languageTag: String?, now: Long): BackupSnapshot {
        val (version, tables) = db.useReaderConnection { connection ->
            connection.withTransaction(Transactor.SQLiteTransactionType.DEFERRED) {
                val version = readUserVersion()
                version to BackupTables.DURABLE.associate { spec -> spec.name to readTable(spec.name) }
            }
        }
        return BackupSnapshot(
            formatVersion = SNAPSHOT_FORMAT_VERSION,
            archiveId = archiveId,
            createdAt = now,
            appVersion = appVersion,
            databaseVersion = version,
            tables = tables,
            preferences = preferences(),
            appLanguageTag = languageTag,
        )
    }

    private suspend fun PooledConnection.readUserVersion(): Int =
        usePrepared("PRAGMA user_version") { s -> if (s.step()) s.getInt(0) else 0 }

    private suspend fun PooledConnection.readTable(name: String): List<Row> =
        usePrepared("SELECT * FROM `$name`") { s ->
            val rows = ArrayList<Row>()
            while (s.step()) rows += s.readRow()
            rows
        }

    private fun SQLiteStatement.readRow(): Row {
        val row = LinkedHashMap<String, CellValue>()
        for (i in 0 until getColumnCount()) {
            row[getColumnName(i)] = when (getColumnType(i)) {
                SQLITE_DATA_NULL -> CellValue.Null
                SQLITE_DATA_INTEGER -> CellValue.Integer(getLong(i))
                SQLITE_DATA_FLOAT -> CellValue.Real(getDouble(i))
                SQLITE_DATA_TEXT -> CellValue.Text(getText(i))
                SQLITE_DATA_BLOB -> CellValue.Blob(getBlob(i))
                else -> error("Unknown SQLite column type for ${getColumnName(i)}")
            }
        }
        return row
    }

    private suspend fun preferences(): List<PreferenceEntry> =
        store.data.first().asMap().map { (key, value) ->
            val (type, text) = when (value) {
                is String -> PreferenceType.STRING to value
                is Int -> PreferenceType.INT to value.toString()
                is Long -> PreferenceType.LONG to value.toString()
                is Boolean -> PreferenceType.BOOLEAN to value.toString()
                is Float -> PreferenceType.FLOAT to value.toString()
                is Double -> PreferenceType.DOUBLE to value.toString()
                is Set<*> -> PreferenceType.STRING_SET to JSONArray(value.map { it as String }.sorted()).toString()
                else -> error("Preference ${key.name} has a type a backup cannot keep: ${value::class}")
            }
            PreferenceEntry(key.name, type, text)
        }.sortedBy { it.key }
}
