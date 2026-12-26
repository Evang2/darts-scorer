/* Player reporting screen. Keep the expensive Room read off the UI thread and reuse its snapshot. */
package com.evang2.dartsscorer.ui.stats

import android.app.DatePickerDialog
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.evang2.dartsscorer.data.MatchRepository
import com.evang2.dartsscorer.domain.model.Player
import com.evang2.dartsscorer.domain.stats.*
import com.evang2.dartsscorer.domain.stats.Result
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import kotlinx.coroutines.*

/**
 * @param players Current profile names; history uses IDs even after a rename.
 * @param repo Reader for completed games.
 * @param leave Return to Players.
 */
@Composable
fun Dashboard(players: List<Player>, repo: MatchRepository, leave: () -> Unit) {
    BackHandler(onBack = leave)
    var retry by remember { mutableStateOf(0) }
    var data by remember { mutableStateOf<Map<UUID, List<Result>>?>(null) }
    val scope = rememberCoroutineScope()
    var saving by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf("") }
    var excluded by remember { mutableIntStateOf(0) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(repo, retry) {
        failed = false
        try {
            val read = repo.readHistory()
            excluded = read.unreadable.size
            data = withContext(Dispatchers.IO) { timelines(read.games, ZoneId.systemDefault()) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            failed = true
        }
    }
    Scaffold { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(leave) { Text("‹ Players") }
                Text("Statistics", Modifier.padding(top = 8.dp), style = MaterialTheme.typography.headlineSmall)
            }
            when {
                failed -> Button({ retry++ }) { Text("History unavailable · Retry") }
                data == null || players.isEmpty() -> LinearProgressIndicator(Modifier.fillMaxWidth())
                else -> {
                    if (excluded > 0) Text("$excluded unreadable games excluded · check All Matches")
                    if (notice.isNotEmpty()) Text(notice)
                    Explorer(players, data.orEmpty()) { leg, position, count ->
                        if (!saving) {
                            saving = true
                            notice = "Saving…"
                            scope.launch {
                                try {
                                    withContext(Dispatchers.IO) { repo.correct(leg, position, count) }
                                    notice = "Misses saved · backup again to update Drive."
                                    retry++
                                } catch (cancelled: CancellationException) {
                                    throw cancelled
                                } catch (_: Exception) {
                                    notice = "Couldn’t save. Reopen Statistics and try again."
                                } finally { saving = false }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * @param label Compact selection label.
 * @param choices Display names, with stable indices even for identical nicknames.
 * @param select Called with the chosen index.
 */
@Composable
internal fun Pick(label: String, choices: List<String>, select: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        OutlinedButton({ open = true }, enabled = choices.isNotEmpty()) { Text("$label ▾") }
        DropdownMenu(open, { open = false }) {
            choices.forEachIndexed { index, text ->
                DropdownMenuItem({ Text(text) }, { open = false; select(index) })
            }
        }
    }
}

/** @param date Selected local date. @param change Return a calendar date without converting through UTC. */
@Composable
internal fun CalendarButton(date: LocalDate, change: (LocalDate) -> Unit) {
    val context = LocalContext.current
    TextButton({
        DatePickerDialog(context, { _, y, m, d -> change(LocalDate.of(y, m + 1, d)) },
            date.year, date.monthValue - 1, date.dayOfMonth).show()
    }) { Text(date.toString()) }
}

/** @return A stable label for two matches on the same day. */
internal fun Result.title() = "${game.date} · ${game.match.rules.startingScore} · " +
    game.match.players.joinToString(" / ") { it.displayName } + " · ${game.match.id.toString().take(5)}"

/** @param players Saved profiles. @param data Chronological reports grouped by player ID. @param repair Persist one missing count. */
@Composable
private fun Explorer(players: List<Player>, data: Map<UUID, List<Result>>, repair: (LegLine, Int, Int) -> Unit) {
    var id by remember { mutableStateOf(players.first().id) }
    val player = players.find { it.id == id } ?: players.first()
    val names = players.mapIndexed { i, p -> "${i + 1} · ${p.displayName} (${p.name})" }
    val others = players.filter { it.id != player.id }
    var score by remember { mutableStateOf<Int?>(null) }
    var opponent by remember(player.id) { mutableStateOf<UUID?>(null) }
    var compare by remember(player.id) { mutableStateOf<UUID?>(null) }
    var window by remember { mutableStateOf(Window(Period.Lifetime, LocalDate.now())) }
    var manual by remember(window) { mutableStateOf<Window?>(null) }
    val period = window.period
    val isMatch = period == Period.Match
    val scores = data.values.flatten().map { it.game.match.rules.startingScore }.distinct().sorted()
    val pool = remember(data, score, opponent, player.id) {
        data.mapValues { (_, rows) -> rows.filter { r ->
            (score == null || score == r.game.match.rules.startingScore) &&
                (opponent == null || r.game.includesBoth(player.id, opponent))
        } }
    }
    val list = pool[player.id].orEmpty()
    var index by remember(list) { mutableStateOf(list.lastIndex) }
    var otherIndex by remember(list, index) { mutableStateOf(index - 1) }
    val earlier = manual ?: window.move(-1)
    val selected = remember(pool, window, index, player.id) {
        pool.mapValues { (_, rows) -> rows.filter {
            if (isMatch) it.game.match.id == list.getOrNull(index)?.game?.match?.id else window.includes(it.game.date)
        } }
    }
    val now = remember(selected, player.id) { Report(selected[player.id].orEmpty()) }
    val previous = remember(earlier, list, selected, compare, otherIndex) {
        Report(when {
            compare != null -> selected[compare].orEmpty()
            isMatch -> listOfNotNull(list.getOrNull(otherIndex))
            period == Period.Lifetime -> emptyList()
            else -> list.filter { earlier.includes(it.game.date) }
        })
    }
    val tabs = listOf("Overview", "Scoring", "Finishing", "Legs", "History", "Charts", "Leaderboard")
    var tab by remember { mutableStateOf(tabs.first()) }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Pick(player.displayName, names) { id = players[it].id }
            Pick(score?.toString() ?: "All scores", listOf("All scores") + scores.map { it.toString() }) {
                score = scores.getOrNull(it - 1)
            }
            Pick(others.find { it.id == opponent }?.let { "With ${it.displayName}" } ?: "All participants",
                listOf("All participants") + others.map { it.displayName }) {
                opponent = others.getOrNull(it - 1)?.id
            }
        }
        ChipLine(Period.entries.map { it.name }, period.name) {
            window = Window(Period.valueOf(it), window.day)
        }
        if (isMatch && list.isNotEmpty()) {
            Pick(list[index].title(), list.map { it.title() }) { index = it }
        } else if (!isMatch && period != Period.Lifetime) {
            FlowRow {
                TextButton({ window = window.move(-1) }) { Text("Earlier") }
                CalendarButton(window.start) { window = Window(period, it, maxOf(it, window.last)) }
                if (period == Period.Custom) CalendarButton(window.last) {
                    window = Window(period, minOf(it, window.start), it)
                }
                TextButton({ window = window.move(1) }) { Text("Later") }
            }
            if (window.start != window.last) Text("${window.start}  –  ${window.last}")
        }
        val auto = when (period) {
            Period.Lifetime -> "No comparison"
            Period.Match -> "Previous match"
            else -> "Previous period"
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Pick(others.find { it.id == compare }?.let { "Compare · ${it.displayName}" }
                ?: if (manual != null || (isMatch && otherIndex != index - 1)) "Custom comparison" else auto,
                listOf(auto) + others.map { it.displayName }) {
                compare = others.getOrNull(it - 1)?.id
                manual = null
                otherIndex = index - 1
            }
            if (compare == null && isMatch && list.isNotEmpty()) {
                Pick(list.getOrNull(otherIndex)?.title() ?: "Choose match", list.map { it.title() }) { otherIndex = it }
            } else if (compare == null && period != Period.Lifetime && !isMatch) {
                CalendarButton(earlier.start) { manual = Window(period, it, it.plusDays(window.last.toEpochDay() - window.start.toEpochDay())) }
                if (earlier.last != earlier.start) Text("through ${earlier.last}", Modifier.padding(top = 12.dp))
            }
        }
        if (previous.games.isEmpty() && (compare != null || period != Period.Lifetime)) {
            Text("No comparison games for this selection.")
        }
        ChipLine(tabs, tab) { tab = it }
        if (now.games.isEmpty() && tab != "Leaderboard") {
            Text("No completed games here. Try Lifetime or change the filters.")
        } else when (tab) {
            "Leaderboard" -> Ranking(players, selected)
            "History" -> History(now, repair)
            "Charts" -> Charts(now)
            else -> Measures(tab, now, previous)
        }
    }
}

/** @param labels Available tabs. @param current Open tab. @param select Switch visible content. */
@Composable
internal fun ChipLine(labels: List<String>, current: String, select: (String) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (label in labels) FilterChip(label == current, { select(label) }, { Text(label) })
    }
}
