/* Native Compose charts with text readouts for exact values and screen readers. */
package com.evang2.dartsscorer.ui.stats

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import com.evang2.dartsscorer.domain.model.Dart
import com.evang2.dartsscorer.domain.stats.*
import java.time.YearMonth
import kotlin.math.*

/** @param values Ordered category counts or measurements. */
@Composable
internal fun Bars(values: Map<String, Number>) {
    val top = (values.values.maxOfOrNull { it.toDouble() } ?: 0.0).coerceAtLeast(1.0)
    for ((name, value) in values) {
        Row(Modifier.fillMaxWidth()) {
            Text(name, Modifier.weight(1f))
            Text(value.fmt())
        }
        LinearProgressIndicator(progress = { (value.toDouble() / top).toFloat() },
            modifier = Modifier.fillMaxWidth().height(7.dp))
    }
}

/** @param report Reported finishing targets. Missing targets are excluded from the board. */
@Composable
internal fun DoubleBoard(report: Report) {
    val order = listOf(20,1,18,4,13,6,10,15,2,17,3,19,7,16,8,11,14,9,12,5)
    val color = MaterialTheme.colorScheme.secondary
    val high = report.doubles.values.maxOrNull() ?: 1
    var number by remember { mutableStateOf(20) }
    Text("Winning doubles · tap a sector or the bull")
    Canvas(Modifier.fillMaxWidth().height(210.dp).semantics { contentDescription = "Finishing doubles, listed below" }
        .pointerInput(Unit) {
            detectTapGestures { point ->
                val x = point.x - size.width / 2f
                val y = point.y - size.height / 2f
                val angle = Math.toDegrees(atan2(x, -y).toDouble())
                number = if (hypot(x,y) < min(size.width, size.height) / 10f) 25 else order[((angle + 360) / 18).roundToInt() % 20]
            }
        }) {
        val radius = size.minDimension * .47f
        for ((i, n) in order.withIndex()) {
            val hits = report.doubles["D$n"] ?: 0
            drawArc(color.copy(alpha = .14f + .86f * hits / high), -98f + i * 18f, 16f, true,
                center - Offset(radius,radius), androidx.compose.ui.geometry.Size(radius*2,radius*2))
            if (n == number) drawArc(color, -98f + i * 18f, 16f, true, center - Offset(radius,radius),
                androidx.compose.ui.geometry.Size(radius*2,radius*2), style = Stroke(2.dp.toPx()))
        }
        drawCircle(androidx.compose.ui.graphics.Color.Black, radius * .22f)
        drawCircle(color.copy(alpha = .15f + .85f * (report.doubles["BULL"] ?: 0) / high), radius * .19f)
    }
    val target = Dart(number, 2).notation
    Text("$target · ${report.doubles[target] ?: 0} finishes")
    Bars(((1..20).toList() + 25).associate { n ->
        val label = Dart(n, 2).notation
        label to (report.doubles[label] ?: 0)
    })
}

/** @param report Selected player and date range. Trend points follow match start order. */
@Composable
internal fun Charts(report: Report) {
    val kinds = report.averages.keys.toList() + listOf("First 9 vs average", "Rolling 10", "Checkout %", "Double %", "Win %",
        "100+ / 140+ / 180", "Personal best", "By leg", "Scores", "Leg lengths", "Doubles",
        "Opponents", "Wins & losses", "Activity")
    var kind by remember { mutableStateOf(kinds.first()) }
    Pick(kind, kinds) { kind = kinds[it] }
    if (kind == "Checkout %" || kind == "Double %") {
        Coverage("Selection", report)
        if (report.missing > 0) Text("Trend uses recorded attempts only. Gaps indicate no reported attempts.")
    }
    when (kind) {
        "Scores" -> Bars(report.scores)
        "Leg lengths" -> Bars(report.lengths)
        "Doubles" -> DoubleBoard(report)
        "Activity" -> ActivityGrid(report)
        "Wins & losses" -> {
            val color = MaterialTheme.colorScheme.secondary
            val loss = MaterialTheme.colorScheme.primary
            val wins = report.form.count { it }
            Text("$wins wins · ${report.form.size - wins} losses · ${report.winRate.fmt()} %")
            report.winRate?.let { rate ->
                Canvas(Modifier.size(150.dp).padding(10.dp)) {
                    drawCircle(loss, style = Stroke(16.dp.toPx()))
                    drawArc(color, -90f, rate.toFloat()*3.6f, false, style = Stroke(16.dp.toPx()))
                }
            }
        }
        "By leg" -> Bars(report.legs.groupBy { it.index }.toSortedMap().mapNotNull { (i, rows) ->
            rows.flatMap { it.samples }.average3()?.let { "Leg $i" to it }
        }.toMap())
        "Opponents" -> {
            Text("Head-to-head average")
            Bars(report.games.filter { it.opponent != null }.groupBy { it.opponent!!.id }.mapNotNull { (id, rows) ->
                Report(rows).visits.average3()?.let { "${rows.last().opponent!!.displayName} · ${id.toString().take(4)}" to it }
            }.toMap())
        }
        else -> Trend(report, kind)
    }
}

