/* Offline X01 analytics. Periods select whole completed matches by their local start date. */
package com.evang2.dartsscorer.domain.stats

import com.evang2.dartsscorer.domain.model.*
import com.evang2.dartsscorer.domain.x01.*
import java.time.*
import java.time.temporal.ChronoUnit
import java.util.UUID

/** Calendar buckets. Weeks start on Monday. */
enum class Period { Match, Day, Week, Month, Year, Custom, Lifetime }

/**
 * @property period Reporting granularity.
 * @property day Anchor or custom start.
 * @property end Inclusive custom end.
 */
data class Window(val period: Period, val day: LocalDate, val end: LocalDate = day) {
    /** First included date in the local calendar. */
    val start = when (period) {
        Period.Week -> day.minusDays(day.dayOfWeek.value - 1L)
        Period.Month -> day.withDayOfMonth(1)
        Period.Year -> day.withDayOfYear(1)
        else -> day
    }

    /** Last included date. Calendar arithmetic avoids DST and leap-year drift. */
    val last = when (period) {
        Period.Week -> start.plusDays(6)
        Period.Month -> start.plusMonths(1).minusDays(1)
        Period.Year -> start.plusYears(1).minusDays(1)
        Period.Custom -> end
        else -> start
    }

    /**
     * @param n Signed number of reporting periods.
     * @return Adjacent calendar window or equal-length custom range.
     */
    fun move(n: Long): Window {
        val next = when (period) {
            Period.Month -> start.plusMonths(n)
            Period.Year -> start.plusYears(n)
            else -> start.plusDays(n * (ChronoUnit.DAYS.between(start, last) + 1))
        }
        return Window(period, next, next.plusDays(ChronoUnit.DAYS.between(start, last)))
    }

    /** @param date Local match date. @return Whether this window includes the match. */
    fun includes(date: LocalDate) = period == Period.Lifetime || date in start..last
}

/**
 * @property date Local start date.
 * @property match Frozen player identities and visit history.
 */
class Game(val date: LocalDate, val match: Match) {
    /** Use the scoring engine's set and tie-break rules. */
    val awards = X01Engine(match).standings
    fun includesBoth(player: UUID, participant: UUID?) =
        match.players.any { it.id == player } && match.players.any { it.id == participant }

    /** Cache legal attempts by remaining score and opening status across all players. */
    private val cache = mutableMapOf<Pair<Int, Boolean>, Int>()

    /**
     * @param left Remaining points before the visit.
     * @param unopened Whether a double is still required to open.
     * @return Largest possible number of checkout attempts on this visit.
     */
    fun limit(left: Int, unopened: Boolean): Int {
        if (match.rules.finish != X01Rule.DOUBLE || left > 170) return 0
        return cache.getOrPut(left to unopened) {
            checkoutOptionsFor(left, unopened, true).maxOfOrNull { it.maxAttempts } ?: 0
        }
    }
}

/**
 * @property turn Original visit including optional missed doubles.
 * @property before Remaining points at the beginning of the turn.
 * @property position Original index including other players, used to identify the stored visit.
 * @property limit Maximum double attempts at this score.
 * @property attempts Null means unreported on a possible checkout.
 */
class Sample(val turn: Leg.Turn, val before: Int, val attempts: Int?, val position: Int, val limit: Int) {
    /** The engine already gives busts zero credit. */
    val visit = turn.visit
}

/**
 * @property game Completed match.
 * @property leg One finished leg.
 * @property id Selected player, including players who never got a turn.
 * @property index One-based leg number within this match.
 */
class LegLine(val game: Game, val leg: Leg, val id: UUID, val index: Int) {
    /** True when the selected player threw first. */
    val started = leg.starterId == id
    /** A zero-dart loss still counts toward the match result. */
    val won = leg.winnerId == id
    /** Preserve turn boundaries because individual darts are usually unknown. */
    val samples = buildList {
        var left = game.match.rules.startingScore
        var unopened = game.match.rules.entry == X01Rule.DOUBLE
        for ((position, turn) in leg.turns.withIndex()) {
            if (turn.playerId != id) continue
            val cap = game.limit(left, unopened)
            val visit = turn.visit
            val total = (visit as? Visit.Bust)?.submittedTotal ?: visit.points
            val limit = if (visit is Visit.Checkout) cap else missLimit(left, unopened, total, cap)
            val attempts = when {
                visit is Visit.DoubleOut -> visit.doubleAttempts
                cap == 0 -> 0
                else -> turn.missed
            }
            add(Sample(turn, left, attempts, position, limit))
            left -= visit.points
            if (visit != Visit.NoScoreOrBust) unopened = false
        }
    }
    /** Total credited points. */
    val points = samples.sumOf { it.visit.points }
    /** Winning visits can take fewer than three darts. */
    val darts = samples.sumOf { it.visit.dartsThrown }
    /** Final balance including legs lost before throwing. */
    val left = game.match.rules.startingScore - points
}

/**
 * @property game Source game.
 * @property id Player UUID, stable across renames.
 */
class Result(val game: Game, val id: UUID) {
    /** Player-relative view of every leg. */
    val legs = game.match.legs.mapIndexed { i, leg -> LegLine(game, leg, id, i + 1) }
    /** Solo finishes count as completed practice, excluded from competitive records. */
    val competitive = game.match.players.size > 1
    /** Match result after applying the selected format. */
    val won = game.awards.matchWinnerId == id
    /** Only two-player matches qualify as head-to-head. */
    val opponent = game.match.players.singleOrNull { it.id != id }
    /** A deciding leg requires both players to be one leg from the match. */
    val decider: Boolean
        get() {
            if (opponent == null || game.match.rules.winByTwo) return false
            val rules = game.match.rules
            val perSet = rules.legsPerSetToWin
            val previous = legs.dropLast(1)
            val finalSet = previous.filter { it.leg.setNumber == legs.last().leg.setNumber }
            return game.match.players.all { p ->
                val setsBefore = game.awards.sets.getValue(p.id) - if (game.awards.matchWinnerId == p.id) 1 else 0
                (perSet == null || setsBefore == rules.winsNeeded - 1) &&
                    finalSet.count { it.leg.winnerId == p.id } == (perSet ?: rules.winsNeeded) - 1
            }
        }
}

/**
 * @param rows Chronological Room snapshot.
 * @param zone Calendar zone used by the dashboard.
 * @return One timeline per UUID. Never combine players by name.
 */
fun timelines(rows: List<Pair<Long, Match>>, zone: ZoneId): Map<UUID, List<Result>> =
    rows.sortedBy { it.first }.flatMap { (time, match) ->
        val game = Game(Instant.ofEpochMilli(time).atZone(zone).toLocalDate(), match)
        if (game.awards.matchWinnerId == null) emptyList() else match.players.map { Result(game, it.id) }
    }.groupBy { it.id }
