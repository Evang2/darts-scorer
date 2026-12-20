/*
 * Exercise real Room files, including a version-1 upgrade. Each test opens
 * its own randomly named file and never touches the production database.
 */
package com.evang2.dartsscorer.data.local

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.evang2.dartsscorer.data.MatchRepository
import com.evang2.dartsscorer.data.PlayerRepository
import com.evang2.dartsscorer.domain.model.*
import com.evang2.dartsscorer.domain.x01.Submission
import com.evang2.dartsscorer.domain.x01.X01Engine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

/** Verify that saved games reopen with their original scores and relationships. */
@RunWith(AndroidJUnit4::class)
class MatchDatabaseTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val filename = "matches-test-${UUID.randomUUID()}.db"
    private val andrew = Player("Andrew", "Ace")
    private val alex = Player("Alex")
    private val pair = listOf(andrew, alex)

    /** @param block Run against one database connection, then close it even on failure. */
    private suspend fun withDb(block: suspend (DartsDatabase) -> Unit) {
        val db = Room.databaseBuilder(context, DartsDatabase::class.java, filename).build()
        try {
            block(db)
        } finally {
            db.close()
        }
    }

    /** Delete only this test's file. */
    @After
    fun cleanUp() {
        context.deleteDatabase(filename)
    }

    /** Create the original player table and let the production migration open it. */
    @Test
    fun upgradesVersionOne() = runBlocking {
        // Use the same SQL as the version-1 schema and an existing profile.
        val old = context.openOrCreateDatabase(filename, 0, null)
        try {
            old.execSQL("""CREATE TABLE players (id TEXT NOT NULL, name TEXT NOT NULL,
                nickname TEXT, avatar_argb INTEGER NOT NULL, updated_at_ms INTEGER NOT NULL,
                PRIMARY KEY(id))""")
            old.execSQL("INSERT INTO players VALUES ('${andrew.id}', 'Andrew', 'Ace', ${andrew.avatarArgb}, 1)")
            old.execSQL("PRAGMA user_version = 1")
        } finally {
            old.close()
        }
        withDb { db ->
            assertEquals(andrew, PlayerRepository(db.playerDao()).find(andrew.id))
            val repo = MatchRepository(db.matchDao())
            repo.start(pair)
            assertNotNull(repo.resumeLatest())
        }
    }

    /** Reopen after a score, a manual zero and a detected bust. */
    @Test
    fun resumeMidLeg() = runBlocking {
        val rules = X01Rules(startingScore = 100, alternateStarts = false)
        val id = UUID.randomUUID()
        withDb { db ->
            val repo = MatchRepository(db.matchDao())
            assertNull(repo.resumeLatest())
            assertNull(repo.load(id))
            val game = repo.start(pair, alex.id, rules)
            game.submit(40)
            game.submit(0)
            game.submit(61)
            assertTrue(game.submit(179) is Submission.Invalid)
            PlayerRepository(db.playerDao()).save(alex.copy(name = "Alexandra"))
        }
        withDb { db ->
            val game = checkNotNull(MatchRepository(db.matchDao()).resumeLatest())
            val match = game.state.value
            assertEquals(pair, match.players)
            assertEquals(rules, match.rules)
            assertEquals(andrew, match.currentPlayer)
            assertEquals(60, X01Engine(match).remaining(alex))
            assertEquals(100, X01Engine(match).remaining(andrew))
            assertEquals(listOf(Visit.Score(40), Visit.NoScoreOrBust, Visit.Bust(61)),
                match.currentLeg.turns.map { it.visit })
            assertEquals("Alexandra", PlayerRepository(db.playerDao()).find(alex.id)?.name)
            assertTrue(game.undo())
            assertEquals(alex, game.state.value.currentPlayer)
            assertTrue(game.redo())
        }
    }

    /** An unconfirmed score of 60 never wins. Only the reported D20 is stored. */
    @Test
    fun checkoutDoesNotInventDarts() = runBlocking {
        val finish = Dart(20, 2)
        withDb { db ->
            val repo = MatchRepository(db.matchDao())
            val game = repo.start(pair, rules = X01Rules(60, length = 1))
            val id = game.state.value.id
            assertTrue(game.submit(60) is Submission.NeedsCheckout)
            assertTrue(checkNotNull(repo.load(id)).state.value.currentLeg.turns.isEmpty())
            game.finish(3, 2, finish)
            assertNull(repo.resumeLatest())
            val saved = checkNotNull(repo.load(id))
            val match = saved.state.value
            assertEquals(andrew.id, X01Engine(match).standings.matchWinnerId)
            assertEquals(Visit.DoubleOut(60, 3, 2, finish), match.currentLeg.turns.single().visit)
            val actual = db.matchDao().knownDarts(id.toString()).single()
            assertEquals(3, actual.dartNumber)
            assertEquals(finish, Dart(actual.number, actual.multiplier))
            assertTrue(saved.undo())
            assertTrue(db.matchDao().knownDarts(id.toString()).isEmpty())
            assertNotNull(repo.resumeLatest())
            assertTrue(saved.redo())
            assertEquals(1, db.matchDao().knownDarts(id.toString()).size)
        }
    }

    /** Undo a checkout after advancing, then restore both the win and the new leg. */
    @Test
    fun historyAcrossSets() = runBlocking {
        val rules = X01Rules(40, length = 3, legsPerSetToWin = 1)
        withDb { db ->
            val game = MatchRepository(db.matchDao()).start(pair, rules = rules)
            game.finish(1, 1)
            assertTrue(game.nextLeg())
            game.submit(10)
        }
        withDb { db ->
            val repo = MatchRepository(db.matchDao())
            val game = checkNotNull(repo.resumeLatest())
            val second = game.state.value.currentLeg
            assertEquals(2, second.setNumber)
            assertEquals(alex.id, second.starterId)
            assertTrue(game.undo())
            assertTrue(game.undo())
            assertEquals(1, checkNotNull(repo.resumeLatest()).state.value.legs.size)
            assertTrue(game.redo())
            assertTrue(game.redo())
            val restored = checkNotNull(repo.resumeLatest()).state.value
            assertEquals(second.id, restored.currentLeg.id)
            assertEquals(30, X01Engine(restored).remaining(alex))
            assertEquals(1, X01Engine(restored).standings.sets[andrew.id])
            assertTrue(db.matchDao().knownDarts(restored.id.toString()).isEmpty())
        }
    }

    /** A stale screen must not overwrite a newer turn or publish a rejected change. */
    @Test
    fun staleWriter() = runBlocking {
        withDb { db ->
            val repo = MatchRepository(db.matchDao())
            val active = repo.start(pair)
            val stale = checkNotNull(repo.resumeLatest())
            active.submit(100)
            val error = runCatching { stale.submit(60) }.exceptionOrNull()
            assertTrue(error is IllegalStateException)
            assertTrue(stale.state.value.currentLeg.turns.isEmpty())
            val resumed = checkNotNull(repo.resumeLatest())
            assertEquals(401, X01Engine(resumed.state.value).remaining(andrew))
        }
    }

    /** A failure after updating the header must roll back that update too. */
    @Test
    fun failedEditRollsBackRevision() = runBlocking {
        withDb { db ->
            val repo = MatchRepository(db.matchDao())
            val game = repo.start(pair)
            val snapshot = game.state.value
            val dao = db.matchDao()
            val old = checkNotNull(dao.load(snapshot.id.toString()))
            // Attempt two turns in one command. This is invalid after the revision update.
            val invalid = X01Engine(snapshot)
            invalid.submit(100)
            invalid.submit(60)
            val failure = runCatching { dao.commit(old, invalid.match, 1L) }.exceptionOrNull()
            assertTrue(failure is IllegalStateException)
            val restored = checkNotNull(dao.load(snapshot.id.toString()))
            assertEquals(old.revision, restored.revision)
            assertTrue(restored.match.currentLeg.turns.isEmpty())
            assertTrue(game.submit(100) is Submission.Recorded)
        }
    }

    /** Clearing redo only after a committed edit also protects against accidental taps. */
    @Test
    fun redoSurvivesInvalidInput() = runBlocking {
        withDb { db ->
            val repo = MatchRepository(db.matchDao())
            val game = repo.start(pair, rules = X01Rules(60))
            game.submit(20)
            assertTrue(game.undo())
            assertTrue(game.submit(179) is Submission.Invalid)
            assertTrue(game.submit(60) is Submission.NeedsCheckout)
            assertTrue(game.canRedo)
            assertTrue(game.redo())
            assertTrue(game.undo())
            game.submit(0)
            assertFalse(game.canRedo)
            val restored = checkNotNull(repo.resumeLatest()).state.value
            assertEquals(Visit.NoScoreOrBust, restored.currentLeg.turns.single().visit)
        }
    }

    /** Finishing one game leaves another resumable with its own rules and history. */
    @Test
    fun separateMatches() = runBlocking {
        withDb { db ->
            val repo = MatchRepository(db.matchDao())
            val first = repo.start(pair, rules = X01Rules(301, entry = X01Rule.DOUBLE))
            first.submit(40)
            val second = repo.start(pair, rules = X01Rules(60, finish = X01Rule.STRAIGHT, length = 1))
            assertEquals(second.state.value.id, repo.unfinishedIds.first().first())
            second.finish(1)
            assertEquals(listOf(first.state.value.id), repo.unfinishedIds.first())
            val reopened = checkNotNull(repo.load(second.state.value.id))
            assertEquals(Visit.StraightOut(60, 1), reopened.state.value.currentLeg.turns.single().visit)
            val running = checkNotNull(repo.resumeLatest())
            assertTrue(running.submit(0) is Submission.Recorded)
            assertTrue(running.submit(1) is Submission.Recorded)
        }
    }

    /** Null from older visits must remain distinct from zero through undo, replay and reload. */
    @Test
    fun analyticsRoundTrip() = runBlocking {
        withDb { db ->
            val repo = MatchRepository(db.matchDao())
            val game = repo.start(listOf(andrew), rules = X01Rules(40, length = 1))
            game.submit(0, 3)
            assertTrue(game.undo())
            assertTrue(game.redo())
            game.submit(20, 2)
            assertTrue(repo.history().isEmpty())
            game.finish(1, 1, Dart(10, 2))
            val saved = repo.history().single().second
            assertEquals(listOf(3, 2, null), saved.currentLeg.turns.map { it.missed })
            assertTrue(game.undo())
            assertTrue(repo.history().isEmpty())
        }
    }

    /** Unknown attempts belong to the selected player even when an opponent started. */
    @Test fun recoverMisses() = runBlocking {
        withDb { db ->
            val repo = MatchRepository(db.matchDao())
            val session = repo.start(pair, alex.id, X01Rules(40, length = 1))
            session.submit(0)
            session.submit(20)
            session.submit(0)
            session.finish(1, 1, Dart(10, 2))
            val rows = com.evang2.dartsscorer.domain.stats.timelines(repo.history(), java.time.ZoneOffset.UTC)
            val leg = rows.getValue(andrew.id).single().legs.single()
            assertEquals(1, leg.samples.first().position)
            assertTrue(runCatching { repo.correct(leg, 1, 4) }.isFailure)
            repo.correct(leg, 1, 2)
            assertTrue(runCatching { repo.correct(leg, 1, 0) }.isFailure)
            val updated = com.evang2.dartsscorer.domain.stats.timelines(repo.history(), java.time.ZoneOffset.UTC)
            val report = com.evang2.dartsscorer.domain.stats.Report(updated.getValue(andrew.id))
            assertEquals(100.0 / 3, report.checkout!!, .0001)
            assertEquals(2, com.evang2.dartsscorer.domain.stats.Report(updated.getValue(alex.id)).missing)
        }
    }
}
