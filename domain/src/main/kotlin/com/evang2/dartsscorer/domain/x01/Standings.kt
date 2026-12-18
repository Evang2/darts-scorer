/*
 * Derive leg, set and match results from history. Undoing a winning turn
 * therefore removes every award it caused without separate counter updates.
 */
package com.evang2.dartsscorer.domain.x01

import com.evang2.dartsscorer.domain.model.Match
import java.util.UUID

/**
 * Scoreboard for the latest leg. A completed set stays visible until Next leg.
 *
 * @property legs Leg wins by profile in the current set or leg-only match.
 * @property sets Completed set wins by profile.
 * @property setWinnerId Winner of the current set, if it has ended.
 * @property matchWinnerId Winner of the entire match, if it has ended.
 */
class Standings internal constructor(
    val legs: Map<UUID, Int>,
    val sets: Map<UUID, Int>,
    val setWinnerId: UUID?,
    val matchWinnerId: UUID?
)

/**
 * @return Current awards. A two-win margin applies to the match unit (legs or sets).
 */
internal fun Match.standings(): Standings {
    val legs = players.associate { it.id to 0 }.toMutableMap()
    val sets = legs.toMutableMap()
    val perSet = rules.legsPerSetToWin
    var setWinner: UUID? = null
    var setNumber = 1

    for (leg in this.legs) {
        if (leg.setNumber != setNumber) {
            legs.keys.forEach { legs[it] = 0 }
            setNumber = leg.setNumber
            setWinner = null
        }
        val winner = leg.winnerId ?: continue
        legs[winner] = legs.getValue(winner) + 1
        if (perSet != null && legs.getValue(winner) == perSet) {
            sets[winner] = sets.getValue(winner) + 1
            setWinner = winner
        }
    }

    val wins = if (perSet == null) legs else sets
    val winner = wins.keys.firstOrNull { id ->
        val score = wins.getValue(id)
        // Compare with every opponent, including in matches with three or more players.
        score >= rules.winsNeeded && (!rules.winByTwo ||
            wins.all { (other, count) -> other == id || score - count >= 2 })
    }
    return Standings(legs.toMap(), sets.toMap(), setWinner, winner)
}
