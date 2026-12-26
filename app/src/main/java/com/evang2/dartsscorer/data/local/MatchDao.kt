/*
 * Each accepted command is one transaction. Normal scoring appends one visit.
 * Undo removes only the last turn and optionally the empty leg after it.
 */
package com.evang2.dartsscorer.data.local

import androidx.room.*
import com.evang2.dartsscorer.domain.model.*
import com.evang2.dartsscorer.domain.x01.X01Engine
import kotlinx.coroutines.flow.Flow

/**
 * @property match One consistent match snapshot.
 * @property revision Version read with the snapshot, used to reject stale writes.
 */
data class SavedMatch(val match: Match, val revision: Long)

data class MatchSummary(val header: MatchEntity, val roster: List<MatchPlayerEntity>)
data class HistoryRead(val games: List<Pair<Long, Match>>, val unreadable: List<String>)

/** The transaction methods own all changes to match history. */
@Dao
abstract class MatchDao {
    /** Fill only an unreported non-winner. Both player and leg are required for shared games. */
    @Query("""UPDATE visits SET doubleAttempts = :count
        WHERE legId = :leg AND position = :position AND playerId = :player
        AND doubleAttempts IS NULL AND kind IN ('score','zero','bust')""")
    protected abstract suspend fun fill(leg: String, position: Int, player: String, count: Int): Int

    /**
     * @param matchId Completed game to correct.
     * @param playerId Owner of the visit.
     * @param legId Stable leg ID.
     * @param position Turn index across the whole roster.
     * @param count Explicit missed attempts, including a confirmed zero.
     */
    @Transaction
    open suspend fun correct(matchId: String, playerId: String, legId: String, position: Int, count: Int) {
        val row = requireNotNull(header(matchId))
        require(row.winnerId != null)
        val match = requireNotNull(load(matchId)).match
        val player = match.players.first { it.id.toString() == playerId }
        val game = com.evang2.dartsscorer.domain.stats.Game(java.time.LocalDate.now(), match)
        val leg = com.evang2.dartsscorer.domain.stats.Result(game, player.id).legs.first { it.leg.id.toString() == legId }
        val visit = leg.samples.first { it.position == position }
        require(visit.attempts == null && count in 0..visit.limit)
        check(fill(legId, position, playerId, count) == 1)
        check(advance(matchId, row.revision, row.winnerId, System.currentTimeMillis()) == 1)
    }

    /** @return Every profile, including players with no games. */
    @Query("SELECT * FROM players ORDER BY id")
    protected abstract suspend fun profiles(): List<PlayerEntity>

    /** @return All sessions in stable order so same-day games retain their sequence. */
    @Query("SELECT * FROM matches ORDER BY startedAt, rowid")
    protected abstract suspend fun allGames(): List<MatchEntity>

    @Query("SELECT * FROM match_players ORDER BY matchId, seat")
    protected abstract suspend fun seats(): List<MatchPlayerEntity>

    @Transaction
    open suspend fun inventory(): List<MatchSummary> {
        val players = seats().groupBy { it.matchId }
        return allGames().asReversed().map { MatchSummary(it, players[it.id].orEmpty()) }
    }

    private suspend fun rows(row: MatchEntity) = GameRows(
        row, roster(row.id), legs(row.id), turns(row.id), knownDarts(row.id)
    )

    /** Compare preserved facts, ignoring device-specific edit times and revision counters. */
    @Transaction
    open suspend fun conflicts(archive: Archive): List<String> = archive.games.mapNotNull { incoming ->
        val other = incoming.header
        val local = header(other.id) ?: return@mapNotNull null
        val normalized = local.copy(updatedAt = other.updatedAt, revision = other.revision)
        val saved = rows(normalized)
        other.id.takeIf {
            saved.copy(darts = incoming.darts) != incoming || saved.darts.toSet() != incoming.darts.toSet()
        }
    }

    /** @return One coherent backup across all tables. */
    @Transaction
    open suspend fun snapshot(): Archive = Archive(profiles(), allGames().map { row ->
        val id = row.id
        GameRows(row, roster(id), legs(id), turns(id), knownDarts(id))
    })

    /** @param row A newer edit of an existing profile. Upsert preserves foreign keys. */
    @Upsert
    protected abstract suspend fun mergeProfile(row: PlayerEntity)

