/*
 * The data access object (DAO) contains SQL for profiles. Room checks the
 * statements at build time and emits query results when the table changes.
 */
package com.evang2.dartsscorer.data.local

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/** Reads and writes player rows without blocking the Android UI thread. */
@Dao
interface PlayerDao {
    /**
     * Insert a new ID or edit the existing row in place. This preserves future
     * links from matches to the profile when a player changes their name.
     *
     * @param player New or edited row with the original profile ID.
     */
    @Upsert
    suspend fun save(player: PlayerEntity)

    /**
     * @param id Stable profile UUID written as text.
     * @return The matching profile or null if that ID has never been saved.
     */
    @Query("SELECT * FROM players WHERE id = :id")
    suspend fun find(id: String): PlayerEntity?

    /**
     * @return Current profiles followed by refreshed lists on table changes.
     * The ID breaks ties so players with identical names never swap positions.
     */
    @Query("SELECT * FROM players ORDER BY name COLLATE NOCASE, id")
    fun observeAll(): Flow<List<PlayerEntity>>
}
