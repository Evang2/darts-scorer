/*
 * Tests exercise the commands the future match screen will send.
 * All scoring and history checks run on the JVM without Android.
 */
package com.evang2.dartsscorer.domain.x01

import com.evang2.dartsscorer.domain.model.*
import org.junit.Assert.*
import org.junit.Test

/** End-to-end examples for total entry, checkout confirmation and history. */
class X01EngineTest {
    private val a = Player("Andrew")
    private val b = Player("Alex")
    private val d20 = Dart(20, 2)

    /**
     * @param rules Selected match settings.
     * @param players Roster in throwing order.
     * @return Fresh match with Andrew starting by default.
     */
    private fun game(rules: X01Rules = X01Rules(), players: List<Player> = listOf(a, b)) =
        X01Engine(Match.start(players, rules = rules))

    /** Subtract only from the thrower's balance and preserve the old snapshot. */
    @Test
    fun ordinaryTurn() {
        val engine = game()
        val before = engine.match
        assertEquals(Submission.Recorded(Visit.Score(140)), engine.submit(140))
        assertEquals(361, engine.remaining(a))
        assertEquals(501, engine.remaining(b))
        assertEquals(b, engine.match.currentPlayer)
        assertTrue(before.currentLeg.turns.isEmpty())
        assertEquals(before.id, engine.match.id)
        assertEquals(before.currentLeg.id, engine.match.currentLeg.id)
    }

    /** Impossible input should be corrected without losing the turn. */
    @Test
    fun invalidTotals() {
        val engine = game()
        val initial = engine.match
        for (total in listOf(-1, 179, 181, Int.MAX_VALUE)) {
            assertTrue(engine.submit(total) is Submission.Invalid)
        }
        assertSame(initial, engine.match)
        assertFalse(engine.canUndo)
        assertFalse(engine.undo())
        assertFalse(engine.redo())
    }

    /** The combined button never requests a reason, even when on a double. */
    @Test
    fun zeroPassesImmediately() {
        val engine = game(X01Rules(40))
        assertEquals(Submission.Recorded(Visit.NoScoreOrBust), engine.submit(0))
        assertEquals(b, engine.match.currentPlayer)
        assertEquals(40, engine.remaining(a))
        assertEquals(3, engine.match.currentLeg.turns.single().visit.dartsThrown)
    }

    /** Preserve prior visits when overshooting or leaving one on double-out. */
    @Test
    fun automaticBust() {
        val engine = game(X01Rules(100))
        engine.submit(40)
        engine.submit(0)
        for (total in listOf(61, 59)) {
            assertEquals(Submission.Recorded(Visit.Bust(total)), engine.submit(total))
            assertEquals(60, engine.remaining(a))
            assertEquals(b, engine.match.currentPlayer)
            engine.submit(0)
        }
    }

    /** A possible total with no legal finishing route is a bust, without a question. */
    @Test
    fun impossibleFinish() {
        val engine = game(X01Rules(159))
        assertTrue(engine.checkoutOptions().isEmpty())
        assertEquals(Submission.Recorded(Visit.Bust(159)), engine.submit(159))
        assertEquals(159, engine.remaining(a))
    }

    /** Both entry paths use the same options. The player can still edit the total. */
    @Test
    fun sixtyOnDartThree() {
        val engine = game(X01Rules(60))
        val before = engine.match
        val shortcut = engine.checkoutOptions()
        assertTrue(CheckoutOption(3, d20, 2) in shortcut)
        assertEquals(Submission.NeedsCheckout(shortcut), engine.submit(60))
        assertSame(before, engine.match)
        assertTrue(engine.finish(3, 3, d20) is Submission.Invalid)
        assertTrue(engine.finish(1, 1) is Submission.Invalid)
        assertTrue(engine.finish(3, 1, Dart(20)) is Submission.Invalid)
        assertSame(before, engine.match)

        val win = Visit.DoubleOut(60, 3, 2, d20)
        assertEquals(Submission.Recorded(win), engine.finish(3, 2, d20))
        assertEquals(0, engine.remaining(a))
        assertNull(engine.match.currentPlayer)
        assertEquals(1, engine.standings.legs[a.id])
        assertTrue(engine.submit(0) is Submission.Invalid)
        assertTrue(engine.finish(3, 2) is Submission.Invalid)
    }

    /** Shortcut confirmation works without entering a total or inventing a double. */
    @Test
    fun optionalWinningDouble() {
        val engine = game(X01Rules(60))
        assertEquals(Submission.Recorded(Visit.DoubleOut(60, 2, 1)), engine.finish(2, 1))
    }

    /** T20, T20, bull is the only finish from 170. */
    @Test
    fun bullFinish() {
        val engine = game(X01Rules(170))
        val bull = Dart(25, 2)
        assertEquals(listOf(CheckoutOption(3, bull, 1)), engine.checkoutOptions())
        assertTrue(engine.finish(3, 1, d20) is Submission.Invalid)
        assertTrue(engine.finish(3, 1, bull) is Submission.Recorded)
    }

