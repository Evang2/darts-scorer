/*
 * JVM tests for the X01 visit model. We use only facts a player can report
 * through the total, checkout and zero buttons on the scoring screen.
 */
package com.evang2.dartsscorer.domain.model

import org.junit.Assert.*
import org.junit.Test

/** Checks completed visits without starting Android or a database. */
class VisitTest {
    /** A normal total counts as a full visit, including a maximum score. */
    @Test
    fun fullVisit() {
        val visit = Visit.Score(180)
        assertEquals(180, visit.points)
        assertEquals(3, visit.dartsThrown)
    }

    /** A total can be in range and still be unreachable. */
    @Test
    fun impossibleTotals() {
        for (points in listOf(-1, 0, 163, 166, 169, 172, 173, 175, 176, 178, 179, 181)) {
            assertThrows(IllegalArgumentException::class.java) { Visit.Score(points) }
        }
    }

    /** The combined shortcut makes no claim about why the score stayed unchanged. */
    @Test
    fun oneTapZero() {
        val visit = Visit.NoScoreOrBust
        assertEquals(0, visit.points)
        assertEquals(3, visit.dartsThrown)
    }

    /** Single 20, a missed double, then D20 is one hit from two attempts. */
    @Test
    fun sixtyOnTheThirdDart() {
        val visit = Visit.DoubleOut(
            points = 60,
            dartsThrown = 3,
            doubleAttempts = 2,
            finishingDouble = Dart(20, 2)
        )
        assertEquals(60, visit.points)
        assertEquals(3, visit.dartsThrown)
        assertEquals(2, visit.doubleAttempts)
        assertEquals("D20", visit.finishingDouble?.notation)
    }

    /** An unreported double must stay unknown even when a suggestion is available. */
    @Test
    fun skippedFinishingDouble() {
        assertNull(Visit.DoubleOut(60, 2, 1).finishingDouble)
    }

    /** A single treble can win straight-out but cannot win double-out. */
    @Test
    fun straightOutAndDoubleOutDiffer() {
        assertEquals(1, Visit.StraightOut(60, 1).dartsThrown)
        assertThrows(IllegalArgumentException::class.java) { Visit.DoubleOut(60, 1, 1) }
        assertThrows(IllegalArgumentException::class.java) { Visit.StraightOut(61, 1) }
    }

    /** T20, T20, BULL is legal. No earlier throw can be a checkout attempt. */
    @Test
    fun highestDoubleOut() {
        val bull = Dart(25, 2)
        assertEquals("BULL", Visit.DoubleOut(170, 3, 1, bull).finishingDouble?.notation)
        assertThrows(IllegalArgumentException::class.java) { Visit.DoubleOut(170, 3, 2) }
        assertThrows(IllegalArgumentException::class.java) { Visit.DoubleOut(170, 3, 1, Dart(20, 2)) }
        assertThrows(IllegalArgumentException::class.java) { Visit.DoubleOut(170, 2, 1) }
    }

    /** A valid scoring total may be impossible when the last dart must be a double. */
    @Test
    fun bogeyNumbers() {
        for (points in listOf(159, 162, 163, 165, 166, 168, 169)) {
            assertThrows(IllegalArgumentException::class.java) { Visit.DoubleOut(points, 3, 1) }
        }
        assertEquals(159, Visit.Score(159).points)
    }

    /** A double cannot be attempted for the win from 60 until a setup dart is thrown. */
    @Test
    fun attemptsNeedAnAvailableDouble() {
        assertThrows(IllegalArgumentException::class.java) { Visit.DoubleOut(60, 3, 3) }
        assertThrows(IllegalArgumentException::class.java) { Visit.DoubleOut(60, 2, 2) }
        assertEquals(3, Visit.DoubleOut(40, 3, 3, Dart(20, 2)).doubleAttempts)
    }

    /** Equal point values do not make a treble a double. */
    @Test
    fun winningRingMatters() {
        assertThrows(IllegalArgumentException::class.java) { Visit.DoubleOut(36, 1, 1, Dart(12, 3)) }
        assertEquals(36, Visit.DoubleOut(36, 1, 1, Dart(18, 2)).points)
    }

    /** Guard the dart counts before using them to look up valid totals. */
    @Test
    fun invalidCounts() {
        for (count in listOf(-1, 0, 4)) {
            assertThrows(IllegalArgumentException::class.java) { Visit.DoubleOut(40, count, 1) }
            assertThrows(IllegalArgumentException::class.java) { Visit.StraightOut(40, count) }
            assertThrows(IllegalArgumentException::class.java) { Visit.DoubleOut(40, 3, count) }
        }
        assertThrows(IllegalArgumentException::class.java) { Visit.DoubleOut(40, 1, 2) }
    }
}
