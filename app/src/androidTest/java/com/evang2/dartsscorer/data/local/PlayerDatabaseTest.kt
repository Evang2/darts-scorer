/*
 * Device tests run Room's generated SQL against a temporary file. Each
 * test uses its own filename and never opens or deletes the user's database.
 */
package com.evang2.dartsscorer.data.local

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.evang2.dartsscorer.data.PlayerRepository
import com.evang2.dartsscorer.domain.model.Player
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

/** Verify that profiles remain usable across edits and database restarts. */
@RunWith(AndroidJUnit4::class)
class PlayerDatabaseTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val filename = "players-test-${UUID.randomUUID()}.db"

    /** @return A fresh Room instance pointing to this test's file. */
    private fun open(): DartsDatabase =
        Room.databaseBuilder(context, DartsDatabase::class.java, filename).build()

    /** Remove this test's temporary file after all connections close. */
    @After
    fun cleanUp() {
        context.deleteDatabase(filename)
    }

    /** Reopening the file must preserve all fields, including the original UUID. */
    @Test
    fun survivesReopen() = runBlocking {
        val player = Player("Andrew", "Ace", 0xFF009688.toInt())
        val first = open()
        try {
            PlayerRepository(first.playerDao()).save(player)
        } finally {
            first.close()
        }

        val second = open()
        try {
            val store = PlayerRepository(second.playerDao())
            assertEquals(player, store.find(player.id))
            assertNull(store.find(UUID.randomUUID()))
        } finally {
            second.close()
        }
    }

    /** Keep one subscription open so a stale, one-shot list would fail this test. */
    @Test
    fun observerSeesNewProfile() = runBlocking {
        val db = open()
        try {
            val store = PlayerRepository(db.playerDao())
            val player = Player("Alex")
            val updated = withTimeout(10_000) {
                store.players.onEach { rows ->
                    // Save only after the first empty result so the observer is active.
                    if (rows.isEmpty()) store.save(player)
                }.first { it.isNotEmpty() }
            }
            assertEquals(listOf(player), updated)
        } finally {
            db.close()
        }
    }

    /** An edit replaces one row. A second player with the same name stays separate. */
    @Test
    fun renamePreservesIdentity() = runBlocking {
        val db = open()
        try {
            val store = PlayerRepository(db.playerDao())
            val original = Player("Sam")
            val other = Player("Sam")
            val renamed = original.copy(name = "Andrew", nickname = "Andy")
            store.save(original)
            store.save(other)
            assertEquals(2, store.players.first().size)
            store.save(renamed)
            assertEquals(listOf(renamed, other), store.players.first())
            assertEquals(renamed, store.find(original.id))
        } finally {
            db.close()
        }
    }
}
