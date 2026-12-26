/* A consistent Room snapshot, independent from file formats and Google Drive. */
package com.evang2.dartsscorer.data.local

import com.evang2.dartsscorer.domain.x01.X01Engine
import java.util.UUID

/**
 * @property players Current identities, even if they have never played.
 * @property games Complete and in-progress matches with their original IDs.
 */
data class Archive(val players: List<PlayerEntity>, val games: List<GameRows>) {
    /** Reject orphaned or contradictory rows before writing any data. */
    fun validate() {
        val ids = players.map { it.id }.toSet()
        require(ids.size == players.size && games.distinctBy { it.header.id }.size == games.size)
        players.forEach { require(it.toPlayer().id.toString() == it.id && it.updatedAtMillis >= 0) }
        games.forEach { it.validate(ids) }
    }
}

/**
 * @property header Original rules, dates and revision.
 * @property roster Profile snapshots at match start.
 * @property legs Ordered legs, including any empty active leg.
 * @property visits Unmodified visit totals and reported attempts.
 * @property darts Known hits only.
 */
data class GameRows(
    val header: MatchEntity, val roster: List<MatchPlayerEntity>, val legs: List<LegEntity>,
    val visits: List<VisitEntity>, val darts: List<DartEntity>
) {
    /** @param ids Profiles carried in the same backup. */
    fun validate(ids: Set<String>) {
        require(roster.all { it.playerId in ids })
        checkedMatch()
    }

    internal fun checkedMatch(): com.evang2.dartsscorer.domain.model.Match {
        require(header.revision >= 0 && UUID.fromString(header.id).toString() == header.id)
        roster.forEachIndexed { i, p -> require(p.matchId == header.id && p.seat == i) }
        legs.forEachIndexed { i, l -> require(l.matchId == header.id && l.position == i && UUID.fromString(l.id).toString() == l.id) }
        val model = header.restore(roster, legs, visits, darts)
        val rows = model.legs.flatMap { leg ->
            leg.turns.mapIndexed { i, turn -> turn.row(leg.id.toString(), i) }
        }
        require(rows == visits)
        val expected = model.legs.flatMap { leg ->
            leg.turns.mapIndexedNotNull { i, turn ->
                val win = turn.visit as? com.evang2.dartsscorer.domain.model.Visit.DoubleOut
                win?.finishingDouble?.let { DartEntity(leg.id.toString(), i, win.dartsThrown, it.number, it.multiplier) }
            }
        }
        require(expected.size == darts.size && expected.toSet() == darts.toSet())
        require(X01Engine(model).standings.matchWinnerId?.toString() == header.winnerId)
        return model
    }
}
