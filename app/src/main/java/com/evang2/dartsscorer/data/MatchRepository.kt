/*
 * Entry point for starting and resuming X01 games. Each session saves changes
 * before exposing the new scoreboard, so a failed write cannot lose a turn.
 */
package com.evang2.dartsscorer.data

import com.evang2.dartsscorer.data.local.MatchDao
import com.evang2.dartsscorer.data.local.SavedMatch
import com.evang2.dartsscorer.domain.model.*
import com.evang2.dartsscorer.domain.x01.Submission
import com.evang2.dartsscorer.domain.x01.X01Engine
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID

/**
 * @param dao Room operations supplied by the application's database.
 */
class MatchRepository(private val dao: MatchDao) {
    /** @param leg Selected historical leg. @param position Original turn index. @param count Confirmed misses. */
    suspend fun correct(leg: com.evang2.dartsscorer.domain.stats.LegLine, position: Int, count: Int) =
        dao.correct(leg.game.match.id.toString(), leg.id.toString(), leg.leg.id.toString(), position, count)

    suspend fun inventory() = dao.inventory()
    suspend fun readHistory() = dao.readHistory()

    /** @return Start timestamps and completed matches for local analysis. */
    suspend fun history(): List<Pair<Long, Match>> = dao.history()

    /** Most recently played unfinished game first. Finished games remain available by ID. */
    val unfinishedIds: Flow<List<UUID>> = dao.unfinished().map { rows ->
        rows.map { UUID.fromString(it.id) }
    }

    /**
     * @param players Players in throwing order.
     * @param firstThrowerId Optional starting profile.
     * @param rules Chosen format and scoring rules.
     * @return Saved session, recoverable even before the first score is entered.
     */
    suspend fun start(
        players: List<Player>,
        firstThrowerId: UUID? = null,
        rules: X01Rules = X01Rules()
    ): MatchSession {
        val match = Match.start(players, firstThrowerId, rules)
        dao.create(match, System.currentTimeMillis())
        return MatchSession(dao, SavedMatch(match, 0))
    }

    /**
     * @param id Match UUID.
     * @return Session with all committed visits, or null if the ID does not exist.
     */
    suspend fun load(id: UUID): MatchSession? =
        dao.load(id.toString())?.let { MatchSession(dao, it) }

    /** @return The most recent game still in progress, or null when none are left. */
    suspend fun resumeLatest(): MatchSession? =
        unfinishedIds.first().firstOrNull()?.let { load(it) }
}

/**
 * Serializes edits to a single match. Only accepted changes go to Room.
 *
 * @param dao Database transactions for this game.
 * @param initial Match and revision read together from disk.
 */
class MatchSession internal constructor(private val dao: MatchDao, initial: SavedMatch) {
    /** Prevent overlapping button presses from writing the same revision simultaneously. */
    private val lock = Mutex()

    /** Local revision is updated only after the transaction succeeds. */
    private var revision = initial.revision

    /** This engine owns the session's in-memory redo stack. */
    private var engine = X01Engine(initial.match)

    private var successor: MatchSession? = null

    /** Repeated requests from one result screen share its persisted successor. */
    suspend fun rematch(): MatchSession = lock.withLock {
        successor?.let { return@withLock it }
        check(engine.standings.matchWinnerId != null)
        val next = engine.match.rematch()
        dao.rematch(engine.match.id.toString(), revision, next, System.currentTimeMillis())
        MatchSession(dao, SavedMatch(next, 0)).also { successor = it }
    }

    /** A private emitter prevents the UI from changing a score without saving it. */
    private val snapshots = MutableStateFlow(initial.match)

    /** Latest committed match. New collectors immediately receive the last saved state. */
    val state: StateFlow<Match> = snapshots.asStateFlow()

    /** Redo is available until a replacement score or a new session. */
    val canRedo: Boolean get() = engine.canRedo

    /**
     * @param missed Reported misses on an unsuccessful visit.
     * @param total Credited visit score. Zero is the one-tap No score or bust button.
     * @return Accepted visit, validation error or a request for checkout details.
     */
    suspend fun submit(total: Int, missed: Int? = null): Submission = edit { submit(total, missed) }

    /**
     * @param dartsThrown The dart that finished the leg.
     * @param doubleAttempts Includes the winning double. Omit for straight-out.
     * @param finishingDouble Optional actual winning segment.
     * @return Checkout result using the same rules as the scoring engine.
     */
    suspend fun finish(
        dartsThrown: Int,
        doubleAttempts: Int? = null,
        finishingDouble: Dart? = null
    ): Submission = edit { finish(dartsThrown, doubleAttempts, finishingDouble) }

    /** @return True when a new leg was started and saved. */
    suspend fun nextLeg(): Boolean = edit { nextLeg() }

    /** @return True when the previous visit was removed, even after reopening the match. */
    suspend fun undo(): Boolean = edit { undo() }

    /** @return True when a visit undone in the current session was restored. */
    suspend fun redo(): Boolean = edit { redo() }

    /**
     * @param command One engine action executed on an independent copy.
     * @return Engine result after any change is durably saved. Storage errors propagate.
     */
    private suspend fun <T> edit(command: X01Engine.() -> T): T = lock.withLock {
        check(successor == null) { "Previous match is closed" }
        val candidate = engine.fork()
        val result = candidate.command()
        // Invalid input and an unconfirmed checkout leave the original object untouched.
        if (candidate.match !== engine.match) {
            revision = dao.commit(
                SavedMatch(engine.match, revision), candidate.match, System.currentTimeMillis()
            )
            engine = candidate
            snapshots.value = candidate.match
        }
        result
    }
}
