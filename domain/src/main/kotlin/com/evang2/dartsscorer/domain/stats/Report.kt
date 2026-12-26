/* Weighted X01 statistics. Missing measurements stay null so charts can show gaps. */
package com.evang2.dartsscorer.domain.stats

import com.evang2.dartsscorer.domain.model.*
import kotlin.math.sqrt

/** @param total Numerator. @param count Denominator. @return Null for no observations. */
private fun ratio(total: Number, count: Int) = if (count == 0) null else total.toDouble() / count

/** @return Three-dart average weighted by actual darts, including misses. */
fun List<Sample>.average3() = ratio(sumOf { it.visit.points } * 3.0, sumOf { it.visit.dartsThrown })

/** @return Mean or null instead of NaN for an empty list. */
private fun List<Int>.mean() = ratio(sum(), size)

/** @param target Desired result. @return Longest consecutive run of that result. */
private fun List<Boolean>.runOf(target: Boolean): Int {
    var run = 0
    var best = 0
    for (win in this) {
        run = if (win == target) run + 1 else 0
        best = maxOf(run, best)
    }
    return best
}

/** @property games Filtered matches for exactly one player in chronological order. */
class Report(val games: List<Result>) {
    /** All finished legs including practice. */
    val legs = games.flatMap { it.legs }
    /** Individual visits, ordered by game and leg. */
    val visits = legs.flatMap { it.samples }
    /** Head-to-head and multiplayer games, excluding practice. */
    val contests = games.filter { it.competitive }
    /** Competitive form in chronological order. */
    val form = contests.map { it.won }
    /** Won legs supply actual winning dart counts. */
    val wins = legs.filter { it.won }
    /** Only actual checkouts contribute to checkout records. */
    val outs = visits.mapNotNull { it.visit as? Visit.Checkout }
    /** Straight-out finishes do not count as attempts at double. */
    val hits = outs.filterIsInstance<Visit.DoubleOut>()
    /** Unknown double targets stay separate from the reported distribution. */
    val doubles = hits.mapNotNull { it.finishingDouble }.groupingBy { it.notation }.eachCount()
    /** Unknown attempts must never improve checkout percentage. */
    val missing = visits.count { it.attempts == null }
    /** Includes reported attempts on winning and unsuccessful visits. */
    val attempts = visits.sumOf { it.attempts ?: 0 }
    /** Pool raw counts across the selected player's wins and losses. */
    val attemptVisits = visits.count { (it.attempts ?: 0) > 0 }
    val recordedCheckout = ratio(hits.size * 100.0, attemptVisits)
    val recordedDouble = ratio(hits.size * 100.0, attempts)
    val checkout = recordedCheckout.takeIf { missing == 0 }
    val doubleRate = recordedDouble.takeIf { missing == 0 }

    fun finishingMetrics(): Map<String, Number?> = linkedMapOf(
        "Checkout %" to checkout, "Double %" to doubleRate, "Attempt visits" to attemptVisits,
        "Reported attempts" to attempts, "Doubles hit" to hits.size, "Unknown visits" to missing,
        "Checkout % (recorded only)" to recordedCheckout, "Double % (recorded only)" to recordedDouble
    )

    /** Match win rate, in percent. */
    val winRate = ratio(form.count { it } * 100, form.size)
    /** Counts for mutually exclusive scoring bands, with a separate maximum. */
    val scores = (0..180 step 20).associate { start ->
        (if (start == 180) "180" else "$start–${start + 19}") to
            visits.count { it.visit.points in start..start + 19 }
    }
    /** Include short custom games as well as standard 501 finishes. */
    val lengths = listOf(1..8, 9..9, 10..12, 13..15, 16..18, 19..21, 22..24, 25..27, 28..30, 31..Int.MAX_VALUE)
        .associate { range ->
            (when (range.first) { 9 -> "9"; 31 -> "31+"; else -> "${range.first}–${range.last}" }) to
                wins.count { it.darts in range }
        }
    /** First three visits of each leg, never the first three of an entire match. */
    val firstNine = legs.flatMap { it.samples.take(3) }.average3()

    /** First four visits per leg, weighted by darts actually used. */
    val firstTwelve = legs.flatMap { it.samples.take(4) }.average3()

    /** Include the crossing visit because a total cannot identify the exact crossing dart. */
    val until170 = visits.filter { it.before > 170 }.average3()

    /** Visits starting at 100 or below belong to the finishing phase. */
    val until100 = visits.filter { it.before > 100 }.average3()

    /** Shared labels keep both tabs, comparison rows and chart choices in sync. */
    val averages = linkedMapOf(
        "3-dart average" to visits.average3(),
        "First 9 darts" to firstNine,
        "First 12 darts" to firstTwelve,
        "Until 170 left" to until170,
        "Until 100 left" to until100
    )

    /** @param threshold Score at a visit boundary. @return Mean darts from first qualifying visit in won legs. */
    private fun from(threshold: Int) = wins.mapNotNull { leg ->
        leg.samples.dropWhile { it.before > threshold }.takeIf { it.isNotEmpty() }?.sumOf { it.visit.dartsThrown }
    }.mean()

