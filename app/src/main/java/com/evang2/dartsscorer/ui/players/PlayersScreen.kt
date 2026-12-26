/*
 * Player management in Compose. Stateless controls send edits to the ViewModel.
 * A profile is reusable across games, so the eight-player match limit does
 * not limit the number of people the user can save.
 */
package com.evang2.dartsscorer.ui.players

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.evang2.dartsscorer.domain.model.Player

/** Use text labels for screen readers and a check mark for visible selection. */
private val colours = mapOf(
    "Amber" to 0xFFE58B32.toInt(), "Coral" to 0xFFFF8066.toInt(),
    "Mint" to 0xFF80E1B7.toInt(), "Sky" to 0xFF83C6FF.toInt(),
    "Lilac" to 0xFFCAB2FF.toInt(), "Rose" to 0xFFFFA6C8.toInt()
)

/**
 * @param state Current roster and open form, if any.
 * @param onEdit Change or dismiss the draft.
 * @param onSave Confirm the current draft.
 * @param onRetry Retry a failed database read.
 * @param onSettings Change display, feedback and match defaults.
 * @param onStorage Open file and Drive controls even before adding a player.
 * @param onStats Open player reports.
 * @param onResume Available only with unfinished games.
 * @param onMatch Open X01 setup with the current roster.
 */
@Composable
fun PlayersScreen(
    state: PlayersState,
    onEdit: (PlayerDraft?) -> Unit,
    onSave: () -> Unit,
    onRetry: () -> Unit,
    onMatch: () -> Unit = {},
    onResume: (() -> Unit)? = null,
    onStats: () -> Unit = {},
    onStorage: () -> Unit = {},
    onAllMatches: () -> Unit = {},
    onRetryMatches: (() -> Unit)? = null,
    onSettings: () -> Unit = {}
) {
    val palette = MaterialTheme.colorScheme
    val players = state.players
    Scaffold(
        bottomBar = {
            Column(Modifier.navigationBarsPadding().padding(20.dp)) {
                OutlinedButton(onAllMatches, Modifier.fillMaxWidth()) { Text("All Matches") }
                if (onRetryMatches != null) {
                    TextButton(onRetryMatches) { Text("Unfinished games unavailable · Retry") }
                }
                if (onResume != null) {
                    OutlinedButton(onClick = onResume, modifier = Modifier.fillMaxWidth()) {
                        Text("Resume latest match")
                    }
                }
                if (!players.isNullOrEmpty() && !state.readFailed) {
                    FilledTonalButton(onClick = onMatch, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                        Text("New match")
                    }
                    Spacer(Modifier.height(8.dp))
                }
                Button(
                    onClick = { onEdit(PlayerDraft()) },
                    enabled = players != null && !state.readFailed,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)
                ) {
                    Text("+  Add player", style = MaterialTheme.typography.titleMedium)
                }
            }
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Text("DARTS SCORER", color = palette.primary, fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = onStorage) { Text("Storage & export") }
                    TextButton(onClick = onSettings) { Text("Settings") }
                }
                if (!players.isNullOrEmpty()) {
                    OutlinedButton(onClick = onStats, modifier = Modifier.fillMaxWidth()) { Text("Statistics") }
                }
                Text("Players", Modifier.padding(top = 6.dp, bottom = 10.dp).semantics { heading() },
                    style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
            }
            when {
                state.readFailed -> item {
                    Text("Couldn’t load your players.", color = palette.error)
                    TextButton(onClick = onRetry) { Text("Retry") }
                }
                players == null -> item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                players.isEmpty() -> item { EmptyRoster() }
                else -> items(players, key = { it.id.toString() }) { player ->
                    PlayerRow(player) {
                        onEdit(player.toDraft())
                    }
                }
            }
        }
    }
    state.draft?.let { form ->
        PlayerEditor(form, state.saving, state.saveFailed, onEdit, onSave)
    }
}

