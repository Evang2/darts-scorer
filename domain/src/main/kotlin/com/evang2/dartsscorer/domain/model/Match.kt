/*
 * Match configuration and turn order in the domain layer.
 * The X01 engine will decide which totals score, bust or finish the leg.
 */
package com.evang2.dartsscorer.domain.model

import java.util.UUID

/** Opening and finishing use the same two choices, selected independently. */
enum class X01Rule { STRAIGHT, DOUBLE }

/**
 * X01 settings selected before play. Defaults match a best-of-five 501 game.
 *
 * @property startingScore Initial points per player in each leg.
 * @property entry Rule for the first scoring dart.
 * @property finish Rule for the winning dart.
 * @property format Whether the length describes a best-of or a first-to target.
 * @property length Number shown on the setup screen, in legs or sets.
 * @property legsPerSetToWin Null for leg play. Set play uses this many leg wins per set.
 * @property alternateStarts Rotate the first throw through the roster after each leg.
 * @property winByTwo Whether a two-unit lead is required to win the match.
 */
data class X01Rules(
    val startingScore: Int = 501,
    val entry: X01Rule = X01Rule.STRAIGHT,
    val finish: X01Rule = X01Rule.DOUBLE,
    val format: Format = Format.BEST_OF,
    val length: Int = 5,
    val legsPerSetToWin: Int? = null,
    val alternateStarts: Boolean = true,
    val winByTwo: Boolean = false
) {
    /** Preserve the setup label even when both formats give the same target. */
    enum class Format { BEST_OF, FIRST_TO }

    init {
        require(startingScore in 2..999) { "Starting score must be 2 to 999" }
        require(length > 0) { "Match length must be positive" }
        require(format != Format.BEST_OF || length % 2 == 1) { "Best-of length must be odd" }
        require(legsPerSetToWin == null || legsPerSetToWin > 0) { "A set needs a positive target" }
    }

    /** Minimum leg wins, or set wins in set play. A two-unit lead can extend play. */
    val winsNeeded: Int
        get() = if (format == Format.BEST_OF) length / 2 + 1 else length
}

/**
 * An ordered roster and its leg history. Use [start] for a new match.
 *
 * @param players Profiles in throwing order, starting at any seat.
 * @param legs Legs in chronological order, including the current or most recent leg.
 * @property rules Configuration shared by every leg.
 * @property id Stable identifier to reuse when restoring the match.
 */
class Match(
    players: List<Player>,
    legs: List<Leg>,
    val rules: X01Rules = X01Rules(),
    val id: UUID = UUID.randomUUID()
) {
    /** Snapshot the roster so a later reorder cannot change whose turn it is. */
    val players: List<Player> = buildList { addAll(players) }

    /** Rotate the original starting seat independently of the final leg and winner. */
    fun rematch(): Match {
        val first = players.indexOfFirst { it.id == legs.first().starterId }
        return start(players, players[(first + 1) % players.size].id, rules)
    }

    /** The last leg may still be in progress. */
    val legs: List<Leg> = buildList { addAll(legs) }

    /** The first leg fixes the starting seat for the entire rotation. */
    private val firstSeat: Int

    init {
        require(this.players.size in 1..8) { "Choose 1 to 8 players" }
        require(this.players.map { it.id }.distinct().size == this.players.size) {
            "A profile can only enter a match once"
        }
        require(this.legs.isNotEmpty()) { "A match needs its first leg" }
        require(this.legs.distinctBy { it.id }.size == this.legs.size) { "Duplicate leg ID" }

        firstSeat = this.players.indexOfFirst { it.id == this.legs.first().starterId }
        require(firstSeat >= 0) { "The first thrower must be in the match" }
        this.legs.forEachIndexed { index, leg ->
            require(leg.starterId == playerAt(index, 0).id) { "Wrong starter in leg ${index + 1}" }
            require(index == this.legs.lastIndex || leg.winnerId != null) {
                "Finish the current leg before starting another"
            }
            // Set numbers can advance only one at a time, beginning at 1.
            val previousSet = this.legs.getOrNull(index - 1)?.setNumber ?: 1
            require(leg.setNumber == previousSet ||
                (index > 0 && rules.legsPerSetToWin != null && leg.setNumber == previousSet + 1)
            ) { "Invalid set number" }
            // Only the last turn can be a checkout. Its form must match the selected rule.
            val checkout = leg.turns.lastOrNull()?.visit as? Visit.Checkout
            if (checkout != null) {
                val expected = when (checkout) {
                    is Visit.DoubleOut -> X01Rule.DOUBLE
                    is Visit.StraightOut -> X01Rule.STRAIGHT
                }
                require(expected == rules.finish) { "Checkout does not match the finishing rule" }
            }
            leg.turns.forEachIndexed { turn, result ->
                require(result.playerId == playerAt(index, turn).id) {
                    "Unexpected player in leg ${index + 1}, turn ${turn + 1}"
                }
            }
        }
    }

    /** Most recent leg, including a finished one awaiting the next leg. */
    val currentLeg: Leg get() = legs.last()

    /** No one throws while the leg result is on screen. */
    val currentPlayer: Player?
        get() = if (currentLeg.winnerId == null) playerAt(legs.lastIndex, currentLeg.turns.size) else null

    /** First thrower if another leg is needed, independent of who won this leg. */
    val nextStarter: Player get() = playerAt(legs.size, 0)

    /**
     * @param legIndex Zero-based leg position across all sets.
     * @param turnIndex Zero-based visit position within that leg.
     * @return The player at that position, wrapping back to the first seat.
     */
    private fun playerAt(legIndex: Int, turnIndex: Int): Player {
        val rotation = if (rules.alternateStarts) legIndex else 0
        return players[(firstSeat + rotation + turnIndex) % players.size]
    }

    /** Creates matches from setup without asking the UI to construct a leg. */
    companion object {
        /**
         * @param players One to eight profiles in throwing order.
         * @param firstThrowerId Chosen starter, defaulting to the first profile.
         * @param rules Selected X01 settings.
         * @return A match with one empty leg and the selected player ready to throw.
         */
        fun start(
            players: List<Player>,
            firstThrowerId: UUID? = null,
            rules: X01Rules = X01Rules()
        ): Match {
            require(players.isNotEmpty()) { "Choose at least one player" }
            val starter = firstThrowerId ?: players.first().id
            return Match(players, listOf(Leg(starter)), rules)
        }
    }
}
