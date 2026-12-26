/*
 * Pure Kotlin X01 scoring for visit-total entry. A screen sends commands
 * and renders the resulting match. Only accepted visits change turn order.
 */
package com.evang2.dartsscorer.domain.x01

import com.evang2.dartsscorer.domain.model.Board
import com.evang2.dartsscorer.domain.model.Dart
import com.evang2.dartsscorer.domain.model.Leg
import com.evang2.dartsscorer.domain.model.Match
import com.evang2.dartsscorer.domain.model.Player
import com.evang2.dartsscorer.domain.model.Visit
import com.evang2.dartsscorer.domain.model.X01Rule

/** Every submission either records a visit, requests checkout details or reports an error. */
sealed interface Submission {
    /** @property visit Result stored for this turn, including an automatic bust. */
    data class Recorded(val visit: Visit) : Submission

    /** @property options Valid finishing choices. The turn is still open. */
    data class NeedsCheckout(val options: List<CheckoutOption>) : Submission

    /** @property reason Why the input cannot be accepted. The player can edit it. */
    data class Invalid(val reason: String) : Submission
}

/**
 * Owns one X01 game. Call from one thread, for example the match ViewModel.
 *
 * @param initial A fresh match or a saved history of previously accepted visits.
 */
class X01Engine(initial: Match) {
    /** The latest snapshot. Keeping the old object is safe when updating the screen. */
    var match: Match = initial
        private set

    /** Recalculate from winners so the same logic works after a checkout, undo or restore. */
    val standings: Standings get() = match.standings()

    /**
     * @property turn Removed visit with its original owner.
     * @property followingLeg Empty next leg if the user had already advanced.
     */
    private data class Undone(val turn: Leg.Turn, val followingLeg: Leg?)

    /** Redo needs only removed turns. The match already contains the undo history. */
    private val undone = ArrayDeque<Undone>()

    /**
     * @return An independent engine for a proposed edit. Immutable match history
     * is shared, but changing the new engine cannot alter this engine's redo stack.
     * The storage layer can publish the edit only after the database commits.
     */
    fun fork(): X01Engine = X01Engine(match).also { it.undone.addAll(undone) }

    /** Whether the last accepted visit can be removed, even after starting another leg. */
    val canUndo: Boolean get() = match.legs.size > 1 || match.currentLeg.turns.isNotEmpty()

    /** Whether there is a removed visit to replay in this session. */
    val canRedo: Boolean get() = undone.isNotEmpty()

    /**
     * @param player Profile in the current match.
     * @return Points left in this leg. A bust and a manual zero both deduct nothing.
     */
    fun remaining(player: Player): Int {
        require(match.players.any { it.id == player.id }) { "Unknown player" }
        return match.rules.startingScore - match.currentLeg.turns.sumOf {
            if (it.playerId == player.id) it.visit.points else 0
        }
    }

    /**
     * @param player Profile whose opening rule is being checked.
     * @return True until the first credited double-in. A submitted positive total
     * includes the opening double, even when the player subsequently busts.
     */
    private fun mustOpen(player: Player): Boolean =
        match.rules.entry == X01Rule.DOUBLE && match.currentLeg.turns.none {
            it.playerId == player.id && it.visit != Visit.NoScoreOrBust
        }

    /**
     * Read-only hints for a scoreboard. A suggested route never records a dart.
     *
     * @param preferredDouble Optional target to favour when routes have similar difficulty.
     * @return Ranked routes for the current player, or none after a leg ends.
     */
    fun suggestions(preferredDouble: Dart? = null): List<SuggestedRoute> {
        val player = match.currentPlayer ?: return emptyList()
        return CheckoutAdvisor.suggest(
            remaining = remaining(player),
            mustOpen = mustOpen(player),
            finish = match.rules.finish,
            preferredDouble = preferredDouble
        )
    }

    /** @return Legal options for the Checkout button, or an empty list to hide it. */
    fun checkoutOptions(): List<CheckoutOption> {
        val player = match.currentPlayer ?: return emptyList()
        return checkoutOptionsFor(
            remaining(player), mustOpen(player), match.rules.finish == X01Rule.DOUBLE
        )
    }

    /** A preselected miss count is superseded by the winning checkout dialog. */
    fun visitMisses(total: Int, selected: Int?): Int? {
        val player = match.currentPlayer ?: return selected
        return if (selected != null && remaining(player) == total && checkoutOptions().isNotEmpty()) null else selected
    }

    /** Null denotes preselection before any total is entered. */
    fun maxMisses(total: Int? = null): Int {
        val player = match.currentPlayer ?: return 0
        val cap = checkoutOptions().maxOfOrNull { it.maxAttempts } ?: 0
        if (total == null) return cap
        if (total == remaining(player) && cap > 0) return 0
        return missLimit(remaining(player), mustOpen(player), total, cap)
    }

