/*
 * Local JVM checks for player identity, match setup and turn history.
 * These examples use completed visits, just as a restored match would.
 */
package com.evang2.dartsscorer.domain.model

import org.junit.Assert.*
import org.junit.Test

/** Checks the match model without an emulator, Compose or a database. */
class MatchTest {
    private val andrew = Player("Andrew")
    private val alex = Player("Alex")
    private val sam = Player("Sam")
    private val pair = listOf(andrew, alex)

    /** Two profiles can share a name. Editing one must leave its identity intact. */
    @Test
    fun namesAreNotIdentifiers() {
        val renamed = andrew.copy(name = "Alex", nickname = "  Ace  ")
        assertEquals(andrew.id, renamed.id)
        assertEquals("Ace", renamed.displayName)
        assertEquals("Alex", renamed.copy(nickname = " ").displayName)
        assertEquals(2, Match.start(listOf(renamed, alex)).players.size)
        assertThrows(IllegalArgumentException::class.java) { Player("  ") }
    }

    /** Duplicate IDs would give the same person two turns in every round. */
    @Test
    fun rosterValidation() {
        assertThrows(IllegalArgumentException::class.java) { Match.start(emptyList()) }
        assertThrows(IllegalArgumentException::class.java) { Match.start(List(9) { Player("P$it") }) }
        assertThrows(IllegalArgumentException::class.java) { Match.start(pair, sam.id) }
        assertThrows(IllegalArgumentException::class.java) {
            Match.start(listOf(andrew, andrew.copy(name = "Another name")))
        }
    }

    /** A fresh match uses the approved setup defaults. */
    @Test
    fun defaultMatch() {
        val match = Match.start(pair)
        assertEquals(501, match.rules.startingScore)
        assertEquals(X01Rule.STRAIGHT, match.rules.entry)
        assertEquals(X01Rule.DOUBLE, match.rules.finish)
        assertEquals(3, match.rules.winsNeeded)
        assertNull(match.rules.legsPerSetToWin)
        assertEquals(andrew, match.currentPlayer)
        assertEquals(alex, match.nextStarter)
        assertTrue(match.currentLeg.turns.isEmpty())
    }

    /** The next turn wraps from the final seat to the first, even with eight players. */
    @Test
    fun chosenStarterAndWraparound() {
        val players = List(8) { Player("P$it") }
        val last = players.last()
        val match = Match.start(players, last.id)
        assertEquals(last, match.currentPlayer)
        assertEquals(players.first(), match.nextStarter)
        val leg = Leg(last.id, listOf(Leg.Turn(last.id, Visit.Score(140))))
        assertEquals(players.first(), Match(players, listOf(leg)).currentPlayer)
    }

    /** A zero passes play immediately. Undo can restore the preceding snapshot. */
    @Test
    fun zeroConsumesOneTurn() {
        val before = Match.start(pair)
        val zero = Leg.Turn(andrew.id, Visit.NoScoreOrBust)
        val leg = Leg(andrew.id, listOf(zero), id = before.currentLeg.id)
        val after = Match(pair, listOf(leg), id = before.id)
        assertEquals(alex, after.currentPlayer)
        assertEquals(andrew, before.currentPlayer)
        assertNull(after.currentLeg.winnerId)
    }

    /** The same player keeps throwing in solo practice. */
    @Test
    fun soloPractice() {
        val leg = Leg(andrew.id, listOf(Leg.Turn(andrew.id, Visit.Score(100))))
        val match = Match(listOf(andrew), listOf(leg))
        assertEquals(andrew, match.currentPlayer)
        assertEquals(andrew, match.nextStarter)
    }

    /** On 60, a single, missed double and D20 win the leg on dart three. */
    @Test
    fun checkoutClosesLegAndPreservesDetails() {
        val finish = Visit.DoubleOut(60, 3, 2, Dart(20, 2))
        val turns = listOf(Leg.Turn(andrew.id, Visit.NoScoreOrBust), Leg.Turn(alex.id, finish))
        val leg = Leg(andrew.id, turns)
        val match = Match(pair, listOf(leg), X01Rules(startingScore = 60))
        assertEquals(alex.id, leg.winnerId)
        assertEquals(finish, leg.turns.last().visit)
        assertNull(match.currentPlayer)
        assertEquals(alex, match.nextStarter)
        assertThrows(IllegalArgumentException::class.java) { Leg(andrew.id, turns + turns.first()) }
    }

