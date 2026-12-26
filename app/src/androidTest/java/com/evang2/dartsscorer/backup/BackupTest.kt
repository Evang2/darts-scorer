/* Integration checks use temporary databases so a user's actual games are never affected. */
package com.evang2.dartsscorer.backup

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.room.Room
import com.evang2.dartsscorer.data.*
import com.evang2.dartsscorer.data.local.*
import com.evang2.dartsscorer.domain.model.*
import com.evang2.dartsscorer.domain.stats.*
import java.time.ZoneOffset
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

/** Round-trip the complete JSON format through the Room schema. */
class BackupTest {
    /** @return An independent database for the source or restore destination. */
    private fun db() = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), DartsDatabase::class.java).build()

    /** Two imports must preserve partial games, old attempts and later profile edits. */
    @Test fun mergeTwice() = runBlocking {
        val source = db()
        val dest = db()
        try {
            val a = Player("Ανδρέας", "Ace")
            val b = Player("Alex")
            val repo = MatchRepository(source.matchDao())
            val session = repo.start(listOf(a, b), rules = X01Rules(40, length = 1))
            session.submit(0, 3)
            session.submit(20)
            session.finish(1, 1, Dart(20, 2))
            repo.start(listOf(b)).submit(100)
            val snapshot = source.matchDao().snapshot()
            val archive = decodeBackup(encodeBackup(snapshot))
            assertEquals(snapshot, archive)
            val dao = dest.matchDao()
            assertEquals(2, dao.merge(archive))
            assertEquals(snapshot, dao.snapshot())
            dest.playerDao().save(a.copy(name = "Later").toEntity(System.currentTimeMillis() + 5000))
            assertEquals(0, dao.merge(archive))
            assertEquals("Later", dest.playerDao().find(a.id.toString())?.name)
            assertEquals(1, dao.history().size)
            assertEquals(100, MatchRepository(dao).resumeLatest()!!.state.value.currentLeg.turns.single().visit.points)
            val report = Report(timelines(dao.history(), ZoneOffset.UTC).getValue(a.id))
            assertEquals(25.0, report.doubleRate)
            assertEquals(50.0, report.checkout)
            val text = String(mapOf(a.id.toString() to report).csv("Lifetime"))
            assertTrue(text.contains("Ace"))
            assertTrue(text.contains("Double %"))
            assertTrue(text.contains("Attempt visits"))
            assertTrue(text.contains("Checkout %"))
            assertTrue(mapOf(a.id.toString() to report).pdf("Lifetime").size > 100)
            assertFalse(text.contains("Alex"))
        } finally {
            source.close()
            dest.close()
        }
    }

    /** Do not accept another format or a future schema as an empty restore. */
    @Test fun rejectUnrecognizedDocuments() {
        for (text in listOf("{}", "not JSON", """{"format":"darts-scorer","version":2,"players":[],"games":[]}"""))
            assertTrue(runCatching { decodeBackup(text.toByteArray()) }.isFailure)
    }

    /** A contradictory winner must not insert profiles or partial game rows. */
    @Test fun badWinner() = runBlocking {
        val source = db()
        val dest = db()
        try {
            val player = Player("Robin")
            MatchRepository(source.matchDao()).start(listOf(player))
            val snapshot = source.matchDao().snapshot()
            val game = snapshot.games.single()
            val bad = game.copy(header = game.header.copy(winnerId = player.id.toString()))
            assertTrue(runCatching { dest.matchDao().merge(snapshot.copy(games = listOf(bad))) }.isFailure)
            assertTrue(dest.matchDao().snapshot().players.isEmpty())
        } finally {
            source.close()
            dest.close()
        }
    }
}
