/*
 * Records one completed X01 turn in the pure Kotlin domain layer.
 * The match engine decides whose turn it is and whether a total ends a leg.
 * We keep only reported facts. A possible route is never a player's history.
 */
package com.evang2.dartsscorer.domain.model

/** A completed turn, entered once after the player throws. */
sealed interface Visit {
    /** Points actually deducted from the player's remaining score. */
    val points: Int

    /** A normal visit counts as three darts. A checkout can end early. */
    val dartsThrown: Int get() = 3

    /**
     * A scoring turn that leaves the leg in progress.
     *
     * @property points Positive total from up to three darts. Use [NoScoreOrBust] for zero.
     */
    data class Score(override val points: Int) : Visit {
        init {
            require(points > 0 && points in Board.totals[3]) {
                "Impossible three-dart score: $points"
            }
        }
    }

    /**
     * The one-tap zero button. We cannot infer a bust or three individual misses.
     * Each press records a separate turn even though the result is always the same.
     */
    data object NoScoreOrBust : Visit {
        override val points: Int = 0
    }

    /**
     * A bust detected from a submitted total. Keep the entered value for replay
     * and statistics, but deduct nothing from the player's remaining score.
     *
     * @property submittedTotal Reachable total that broke this leg's scoring rules.
     */
    data class Bust(val submittedTotal: Int) : Visit {
        init {
            require(submittedTotal > 0 && submittedTotal in Board.totals[3]) {
                "Invalid bust total: $submittedTotal"
            }
        }

        /** A bust cancels the entire visit. */
        override val points: Int = 0
    }

    /** Both finishes record the actual dart count for averages and leg length. */
    sealed interface Checkout : Visit {
        override val dartsThrown: Int
    }

    /**
     * A straight-out finish needs no question about doubles.
     *
     * @property points Total cleared by this visit.
     * @property dartsThrown Position of the winning dart, from 1 to 3.
     */
    data class StraightOut(
        override val points: Int,
        override val dartsThrown: Int
    ) : Checkout {
        init {
            require(dartsThrown in 1..3) { "A checkout takes 1 to 3 darts" }
            require(points > 0 && points in Board.totals[dartsThrown]) {
                "Cannot finish $points in $dartsThrown darts"
            }
        }
    }

    /**
     * A confirmed double-out finish. The winning attempt is included in the count.
     *
     * @property points Total cleared by this visit.
     * @property dartsThrown Position of the winning dart, from 1 to 3.
     * @property doubleAttempts Darts aimed at a winning double this visit, including bull.
     * @property finishingDouble Actual winning segment, or null when the player skips it.
     */
    data class DoubleOut(
        override val points: Int,
        override val dartsThrown: Int,
        val doubleAttempts: Int,
        val finishingDouble: Dart? = null
    ) : Checkout {
        init {
            require(dartsThrown in 1..3) { "A checkout takes 1 to 3 darts" }
            require(doubleAttempts in 1..dartsThrown) { "Count the winning attempt exactly once" }
            // T12 and D18 both score 36. Only D18 qualifies as a winning double.
            require(finishingDouble == null || finishingDouble.isDouble) {
                "Choose a double or the inner bull"
            }
            require(Board.canFinish(points, dartsThrown, doubleAttempts, finishingDouble?.points)) {
                "Impossible double-out for $points in $dartsThrown darts with $doubleAttempts attempts"
            }
        }
    }
}

/** Checks physical possibilities on a standard board, independently of match state. */
internal object Board {
    /** A miss lets us represent a player using extra darts before the winning throw. */
    val hits: Set<Int> = buildSet {
        add(0)
        for (number in 1..20) for (ring in 1..3) add(Dart(number, ring).points)
        add(25)
        add(50)
    }

    /** Each possible double, including the inner bull worth 50. */
    val doubles = (2..40 step 2).toSet() + 50

    /** Index by dart count so a total such as 179 is rejected even though it is below 180. */
    val totals = buildList<Set<Int>> {
        add(setOf(0))
        repeat(3) {
            val previous = last()
            add(buildSet {
                for (subtotal in previous) for (hit in hits) add(subtotal + hit)
            })
        }
    }

    /**
     * Checks whether at least one route fits the reported checkout.
     *
     * @param left Points still needed.
     * @param darts Remaining throws, including the winner.
     * @param attempts Remaining attempts at a winning double.
     * @param finish Required final double's value, or null for any double.
     * @return True if the visit is possible without inferring the actual darts.
     */
    fun canFinish(left: Int, darts: Int, attempts: Int, finish: Int?): Boolean {
        if (attempts > darts || left !in totals[darts]) return false

        // Once only the winner remains to be counted, earlier throws just set it up.
        if (attempts == 1) {
            return doubles.any { target ->
                (finish == null || finish == target) && left - target in totals[darts - 1]
            }
        }

        // A missed checkout attempt is possible only from a one-dart finish.
        // Count the earliest possible attempt. This leaves the fewest still required.
        val stillNeeded = if (left in doubles) attempts - 1 else attempts
        return hits.any { hit ->
            hit < left && canFinish(left - hit, darts - 1, stillNeeded, finish)
        }
    }
}
