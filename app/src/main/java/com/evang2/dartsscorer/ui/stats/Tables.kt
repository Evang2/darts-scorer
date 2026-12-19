/* Dashboard tables. Unknown rates and absent comparison periods never become zero. */
package com.evang2.dartsscorer.ui.stats

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.evang2.dartsscorer.domain.model.*
import com.evang2.dartsscorer.domain.stats.*
import com.evang2.dartsscorer.domain.stats.Result
import java.util.UUID
import java.util.Locale
import kotlin.math.abs

/** @return Two decimals for fractional results and a dash for unknown data. */
internal fun Number?.fmt() = when (this) {
    null -> "—"
    is Int -> toString()
    else -> String.format(Locale.ROOT, "%.2f", toDouble())
}

/** @param name Label. @param value Selected value. @param other Comparison. @param delta Change. @param ink Change colour. */
@Composable
private fun Line(name: String, value: String, other: String = "", delta: String = "", ink: Color = Color.Unspecified) {
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
        Text(name, Modifier.weight(2f))
        Text(value, Modifier.weight(1f), textAlign = TextAlign.End)
        if (other.isNotEmpty()) Text(other, Modifier.weight(1f), textAlign = TextAlign.End)
        if (delta.isNotEmpty()) Text(delta, Modifier.weight(1.15f), color = ink, textAlign = TextAlign.End)
    }
}

/** @param tab Metric group. @param now Current sample. @param previous Optional baseline. */
@Composable
internal fun Measures(tab: String, now: Report, previous: Report) {
    val values = remember(now) { now.metrics() }.getValue(tab)
    val baseline = remember(previous) { previous.metrics() }.getValue(tab)
    val comparing = previous.games.isNotEmpty()
    val palette = MaterialTheme.colorScheme
    if (tab == "Overview") {
        Surface(color = palette.surfaceVariant, shape = MaterialTheme.shapes.large) {
            Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                for ((label, number) in listOf("Average" to now.visits.average3(), "First 9" to now.firstNine, "Out %" to now.checkout)) {
                    Column(Modifier.weight(1f)) {
                        Text(label)
                        Text(number.fmt(), color = palette.secondary, style = MaterialTheme.typography.titleLarge)
                    }
                }
            }
        }
        for (n in listOf(5, 10)) Text("Last $n   " + now.form.takeLast(n).joinToString("  ") { if (it) "W" else "L" }.ifEmpty { "—" })
        Text("Solo games count for scoring, not competitive records.")
    }
    if (now.missing > 0) Text("Checkout rate unavailable · ${now.missing} visits with unknown attempts.", color = palette.primary)
    if (comparing) Text("Rate changes are percentage points.")
    Line("Metric", "Now", if (comparing) "Other" else "", if (comparing) "Δ" else "")
    HorizontalDivider()
    for ((label, value) in values) {
        val b = baseline[label]
        val diff = if (value != null && b != null) value.toDouble() - b.toDouble() else null
        val lower = label in listOf("Best leg","Worst leg","Darts per win","Losses","Sets lost","Legs lost",
            "Longest losing streak","Left on loss","Visit std. dev.","Zero visits %") || label.startsWith("Darts from")
        val higher = label.contains("avg") || label.contains("average") || label.startsWith("First ") ||
            label in listOf("Checkout %","Win %","Leg win %","Highest checkout","Highest visit","Opening win %","Second win %","Deciding leg %")
        val ink = when {
            diff == null || abs(diff) < 0.005 || (!lower && !higher) -> palette.onSurface
            (diff < 0) == lower -> palette.secondary
            else -> palette.error
        }
        val change = if (diff == null) "—" else (if (diff > 0) "+" else "") +
            (if (value is Int && b is Int) diff.toInt().toString() else diff.fmt())
        Line(label, value.fmt(), if (comparing) b.fmt() else "", if (comparing) change else "", ink)
    }
    when (tab) {
        "Finishing" -> {
            Text("Most used finish · " + (now.doubles.maxByOrNull { it.value }?.key ?: "—"))
            Text("Darts from a threshold start at the first qualifying visit in a won leg.")
            DoubleBoard(now)
        }
        "Scoring" -> Bars(now.scores)
        "Legs" -> Bars(now.lengths)
        "Overview" -> {
            Text("Head-to-head", style = MaterialTheme.typography.titleLarge)
            Line("Opponent", "W–L", "Avg")
            for (rows in now.contests.filter { it.opponent != null }.groupBy { it.opponent!!.id }.values) {
                val wins = rows.count { it.won }
                Line(rows.last().opponent!!.displayName, "$wins–${rows.size-wins}", Report(rows).visits.average3().fmt())
            }
        }
    }
}

/** @param players Roster including inactive profiles. @param selected Period-filtered results. */
@Composable
internal fun Ranking(players: List<Player>, selected: Map<UUID, List<Result>>) {
    Text("Ranked by 3-dart average")
    Line("Player", "Avg", "Win %", "Out %")
    val rows = players.map { it to Report(selected[it.id].orEmpty()) }.sortedByDescending { it.second.visits.average3() }
    for ((player, report) in rows)
        Line(player.displayName, report.visits.average3().fmt(), report.winRate.fmt(), report.checkout.fmt())
}

/** @param report Chronological results. Expand a single match to avoid rendering every historical visit. */
@Composable
internal fun History(report: Report) {
    var page by remember(report) { mutableStateOf(0) }
    var expanded by remember(report, page) { mutableStateOf<UUID?>(null) }
    Row {
        TextButton({ page-- }, enabled = page > 0) { Text("Newer") }
        TextButton({ page++ }, enabled = (page + 1) * 10 < report.games.size) { Text("Older") }
    }
    for (row in report.games.asReversed().drop(page * 10).take(10)) {
        val match = row.game.match
        val open = expanded == match.id
        val result = if (!row.competitive) "Solo" else if (row.won) "Won" else "Lost"
        OutlinedButton({ expanded = if (open) null else match.id }, Modifier.fillMaxWidth()) {
            Text("$result · ${row.title()}")
        }
        if (open) {
            Text("${match.rules.entry} in · ${match.rules.finish} out")
            for (leg in row.legs) {
                Text("Set ${leg.leg.setNumber} · Leg ${leg.index} · " + if (leg.won) "Won" else "Lost",
                    color = MaterialTheme.colorScheme.secondary)
                Text("${leg.darts} darts · ${leg.samples.average3().fmt()} avg · ${leg.left} left")
                for (turn in leg.leg.turns) {
                    val p = match.players.first { it.id == turn.playerId }
                    val v = turn.visit
                    val detail = when (v) {
                        is Visit.DoubleOut -> " · ${v.finishingDouble?.notation ?: "out"} · ${v.doubleAttempts} attempts"
                        is Visit.StraightOut -> " · out"
                        else -> turn.missed?.let { " · $it misses" }.orEmpty()
                    }
                    Text("${p.displayName}  ${v.points} · ${v.dartsThrown} darts$detail")
                }
                HorizontalDivider()
            }
        }
    }
}
