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
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.lazy.*
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.graphics.graphicsLayer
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
fun LiveScreen(game: LiveGame, onRematch: (LiveGame) -> Unit, leave: () -> Unit) {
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
    val eligible = options.any { it.maxAttempts > 0 }
    var reopen by remember(match) { mutableStateOf(false) }
    if (reopen) AlertDialog(
        onDismissRequest = { reopen = false },
        title = { Text("Reopen completed match?") },
        text = { Text("Undo removes the winning visit and takes this match out of completed statistics until finished again.") },
        confirmButton = { TextButton({ reopen = false; game.undo() }) { Text("Reopen match") } },
        dismissButton = { TextButton({ reopen = false }) { Text("Cancel") } }
    )
    BackHandler { if (free) leave() }
    var chooseMisses by remember(match) { mutableStateOf(false) }
    val total = input.digits.toIntOrNull()
    val maxMisses = remember(engine, total) { if (eligible) engine.maxMisses(total) else 0 }
    val preview = remember(match, input) {
        if (input.base !== match || total == null || current == null) null
        else engine.preview(total, engine.visitMisses(total, input.missed))
    }
    val feedback = when {
        input.message.isNotEmpty() && input.message != "Bust" && !input.message.endsWith("!") -> input.message
        preview is Submission.Invalid -> preview.reason
        preview is Submission.NeedsCheckout -> "Checkout · confirm to finish"
        preview is Submission.Recorded && preview.visit is Visit.Bust -> "Bust · score unchanged"
        else -> route ?: current?.let { "${it.displayName} to throw" }.orEmpty()
    }
    val deduction = if (preview is Submission.NeedsCheckout) total ?: 0
        else (preview as? Submission.Recorded)?.visit?.points ?: 0
    if (chooseMisses) AlertDialog(
        onDismissRequest = { chooseMisses = false },
        title = { Text("Missed finishing doubles") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("Choose zero only if you didn’t try to finish.")
                TextButton({ game.misses(null); chooseMisses = false }) { Text("Unknown") }
                Row {
                    for (n in 0..3) OutlinedButton(
                        { game.misses(n); chooseMisses = false }, Modifier.weight(1f),
                        enabled = n <= maxMisses, contentPadding = PaddingValues(0.dp)
                    ) { Text("$n") }
                }
            }
        },
        confirmButton = { TextButton({ chooseMisses = false }) { Text("Cancel") } }
    )
    Scaffold(contentWindowInsets = WindowInsets.safeDrawing) { padding ->
        BoxWithConstraints(Modifier.fillMaxSize().padding(padding).padding(horizontal = 6.dp)) {
            val side = maxWidth > maxHeight && maxWidth >= 476.dp
            val tight = maxHeight < 580.dp
            val gap = if (tight) 0.dp else 4.dp
            val quickOnBoard = side && maxHeight < 304.dp
            val board: @Composable ColumnScope.() -> Unit = {
                Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(leave, enabled = free, contentPadding = PaddingValues(0.dp)) { Text("‹ Back") }
                    Text("S${leg.setNumber} · L${match.legs.size}", Modifier.weight(1f),
                        maxLines = 1, style = MaterialTheme.typography.labelLarge)
                    TextButton({ if (standings.matchWinnerId != null) reopen = true else game.undo() },
                        enabled = free && engine.canUndo, contentPadding = PaddingValues(0.dp)) { Text("Undo") }
                    TextButton(game::redo, enabled = free && input.redo, contentPadding = PaddingValues(0.dp)) { Text("Redo") }
                }
                PlayerCards(Modifier.weight(1f), engine, current ?: winner, deduction)
                Box(Modifier.fillMaxWidth().height(if (tight) 30.dp else 46.dp), contentAlignment = Alignment.Center) {
                    VisitFeedback(game, input.digits.isEmpty() && (input.message.isEmpty() || input.message == "Bust" || input.message.endsWith("!"))) {
                        Text(feedback, Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        color = if (preview is Submission.Invalid || (preview as? Submission.Recorded)?.visit is Visit.Bust)
                            palette.error else palette.secondary,
                        style = MaterialTheme.typography.bodyMedium, maxLines = if (tight) 1 else 2,
                        overflow = TextOverflow.Ellipsis)
                    }
                }
                if (current != null) {
                    Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(input.digits.ifEmpty { "—" }, Modifier.weight(1f).testTag("entry"),
                            fontSize = 23.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                        TextButton({ chooseMisses = true }, enabled = free && eligible,
                            contentPadding = PaddingValues(horizontal = 6.dp)) {
                            Text("Misses ${input.missed ?: "?"}", fontSize = 13.sp, maxLines = 1)
                        }
                        Button({ game.submit(engine.remaining(current)) }, enabled = free && canFinish,
                            contentPadding = PaddingValues(horizontal = 8.dp)) { Text("Checkout", fontSize = 13.sp) }
                    }
                    if (quickOnBoard) QuickRow(Modifier.height(48.dp), game, free)
                }
            }
            val controls: @Composable ColumnScope.() -> Unit = {
                if (winner != null) {
                    val over = standings.matchWinnerId != null
                    val unit = if (over) "match" else if (standings.setWinnerId != null) "set" else "leg"
                    Text("${winner.displayName} wins the $unit!", style = MaterialTheme.typography.titleLarge)
                    if (over) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button({ game.rematch(onRematch) }, Modifier.weight(1f), enabled = free) { Text("Rematch") }
                            OutlinedButton(leave, Modifier.weight(1f), enabled = free) { Text("Done") }
                        }
                    } else Button(game::next, Modifier.fillMaxWidth(), enabled = free) { Text("Next leg") }
                } else {
                    if (!quickOnBoard) QuickRow(Modifier.weight(1f), game, free)
                    for (line in listOf("123","456","789","0")) {
                        Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            if (line == "0") OutlinedButton(game::clear, Modifier.weight(2f).fillMaxHeight(),
                                enabled = free, contentPadding = PaddingValues(0.dp)) { Text("Clear") }
                            for (digit in line) FilledTonalButton({ game.digit(digit) },
                                Modifier.weight(1f).fillMaxHeight().testTag("key$digit"),
                                enabled = free, contentPadding = PaddingValues(0.dp)) {
                                Text(digit.toString(), style = MaterialTheme.typography.titleLarge)
                            }
                        }
                    }
                    Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton({ game.quick(0) }, Modifier.weight(1f).fillMaxHeight(),
                            enabled = free, contentPadding = PaddingValues(0.dp)) { Text("No Score / Bust", fontSize = 13.sp) }
                        Button(game::submitDigits, Modifier.weight(1f).fillMaxHeight(),
                            enabled = free && total != null && preview !is Submission.Invalid,
                            contentPadding = PaddingValues(0.dp)) { Text("Submit") }
                    }
                }
            }
            if (side) {
                Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Column(Modifier.weight(1.15f).fillMaxHeight(), content = board)
                    Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.Center, content = controls)
                }
            } else {
                val keys = (maxHeight * .54f).coerceIn(288.dp + gap * 5, 430.dp)
                    .coerceAtMost((maxHeight - 212.dp).coerceAtLeast(maxHeight * .45f))
                Column(Modifier.fillMaxSize()) {
                    Column(Modifier.fillMaxWidth().weight(1f), content = board)
                    Column(Modifier.fillMaxWidth().height(if (winner == null) keys else 164.dp),
                        verticalArrangement = Arrangement.spacedBy(gap, Alignment.CenterVertically), content = controls)
                }
            }
        }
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