    /** @param archive Validated source. @return Number of newly inserted matches. */
    @Transaction
    open suspend fun merge(archive: Archive): Int {
        archive.validate()
        val local = profiles().associateBy { it.id }
        for (p in archive.players) {
            if ((local[p.id]?.updatedAtMillis ?: -1L) < p.updatedAtMillis) mergeProfile(p)
        }
        var added = 0
        for (rows in archive.games) {
            // Never replace a local match. Divergent undo histories cannot safely be combined.
            if (header(rows.header.id) != null) continue
            insertMatch(rows.header)
            insertRoster(rows.roster)
            rows.legs.forEach { insertLeg(it) }
            rows.visits.forEach { insertVisit(it) }
            rows.darts.forEach { insertDart(it) }
            added++
        }
        return added
    }
    /** @return Finished games in stable chronological order, excluding abandoned sessions. */
    @Query("SELECT * FROM matches WHERE winnerId IS NOT NULL ORDER BY startedAt, rowid")
    protected abstract suspend fun completed(): List<MatchEntity>

    /** Isolate decoding failures only. Database and cancellation failures propagate. */
    @Transaction
    open suspend fun readHistory(): HistoryRead {
        val bad = mutableListOf<String>()
        val valid = completed().mapNotNull { header ->
            val rows = rows(header)
            try {
                header.startedAt to rows.checkedMatch()
            } catch (_: IllegalArgumentException) {
                bad.add(header.id)
                null
            } catch (_: IllegalStateException) {
                bad.add(header.id)
                null
            }
        }
        return HistoryRead(valid, bad)
    }

    /** Exports must never silently omit a damaged game. */
    @Transaction
    open suspend fun history(): List<Pair<Long, Match>> = readHistory().also {
        check(it.unreadable.isEmpty()) { "Incomplete history" }
    }.games

    /** @return Unfinished matches, most recently edited first. */
    @Query("SELECT * FROM matches WHERE winnerId IS NULL ORDER BY updatedAt DESC, rowid DESC")
    abstract fun unfinished(): Flow<List<MatchEntity>>

    /**
     * @param id Match UUID.
     * @return The matching header, including completed games.
     */
    @Query("SELECT * FROM matches WHERE id = :id")
    protected abstract suspend fun header(id: String): MatchEntity?

    /**
     * @param id Match UUID.
     * @return Roster ordered by seat, never by name.
     */
    @Query("SELECT * FROM match_players WHERE matchId = :id ORDER BY seat")
    protected abstract suspend fun roster(id: String): List<MatchPlayerEntity>

    /**
     * @param id Match UUID.
     * @return All legs in throwing order.
     */
    @Query("SELECT * FROM legs WHERE matchId = :id ORDER BY position")
    protected abstract suspend fun legs(id: String): List<LegEntity>

    /**
     * @param id Match UUID.
     * @return Visits in leg and turn order in one query.
     */
    @Query("""SELECT v.* FROM visits v JOIN legs l ON l.id = v.legId
              WHERE l.matchId = :id ORDER BY l.position, v.position""")
    protected abstract suspend fun turns(id: String): List<VisitEntity>

    /**
     * @param id Match UUID.
     * @return Known hits only, including confirmed finishing doubles.
     */
    @Query("SELECT d.* FROM darts d JOIN legs l ON l.id = d.legId WHERE l.matchId = :id")
    abstract suspend fun knownDarts(id: String): List<DartEntity>

    /**
     * @param id Match UUID.
     * @return One consistent version or null if no such match exists.
     */
    @Transaction
    open suspend fun load(id: String): SavedMatch? {
        val row = header(id) ?: return null
        return SavedMatch(rows(row).checkedMatch(), row.revision)
    }

    /** @param row New header. Duplicate match IDs must never overwrite history. */
    @Insert
    protected abstract suspend fun insertMatch(row: MatchEntity)

    /** @param rows New profiles. Do not overwrite any existing profile from an older snapshot. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    protected abstract suspend fun ensureProfiles(rows: List<PlayerEntity>)

    /** @param rows Player identities and display details at game start. */
    @Insert
    protected abstract suspend fun insertRoster(rows: List<MatchPlayerEntity>)

    /** @param row New leg including the starter and set number. */
    @Insert
    protected abstract suspend fun insertLeg(row: LegEntity)

    /** @param row Completed visit. */
    @Insert
    protected abstract suspend fun insertVisit(row: VisitEntity)

