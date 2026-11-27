package dev.kent.windbook.core.data.backup

import androidx.room3.PooledConnection
import androidx.sqlite.SQLITE_DATA_BLOB
import androidx.sqlite.SQLITE_DATA_FLOAT
import androidx.sqlite.SQLITE_DATA_INTEGER
import androidx.sqlite.SQLITE_DATA_NULL
import androidx.sqlite.SQLITE_DATA_TEXT
import androidx.sqlite.SQLiteStatement
import dev.kent.windbook.core.model.backup.CellValue
import dev.kent.windbook.core.model.backup.Row

/** Reads every row of [name] with every column, keeping each SQLite value's storage class. */
internal suspend fun PooledConnection.readTable(name: String): List<Row> =
    usePrepared("SELECT * FROM ${quoteIdentifier(name)}") { s ->
        val rows = ArrayList<Row>()
        while (s.step()) rows += s.readRow()
        rows
    }

internal fun SQLiteStatement.readRow(): Row {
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

internal fun SQLiteStatement.bindCell(index: Int, cell: CellValue) = when (cell) {
    CellValue.Null -> bindNull(index)
    is CellValue.Integer -> bindLong(index, cell.v)
    is CellValue.Real -> bindDouble(index, cell.v)
    is CellValue.Text -> bindText(index, cell.v)
    is CellValue.Blob -> bindBlob(index, cell.v)
}

/** An SQL identifier in double quotes; embedded quotes are doubled, so any name stays one identifier. */
internal fun quoteIdentifier(name: String): String = "\"" + name.replace("\"", "\"\"") + "\""

/** One column of a live table, from `PRAGMA table_info`. */
internal data class LiveColumn(val name: String, val notNull: Boolean, val hasDefault: Boolean)

internal suspend fun PooledConnection.liveColumns(table: String): List<LiveColumn> =
    usePrepared("PRAGMA table_info(${quoteIdentifier(table)})") { s ->
        val columns = ArrayList<LiveColumn>()
        while (s.step()) columns += LiveColumn(s.getText(1), s.getLong(3) != 0L, !s.isNull(4))
        columns
    }
