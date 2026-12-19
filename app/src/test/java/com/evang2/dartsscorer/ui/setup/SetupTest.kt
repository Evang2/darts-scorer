/* Local tests for match configuration before a game reaches Room. */
package com.evang2.dartsscorer.ui.setup

import com.evang2.dartsscorer.domain.model.*
import org.junit.Assert.*
import org.junit.Test
import java.util.UUID

/** Verify that editor choices reach the domain without losing their meaning. */
class SetupTest {
    /** Open with the standard format and a double finish. */
    @Test fun defaults() {
        assertEquals(X01Rules(), Setup().validated())
    }

    /** Reject an incomplete score and both out-of-range boundaries. */
    @Test fun scores() {
        for (text in listOf("", "1", "1000")) assertNull(Setup(score = text).validated())
        assertEquals(170, Setup(score = "170").validated()?.startingScore)
    }

    /** Even targets work only in first-to mode. */
    @Test fun sets() {
        val form = Setup(length = "2", perSet = "3")
        assertNull(form.validated())
        val first = form.copy(rules = X01Rules(format = X01Rules.Format.FIRST_TO))
        assertEquals(2, first.validated()?.winsNeeded)
        assertEquals(3, first.validated()?.legsPerSetToWin)
        assertNull(first.copy(perSet = "0").validated())
    }

    /** Removing the chosen starter must leave a valid default order. */
    @Test fun starter() {
        val a = Player("A")
        val b = Player("B")
        val form = Setup().toggle(b.id).toggle(a.id).copy(first = a.id)
        assertEquals(listOf(b.id, a.id), form.seats)
        assertEquals(a.id, Match.start(listOf(b, a), form.first).legs.first().starterId)
        assertNull(form.toggle(a.id).first)
    }

    /** Refuse a ninth seat even if a tap reaches the model. */
    @Test fun limit() {
        val full = Setup(seats = List(8) { UUID.randomUUID() })
        assertEquals(full, full.toggle(UUID.randomUUID()))
    }
}
