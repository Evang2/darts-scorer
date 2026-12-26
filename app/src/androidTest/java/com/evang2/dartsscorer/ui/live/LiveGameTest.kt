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

    @Test fun duplicateRematchAndFailure() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), DartsDatabase::class.java).build()
        try {
            val repo = MatchRepository(db.matchDao())
            val session = repo.start(listOf(Player("Solo")), rules = X01Rules(40, length = 1))
            session.finish(1, 1)
            val stale = LiveGame(repo.load(session.state.value.id)!!, this)
            val game = LiveGame(session, this)
            val opened = mutableListOf<LiveGame>()
            session.undo()
            stale.rematch { opened.add(it) }
            stale.ready()
            assertTrue(stale.entry.value.message.contains("failed"))
            assertTrue(opened.isEmpty())
            session.redo()
            repeat(3) { game.rematch { opened.add(it) } }
            withTimeout(10000) { while (opened.isEmpty()) yield() }
            assertEquals(2, repo.inventory().size)
            assertEquals(session.state.value.players.single(), opened.single().match.value.currentPlayer)
        } finally { db.close() }
    }

    @Test fun shortcutsAndBursts() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), DartsDatabase::class.java).build()
        try {
            val repo = MatchRepository(db.matchDao())
            val players = listOf(Player("A"), Player("B"))
            for (score in listOf(26,41,45,60,85,100)) {
                val game = LiveGame(repo.start(players), this)
                game.digit('1')
                game.digit('8')
                assertEquals("18", game.entry.value.digits)
                game.quick(score, 1000)
                game.quick(score, 1001)
                game.ready()
                game.quick(score, 1150)
                game.ready()
                assertEquals(score, game.match.value.currentLeg.turns.single().visit.points)
                assertEquals(players.last(), game.match.value.currentPlayer)
                assertEquals("", game.entry.value.digits)
                game.undo()
                game.ready()
                assertTrue(game.match.value.currentLeg.turns.isEmpty())
                game.redo()
                game.ready()
                assertEquals(score, game.match.value.currentLeg.turns.single().visit.points)
                val out = LiveGame(repo.start(players, rules = X01Rules(score)), this)
                out.quick(score)
                out.ready()
                assertTrue(out.entry.value.choices.isNotEmpty())
                assertTrue(out.match.value.currentLeg.turns.isEmpty())
                val bust = LiveGame(repo.start(players, rules = X01Rules(2)), this)
                bust.quick(score)
                bust.ready()
                assertTrue(bust.match.value.currentLeg.turns.single().visit is Visit.Bust)
            }
        } finally { db.close() }
    }

    /** The optional selector replaces the old mandatory prompt. Unknown remains distinct from zero. */
    @Test fun optionalMisses() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), DartsDatabase::class.java).build()
        try {
            val repo = MatchRepository(db.matchDao())
            val session = repo.start(listOf(Player("Andrew")), rules = X01Rules(40, length = 1))
            val game = LiveGame(session, this)
            game.quick(0)
            game.ready()
            assertNull(game.match.value.currentLeg.turns.single().missed)
            game.misses(2)
            game.keypad(20)
            game.ready()
            assertEquals(2, game.match.value.currentLeg.turns.last().missed)
            game.keypad(20)
            game.ready()
            assertTrue(game.entry.value.choices.isNotEmpty())
            game.cancel()
            assertEquals(2, game.match.value.currentLeg.turns.size)
        } finally { db.close() }
    }
}
