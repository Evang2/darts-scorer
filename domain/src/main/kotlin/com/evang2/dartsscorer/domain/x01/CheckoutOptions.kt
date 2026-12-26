/*
 * X01 checkout form validation. The score keypad and the Checkout button
 * use the same choices. This checks feasibility without recommending a route.
 */
package com.evang2.dartsscorer.domain.x01

import com.evang2.dartsscorer.domain.model.Board
import com.evang2.dartsscorer.domain.model.Dart

/**
 * One possible finish the UI can offer for the current player.
 *
 * @property dartsThrown Position of the winning dart, from 1 to 3.
 * @property finishingDouble Legal winning double, or null for straight-out.
 * @property maxAttempts Allow 1 through this many attempts, or zero for straight-out.
 */
data class CheckoutOption(
    val dartsThrown: Int,
    val finishingDouble: Dart?,
    val maxAttempts: Int
)

/**
 * Check every possible setup of at most two darts before the winning dart.
 * Keep the largest possible attempt count for each finish. A missed attempt
 * may also have been a setup dart, so lower counts are possible as well.
 *
 * @param remaining Score before the turn.
 * @param mustOpen Whether the first scoring dart must be a double.
 * @param doubleOut Whether the final dart must be a double.
 * @return Distinct choices for the form, or an empty list if no checkout exists.
 */
internal fun checkoutOptionsFor(
    remaining: Int,
    mustOpen: Boolean,
    doubleOut: Boolean
): List<CheckoutOption> {
    if (remaining !in 1..180 || remaining !in Board.totals[3]) return emptyList()
    val choices = mutableMapOf<Pair<Int, Dart?>, Int>()

    /**
     * @param left Points still needed.
     * @param dart Position of the next dart.
     * @param unopened Whether a scoring double is still required.
     * @param attempts Earlier throws that could have targeted a winning double.
     */
    fun search(left: Int, dart: Int, unopened: Boolean, attempts: Int) {
        if (left !in Board.totals[4 - dart]) return
        val onDouble = left in Board.doubles
        val canEnd = if (unopened || doubleOut) onDouble else left in Board.hits
        if (canEnd) {
            // The bull scores 50, so dividing by two gives Dart(25, 2).
            val target = if (doubleOut) Dart(left / 2, 2) else null
            val key = dart to target
            val count = if (doubleOut) attempts + 1 else 0
            choices[key] = maxOf(choices[key] ?: 0, count)
        }
        if (dart == 3) return

        for (hit in Board.hits) {
            // Before double-in, a non-opening throw uses a dart and scores zero.
            if (unopened && hit != 0 && hit !in Board.doubles) continue
            if (hit >= left) continue
            search(left - hit, dart + 1, unopened && hit == 0, attempts + if (onDouble) 1 else 0)
        }
    }

    search(remaining, 1, mustOpen, 0)
    return choices.map { (key, max) -> CheckoutOption(key.first, key.second, max) }
        .sortedBy { it.dartsThrown }
}


/**
 * Highest possible number of misses for an unsuccessful visit. A dart may be
 * aimed at the finish only when a double (including bull) would win at that
 * point. Enumerate legal prefixes, never store the hypothetical route.
 * The combined zero/bust key has no known total: any reachable double can
 * be missed for zero and ultimately busted, so its original cap still applies.
 */
internal fun missLimit(left: Int, unopened: Boolean, total: Int, cap: Int): Int {
    if (cap == 0 || total == 0) return cap
    if (total !in Board.totals[3]) return 0
    var best = 0
    fun search(remaining: Int, opening: Boolean, needed: Int, darts: Int, attempts: Int) {
        if (best == cap || attempts + darts <= best) return
        val next = attempts + if (remaining in Board.doubles) 1 else 0
        for (hit in Board.hits) {
            if (hit > needed || (opening && hit != 0 && hit !in Board.doubles)) continue
            val after = remaining - hit
            if (after <= 1 || darts == 1) {
                if (hit != needed) continue
                // An exact hit on a double wins. An equal-value single or triple can bust.
                if (after == 0 && (opening || (hit > 20 && !(hit % 3 == 0 && hit <= 60)))) continue
                best = maxOf(best, next)
            } else if (needed - hit in Board.totals[darts - 1]) {
                search(after, opening && hit == 0, needed - hit, darts - 1, next)
            }
        }
    }
    search(left, unopened, total, 3, 0)
    return best
}
