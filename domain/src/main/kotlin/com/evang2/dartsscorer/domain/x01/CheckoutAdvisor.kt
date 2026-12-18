/*
 * Offline X01 strategy in the domain layer. Board geometry decides which
 * routes are possible. Separate ranking rules decide which ones to show first.
 */
package com.evang2.dartsscorer.domain.x01

import com.evang2.dartsscorer.domain.model.Board
import com.evang2.dartsscorer.domain.model.Dart
import com.evang2.dartsscorer.domain.model.X01Rule

/**
 * A plan for the darts in hand. It never becomes part of the player's history.
 *
 * @property darts Suggested targets, in throwing order.
 * @property leave Score after hitting them. A positive leave is a setup for next visit.
 */
class SuggestedRoute internal constructor(val darts: List<Dart>, val leave: Int) {
    /** Use this flag to distinguish a checkout hint from a setup hint. */
    val isCheckout: Boolean get() = leave == 0

    /** Scoreboard notation reuses the same labels as the individual dart model. */
    val notation: String get() = darts.joinToString(" ") { it.notation }
}

/** Finds legal routes without a network connection or a hard-coded checkout chart. */
object CheckoutAdvisor {
    /** A familiar first target when two otherwise useful routes compete. */
    private val trebleTwenty = Dart(20, 3)

    /** Keep equal-value targets distinct. For example, 20 and D10 open different routes. */
    private val targets = buildList {
        for (number in 20 downTo 1) for (ring in 1..3) add(Dart(number, ring))
        add(Dart(25))
        add(Dart(25, 2))
    }

    /** The last dart must score the exact remainder. This avoids a third nested board scan. */
    private val byPoints = targets.groupBy { it.points }

    /** D16 can be halved repeatedly. D20 is also a popular finishing target. */
    private val favouriteNumbers = listOf(16, 20, 18, 12, 8, 10, 4, 14, 6, 2)

    /** All double-out totals for 0 to 3 darts, once the player has opened. */
    private val doubleOuts = List(4) { count ->
        buildSet {
            if (count > 0) for (setup in Board.totals[count - 1]) {
                for (double in Board.doubles) add(setup + double)
            }
        }
    }

    /**
     * @param remaining Score before the next dart.
     * @param dartsLeft Available darts. A visit-total scoreboard normally supplies three.
     * @param mustOpen True only while waiting for the opening double.
     * @param finish Required finishing rule for this leg.
     * @param preferredDouble Optional personal favourite, such as D20.
     * @return Up to three routes with different opening targets. If no finish exists,
     * suggest a setup only when it leaves a reachable checkout next visit.
     */
    fun suggest(
        remaining: Int,
        dartsLeft: Int = 3,
        mustOpen: Boolean = false,
        finish: X01Rule = X01Rule.DOUBLE,
        preferredDouble: Dart? = null
    ): List<SuggestedRoute> {
        require(dartsLeft in 1..3) { "Choose one to three darts" }
        require(preferredDouble == null || preferredDouble.isDouble) { "Choose a double" }
        if (remaining <= 0 || remaining > 60 * (dartsLeft + 3)) return emptyList()

        val doubleOut = finish == X01Rule.DOUBLE
        val leave = if (canFinish(remaining, dartsLeft, mustOpen, doubleOut)) {
            0
        } else {
            setupLeave(remaining, dartsLeft, mustOpen, doubleOut, preferredDouble) ?: return emptyList()
        }

        // Keep only the best continuation for each opening shot.
        val best = mutableMapOf<Dart, Pair<Int, SuggestedRoute>>()
        val path = ArrayList<Dart>(3)

        /**
         * @param needed Points still needed to reach the intended leave.
         * @param available Darts left in this search branch.
         */
        fun search(needed: Int, available: Int) {
            val candidates = if (available == 1) byPoints[needed].orEmpty() else targets
            for (hit in candidates) {
                if (path.isEmpty() && mustOpen && !hit.isDouble) continue
                val rest = needed - hit.points
                if (rest !in Board.totals[available - 1]) continue
                if (rest == 0 && leave == 0 && doubleOut && !hit.isDouble) continue
                path.add(hit)
                if (rest == 0) {
                    val rank = penalty(path, remaining, dartsLeft, mustOpen, doubleOut, preferredDouble, leave)
                    val first = path.first()
                    if (rank < (best[first]?.first ?: Int.MAX_VALUE)) {
                        best[first] = rank to SuggestedRoute(buildList { addAll(path) }, leave)
                    }
                } else if (available > 1) {
                    search(rest, available - 1)
                }
                path.removeAt(path.lastIndex)
            }
        }

        search(remaining - leave, dartsLeft)
        return best.values.sortedBy { it.first }.take(3).map { it.second }
    }