/** @param report Timeline. @param kind Metric selected above the plot. */
@Composable
private fun Trend(report: Report, kind: String) {
    val games = report.games
    val lines = remember(report, kind) {
        val singles = games.map { Report(listOf(it)) }
        val avg = singles.map { it.visits.average3() }
        when (kind) {
            "First 9 vs average" -> listOf(singles.map { it.firstNine }, avg)
            "Checkout %" -> listOf(singles.map { it.recordedCheckout })
            "Double %" -> listOf(singles.map { it.recordedDouble })
            "Win %" -> {
                var won = 0
                var played = 0
                listOf(games.map { r ->
                    if (r.competitive) { played++; if (r.won) won++ }
                    if (played == 0) null else won * 100.0 / played
                })
            }
            "100+ / 140+ / 180" -> listOf(100,140,180).map { threshold ->
                singles.map { r -> r.visits.count { it.visit.points >= threshold }.toDouble() }
            }
            "Personal best" -> listOf(avg.runningFold(null as Double?) { best, v ->
                listOfNotNull(best, v).maxOrNull()
            }.drop(1))
            "Rolling 10" -> listOf(games.indices.map { i ->
                Report(games.subList(maxOf(0, i-9), i+1)).visits.average3()
            })
            else -> listOf(singles.map { it.averages[kind] })
        }
    }
    val colors = listOf(MaterialTheme.colorScheme.secondary, MaterialTheme.colorScheme.primary,
        MaterialTheme.colorScheme.onSurface)
    var selected by remember(report, kind) { mutableIntStateOf(games.lastIndex) }
    val max = lines.flatten().filterNotNull().maxOrNull()?.coerceAtLeast(1.0) ?: 1.0
    Text(when (kind) {
        "Win %" -> "Cumulative win rate · competitive games"
        "Rolling 10" -> "Weighted average · up to ten matches"
        "Personal best" -> "Best match average so far in range"
        else -> "Oldest to newest · tap for details"
    })
    Text(max.fmt())
    Canvas(Modifier.fillMaxWidth().height(155.dp).padding(6.dp).pointerInput(games.size) {
        detectTapGestures { selected = (it.x / size.width * games.lastIndex).roundToInt().coerceIn(games.indices) }
    }) {
        for (i in 0..4) drawLine(colors[2].copy(alpha = .15f), Offset(0f, size.height*i/4), Offset(size.width, size.height*i/4))
        for ((k, line) in lines.withIndex()) {
            var last: Offset? = null
            for ((i, v) in line.withIndex()) {
                // A missing checkout rate breaks the line rather than plotting zero.
                if (v == null) { last = null; continue }
                val x = if (line.size == 1) center.x else size.width * i / line.lastIndex
                val point = Offset(x, size.height * (1 - v / max).toFloat())
                last?.let { drawLine(colors[k], it, point, 2.dp.toPx()) }
                if (i == selected || line.size < 60) drawCircle(colors[k], (if (i == selected) 5 else 2).dp.toPx(), point)
                last = point
            }
        }
    }
    Text("0")
    Pick(games[selected].title(), games.map { it.title() }) { selected = it }
    for ((i, series) in lines.withIndex()) {
        val label = when (kind) {
            "First 9 vs average" -> listOf("First 9", "Average")[i]
            "100+ / 140+ / 180" -> listOf("100+", "140+", "180")[i]
            else -> kind
        }
        Text("$label   ${series[selected].fmt()}", color = colors[i])
    }
}

/** @param report Game counts per local day. The grid uses Monday as its first column. */
@Composable
private fun ActivityGrid(report: Report) {
    val counts = report.games.groupingBy { it.game.date }.eachCount()
    val months = counts.keys.map { YearMonth.from(it) }.distinct()
    var month by remember(report) { mutableStateOf(months.last()) }
    Pick(month.toString(), months.map { it.toString() }) { month = months[it] }
    val offset = month.atDay(1).dayOfWeek.value - 1
    Text("Mon – Sun · day / games")
    for (week in 0..5) Row {
        for (col in 0..6) {
            val day = week * 7 + col - offset + 1
            if (day !in 1..month.lengthOfMonth()) Spacer(Modifier.weight(1f))
            else {
                val count = counts[month.atDay(day)] ?: 0
                Text("$day\n$count", Modifier.weight(1f).padding(1.dp).background(
                    MaterialTheme.colorScheme.secondary.copy(alpha = min(.55f, .09f * count))).padding(4.dp))
            }
        }
    }
}
