/*
 * Version 2 adds match history. Room compares the checked-in version 1 schema
 * with the new one and generates the additive migration, preserving profiles.
 */
package com.evang2.dartsscorer.data.local

import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.RoomDatabase

/** One database so writing a match and its player links can be atomic. */
@Database(
    entities = [
        PlayerEntity::class, MatchEntity::class, MatchPlayerEntity::class,
        LegEntity::class, VisitEntity::class, DartEntity::class
    ],
    version = 2,
    autoMigrations = [AutoMigration(from = 1, to = 2)],
    exportSchema = true
)
abstract class DartsDatabase : RoomDatabase() {
    /** @return The profile queries bound to this database instance. */
    abstract fun playerDao(): PlayerDao

    /** @return Operations that save and restore complete X01 turns. */
    abstract fun matchDao(): MatchDao
}
