/* Exercises the Compose editor on a device without writing to the user's database. */
package com.evang2.dartsscorer.ui.players

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.evang2.dartsscorer.domain.model.Player
import com.evang2.dartsscorer.ui.theme.DartsScorerTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

/** Verifies the editor through taps and keyboard input. */
class PlayersScreenTest {
    /** Hosts a fresh composition for each test. */
    @get:Rule val compose = createComposeRule()

    /** The form should prevent an accidental empty profile. */
    @Test fun saveNeedsName() {
        val draft = mutableStateOf<PlayerDraft?>(null)
        compose.setContent {
            DartsScorerTheme {
                PlayersScreen(PlayersState(emptyList(), draft.value), { draft.value = it }, {}, {})
            }
        }
        compose.onNodeWithText("Add player", substring = true).performClick()
        compose.onNodeWithText("Save").assertIsNotEnabled()
        compose.onAllNodes(hasSetTextAction())[0].performTextInput("Andrew")
        compose.onNodeWithText("Save").assertIsEnabled()
    }

    /** Cancelling an edit must leave the saved player alone. */
    @Test fun cancelEdit() {
        val player = Player("Andrew")
        val draft = mutableStateOf<PlayerDraft?>(null)
        compose.setContent {
            DartsScorerTheme {
                PlayersScreen(PlayersState(listOf(player), draft.value),
                    { draft.value = it }, { fail("Unexpected save") }, {})
            }
        }
        compose.onNodeWithText("Andrew").performClick()
        compose.runOnIdle { assertEquals(player.id, draft.value?.id) }
        compose.onNodeWithText("Cancel").performClick()
        compose.runOnIdle { assertNull(draft.value) }
        compose.onNodeWithText("Andrew").assertIsDisplayed()
    }
}