    /**
     * @param score Required points.
     * @param count Darts available.
     * @param unopened Whether the first scoring dart must be a double.
     * @param doubleOut Whether the last scoring dart must be a double.
     * @return True only if a legal route exists, including a one-dart double-in and out.
     */
    private fun canFinish(score: Int, count: Int, unopened: Boolean, doubleOut: Boolean): Boolean {
        if (score <= 0 || count == 0) return false
        if (unopened) return score in Board.doubles || Board.doubles.any {
            canFinish(score - it, count - 1, false, doubleOut)
        }
        return score in (if (doubleOut) doubleOuts[count] else Board.totals[count])
    }

    /**
     * @param score Points before the setup.
     * @param count Darts available now.
     * @param unopened Whether the setup must start with a double.
     * @param doubleOut Finishing rule for the next turn.
     * @param favourite Personal favourite to leave if reachable.
     * @return A useful leave, excluding bogey numbers, or null far from a finish.
     */
    private fun setupLeave(
        score: Int, count: Int, unopened: Boolean, doubleOut: Boolean, favourite: Dart?
    ): Int? {
        // Prefer a single-dart finish, then a short checkout, then a three-dart out.
        val candidates = if (doubleOut) doubleOuts[3] else Board.totals[3]
        return candidates.asSequence()
            .filter { it in 1 until score && canFinish(score - it, count, unopened, false) }
            .minByOrNull { left ->
                when {
                    doubleOut && left == favourite?.points -> 0
                    doubleOut && left / 2 in favouriteNumbers && left in Board.doubles ->
                        1 + favouriteNumbers.indexOf(left / 2)
                    !doubleOut && left in 1..20 -> 21 - left
                    canFinish(left, 1, false, doubleOut) -> 30 + left
                    canFinish(left, 2, false, doubleOut) -> 100 + left
                    else -> 300 + left
                }
            }
    }

    /**
     * Lower is better. These weights encode preferences, not measured hit probabilities.
     *
     * @param path Legal sequence under consideration.
     * @param score Points at the start of this visit.
     * @param count Number of darts available at its start.
     * @param unopened Whether the route must begin with a double.
     * @param doubleOut Whether the winning dart must be a double.
     * @param favourite Optional preferred double.
     * @param leave Zero for a checkout, positive for a setup.
     * @return Relative difficulty used solely to rank valid routes.
     */
    private fun penalty(
        path: List<Dart>, score: Int, count: Int, unopened: Boolean,
        doubleOut: Boolean, favourite: Dart?, leave: Int
    ): Int {
        val last = path.last()
        val first = path.first()
        var cost = path.size * 100
        for ((index, dart) in path.withIndex()) {
            val winning = index == path.lastIndex && leave == 0 && doubleOut
            cost += when {
                // With spare darts, a single and a double can be easier than bull.
                dart.number == 25 && dart.isDouble -> 140
                dart.number == 25 -> 72
                winning -> 0
                dart.multiplier == 3 -> 32
                dart.isDouble && index == 0 && unopened -> 12
                dart.isDouble -> 90
                else -> 0
            }
        }
        if (leave == 0 && doubleOut) {
            val rank = favouriteNumbers.indexOf(last.number)
            cost += if (rank >= 0) rank * 2 else 24
            if (last == favourite) cost -= 30
        }

        // A treble that slips into its single can still leave a finish.
        // On 61 with two darts, T11 leaves D14 and a single 11 leaves BULL.
        if (leave == 0 && path.size > 1 && first.multiplier == 3 &&
            !canFinish(score - first.number, count - 1, false, doubleOut)
        ) cost += 35

        // Attack the high treble before a flexible setup single. If it misses,
        // the player can still adjust the easier shot. Prefer T20 on close ties.
        if (first.multiplier == 3) cost += 20 - first.number
        if (first == trebleTwenty) cost -= 8
        if (path.size >= 2 && first.multiplier == 1 && path[1].multiplier == 3) cost += 16
        if (path.size == 3 && path[1].multiplier == 1 && last.multiplier == 3) cost += 12
        return cost
    }
}