    /** @param row One actually reported dart. */
    @Insert
    protected abstract suspend fun insertDart(row: DartEntity)

    /**
     * @param id UUID of the empty leg to remove when undo crosses a leg boundary.
     * @return Number of empty legs removed, expected to equal one.
     */
    @Query("DELETE FROM legs WHERE id = :id AND NOT EXISTS (SELECT 1 FROM visits WHERE legId = :id)")
    protected abstract suspend fun removeEmptyLeg(id: String): Int

    /**
     * @param id Leg UUID.
     * @param position Turn being undone. Its known darts are removed by the foreign key.
     * @return Number of visits removed, expected to be exactly one.
     */
    @Query("DELETE FROM visits WHERE legId = :id AND position = :position")
    protected abstract suspend fun removeVisit(id: String, position: Int): Int

    /**
     * @param id Match to update.
     * @param expected Revision the engine edited.
     * @param winner Null when unfinished, including after undoing a match win.
     * @param now Current time in Unix milliseconds.
     * @return One on success, zero if another session already saved a newer revision.
     */
    @Query("""UPDATE matches SET updatedAt = :now, winnerId = :winner, revision = revision + 1
              WHERE id = :id AND revision = :expected""")
    protected abstract suspend fun advance(id: String, expected: Long, winner: String?, now: Long): Int

    /**
     * @param match Match containing a new empty leg.
     * @param now Creation time in Unix milliseconds.
     */
    @Transaction
    open suspend fun create(match: Match, now: Long) {
        require(match.legs.size == 1 && match.currentLeg.turns.isEmpty())
        val profiles = match.players.map { it.toEntity(now) }
        ensureProfiles(profiles)
        insertMatch(match.header(now))
        insertRoster(profiles.mapIndexed { seat, row ->
            MatchPlayerEntity(match.id.toString(), seat, row.id, row.name, row.nickname, row.avatarArgb)
        })
        insertLeg(match.lastLegRow())
    }

    /** Reject a stale result if another session has reopened or corrected it. */
    @Transaction
    open suspend fun rematch(source: String, revision: Long, next: Match, now: Long) {
        val previous = requireNotNull(header(source))
        check(previous.revision == revision && previous.winnerId != null)
        create(next, now)
    }

    /**
     * @param before Last saved snapshot, including the expected revision.
     * @param after Engine state after precisely one accepted command.
     * @param now Save time in Unix milliseconds.
     * @return New revision. Any failed write rolls back the complete edit.
     */
    @Transaction
    open suspend fun commit(before: SavedMatch, after: Match, now: Long): Long {
        val old = before.match
        require(old.id == after.id && old.rules == after.rules && old.players == after.players)
        val winner = X01Engine(after).standings.matchWinnerId?.toString()
        check(advance(old.id.toString(), before.revision, winner, now) == 1) {
            "The match changed elsewhere. Reload it before scoring again."
        }

        // A checkout followed by Next leg can be undone or redone in one step.
        // Compare the last shared leg, even when the newer snapshot has one fewer leg.
        val delta = after.legs.size - old.legs.size
        require(delta in -1..1)
        val shared = minOf(old.legs.lastIndex, after.legs.lastIndex)
        val previous = old.legs[shared]
        val current = after.legs[shared]
        require(previous.id == current.id)
        val legId = current.id.toString()
        if (delta < 0) check(removeEmptyLeg(old.currentLeg.id.toString()) == 1)

        when (current.turns.size - previous.turns.size) {
            -1 -> check(removeVisit(legId, previous.turns.lastIndex) == 1)
            0 -> check(delta == 1)
            1 -> {
                val turn = current.turns.last()
                val position = current.turns.lastIndex
                insertVisit(turn.row(legId, position))
                val finish = turn.visit as? Visit.DoubleOut
                finish?.finishingDouble?.let { dart ->
                    insertDart(DartEntity(legId, position, finish.dartsThrown, dart.number, dart.multiplier))
                }
            }
            else -> error("Expected one visit change")
        }

        if (delta > 0) {
            require(after.currentLeg.turns.isEmpty())
            insertLeg(after.lastLegRow())
        }
        return before.revision + 1
    }
}

/** @return The newest leg using its original identity and position. */
private fun Match.lastLegRow() = LegEntity(
    currentLeg.id.toString(), id.toString(), legs.lastIndex,
    currentLeg.setNumber, currentLeg.starterId.toString()
)
