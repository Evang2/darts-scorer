package com.evang2.dartsscorer.ui.live

import android.content.Context
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.evang2.dartsscorer.data.*
import com.evang2.dartsscorer.data.local.*
import com.evang2.dartsscorer.domain.model.*
import com.evang2.dartsscorer.ui.theme.DartsScorerTheme
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.*

class ScoreboardTest {
    @get:Rule val compose = createComposeRule()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), DartsDatabase::class.java).build()
    private val repo = MatchRepository(db.matchDao())
    private val players = listOf(Player("Alex"), Player("Chris"))

    @After fun close() {
        scope.cancel()
        db.close()
    }

    private fun start(score: Int) = runBlocking {
        LiveGame(repo.start(players, rules = X01Rules(score, length = 1)), scope)
    }

    @Test fun inventoryCanResumeOlderAndInspectWinner() {
        val older = start(501)
        val winner = start(40)
        runBlocking { repo.load(winner.match.value.id)!!.finish(1, 1) }
        start(301)
        var picked: java.util.UUID? = null
        compose.setContent {
            DartsScorerTheme { com.evang2.dartsscorer.ui.setup.AllMatches(repo, {}) { picked = it } }
        }
        compose.waitUntil(10000) { compose.onAllNodesWithText("View match").fetchSemanticsNodes().size >= 2 }
        compose.onAllNodesWithText("View match")[1].performScrollTo().performClick()
        compose.onNodeWithText("ID · ${winner.match.value.id}").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Resume match").assertDoesNotExist()
        compose.onNodeWithText("Hide details").performScrollTo().performClick()
        val list = compose.onNode(hasScrollToIndexAction())
        list.performScrollToIndex(2)
        compose.onAllNodesWithText("View match").onLast().performScrollTo().performClick()
        compose.onNodeWithText("Resume match").performScrollTo().performClick()
        assertEquals(older.match.value.id, picked)
    }

    @Test fun checkoutsCancelAndSetTransitions() {
        val game = runBlocking {
            LiveGame(repo.start(players, rules = X01Rules(40, length = 3, legsPerSetToWin = 1)), scope)
        }
        compose.setContent { DartsScorerTheme { LiveScreen(game, {}) {} } }
        compose.onNodeWithTag("key4").performClick()
        compose.onNodeWithTag("key0").performClick()
        compose.onNodeWithContentDescription("Alex, 0 remaining").assertIsDisplayed()
        compose.onNodeWithText("Submit").performClick()
        compose.waitUntil(10000) { !game.entry.value.busy }
        compose.onNodeWithText("Cancel").performClick()
        compose.onNodeWithContentDescription("Alex, 40 remaining").assertIsDisplayed()
        compose.runOnIdle { game.finish(1, 1, null) }
        compose.waitUntil(10000) { !game.entry.value.busy }
        compose.onNodeWithText("Next leg").performClick()
        compose.waitUntil(10000) { !game.entry.value.busy }
        assertEquals(2, game.match.value.currentLeg.setNumber)
        compose.onNodeWithTag("seat-${players.last().id}").assertIsSelected()
        compose.onNodeWithText("Undo").performClick()
        compose.waitUntil(10000) { !game.entry.value.busy }
        compose.onNodeWithTag("seat-${players.first().id}").assertIsSelected()
        compose.onNodeWithText("Redo").performClick()
        compose.waitUntil(10000) { !game.entry.value.busy }
        compose.onNodeWithTag("seat-${players.last().id}").assertIsSelected()
    }

    @Test fun eightSeatsRevealActiveWithoutChangingRoster() {
        val roster = List(8) { Player("Player $it") }
        val game = runBlocking { LiveGame(repo.start(roster, roster.last().id), scope) }
        compose.setContent { DartsScorerTheme { LiveScreen(game, {}) {} } }
        compose.onNodeWithTag("seat-${roster.last().id}").assertIsSelected().assertIsDisplayed()
        compose.onNodeWithTag("quick26").performClick()
        compose.waitUntil(10000) { !game.entry.value.busy }
        compose.onNodeWithTag("seat-${roster.first().id}").assertIsSelected().assertIsDisplayed()
        assertEquals(roster, game.match.value.players)
    }

    @Test fun stableLayout() {
        var game by mutableStateOf(start(501))
        compose.setContent { DartsScorerTheme { LiveScreen(game, {}) {} } }
        fun bounds() = listOf(
            compose.onNodeWithTag("key1"), compose.onNodeWithTag("key0"),
            compose.onNodeWithText("Submit"), compose.onNodeWithText("No Score / Bust"),
            compose.onNodeWithTag("quick100"), compose.onNodeWithText("Checkout")
        ).map { it.assertIsDisplayed().fetchSemanticsNode().boundsInRoot }
        val baseline = bounds()
        for (score in listOf(301,170,169,100,60,40,32,2)) {
            game = start(score)
            compose.waitForIdle()
            assertEquals(baseline, bounds())
        }
        compose.onNodeWithText("Misses ?").performClick()
        compose.onNodeWithText("Unknown").performClick()
        assertEquals(baseline, bounds())
    }

    @Test fun previewAndSeats() {
        val game = start(501)
        compose.setContent { DartsScorerTheme { LiveScreen(game, {}) {} } }
        val seats = players.map { compose.onNodeWithTag("seat-${it.id}") }
        val first = seats.first().fetchSemanticsNode().boundsInRoot.center.x
        seats.first().assertIsSelected()
        for ((key,left) in listOf(1 to 500,8 to 483,0 to 321)) {
            compose.onNodeWithTag("key$key").performClick()
            compose.onNodeWithContentDescription("Alex, $left remaining").assertIsDisplayed()
        }
        compose.onNodeWithText("Clear").performClick()
        compose.onNodeWithContentDescription("Alex, 501 remaining").assertIsDisplayed()
        assertTrue(game.match.value.currentLeg.turns.isEmpty())
        compose.onNodeWithTag("quick60").performClick()
        compose.waitUntil(10000) { !game.entry.value.busy }
        seats.last().assertIsSelected()
        assertEquals(first, seats.first().fetchSemanticsNode().boundsInRoot.center.x, 2f)
        compose.onNodeWithContentDescription("Alex, 441 remaining").assertIsDisplayed()
    }

    @Test fun rematchKeepsSeats() {
        var game by mutableStateOf(start(40))
        val firstId = game.match.value.id
        compose.setContent {
            DartsScorerTheme { key(game) { LiveScreen(game, { game = it }) {} } }
        }
        compose.runOnIdle { game.finish(1, 1, null) }
        compose.waitUntil(10000) { !game.entry.value.busy }
        compose.onNodeWithText("Done").assertIsDisplayed()
        compose.onNodeWithText("Rematch").performClick()
        compose.waitUntil(10000) { game.match.value.id != firstId }
        val seats = players.map { compose.onNodeWithTag("seat-${it.id}") }
        seats.last().assertIsSelected()
        assertTrue(seats.first().fetchSemanticsNode().boundsInRoot.left < seats.last().fetchSemanticsNode().boundsInRoot.left)
        assertEquals(firstId, runBlocking { repo.history().single().second.id })
    }

    @Test fun winningUndoRequiresConfirmation() {
        val game = start(40)
        compose.setContent { DartsScorerTheme { LiveScreen(game, {}) {} } }
        compose.runOnIdle { game.finish(1, 1, null) }
        compose.waitUntil(10000) { !game.entry.value.busy }
        compose.onNodeWithText("Undo").performClick()
        compose.onNodeWithText("Cancel").performClick()
        assertNotNull(game.match.value.currentLeg.winnerId)
        compose.onNodeWithText("Undo").performClick()
        compose.onNodeWithText("Reopen match").performClick()
        compose.waitUntil(10000) { !game.entry.value.busy }
        assertNull(game.match.value.currentLeg.winnerId)
    }
}
