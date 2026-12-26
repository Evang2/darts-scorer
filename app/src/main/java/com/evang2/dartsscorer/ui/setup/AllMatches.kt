package com.evang2.dartsscorer.ui.setup

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.evang2.dartsscorer.data.MatchRepository
import com.evang2.dartsscorer.data.local.MatchSummary
import com.evang2.dartsscorer.domain.model.*
import com.evang2.dartsscorer.domain.x01.X01Engine
import java.text.DateFormat
import java.util.Date
import java.util.UUID
import kotlinx.coroutines.CancellationException

/** Header inventory is independent of historical reporting and visit decoding. */
@Composable
fun AllMatches(repo: MatchRepository, leave: () -> Unit, resume: (UUID) -> Unit) {
    var rows by remember { mutableStateOf<List<MatchSummary>?>(null) }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var retry by remember { mutableIntStateOf(0) }
    var failed by remember { mutableStateOf(false) }
    val date = remember { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT) }
    LaunchedEffect(repo, retry) {
        failed = false
        try {
            rows = repo.inventory()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            failed = true
        }
    }
    BackHandler { if (selected == null) leave() else selected = null }
    Scaffold { padding ->
        Column(Modifier.padding(padding).padding(horizontal = 16.dp)) {
            TextButton(leave) { Text("‹ Players") }
            Text("All Matches", style = MaterialTheme.typography.headlineSmall)
            when {
                failed -> Button({ retry++ }) { Text("Matches unavailable · Retry") }
                rows == null -> LinearProgressIndicator()
                rows.isNullOrEmpty() -> Text("No matches yet")
                else -> LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(rows.orEmpty(), key = { it.header.id }) { row ->
                        val h = row.header
                        val open = selected == h.id
                        Card(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(12.dp)) {
                                Text(date.format(Date(h.startedAt)) + if (h.winnerId == null) " · Unfinished" else " · Completed")
                                Text(row.roster.joinToString(" / ") { it.nickname?.trim()?.ifEmpty { null } ?: it.name.trim() },
                                    style = MaterialTheme.typography.titleMedium)
                                Text("${h.startingScore} · ${h.format.replace('_', ' ').lowercase()} ${h.length} " +
                                    (h.legsPerSetToWin?.let { "sets · $it legs to win a set" } ?: "legs"))
                                Text("${h.entry.lowercase()} in · ${h.finish.lowercase()} out" +
                                    (if (h.alternateStarts) " · alternate starts" else " · fixed starter") +
                                    (if (h.winByTwo) " · win by two" else ""))
                                row.roster.find { it.playerId == h.winnerId }?.let {
                                    Text("Winner · ${it.nickname?.trim()?.ifEmpty { null } ?: it.name.trim()}")
                                }
                                TextButton({ selected = if (open) null else h.id }) {
                                    Text(if (open) "Hide details" else "View match")
                                }
                                if (open) MatchDetails(repo, h.id, resume)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MatchDetails(repo: MatchRepository, id: String, resume: (UUID) -> Unit) {
    SelectionContainer { Text("ID · $id", style = MaterialTheme.typography.bodySmall) }
    var match by remember(id) { mutableStateOf<Match?>(null) }
    var failed by remember(id) { mutableStateOf(false) }
    var retry by remember(id) { mutableIntStateOf(0) }
    LaunchedEffect(id, retry) {
        failed = false
        try {
            match = requireNotNull(repo.load(UUID.fromString(id))).state.value
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            failed = true
        }
    }
    if (failed) TextButton({ retry++ }) { Text("Cannot read match · Retry") }
    else if (match == null) LinearProgressIndicator()
    match?.let { game ->
        val engine = remember(game) { X01Engine(game) }
        val awards = engine.standings
        game.players.forEach { player ->
            Text("${player.displayName} · ${awards.sets[player.id]} sets · ${awards.legs[player.id]} legs · ${engine.remaining(player)} left")
        }
        if (awards.matchWinnerId == null) Button({ resume(game.id) }) { Text("Resume match") }
        game.legs.forEachIndexed { index, leg ->
            val winner = game.players.find { it.id == leg.winnerId }
            Text("Set ${leg.setNumber} · Leg ${index + 1} · ${winner?.displayName ?: "In progress"}")
            game.players.forEach { player ->
                val visits = leg.turns.filter { it.playerId == player.id }
                if (visits.isNotEmpty()) Text(player.displayName + " · " +
                    visits.joinToString { it.visit.points.toString() }, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
