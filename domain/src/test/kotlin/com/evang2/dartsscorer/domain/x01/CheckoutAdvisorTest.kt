/*
 * Offline strategy tests. Separate exact preferences from legality, so changes
 * in player preferences cannot accidentally make an impossible finish legal.
 */
package com.evang2.dartsscorer.domain.x01

import com.evang2.dartsscorer.domain.model.*
import org.junit.Assert.*
import org.junit.Test

/** Checks the suggested targets, setup leaves and integration with real match state. */
class CheckoutAdvisorTest {
    /** The requested examples should be the first routes on the scoreboard. */
    @Test
    fun scoreboardExamples() {
        for ((score, label) in mapOf(
            32 to "D16", 40 to "D20", 60 to "20 D20", 80 to "T20 D10",
            100 to "T20 D20", 120 to "T20 20 D20", 151 to "T20 T17 D20",
            170 to "T20 T20 BULL"
        )) {
            val first = CheckoutAdvisor.suggest(score).first()
            assertTrue(first.isCheckout)
            assertEquals(label, first.notation)
        }
    }

    /** At 50 the spare dart allows a single to set up a comfortable double. */
    @Test
    fun bullOrSplit() {
        assertEquals("BULL", CheckoutAdvisor.suggest(50, 1).single().notation)
        assertEquals("18 D16", CheckoutAdvisor.suggest(50, 3).first().notation)
    }

    /** With two darts left on 61, a single 11 can still leave bull. */
    @Test
    fun recoverFromTrebleMiss() {
        assertEquals("T11 D14", CheckoutAdvisor.suggest(61, 2).first().notation)
        assertEquals("BULL", CheckoutAdvisor.suggest(61 - 11, 1).first().notation)
    }

    /** A preference reorders options, but cannot make a one-dart checkout illegal. */
    @Test
    fun preferredDoubles() {
        val d20 = Dart(20, 2)
        assertEquals("20 D16", CheckoutAdvisor.suggest(52).first().notation)
        assertEquals("12 D20", CheckoutAdvisor.suggest(52, preferredDouble = d20).first().notation)
        assertEquals("D16", CheckoutAdvisor.suggest(32, preferredDouble = d20).first().notation)
        assertEquals(40, CheckoutAdvisor.suggest(169, preferredDouble = d20).first().leave)
    }

    /** No three-dart double-out exists for these seven scores. */
    @Test
    fun bogeyScoresAreSetupsOnly() {
        for (score in listOf(159, 162, 163, 165, 166, 168, 169)) {
            val choices = CheckoutAdvisor.suggest(score)
            assertTrue(choices.isNotEmpty())
            assertTrue(choices.all { !it.isCheckout })
            assertEquals(32, choices.first().leave)
        }
        assertEquals("T20 T20 17", CheckoutAdvisor.suggest(169).first().notation)
    }

    /** Full-visit and one-dart bounds differ, and straight-out allows 180. */
    @Test
    fun boundaries() {
        assertTrue(CheckoutAdvisor.suggest(350).first().leave == 170)
        assertTrue(CheckoutAdvisor.suggest(351).isEmpty())
        assertTrue(CheckoutAdvisor.suggest(501).isEmpty())
        assertTrue(CheckoutAdvisor.suggest(1).isEmpty())
        assertTrue(CheckoutAdvisor.suggest(0).isEmpty())
        assertEquals("T20 T20 T20", CheckoutAdvisor.suggest(180, finish = X01Rule.STRAIGHT).first().notation)
        assertEquals("1", CheckoutAdvisor.suggest(1, finish = X01Rule.STRAIGHT).first().notation)
        assertTrue(CheckoutAdvisor.suggest(170, 2).none { it.isCheckout })
    }

    /** A preference must actually be a double, and a visit contains at most three darts. */
    @Test
    fun invalidParameters() {
        assertThrows(IllegalArgumentException::class.java) { CheckoutAdvisor.suggest(40, 4) }
        assertThrows(IllegalArgumentException::class.java) { CheckoutAdvisor.suggest(40, 0) }
        assertThrows(IllegalArgumentException::class.java) {
            CheckoutAdvisor.suggest(40, preferredDouble = Dart(20, 3))
        }
    }

