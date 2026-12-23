package dev.kent.windbook.core.data.backup

import dev.kent.windbook.core.model.backup.BackupSnapshot
import dev.kent.windbook.core.model.backup.BackupTables
import dev.kent.windbook.core.model.backup.CellValue
import dev.kent.windbook.core.model.backup.PreferenceEntry
import dev.kent.windbook.core.model.backup.PreferenceType
import dev.kent.windbook.core.model.backup.Row
import dev.kent.windbook.core.model.backup.SNAPSHOT_FORMAT_VERSION
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.util.Base64

/** The snapshot was written by a newer app than this one. */
class UnsupportedSnapshotException(message: String) : Exception(message)

/** The snapshot is not a well-formed WindBook snapshot. */
class InvalidSnapshotException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * Lossless JSON form of a [BackupSnapshot]. A cell is a JSON null (NULL), a plain string (TEXT),
 * or a one-key object: `{"i":"123"}` INTEGER, `{"r":"0.1"}` REAL, `{"b":"<base64>"}` BLOB. Integers and
 * reals travel as strings so 64-bit values and `2.0` versus `2` survive any JSON reader.
 */
object SnapshotJson {
    fun encode(s: BackupSnapshot): String {
        val tables = JSONObject()
        for ((name, rows) in s.tables) {
            val array = JSONArray()
            for (row in rows) {
                val obj = JSONObject()
                for ((column, cell) in row) obj.put(column, encodeCell(cell))
                array.put(obj)
            }
            tables.put(name, array)
        }
        val prefs = JSONArray()
        for (p in s.preferences) {
            prefs.put(JSONObject().put("key", p.key).put("type", p.type.name).put("value", p.value))
        }
        return JSONObject()
            .put("formatVersion", s.formatVersion)
            .put("archiveId", s.archiveId)
            .put("createdAt", s.createdAt)
            .put("appVersion", s.appVersion)
            .put("databaseVersion", s.databaseVersion)
            .put("appLanguageTag", s.appLanguageTag ?: JSONObject.NULL)
            .put("readingTests", s.readingTests ?: JSONObject.NULL)
            .put("tables", tables)
            .put("preferences", prefs)
            .toString()
    }

    fun decode(text: String): BackupSnapshot {
        val root = try {
            JSONObject(text)
        } catch (e: JSONException) {
            throw InvalidSnapshotException("Snapshot is not valid JSON", e)
        }
        try {
            val formatVersion = root.getInt("formatVersion")
            if (formatVersion > SNAPSHOT_FORMAT_VERSION) throw UnsupportedSnapshotException("Snapshot format $formatVersion is newer than $SNAPSHOT_FORMAT_VERSION")
            if (formatVersion < 1) throw InvalidSnapshotException("Snapshot format $formatVersion is not valid")
            val databaseVersion = root.getInt("databaseVersion")
            if (databaseVersion > BackupTables.SUPPORTED_DATABASE_VERSION) {
                throw UnsupportedSnapshotException("Snapshot database version $databaseVersion is newer than ${BackupTables.SUPPORTED_DATABASE_VERSION}")
            }
            if (databaseVersion < 1) throw InvalidSnapshotException("Snapshot database version $databaseVersion is not valid")
            val tablesJson = root.getJSONObject("tables")
            val known = BackupTables.DURABLE.map { it.name }.toSet()
            val tables = LinkedHashMap<String, List<Row>>()
            for (name in tablesJson.keys()) {
                if (name !in known) throw InvalidSnapshotException("Unknown table $name")
                val array = tablesJson.getJSONArray(name)
                tables[name] = (0 until array.length()).map { decodeRow(array.getJSONObject(it)) }
            }
            checkIntegrity(tables)
            return BackupSnapshot(
                formatVersion = formatVersion,
                archiveId = root.getString("archiveId"),
                createdAt = root.getLong("createdAt"),
                appVersion = root.getString("appVersion"),
                databaseVersion = databaseVersion,
                tables = tables,
                preferences = decodePreferences(root.getJSONArray("preferences")),
                appLanguageTag = if (root.isNull("appLanguageTag")) null else root.getString("appLanguageTag"),
                readingTests = if (root.isNull("readingTests")) null else root.getString("readingTests"),
            )
        } catch (e: JSONException) {
            throw InvalidSnapshotException("Snapshot is malformed: ${e.message}", e)
        } catch (e: IllegalArgumentException) {
            throw InvalidSnapshotException("Snapshot is malformed: ${e.message}", e)
        }
    }

