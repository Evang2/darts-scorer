/*
 * Android entry point for disk storage. Keep the application context so
 * the database can outlive a rotated activity. Hilt can supply it later.
 */
package com.evang2.dartsscorer.data.local

import android.content.Context
import androidx.room.Room

/** Owns one database connection pool for the application process. */
object DatabaseProvider {
    /** The synchronized accessor below guards creation and access to this reference. */
    private var instance: DartsDatabase? = null

    /**
     * @param context Any Android context. Only the application context is retained.
     * @return The shared file-backed database, created on first use.
     */
    @Synchronized
    fun get(context: Context): DartsDatabase =
        instance ?: Room.databaseBuilder(
            context.applicationContext,
            DartsDatabase::class.java,
            "darts.db"
        ).build().also { instance = it }
}