    /** @return Metric groups shared by the dashboard and comparison columns. */
    fun metrics(): Map<String, Map<String, Number?>> {
        val points = visits.sumOf { it.visit.points }
        val darts = visits.sumOf { it.visit.dartsThrown }
        val zero = visits.count { it.visit.points == 0 }
        val competitive = contests.flatMap { it.legs }
        val duo = contests.filter { it.opponent != null }.flatMap { it.legs }
        val sets = contests.filter { it.game.match.rules.legsPerSetToWin != null }
        val setWins = sets.sumOf { it.game.awards.sets.getValue(it.id) }
        val legForm = competitive.map { it.won }
        val deciders = contests.filter { it.decider }
        val mean = visits.map { it.visit.points }.mean()
        val spread = mean?.let { sqrt(visits.sumOf { s -> val d = s.visit.points - it; d*d } / visits.size) }
        return linkedMapOf(
            "Overview" to (averages + linkedMapOf<String, Number?>(
                "First 6" to legs.flatMap { it.samples.take(2) }.average3(),
                "Checkout %" to checkout, "Double %" to doubleRate, "Win %" to winRate, "Games incl. solo" to games.size,
                "Matches" to contests.size, "Wins" to form.count { it }, "Losses" to form.count { !it },
                "Sets won" to setWins, "Sets lost" to sets.sumOf { it.game.awards.sets.values.sum() } - setWins,
                "Current win streak" to form.takeLastWhile { it }.size,
                "Best win streak" to form.runOf(true), "Longest losing streak" to form.runOf(false),
                "Deciding leg %" to ratio(deciders.count { it.won } * 100, deciders.size)
            )),
            "Scoring" to (averages + linkedMapOf<String, Number?>(
                "Points" to points, "Darts" to darts, "Visits" to visits.size,
                "Single dart" to ratio(points, darts),
                "Highest visit" to visits.maxOfOrNull { it.visit.points },
                "Best match avg" to games.mapNotNull { g -> g.legs.flatMap { it.samples }.average3() }.maxOrNull(),
                "Best leg avg" to legs.mapNotNull { it.samples.average3() }.maxOrNull(),
                "Mean leg avg" to legs.mapNotNull { it.samples.average3() }.takeIf { it.isNotEmpty() }?.average(),
                "Visit std. dev." to spread, "Under 40" to visits.count { it.visit.points < 40 },
                "No score / bust" to zero, "Zero visits %" to ratio(zero * 100, visits.size),
                "Confirmed busts" to visits.count { it.visit is Visit.Bust },
                "Avg 101–170" to visits.filter { it.before in 101..170 }.average3(),
                "Avg 41–100" to visits.filter { it.before in 41..100 }.average3(),
                "Avg 40 or below" to visits.filter { it.before <= 40 }.average3()
            ).apply {
                for (n in 60..180 step 20) {
                    val count = visits.count { it.visit.points >= n }
                    val label = if (n == 180) "180" else "$n+"
                    put(label, count)
                    put("$label %", ratio(count * 100, visits.size))
                }
            }),
            "Finishing" to finishingMetrics() + linkedMapOf(
                "Unknown targets" to hits.count { it.finishingDouble == null },
                "First attempt wins" to hits.count { it.doubleAttempts == 1 },
                "Highest checkout" to outs.maxOfOrNull { it.points }, "Average checkout" to outs.map { it.points }.mean(),
                "100+ finishes" to outs.count { it.points >= 100 }, "120+ finishes" to outs.count { it.points >= 120 },
                "140+ finishes" to outs.count { it.points >= 140 },
                "1-dart finishes" to outs.count { it.dartsThrown == 1 },
                "2-dart finishes" to outs.count { it.dartsThrown == 2 },
                "3-dart finishes" to outs.count { it.dartsThrown == 3 },
                "Darts from ≤170" to from(170), "Darts from ≤100" to from(100), "Darts from ≤40" to from(40)
            ),
            "Legs" to linkedMapOf(
                "Legs played" to competitive.size, "Legs won" to legForm.count { it },
                "Legs lost" to legForm.count { !it }, "Leg win %" to ratio(legForm.count { it } * 100, legForm.size),
                "Best leg" to wins.minOfOrNull { it.darts }, "Worst leg" to wins.maxOfOrNull { it.darts },
                "Darts per win" to wins.map { it.darts }.mean(), "Darts per leg" to legs.map { it.darts }.mean(),
                "Opening win %" to ratio(competitive.count { it.started && it.won } * 100, competitive.count { it.started }),
                "Second win %" to ratio(duo.count { !it.started && it.won } * 100, duo.count { !it.started }),
                "Breaks" to duo.count { !it.started && it.won }, "Holds" to duo.count { it.started && it.won },
                "Best leg streak" to legForm.runOf(true), "Left on loss" to competitive.filterNot { it.won }.map { it.left }.mean(),
                "9 dart legs" to wins.count { it.darts == 9 }, "12 dart legs" to wins.count { it.darts == 12 },
                "15 dart legs" to wins.count { it.darts == 15 }
            )
        )
    }
}