    /**
     * @param missed Attempts on an unsuccessful visit. A win uses its own confirmation.
     * @param total Credited points for the visit. For double-in, include the opening
     * double and omit earlier throws. Pass 0 for the combined zero/bust button.
     * @return A recorded visit, a checkout prompt or an input error.
     */
    fun submit(total: Int, missed: Int? = null): Submission {
        val player = match.currentPlayer ?: return Submission.Invalid("The leg is over")
        if (missed != null && missed !in 0..maxMisses(total))
            return Submission.Invalid("Misses impossible for this total")
        if (total == 0) return record(Visit.NoScoreOrBust, missed)
        if (total !in Board.totals[3]) return Submission.Invalid("Impossible three-dart total")
        if (mustOpen(player) && Board.doubles.none { total - it in Board.totals[2] }) {
            return Submission.Invalid("Enter the points from the opening double onward")
        }

        val left = remaining(player) - total
        if (left < 0 || (left == 1 && match.rules.finish == X01Rule.DOUBLE)) {
            return record(Visit.Bust(total), missed)
        }
        if (left > 0) return record(Visit.Score(total), missed)

        // A reachable total may have no legal finish, for example 159 in double-out.
        val choices = checkoutOptions()
        return if (choices.isEmpty()) record(Visit.Bust(total), missed)
        else Submission.NeedsCheckout(choices)
    }

    /**
     * Commit a valid checkout from either the shortcut or a matching keypad total.
     *
     * @param dartsThrown Winning dart position, from 1 to 3.
     * @param doubleAttempts Attempts in this visit including the hit. Omit for straight-out.
     * @param finishingDouble Optional actual winning double. Omit for straight-out.
     * @return A recorded win or an error that leaves the turn unchanged.
     */
    fun finish(
        dartsThrown: Int,
        doubleAttempts: Int? = null,
        finishingDouble: Dart? = null
    ): Submission {
        val player = match.currentPlayer ?: return Submission.Invalid("The leg is over")
        val doubleOut = match.rules.finish == X01Rule.DOUBLE
        val valid = checkoutOptions().any { choice ->
            choice.dartsThrown == dartsThrown && if (doubleOut) {
                doubleAttempts != null && doubleAttempts in 1..choice.maxAttempts &&
                    (finishingDouble == null || finishingDouble == choice.finishingDouble)
            } else {
                doubleAttempts == null && finishingDouble == null
            }
        }
        if (!valid) return Submission.Invalid("Check the winning dart and attempt count")

        val points = remaining(player)
        val checkout = if (doubleOut) {
            Visit.DoubleOut(points, dartsThrown, checkNotNull(doubleAttempts), finishingDouble)
        } else {
            Visit.StraightOut(points, dartsThrown)
        }
        return record(checkout)
    }

    /** @return True if another leg started. A completed match cannot advance. */
    fun nextLeg(): Boolean {
        if (match.currentLeg.winnerId == null) return false
        val score = standings
        if (score.matchWinnerId != null) return false
        val set = match.currentLeg.setNumber + if (score.setWinnerId != null) 1 else 0
        val leg = Leg(match.nextStarter.id, setNumber = set)
        replaceHistory(match.legs + leg)
        return true
    }

    /**
     * Remove one visit. If Next leg was already tapped, roll back the empty
     * leg as well so one Undo always corrects the last throw.
     *
     * @return False when no visit exists.
     */
    fun undo(): Boolean {
        if (!canUndo) return false
        val emptyLeg = match.currentLeg.takeIf { it.turns.isEmpty() }
        val index = match.legs.lastIndex - if (emptyLeg == null) 0 else 1
        val leg = match.legs[index]
        val previous = Leg(leg.starterId, leg.turns.dropLast(1), leg.setNumber, leg.id)
        replaceHistory(match.legs.take(index) + previous)
        undone.addLast(Undone(leg.turns.last(), emptyLeg))
        return true
    }

    /** @return True if a removed visit was restored, with its original IDs. */
    fun redo(): Boolean {
        val last = undone.lastOrNull() ?: return false
        append(last.turn, last.followingLeg)
        undone.removeLast()
        return true
    }

    /** Score a tentative total on a disposable snapshot, leaving redo and history intact. */
    fun preview(total: Int, missed: Int? = null): Submission =
        X01Engine(match).submit(total, missed)

    /**
     * @param missed Optional count retained when undoing and replaying a turn.
     * @param visit Validated result of the active turn.
     * @return The accepted visit. A new play discards the old redo path.
     */
    private fun record(visit: Visit, missed: Int? = null): Submission.Recorded {
        append(Leg.Turn(checkNotNull(match.currentPlayer).id, visit, missed))
        undone.clear()
        return Submission.Recorded(visit)
    }

    /**
     * @param turn New or replayed visit.
     * @param followingLeg Empty leg to restore when redoing a previous checkout.
     */
    private fun append(turn: Leg.Turn, followingLeg: Leg? = null) {
        val leg = match.currentLeg
        val updated = Leg(leg.starterId, leg.turns + turn, leg.setNumber, leg.id)
        replaceHistory(match.legs.dropLast(1) + updated + listOfNotNull(followingLeg))
    }

    /** @param legs Replacement history. Keep the roster, rules and match identity unchanged. */
    private fun replaceHistory(legs: List<Leg>) {
        match = Match(match.players, legs, match.rules, match.id)
    }
}