/** Draw the board with concentric scoring rings so it stays sharp at any density. */
@Composable
private fun EmptyRoster() {
    val palette = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxWidth().padding(vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Canvas(Modifier.size(152.dp)) {
            val radius = size.minDimension / 2
            drawCircle(palette.surfaceVariant)
            // Segment 20 is centred at the top. Each wedge is 360 / 20 degrees.
            for (i in 0 until 20) {
                val angle = -99f + 18f * i
                val field = if (i % 2 == 0) palette.background else Color(0xFFE3D8BD)
                val ring = if (i % 2 == 0) palette.primary else palette.secondary
                drawArc(field, angle, 18f, true, center * .15f, size * .85f)
                for (scale in listOf(.82f, .52f)) {
                    drawArc(ring, angle, 18f, false, center * (1f - scale), size * scale,
                        style = Stroke(radius * .06f))
                }
            }
            drawCircle(palette.secondary, radius * .12f)
            drawCircle(palette.primary, radius * .055f)
        }
        Text("Who’s throwing?", Modifier.padding(top = 24.dp),
            style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text("Save your first player to get started.", Modifier.padding(top = 8.dp),
            textAlign = TextAlign.Center, color = palette.onSurfaceVariant)
    }
}

/**
 * @param player Saved profile. A nickname takes priority over the full name.
 * @param onClick Open this exact profile, even if another player shares the name.
 */
@Composable
private fun PlayerRow(player: Player, onClick: () -> Unit) {
    val palette = MaterialTheme.colorScheme
    val avatar = Color(player.avatarArgb)
    Surface(
        modifier = Modifier.fillMaxWidth().clickable(onClickLabel = "Edit player", onClick = onClick),
        color = palette.surfaceVariant, shape = RoundedCornerShape(18.dp)
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Box(Modifier.size(48.dp).background(avatar, CircleShape), contentAlignment = Alignment.Center) {
                // Use a full Unicode code point so a supplementary character is not split.
                val first = player.displayName.codePointAt(0)
                Text(String(Character.toChars(first)).uppercase(),
                    Modifier.clearAndSetSemantics { }, fontWeight = FontWeight.Bold,
                    color = if (avatar.luminance() > .18f) Color.Black else Color.White)
            }
            Column(Modifier.weight(1f)) {
                Text(player.displayName, style = MaterialTheme.typography.titleLarge)
                if (player.displayName != player.name) {
                    Text(player.name, color = palette.onSurfaceVariant)
                }
            }
            Text("Edit", color = palette.secondary, fontWeight = FontWeight.Medium)
        }
    }
}

/**
 * @param form Draft owned by the ViewModel to survive rotation.
 * @param saving Keep inputs stable while Room writes.
 * @param failed Show a retry message without clearing the draft.
 * @param onEdit Publish a changed draft or null to cancel.
 * @param onSave Request persistence once the name is valid.
 */
@Composable
private fun PlayerEditor(
    form: PlayerDraft, saving: Boolean, failed: Boolean,
    onEdit: (PlayerDraft?) -> Unit, onSave: () -> Unit
) {
    AlertDialog(
        onDismissRequest = { if (!saving) onEdit(null) },
        title = { Text(if (form.editing) "Edit player" else "New player") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = form.name, onValueChange = { onEdit(form.copy(name = it)) },
                    modifier = Modifier.fillMaxWidth(), enabled = !saving,
                    label = { Text("Name") }, singleLine = true
                )
                OutlinedTextField(
                    value = form.nickname, onValueChange = { onEdit(form.copy(nickname = it)) },
                    modifier = Modifier.fillMaxWidth(), enabled = !saving,
                    label = { Text("Nickname (optional)") }, singleLine = true
                )
                Text("Avatar colour", style = MaterialTheme.typography.labelLarge)
                FlowRow(Modifier.selectableGroup()) {
                    colours.forEach { (label, colour) ->
                        val chosen = form.colour == colour
                        Box(
                            Modifier.size(48.dp).semantics { contentDescription = label }
                                .selectable(chosen, enabled = !saving, role = Role.RadioButton,
                                    onClick = { onEdit(form.copy(colour = colour)) })
                                .padding(5.dp).background(Color(colour), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            if (chosen) Text("✓", Modifier.clearAndSetSemantics { },
                                color = Color.Black, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                if (failed) Text("Couldn’t save. Please try again.", color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            Button(onClick = onSave, enabled = !saving && form.name.isNotBlank()) {
                Text(if (saving) "Saving…" else "Save")
            }
        },
        dismissButton = {
            TextButton(onClick = { onEdit(null) }, enabled = !saving) { Text("Cancel") }
        }
    )
}
