package dev.kent.windbook.core.data.backup

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.room3.PooledConnection
import androidx.room3.Transactor
import androidx.room3.useReaderConnection
import dev.kent.windbook.core.data.LibraryPreferences
import dev.kent.windbook.core.data.db.WindBookDatabase
import dev.kent.windbook.core.model.backup.BackupSnapshot
import dev.kent.windbook.core.model.backup.BackupTables
import dev.kent.windbook.core.model.backup.PreferenceEntry
import dev.kent.windbook.core.model.backup.PreferenceType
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

    /** Every preference except the device-local restore ledger, which must never travel to another device. */
    private suspend fun preferences(): List<PreferenceEntry> =
        store.data.first().asMap().filterKeys { it.name != LibraryPreferences.RESTORED_ARCHIVES_KEY }.map { (key, value) ->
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