    /** A suggestion is never recorded as a player's actual throw. */
    @Test
    fun engineRecomputesAfterUndoAndCheckout() {
        val engine = X01Engine(Match.start(listOf(Player("Andrew")), rules = X01Rules(100)))
        val snapshot = engine.match
        assertEquals("T20 D20", engine.suggestions().first().notation)
        assertSame(snapshot, engine.match)
        engine.submit(40)
        assertEquals("20 D20", engine.suggestions().first().notation)
        engine.finish(3, 2, Dart(20, 2))
        assertTrue(engine.suggestions().isEmpty())
        assertTrue(engine.undo())
        assertEquals("20 D20", engine.suggestions().first().notation)
        assertTrue(engine.undo())
        assertEquals("T20 D20", engine.suggestions().first().notation)
    }

    /** A double-in restriction disappears only after the player has opened. */
    @Test
    fun openingIsPerPlayer() {
        val rules = X01Rules(100, entry = X01Rule.DOUBLE)
        val engine = X01Engine(Match.start(listOf(Player("Andrew"), Player("Sam")), rules = rules))
        assertTrue(engine.suggestions().first().darts.first().isDouble)
        engine.submit(40)
        assertTrue(engine.suggestions().first().darts.first().isDouble)
        engine.submit(0)
        assertEquals("20 D20", engine.suggestions().first().notation)
    }

    /**
     * Independent forward enumeration of all legal targets, including both bull rings.
     * @param count Maximum darts in hand.
     * @param openOnDouble Whether the first scoring hit must be a double.
     * @param doubleOut Whether the last hit must be a double.
     * @return Every positive reachable total with at most this many darts.
     */
    private fun reachable(count: Int, openOnDouble: Boolean, doubleOut: Boolean): Set<Int> {
        val hits = listOf(Dart(25), Dart(25, 2)) +
            (1..20).flatMap { n -> (1..3).map { Dart(n, it) } }
        var prefixes = setOf(0)
        val finishes = mutableSetOf<Int>()
        repeat(count) { index ->
            val next = mutableSetOf<Int>()
            for (hit in hits) {
                if (index == 0 && openOnDouble && !hit.isDouble) continue
                for (prefix in prefixes) {
                    next.add(prefix + hit.points)
                    if (!doubleOut || hit.isDouble) finishes.add(prefix + hit.points)
                }
            }
            prefixes = next
        }
        return finishes
    }

    /** Compare every recommendation with independent board arithmetic in all four rule modes. */
    @Test
    fun exhaustiveLegalityAndCoverage() {
        for (entry in X01Rule.entries) for (finish in X01Rule.entries) {
            val opening = entry == X01Rule.DOUBLE
            val doubleOut = finish == X01Rule.DOUBLE
            val nextVisit = reachable(3, false, doubleOut)
            for (count in 1..3) {
                val finishes = reachable(count, opening, doubleOut)
                val possibleSetups = reachable(count, opening, false)
                for (score in 1..360) {
                    val context = "$entry / $finish / $count darts / $score points"
                    val routes = CheckoutAdvisor.suggest(score, count, opening, finish)
                    val canSetUp = possibleSetups.any { score - it in nextVisit }
                    assertEquals(context, score in finishes || canSetUp, routes.isNotEmpty())
                    assertTrue(context, routes.size <= 3)
                    assertEquals(context, routes.size, routes.distinctBy { it.darts.first() }.size)
                    for (route in routes) {
                        val darts = route.darts
                        assertTrue(context, darts.size in 1..count)
                        assertTrue(context, darts.all { it.points > 0 })
                        assertTrue(context, !opening || darts.first().isDouble)
                        assertEquals(context, score, darts.sumOf { it.points } + route.leave)
                        assertEquals(context, score in finishes, route.isCheckout)
                        if (route.isCheckout) {
                            assertTrue(context, !doubleOut || darts.last().isDouble)
                        } else {
                            assertTrue(context, route.leave in nextVisit)
                        }
                    }
                }
            }
        }
    }
}