    private fun encodeCell(cell: CellValue): Any = when (cell) {
        CellValue.Null -> JSONObject.NULL
        is CellValue.Integer -> JSONObject().put("i", cell.v.toString())
        is CellValue.Real -> JSONObject().put("r", cell.v.toString())
        is CellValue.Text -> cell.v
        is CellValue.Blob -> JSONObject().put("b", Base64.getEncoder().encodeToString(cell.v))
    }

    private fun decodeRow(obj: JSONObject): Row {
        val row = LinkedHashMap<String, CellValue>()
        for (column in obj.keys()) {
            row[column] = when (val raw = obj.get(column)) {
                JSONObject.NULL -> CellValue.Null
                is String -> CellValue.Text(raw)
                is JSONObject -> when {
                    raw.length() != 1 -> throw InvalidSnapshotException("Bad cell in column $column")
                    raw.has("i") -> CellValue.Integer(raw.getString("i").toLong())
                    raw.has("r") -> CellValue.Real(raw.getString("r").toDouble())
                    raw.has("b") -> CellValue.Blob(Base64.getDecoder().decode(raw.getString("b")))
                    else -> throw InvalidSnapshotException("Bad cell in column $column")
                }
                else -> throw InvalidSnapshotException("Bad cell in column $column")
            }
        }
        return row
    }

    private fun decodePreferences(array: JSONArray): List<PreferenceEntry> = (0 until array.length()).map {
        val o = array.getJSONObject(it)
        val type = PreferenceType.entries.firstOrNull { t -> t.name == o.getString("type") }
            ?: throw InvalidSnapshotException("Unknown preference type ${o.getString("type")}")
        val value = o.getString("value")
        when (type) {
            PreferenceType.INT -> value.toInt()
            PreferenceType.LONG -> value.toLong()
            PreferenceType.FLOAT -> value.toFloat()
            PreferenceType.DOUBLE -> value.toDouble()
            PreferenceType.BOOLEAN -> if (value != "true" && value != "false") throw InvalidSnapshotException("Bad boolean preference")
            PreferenceType.STRING_SET -> JSONArray(value).let { a -> (0 until a.length()).forEach { i -> a.getString(i) } }
            PreferenceType.STRING -> Unit
        }
        PreferenceEntry(o.getString("key"), type, value)
    }

    /** Primary keys must be present and unique, and every non-null foreign key must point at a captured parent row. */
    private fun checkIntegrity(tables: Map<String, List<Row>>) {
        val keyValues = HashMap<Pair<String, String>, Set<CellValue>>()
        for (spec in BackupTables.DURABLE) {
            val rows = tables[spec.name].orEmpty()
            val seen = HashSet<List<CellValue>>()
            for (row in rows) {
                val key = spec.primaryKey.map { column ->
                    row[column]?.takeIf { it != CellValue.Null } ?: throw InvalidSnapshotException("${spec.name} row lacks $column")
                }
                if (!seen.add(key)) throw InvalidSnapshotException("${spec.name} has a duplicate primary key")
                for (fk in spec.foreignKeys) if (!row.containsKey(fk.column)) throw InvalidSnapshotException("${spec.name} row lacks ${fk.column}")
            }
            for (fk in spec.foreignKeys) {
                val parent = keyValues.getOrPut(fk.table to fk.parentColumn) {
                    tables[fk.table].orEmpty().mapNotNull { it[fk.parentColumn] }.toSet()
                }
                for (row in rows) {
                    val value = row.getValue(fk.column)
                    if (value != CellValue.Null && value !in parent) {
                        throw InvalidSnapshotException("${spec.name}.${fk.column} points at a missing ${fk.table} row")
                    }
                }
            }
        }
    }
}
