/* Live X01 board. A whole visit is entered at once, with extra details only on a finish. */
package com.evang2.dartsscorer.ui.live

import androidx.activity.compose.BackHandler
import androidx.compose.ui.semantics.*
import com.evang2.dartsscorer.ui.settings.LocalOptions
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.evang2.dartsscorer.domain.model.*
import com.evang2.dartsscorer.domain.x01.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * @param game Active persistent match.
 * @param leave Return to the roster, keeping unfinished visits in Room once submitted.
 */
@Composable
fun LiveScreen(game: LiveGame, leave: () -> Unit) {
    val match by game.match.collectAsStateWithLifecycle()
    val input by game.entry.collectAsStateWithLifecycle()
    val engine = remember(match) { X01Engine(match) }
    val standings = remember(match) { engine.standings }
    val current = match.currentPlayer
    val leg = match.currentLeg
    val winner = match.players.find { it.id == leg.winnerId }
    val free = !input.busy
    val palette = MaterialTheme.colorScheme
    // Route enumeration is independent of keypad input and must not block drawing.
    val prefs = LocalOptions.current
    val route by produceState<String?>(null, engine, prefs.routes) {
        value = null
        if (prefs.routes) value = withContext(Dispatchers.Default) { engine.suggestions().firstOrNull()?.notation }
    }
    val options = remember(engine) { engine.checkoutOptions() }
    val canFinish = options.isNotEmpty()
    val maxMisses = options.maxOfOrNull { it.maxAttempts } ?: 0
    BackHandler { if (free) leave() }
    Scaffold { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(leave, enabled = free) { Text("‹ Players") }
                TextButton(game::undo, enabled = free && engine.canUndo) { Text("Undo") }
                TextButton(game::redo, enabled = free && input.redo) { Text("Redo") }
            }
            Text("SET ${leg.setNumber}    /    LEG ${match.legs.size}    ·    ${match.rules.startingScore}",
                style = MaterialTheme.typography.labelLarge)
            // Keep the thrower first even at a crowded board. Scroll for other players.
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val width = if (match.players.size == 1) maxWidth else ((maxWidth - 8.dp) / 2).coerceAtLeast(148.dp)
                val start = match.players.indexOf(current ?: winner).coerceAtLeast(0)
                key(match) {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (player in match.players.drop(start) + match.players.take(start)) {
                            val active = player == current || player == winner
                            val visits = leg.turns.filter { it.playerId == player.id }.map { it.visit }
                            Surface(Modifier.width(width), shape = MaterialTheme.shapes.large,
                                color = if (active) palette.primary else palette.surfaceVariant) {
                                Column(Modifier.padding(12.dp)) {
                                    Text(player.displayName, fontWeight = FontWeight.Bold)
                                    val left = engine.remaining(player)
                                    Text(left.toString(), Modifier.semantics { contentDescription = "${player.displayName}, $left remaining" }, style = MaterialTheme.typography.displayMedium,
                                        fontWeight = FontWeight.Black)
                                    Text("Legs ${standings.legs[player.id]}   Sets ${standings.sets[player.id]}")
                                    Text("Avg  ${average(visits)}")
                                    Text("Last  ${visits.lastOrNull()?.points ?: "–"}   Darts  ${visits.sumOf { it.dartsThrown }}")
                                }
                            }
                        }
                    }
                }
            }
            VisitFeedback(game)
            if (input.message.isNotEmpty() && (!prefs.motion || !input.message.endsWith("!") && input.message != "Bust"))
                Text(input.message, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = palette.secondary)
            if (winner != null) {
                val over = standings.matchWinnerId != null
                val unit = if (over) "match" else if (standings.setWinnerId != null) "set" else "leg"
                Text("${winner.displayName} wins the $unit!", style = MaterialTheme.typography.headlineMedium)
                Button(if (over) leave else game::next, Modifier.fillMaxWidth(), enabled = free) {
                    Text(if (over) "Done" else "Next leg")
                }
            } else if (current != null) {
                Text("${current.displayName} to throw", fontWeight = FontWeight.Bold)
                Text(route ?: "Enter a three-dart total", color = palette.secondary)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(input.digits.ifEmpty { "—" }, Modifier.weight(1f), style = MaterialTheme.typography.headlineLarge)
                    Button({ input.digits.toIntOrNull()?.let(game::keypad) }, enabled = free && input.digits.isNotEmpty()) {
                        Text("Submit")
                    }
                }
                // Optional inline input keeps No Score / Bust a single tap.
                if (maxMisses > 0) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Missed doubles before submit", Modifier.padding(top = 12.dp))
                        for (n in 0..maxMisses) FilterChip(input.missed == n,
                            { game.misses(if (input.missed == n) null else n) },
                            { Text("$n") }, enabled = free)
                    }
                }
                for (line in listOf("123", "456", "789", "←0C")) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (digit in line) {
                            FilledTonalButton({
                                game.type(when (digit) {
                                    '←' -> input.digits.dropLast(1)
                                    'C' -> ""
                                    else -> input.digits + digit
                                })
                            }, Modifier.weight(1f).heightIn(min = 52.dp), enabled = free,
                                contentPadding = PaddingValues(4.dp)) {
                                Text(when (digit) { '←' -> "Delete"; 'C' -> "Clear"; else -> digit.toString() },
                                    style = MaterialTheme.typography.titleLarge)
                            }
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton({ game.submit(0) }, Modifier.weight(1f).heightIn(min = 52.dp),
                        enabled = free, contentPadding = PaddingValues(6.dp)) { Text("No Score / Bust") }
                    Button({ game.submit(engine.remaining(current)) }, Modifier.weight(1f).heightIn(min = 52.dp),
                        enabled = free && canFinish) { Text("Checkout") }
                }
            }
        }
    }
    if (input.pending != null) {
        AlertDialog(onDismissRequest = game::cancel,
            title = { Text("How many darts missed a finishing double?") },
            text = {
                Column {
                    Text("Visit ${input.pending} · Choose 0 if you never aimed at a finishing double.")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (n in 0..maxMisses) OutlinedButton({ game.confirmMisses(n) },
                            contentPadding = PaddingValues(8.dp)) { Text("$n") }
                    }
                }
            },
            confirmButton = { TextButton({ game.confirmMisses(null) }) { Text("Skip · unknown") } },
            dismissButton = { TextButton(game::cancel) { Text("Cancel") } })
    }
    if (input.choices.isNotEmpty()) FinishDialog(input, game)
}