private val shortcuts = listOf(26, 41, 45, 60, 85, 100)

@Composable
private fun QuickRow(modifier: Modifier, game: LiveGame, free: Boolean) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        for (total in shortcuts) Button({ game.quick(total) },
            Modifier.weight(1f).fillMaxHeight().testTag("quick$total"), enabled = free,
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                contentColor = MaterialTheme.colorScheme.onTertiaryContainer),
            contentPadding = PaddingValues(0.dp)) {
            Text(total.toString(), fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1)
        }
    }
}

@Composable
private fun PlayerCards(modifier: Modifier, engine: X01Engine, active: Player?, deduction: Int) {
    val match = engine.match
    val awards = remember(engine) { engine.standings }
    val state = rememberLazyListState()
    val palette = MaterialTheme.colorScheme
    val motion = LocalOptions.current.motion
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val width = if (match.players.size == 1) maxWidth else (maxWidth - 6.dp) / 2
        val short = maxHeight < 136.dp
        val tiny = maxHeight < 104.dp
        LaunchedEffect(active?.id, maxWidth) {
            val index = match.players.indexOf(active)
            if (index >= 0 && match.players.size > 2) {
                val info = state.layoutInfo
                val item = info.visibleItemsInfo.find { it.index == index }
                if (item == null || item.offset < 0 || item.offset + item.size > info.viewportEndOffset)
                    state.scrollToItem(index)
            }
        }
        LazyRow(Modifier.fillMaxSize(), state = state, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(match.players, key = { it.id.toString() }) { player ->
                val playing = player == active
                val scale by animateFloatAsState(if (playing || !motion) 1f else .96f, label = "Active player")
                val visits = remember(match, player) { match.currentLeg.turns.filter { it.playerId == player.id }.map { it.visit } }
                val left = engine.remaining(player) - if (playing) deduction else 0
                val legs = awards.legs[player.id]
                val sets = awards.sets[player.id]
                val avg = remember(visits) { average(visits) }
                val last = visits.lastOrNull()?.points ?: "–"
                val darts = visits.sumOf { it.dartsThrown }
                Surface(Modifier.width(width).fillMaxHeight().testTag("seat-${player.id}")
                    .graphicsLayer { scaleX = scale; scaleY = scale }
                    .semantics { selected = playing },
                    shape = MaterialTheme.shapes.large,
                    color = if (playing) palette.primary else palette.surfaceVariant) {
                    Column(Modifier.padding(horizontal = 6.dp), verticalArrangement = Arrangement.Center) {
                        Text(player.displayName, fontWeight = FontWeight.Bold, maxLines = 1,
                            overflow = TextOverflow.Ellipsis, fontSize = if (short) 12.sp else 16.sp,
                            lineHeight = if (short) 14.sp else 20.sp)
                        Text(left.toString(), Modifier.semantics { contentDescription = "${player.displayName}, $left remaining" },
                            fontSize = if (tiny) 22.sp else if (short) 32.sp else 44.sp,
                            lineHeight = if (tiny) 24.sp else if (short) 34.sp else 48.sp,
                            fontWeight = FontWeight.Black, maxLines = 1)
                        val size = if (short) 11.sp else 13.sp
                        Text("L $legs  S $sets  Avg $avg", fontSize = size, lineHeight = size * 1.2f, maxLines = 1)
                        Text("Last $last   Darts $darts", fontSize = size, lineHeight = size * 1.2f, maxLines = 1)
                    }
                }
            }
        }
    }
}
