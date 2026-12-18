/*
 * Data-layer entry point for the future player screen. Callers work with
 * domain players and never need to know about Room entities or SQL.
 */
package com.evang2.dartsscorer.data

import com.evang2.dartsscorer.data.local.PlayerDao
import com.evang2.dartsscorer.data.local.toEntity
import com.evang2.dartsscorer.domain.model.Player
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID

/**
 * Stores offline profiles and maps rows back into domain objects.
 *
 * @param dao Profile queries supplied by the app's database.
 */
class PlayerRepository(private val dao: PlayerDao) {
    /** A live list so the UI can respond to inserts and renames without polling. */
    val players: Flow<List<Player>> = dao.observeAll().map { rows ->
        rows.map { it.toPlayer() }
    }

    /**
     * Insert or update a profile. To rename it, use player.copy(name = ...),
     * which retains the original ID and keeps its history associated.
     *
     * @param player Profile to persist.
     */
    suspend fun save(player: Player) {
        dao.save(player.toEntity(System.currentTimeMillis()))
    }

    /**
     * @param id Profile UUID, independent of the display name.
     * @return Matching domain player or null when absent.
     */
    suspend fun find(id: UUID): Player? = dao.find(id.toString())?.toPlayer()
}