/**
 * @param input Only legal winning darts and attempts for this exact position.
 * @param game Confirms the reported hit or cancels without changing the turn.
 */
@Composable
private fun FinishDialog(input: Entry, game: LiveGame) {
    val options = input.choices
    val double = options.any { it.finishingDouble != null }
    var dart by remember { mutableStateOf<Int?>(null) }
    var attempts by remember { mutableStateOf<Int?>(null) }
    var target by remember { mutableStateOf<Dart?>(null) }
    val possible = options.filter { it.dartsThrown == dart }
    val targets = possible.filter { it.maxAttempts >= (attempts ?: 1) }
        .mapNotNull { it.finishingDouble }.distinct().sortedByDescending { it.points }
    AlertDialog(onDismissRequest = game::cancel, title = { Text("Checkout") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Text("Which dart finished the leg?")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (n in options.map { it.dartsThrown }.distinct()) {
                    FilterChip(dart == n, { dart = n; attempts = null; target = null }, { Text("$n") })
                }
            }
            if (double && dart != null) {
                Text("Attempts at double, including the hit")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (n in 1..(possible.maxOfOrNull { it.maxAttempts } ?: 0)) {
                        FilterChip(attempts == n, { attempts = n; target = null }, { Text("$n") })
                    }
                }
                if (attempts != null) {
                    Text("Finishing double (optional)")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (hit in targets) {
                            FilterChip(target == hit, { target = if (target == hit) null else hit }, { Text(hit.notation) })
                        }
                    }
                }
            }
            if (input.message.isNotEmpty()) Text(input.message)
        }
    }, confirmButton = {
        Button({ dart?.let { game.finish(it, attempts, target) } },
            enabled = !input.busy && dart != null && (!double || attempts != null)) { Text("Confirm") }
    }, dismissButton = { TextButton(game::cancel, enabled = !input.busy) { Text("Cancel") } })
}
