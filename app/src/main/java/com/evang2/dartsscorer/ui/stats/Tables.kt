/* Dashboard tables. Unknown rates and absent comparison periods never become zero. */
package com.evang2.dartsscorer.ui.stats

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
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
    val showAverages = tab == "Overview" || tab == "Scoring"
    if (showAverages) {
        Text("Averages per 3 darts", style = MaterialTheme.typography.titleLarge, color = palette.secondary)
    }
    Line("Metric", "Now", if (comparing) "Other" else "", if (comparing) "Δ" else "")
    HorizontalDivider()
    for ((label, value) in values) {
        if (label.endsWith("(recorded only)")) continue
        val b = baseline[label]
        val diff = if (value != null && b != null) value.toDouble() - b.toDouble() else null
        val lower = label in listOf("Best leg","Worst leg","Darts per win","Losses","Sets lost","Legs lost",
            "Longest losing streak","Left on loss","Visit std. dev.","Zero visits %") || label.startsWith("Darts from")
        val higher = label in now.averages || label.contains("avg") || label.contains("average") || label.startsWith("First ") ||
            label in listOf("Checkout %","Double %","Win %","Leg win %","Highest checkout","Highest visit","Opening win %","Second win %","Deciding leg %")
        val ink = when {
            diff == null || abs(diff) < 0.005 || (!lower && !higher) -> palette.onSurface
            (diff < 0) == lower -> palette.secondary
            else -> palette.error
        }
        val change = if (diff == null) "—" else (if (diff > 0) "+" else "") +
            (if (value is Int && b is Int) diff.toInt().toString() else diff.fmt())
        Line(if (label in listOf("Checkout %","Double %") && (now.missing > 0 || previous.missing > 0)) "$label (exact)" else label, value.fmt(), if (comparing) b.fmt() else "", if (comparing) change else "", ink)
        if (showAverages && label == now.averages.keys.last()) {
            HorizontalDivider()
            Text("Opening averages reset each leg. Target averages include the visit that reaches or passes the target.",
                style = MaterialTheme.typography.bodySmall)
            Text(tab, style = MaterialTheme.typography.titleLarge)
        }
    }
    if (tab in listOf("Overview", "Finishing")) {
        Coverage("Now", now)
        if (comparing) Coverage("Other", previous)
        if (now.missing > 0) Text("Open History to add missing attempts.", color = palette.primary)
    }
    if (comparing) Text("Rate changes are percentage points.")
    if (tab == "Overview") {
        for (n in listOf(5, 10)) Text("Last $n   " + now.form.takeLast(n).joinToString("  ") { if (it) "W" else "L" }.ifEmpty { "—" })
        Text("Solo games count for scoring, not competitive records.")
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

@Composable
internal fun Coverage(label: String, report: Report) {
    val scope = if (report.missing == 0) "Exact" else "Recorded only · ${report.missing} unknown visits"
    Text("$label · $scope", style = MaterialTheme.typography.labelLarge)
    Text("CO% ${report.recordedCheckout.fmt()} (${report.hits.size}/${report.attemptVisits} visits) · " +
        "D% ${report.recordedDouble.fmt()} (${report.hits.size}/${report.attempts} darts)",
        style = MaterialTheme.typography.bodySmall)
}

/** @param players Roster including inactive profiles. @param selected Period-filtered results. */
@Composable
internal fun Ranking(players: List<Player>, selected: Map<UUID, List<Result>>) {
    Text("Ranked by 3-dart average")
    Line("Player", "Avg", "Win %")
    val rows = players.map { it to Report(selected[it.id].orEmpty()) }.sortedByDescending { it.second.visits.average3() }
    for ((player, report) in rows) {
        Line(player.displayName, report.visits.average3().fmt(), report.winRate.fmt())
        Coverage("Finishing", report)
    }
}

/** @param report Chronological results. @param repair Save a confirmed count for the selected player. */
@Composable
internal fun History(report: Report, repair: (LegLine, Int, Int) -> Unit) {
    var correction by remember(report) { mutableStateOf<Pair<LegLine, Sample>?>(null) }
    if (report.missing > 0) {
        val leg = report.legs.last { l -> l.samples.any { it.attempts == null } }
        val visit = leg.samples.first { it.attempts == null }
        Text("Missing double attempts · ${report.missing}")
        Button({ correction = leg to visit }) { Text("Review missing visit") }
    }
    correction?.let { (leg, visit) ->
        var count by remember { mutableStateOf<Int?>(null) }
        AlertDialog(onDismissRequest = { correction = null }, title = { Text("Missed doubles") },
            text = {
                Column {
                    Text("${leg.game.date} · Leg ${leg.index} · Turn ${visit.position + 1}")
                    Text(leg.game.match.players.joinToString(" / ") { it.displayName })
                    Text("${leg.game.match.players.first { it.id == leg.id }.displayName} · ${visit.before} left · ${visit.visit.points} scored")
                    Text("Select 0 only if you aimed at no finishing doubles. Leave unknown if unsure.")
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (n in 0..visit.limit) FilterChip(count == n, { count = n }, { Text("$n") })
                    }
                }
            },
            confirmButton = { Button({ count?.let { repair(leg, visit.position, it) }; correction = null },
                enabled = count != null) { Text("Save") } },
            dismissButton = { TextButton({ correction = null }) { Text("Cancel") } })
    }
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
            Coverage("Match", Report(listOf(row)))
            Text("${match.rules.entry} in · ${match.rules.finish} out")
            for (leg in row.legs) {
                Text("Set ${leg.leg.setNumber} · Leg ${leg.index} · " + if (leg.won) "Won" else "Lost",
                    color = MaterialTheme.colorScheme.secondary)
                Text("${leg.darts} darts · ${leg.samples.average3().fmt()} avg · ${leg.left} left")
                for ((position, turn) in leg.leg.turns.withIndex()) {
                    val p = match.players.first { it.id == turn.playerId }
                    val v = turn.visit
                    val detail = when (v) {
                        is Visit.DoubleOut -> " · ${v.finishingDouble?.notation ?: "out"} · ${v.doubleAttempts} attempts"
                        is Visit.StraightOut -> " · out"
                        else -> turn.missed?.let { " · $it misses" }.orEmpty()
                    }
                    Text("${p.displayName}  ${v.points} · ${v.dartsThrown} darts$detail")
                    leg.samples.find { it.position == position && it.attempts == null }?.let { visit ->
                        TextButton({ correction = leg to visit }) { Text("Add missed doubles") }
                    }
                }
                HorizontalDivider()
            }
        }
    }
}