    /** A winner does not determine the next starter. The chosen rotation does. */
    @Test
    fun rotationAcrossThreePlayers() {
        val roster = listOf(andrew, alex, sam)
        val rules = X01Rules(startingScore = 40)
        val finish = Visit.DoubleOut(40, 1, 1, Dart(20, 2))
        val first = Leg(alex.id, listOf(Leg.Turn(alex.id, finish)))
        val second = Leg(sam.id, listOf(Leg.Turn(sam.id, finish)))
        val match = Match(roster, listOf(first, second, Leg(andrew.id)), rules)
        assertEquals(andrew, match.currentPlayer)
        assertEquals(alex, match.nextStarter)
        val fixed = Match(roster, listOf(first, Leg(alex.id)), rules.copy(alternateStarts = false))
        assertEquals(alex, fixed.currentPlayer)
        assertEquals(alex, fixed.nextStarter)
    }

    /** A malformed save must never silently credit a different player. */
    @Test
    fun rejectsInvalidOrder() {
        val turn = Leg.Turn(andrew.id, Visit.Score(60))
        assertThrows(IllegalArgumentException::class.java) { Leg(alex.id, listOf(turn)) }
        assertThrows(IllegalArgumentException::class.java) {
            Match(pair, listOf(Leg(andrew.id, listOf(turn, turn))))
        }
        assertThrows(IllegalArgumentException::class.java) {
            Match(pair, listOf(Leg(andrew.id), Leg(alex.id)))
        }
        assertThrows(IllegalArgumentException::class.java) { Match(pair, emptyList()) }
    }

    /** A best-of game has an odd length. A first-to target may be even. */
    @Test
    fun formatsAndBounds() {
        val first = X01Rules(format = X01Rules.Format.FIRST_TO, length = 4, legsPerSetToWin = 3)
        assertEquals(4, first.winsNeeded)
        assertEquals(4, X01Rules(length = 7).winsNeeded)
        assertThrows(IllegalArgumentException::class.java) { X01Rules(length = 4) }
        assertThrows(IllegalArgumentException::class.java) { X01Rules(length = 0) }
        assertThrows(IllegalArgumentException::class.java) { X01Rules(legsPerSetToWin = 0) }
        for (invalid in listOf(1, 1000)) {
            assertThrows(IllegalArgumentException::class.java) { X01Rules(startingScore = invalid) }
        }
        for (score in listOf(2, 170, 301, 501, 701, 999)) {
            assertEquals(score, X01Rules(startingScore = score).startingScore)
        }
    }

    /** A straight checkout closes the leg too. Rotation continues across sets. */
    @Test
    fun setsAreOptionalAndSequential() {
        val rules = X01Rules(60, X01Rule.DOUBLE, X01Rule.STRAIGHT, legsPerSetToWin = 1)
        val one = Leg(andrew.id, listOf(Leg.Turn(andrew.id, Visit.StraightOut(60, 2))))
        val two = Leg(alex.id, setNumber = 2)
        assertEquals(andrew.id, one.winnerId)
        assertEquals(alex, Match(pair, listOf(one, two), rules).currentPlayer)
        assertThrows(IllegalArgumentException::class.java) {
            Match(pair, listOf(one, two), rules.copy(legsPerSetToWin = null))
        }
        assertThrows(IllegalArgumentException::class.java) {
            Match(pair, listOf(one, Leg(alex.id, setNumber = 3)), rules)
        }
        assertThrows(IllegalArgumentException::class.java) { Match(pair, listOf(two), rules) }
        assertThrows(IllegalArgumentException::class.java) { Leg(alex.id, setNumber = 0) }
        assertThrows(IllegalArgumentException::class.java) {
            Match(pair, listOf(one, Leg(alex.id, id = one.id)), rules)
        }
    }

    /** A recorded straight checkout lacks the confirmation required by double-out. */
    @Test
    fun finishMustMatchSetup() {
        val straight = Leg(andrew.id, listOf(Leg.Turn(andrew.id, Visit.StraightOut(40, 2))))
        val double = Leg(andrew.id, listOf(Leg.Turn(andrew.id, Visit.DoubleOut(40, 1, 1))))
        val rules = X01Rules(startingScore = 40)
        assertThrows(IllegalArgumentException::class.java) { Match(pair, listOf(straight), rules) }
        assertThrows(IllegalArgumentException::class.java) {
            Match(pair, listOf(double), rules.copy(finish = X01Rule.STRAIGHT))
        }
    }

    /** Editing the UI's working lists cannot alter an existing match. */
    @Test
    fun inputListsAreCopied() {
        val roster = pair.toMutableList()
        val turns = mutableListOf(Leg.Turn(andrew.id, Visit.Score(100)))
        val legs = mutableListOf(Leg(andrew.id, turns))
        val match = Match(roster, legs)
        roster.clear()
        turns.clear()
        legs.clear()
        assertEquals(pair, match.players)
        assertEquals(1, match.currentLeg.turns.size)
        assertEquals(alex, match.currentPlayer)
    }
}
