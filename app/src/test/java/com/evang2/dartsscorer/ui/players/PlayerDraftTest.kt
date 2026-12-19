/* Checks how form data becomes a domain profile without needing Android or Room. */
package com.evang2.dartsscorer.ui.players

import com.evang2.dartsscorer.domain.model.Player
import org.junit.Assert.*
import org.junit.Test

/** Protects the identity and validation rules shared with profile storage. */
class PlayerDraftTest {
    /** Renaming a player must keep existing matches linked to the same ID. */
    @Test fun renameKeepsIdentity() {
        val player = Player("Andrew")
        val edited = player.toDraft().copy(name = " Andreas ", nickname = " Ace ", colour = -1)
        assertTrue(edited.editing)
        assertEquals(player.copy(name = "Andreas", nickname = "Ace", avatarArgb = -1), edited.toPlayer())
    }

    /** Clearing the nickname restores the full name on the scoreboard. */
    @Test fun clearNickname() {
        val edited = Player("Andrew", "Ace").toDraft().copy(nickname = "  ").toPlayer()
        assertNull(edited.nickname)
        assertEquals("Andrew", edited.displayName)
    }

    /** The domain still rejects empty names if the UI check is bypassed. */
    @Test(expected = IllegalArgumentException::class)
    fun blankNameRejected() {
        PlayerDraft(name = "  ").toPlayer()
    }

    /** Names are not unique, so two teammates with the same name need separate IDs. */
    @Test fun sameNameDifferentPeople() {
        assertNotEquals(PlayerDraft(name = "Alex").id, PlayerDraft(name = "Alex").id)
    }
}