    /** Straight-out allows a remaining single and needs no doubles information. */
    @Test
    fun straightOut() {
        val engine = game(X01Rules(60, finish = X01Rule.STRAIGHT), listOf(a))
        engine.submit(59)
        assertEquals(1, engine.remaining(a))
        assertTrue(engine.finish(1, 1) is Submission.Invalid)
        assertEquals(Submission.Recorded(Visit.StraightOut(1, 1)), engine.finish(1))
    }

    /** Credit only points from the opening double onward. Opening is per player and leg. */
    @Test
    fun doubleInResets() {
        val engine = game(X01Rules(80, entry = X01Rule.DOUBLE))
        assertTrue(engine.submit(1) is Submission.Invalid)
        assertTrue(engine.submit(180) is Submission.Invalid)
        engine.submit(0)
        engine.submit(40)
        assertTrue(engine.submit(1) is Submission.Invalid)
        engine.submit(0)
        assertTrue(engine.submit(1) is Submission.Recorded)
        assertEquals(39, engine.remaining(b))
        assertTrue(engine.finish(2, 1, d20) is Submission.Recorded)
        assertTrue(engine.nextLeg())
        assertEquals(b, engine.match.currentPlayer)
        assertTrue(engine.submit(1) is Submission.Invalid)
    }

    /** Double-in restricts the setup route, even when a straight-out finish is allowed. */
    @Test
    fun doubleInAndStraightOut() {
        val engine = game(X01Rules(60, entry = X01Rule.DOUBLE, finish = X01Rule.STRAIGHT))
        assertTrue(engine.finish(1) is Submission.Invalid)
        assertTrue(engine.finish(2) is Submission.Recorded)
    }

    /** A scoring double before a bust opens play. Undo removes that evidence. */
    @Test
    fun openingBust() {
        val engine = game(X01Rules(40, entry = X01Rule.DOUBLE), listOf(a))
        assertEquals(Submission.Recorded(Visit.Bust(42)), engine.submit(42))
        assertTrue(engine.undo())
        assertTrue(engine.submit(1) is Submission.Invalid)
        assertTrue(engine.redo())
        assertTrue(engine.submit(1) is Submission.Recorded)
    }

    /** The maximum straight-out finish is different from a double-out finish. */
    @Test
    fun maximumStraightFinish() {
        val engine = game(X01Rules(180, finish = X01Rule.STRAIGHT))
        assertTrue(engine.finish(2) is Submission.Invalid)
        assertTrue(engine.finish(3) is Submission.Recorded)
    }

    /** A match ends at the target. Undoing and replaying the win updates the result. */
    @Test
    fun bestOfThree() {
        val engine = game(X01Rules(40, length = 3))
        assertFalse(engine.nextLeg())
        engine.finish(1, 1)
        assertNull(engine.standings.matchWinnerId)
        assertTrue(engine.nextLeg())
        assertEquals(40, engine.remaining(a))
        engine.submit(0)
        engine.finish(1, 1)
        assertEquals(a.id, engine.standings.matchWinnerId)
        assertFalse(engine.nextLeg())
        assertTrue(engine.undo())
        assertNull(engine.standings.matchWinnerId)
        assertEquals(a, engine.match.currentPlayer)
        assertTrue(engine.redo())
        assertEquals(a.id, engine.standings.matchWinnerId)
    }

    /** Legs reset for a new set. Set wins and the match result survive reconstruction. */
    @Test
    fun firstToTwoSets() {
        val rules = X01Rules(40, format = X01Rules.Format.FIRST_TO, length = 2,
            legsPerSetToWin = 2, alternateStarts = false)
        val engine = game(rules)
        engine.finish(1, 1)
        assertNull(engine.standings.setWinnerId)
        engine.nextLeg()
        engine.finish(1, 1)
        assertEquals(a.id, engine.standings.setWinnerId)
        assertEquals(1, engine.standings.sets[a.id])
        engine.nextLeg()
        assertEquals(2, engine.match.currentLeg.setNumber)
        assertEquals(0, engine.standings.legs[a.id])
        assertNull(engine.standings.setWinnerId)
        engine.finish(1, 1)
        engine.nextLeg()
        engine.finish(1, 1)
        val resumed = X01Engine(engine.match)
        assertEquals(2, resumed.standings.sets[a.id])
        assertEquals(a.id, resumed.standings.matchWinnerId)
        assertFalse(resumed.nextLeg())
    }

