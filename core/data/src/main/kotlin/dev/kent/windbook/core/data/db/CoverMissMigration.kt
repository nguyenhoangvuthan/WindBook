package dev.kent.windbook.core.data.db

import androidx.room3.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

/** Additive: remembers folder books whose extraction produced no cover, so app-open resumes skip them. */
object CoverMissMigration : Migration(10, 11) {
    override suspend fun migrate(connection: SQLiteConnection) {
        connection.execSQL("CREATE TABLE IF NOT EXISTS `cover_misses` (`source_id` TEXT NOT NULL, `size` INTEGER, `mtime` INTEGER, `recorded_at` INTEGER NOT NULL, PRIMARY KEY(`source_id`), FOREIGN KEY(`source_id`) REFERENCES `book_sources`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )")
    }
}
