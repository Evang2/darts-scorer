/* Exercise scoreboard commands against isolated Room storage, never the player's real files. */
package com.evang2.dartsscorer.ui.live

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.room.Room
import com.evang2.dartsscorer.data.*
import com.evang2.dartsscorer.data.local.*
import com.evang2.dartsscorer.domain.model.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Test

/** Round-trip an actual double-out through the same command path as the keypad. */
class LiveGameTest {
    /** Wait for Room's commit before inspecting the board. */
    private suspend fun LiveGame.ready() {
        withTimeout(10000) { entry.first { !it.busy } }
    }

    /** Zero, cancel, checkout, undo, redo and resume must all agree on the visit history. */
    @Test fun thirdDartWin() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), DartsDatabase::class.java).build()
        try {
            val repo = MatchRepository(db.matchDao())
            val player = Player("Andrew")
            PlayerRepository(db.playerDao()).save(player)
            val game = LiveGame(repo.start(listOf(player), rules = X01Rules(60)), this)
            game.misses(2)
            game.submit(0)
            game.ready()
            assertTrue(game.entry.value.choices.isEmpty())
            assertNull(game.entry.value.missed)
            assertEquals(2, game.match.value.currentLeg.turns.single().missed)
            assertEquals(Visit.NoScoreOrBust, game.match.value.currentLeg.turns.single().visit)
            game.submit(60)
            game.ready()
            assertTrue(game.entry.value.choices.isNotEmpty())
            game.cancel()
            assertEquals(1, game.match.value.currentLeg.turns.size)
            game.submit(60)
            game.ready()
            game.finish(3, 2, Dart(20, 2))
            game.ready()
            assertEquals(player.id, game.match.value.currentLeg.winnerId)
            game.undo()
            game.ready()
            assertNull(game.match.value.currentLeg.winnerId)
            assertTrue(game.entry.value.redo)
            game.redo()
            game.ready()
            val leg = requireNotNull(repo.resumeLatest()).state.value.currentLeg
            assertEquals(Visit.DoubleOut(60, 3, 2, Dart(20, 2)), leg.turns.last().visit)
            assertEquals("30.00", average(leg.turns.map { it.visit }))
            game.next()
            game.ready()
            assertEquals(2, game.match.value.legs.size)
        } finally {
            db.close()
        }
    }

    /** A normal failed checkout waits for the user's count, while the zero shortcut stays immediate. */
    @Test fun missedPrompt() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), DartsDatabase::class.java).build()
        try {
            val repo = MatchRepository(db.matchDao())
            val session = repo.start(listOf(Player("Andrew")), rules = X01Rules(40, length = 1))
            val game = LiveGame(session, this)
            game.submit(0)
            game.ready()
            assertNull(game.entry.value.pending)
            game.keypad(20)
            assertEquals(20, game.entry.value.pending)
            assertEquals(1, game.match.value.currentLeg.turns.size)
            game.cancel()
            game.keypad(20)
            game.confirmMisses(2)
            game.ready()
            assertEquals(2, game.match.value.currentLeg.turns.last().missed)
            game.keypad(20)
            game.ready()
            assertTrue(game.entry.value.choices.isNotEmpty())
            assertNull(game.entry.value.pending)
        } finally { db.close() }
    }
}
