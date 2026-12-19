/*
 * Domain objects stay free of Android annotations. These mappings preserve
 * visit types, original UUIDs, order and the actual number of darts used.
 */
package com.evang2.dartsscorer.data.local

import com.evang2.dartsscorer.domain.model.*
import java.util.UUID

/**
 * @param now Time the match started in Unix milliseconds.
 * @return Initial match header. Later edits change only its status and revision.
 */
internal fun Match.header(now: Long) = MatchEntity(
    id.toString(), rules.startingScore, rules.entry.name, rules.finish.name,
    rules.format.name, rules.length, rules.legsPerSetToWin, rules.alternateStarts,
    rules.winByTwo, now, now, null, 0
)

/**
 * @param legId Owning leg.
 * @param index Turn position within that leg.
 * @return Persisted facts. A confirmed bust retains the rejected score for analysis.
 */
internal fun Leg.Turn.row(legId: String, index: Int): VisitEntity {
    val kind = when (visit) {
        is Visit.Score -> "score"
        Visit.NoScoreOrBust -> "zero"
        is Visit.Bust -> "bust"
        is Visit.StraightOut -> "straight"
        is Visit.DoubleOut -> "double"
    }
    return VisitEntity(
        legId, index, playerId.toString(), kind,
        (visit as? Visit.Bust)?.submittedTotal ?: visit.points,
        visit.dartsThrown, (visit as? Visit.DoubleOut)?.doubleAttempts ?: missed
    )
}

/**
 * @param last Reported final segment, if known.
 * @return The recorded turn. Unknown formats must fail rather than silently change scores.
 */
private fun VisitEntity.turn(last: DartEntity?): Leg.Turn {
    val visit = when (kind) {
        "score" -> Visit.Score(total)
        "zero" -> Visit.NoScoreOrBust
        "bust" -> Visit.Bust(total)
        "straight" -> Visit.StraightOut(total, dartsThrown)
        "double" -> Visit.DoubleOut(
            total, dartsThrown, checkNotNull(doubleAttempts),
            last?.let { Dart(it.number, it.multiplier) }
        )
        else -> error("Unknown visit type: $kind")
    }
    return Leg.Turn(UUID.fromString(playerId), visit, if (visit is Visit.Checkout) null else doubleAttempts)
}

/**
 * @param roster Profile snapshots in seating order.
 * @param legs Legs in match order, including a possible fresh leg.
 * @param visits Turns sorted by position within each leg.
 * @param darts Known hits. Unreported segments stay unknown.
 * @return An immutable match from which the engine derives scores and whose turn is next.
 */
internal fun MatchEntity.restore(
    roster: List<MatchPlayerEntity>, legs: List<LegEntity>,
    visits: List<VisitEntity>, darts: List<DartEntity>
): Match {
    val byLeg = visits.groupBy { it.legId }
    val byDart = darts.associateBy { Triple(it.legId, it.visitIndex, it.dartNumber) }
    val history = legs.map { leg ->
        val turns = byLeg[leg.id].orEmpty().map { row ->
            row.turn(byDart[Triple(leg.id, row.position, row.dartsThrown)])
        }
        Leg(UUID.fromString(leg.starterId), turns, leg.setNumber, UUID.fromString(leg.id))
    }
    val settings = X01Rules(
        startingScore, X01Rule.valueOf(entry), X01Rule.valueOf(finish),
        X01Rules.Format.valueOf(format), length, legsPerSetToWin, alternateStarts, winByTwo
    )
    val players = roster.map {
        Player(it.name, it.nickname, it.avatarArgb, UUID.fromString(it.playerId))
    }
    return Match(players, history, settings, UUID.fromString(id))
}
