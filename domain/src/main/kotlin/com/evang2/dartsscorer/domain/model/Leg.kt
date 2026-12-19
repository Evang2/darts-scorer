/*
 * A leg keeps the ordered history of completed visits. Storing who threw each
 * visit lets us replay the leg later, even if a player changes their name.
 */
package com.evang2.dartsscorer.domain.model

import java.util.UUID

/**
 * One leg of a match. A checkout closes the leg.
 *
 * @property starterId Profile that threw first, needed for break-of-throw statistics.
 * @param turns Completed turns in throwing order. An empty list means a fresh leg.
 * @property setNumber One-based set number. Leg-only matches stay in set 1.
 * @property id Stable identifier to reuse when restoring this leg.
 */
class Leg(
    val starterId: UUID,
    turns: List<Turn> = emptyList(),
    val setNumber: Int = 1,
    val id: UUID = UUID.randomUUID()
) {
    /**
     * Links a visit to its owner without duplicating the profile.
     *
     * @property playerId Profile that submitted this visit.
     * @property missed Optional unsuccessful checkout attempts. Zero means explicitly none.
     * @property visit Result accepted by the scoring engine.
     */
    data class Turn(val playerId: UUID, val visit: Visit, val missed: Int? = null) {
        init {
            require(missed == null || (visit !is Visit.Checkout && missed in 0..3))
        }
    }

    /** Copy the input so later edits to the caller's list cannot rewrite history. */
    val turns: List<Turn> = buildList { addAll(turns) }

    init {
        require(setNumber >= 1) { "Sets start at 1" }
        require(this.turns.isEmpty() || this.turns.first().playerId == starterId) {
            "The starter must take the first turn"
        }
        // A checkout must be the final event, including when restoring saved data.
        require(this.turns.dropLast(1).none { it.visit is Visit.Checkout }) {
            "A leg cannot continue after checkout"
        }
    }

    /** Derived from the history so undoing a checkout also removes the winner. */
    val winnerId: UUID?
        get() = turns.lastOrNull()?.takeIf { it.visit is Visit.Checkout }?.playerId
}