    /** A one-leg lead over the closest opponent is insufficient, even with three players. */
    @Test
    fun winByTwo() {
        val rules = X01Rules(40, length = 3, winByTwo = true)
        val third = Player("Sam")
        val engine = game(rules, listOf(a, b, third))
        engine.finish(1, 1)
        engine.nextLeg()
        engine.finish(1, 1)
        engine.nextLeg()
        engine.submit(0)
        engine.finish(1, 1)
        assertNull(engine.standings.matchWinnerId)
        assertTrue(engine.nextLeg())
        engine.finish(1, 1)
        assertEquals(a.id, engine.standings.matchWinnerId)
    }

    /** Cross a set boundary in both directions and retain the original leg ID. */
    @Test
    fun undoAcrossSets() {
        val engine = game(X01Rules(40, legsPerSetToWin = 1))
        engine.finish(1, 1)
        engine.nextLeg()
        val secondId = engine.match.currentLeg.id
        engine.submit(10)
        val restored = X01Engine(engine.match)
        assertTrue(restored.undo())
        assertTrue(restored.undo())
        assertEquals(0, restored.standings.sets[a.id])
        assertEquals(1, restored.match.legs.size)
        assertEquals(a, restored.match.currentPlayer)
        assertTrue(restored.redo())
        assertEquals(1, restored.standings.sets[a.id])
        assertEquals(secondId, restored.match.currentLeg.id)
        assertTrue(restored.redo())
        assertEquals(30, restored.remaining(b))
    }

    @Test fun previewLeavesHistoryUntouched() {
        val x = game()
        x.submit(20)
        x.undo()
        val snapshot = x.match
        for ((total, left) in listOf(1 to 500, 18 to 483, 180 to 321)) {
            val result = x.preview(total) as Submission.Recorded
            assertEquals(left, x.remaining(a) - result.visit.points)
            assertSame(snapshot, x.match)
            assertTrue(x.canRedo)
            assertFalse(x.canUndo)
        }
        assertTrue(x.preview(179) is Submission.Invalid)
        assertTrue(x.preview(181) is Submission.Invalid)
        val checkout = game(X01Rules(40))
        assertTrue(checkout.preview(40) is Submission.NeedsCheckout)
        assertTrue((checkout.preview(39) as Submission.Recorded).visit is Visit.Bust)
        assertTrue((checkout.preview(41) as Submission.Recorded).visit is Visit.Bust)
        assertTrue(game(X01Rules(40, entry = X01Rule.DOUBLE)).preview(1) is Submission.Invalid)
        assertTrue(game(X01Rules(39, finish = X01Rule.STRAIGHT)).preview(39) is Submission.NeedsCheckout)
        assertFalse(checkout.canUndo)
    }

    @Test fun jointAttemptLimits() {
        val x = game(X01Rules(80))
        assertTrue(x.submit(20, 1) is Submission.Invalid)
        assertTrue(x.submit(137, 2) is Submission.Invalid)
        assertFalse(x.canUndo)
        assertTrue(x.submit(137, 1) is Submission.Recorded)
        val y = game(X01Rules(80, entry = X01Rule.DOUBLE))
        assertTrue(y.submit(20, 1) is Submission.Invalid)
        assertTrue(y.submit(40, 2) is Submission.Recorded)
        assertTrue(game(X01Rules(100)).submit(1, 1) is Submission.Invalid)
        assertTrue(game(X01Rules(40)).submit(0, 3) is Submission.Recorded)
        assertTrue(game(X01Rules(60)).submit(0, 2) is Submission.Recorded)
        assertTrue(game(X01Rules(40, finish = X01Rule.STRAIGHT)).submit(20, 1) is Submission.Invalid)
    }

    @Test fun rematchUsesFirstStarterAndCopiesRules() {
        val rules = X01Rules(40, X01Rule.DOUBLE, X01Rule.DOUBLE, X01Rules.Format.FIRST_TO,
            1, legsPerSetToWin = 1, alternateStarts = true, winByTwo = true)
        val x = game(rules)
        x.finish(1, 1)
        x.nextLeg()
        x.submit(0)
        x.finish(1, 1)
        assertEquals(a.id, x.standings.matchWinnerId)
        assertEquals(b.id, x.match.currentLeg.starterId)
        val next = x.match.rematch()
        assertEquals(b, next.currentPlayer)
        assertEquals(a, next.rematch().currentPlayer)
        assertEquals(rules, next.rules)
        assertEquals(listOf(a,b), next.players)
        assertEquals(40, X01Engine(next).remaining(a))
        assertFalse(X01Engine(next).canUndo)
    }

    /** A corrected visit replaces redo history. Merely opening the form preserves it. */
    @Test
    fun editingHistory() {
        val engine = game(X01Rules(60))
        engine.submit(20)
        engine.undo()
        engine.submit(60)
        assertTrue(engine.canRedo)
        engine.submit(10)
        assertFalse(engine.canRedo)
        assertEquals(50, engine.remaining(a))
    }
}
