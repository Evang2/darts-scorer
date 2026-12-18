/*
 * The local SQLite database. Version 1 introduces player profiles.
 * Future tables will be added through migrations that retain these rows.
 */
package com.evang2.dartsscorer.data.local

import androidx.room.Database
import androidx.room.RoomDatabase

/** Room generates the implementation and exports the schema for each version. */
@Database(entities = [PlayerEntity::class], version = 1, exportSchema = true)
abstract class DartsDatabase : RoomDatabase() {
    /** @return The profile queries bound to this database instance. */
    abstract fun playerDao(): PlayerDao
}
