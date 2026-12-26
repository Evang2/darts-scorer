/* Compose match setup. Profile selection defines the order around the board. */
package com.evang2.dartsscorer.ui.setup

import androidx.activity.compose.BackHandler
import com.evang2.dartsscorer.ui.live.LiveScreen
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.evang2.dartsscorer.domain.model.*

/**
 * @param form Current match settings and save status.
 * @param roster Saved profiles.
 * @param edit Send a new draft or close setup with null.
 * @param saveRules Remember valid rules for future games only.
 * @param start Persist the match using the latest roster.
 */
@Composable
fun SetupScreen(form: Setup, roster: List<Player>, edit: (Setup?) -> Unit, start: (List<Player>) -> Unit,
    saveRules: (X01Rules) -> Unit) {
    form.started?.let { game ->
        androidx.compose.runtime.key(game) {
            LiveScreen(game, onRematch = { next -> edit(form.copy(started = next)) }) { edit(null) }
        }
        return
    }
    BackHandler { edit(null) }
    val rules = form.rules
    val selected = form.seats.mapNotNull { id -> roster.find { it.id == id } }
    val ready = selected.isNotEmpty() && selected.size == form.seats.size && form.validated() != null
    Scaffold { padding ->
        Column(Modifier.fillMaxSize().padding(padding).imePadding()
            .verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            TextButton(onClick = { edit(null) }, enabled = !form.saving) { Text("‹  Players") }
            Text("X01", color = MaterialTheme.colorScheme.primary)
            if (form.resumeFailed) {
                Text("Couldn’t load this match. Retry or select another game in All Matches.")
                return@Column
            }
            Text("New match", style = MaterialTheme.typography.headlineLarge)
            Text("Players  ${selected.size} / 8", style = MaterialTheme.typography.titleLarge)
            Text("Tap players in throwing order.")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                roster.forEach { player ->
                    val index = form.seats.indexOf(player.id)
                    FilterChip(index >= 0, { edit(form.toggle(player.id)) },
                        { Text(if (index < 0) player.displayName else "${index + 1} · ${player.displayName}") },
                        enabled = index >= 0 || selected.size < 8)
                }
            }
            if (selected.size > 1) {
                Text("Throws first")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    selected.forEachIndexed { index, player ->
                        FilterChip(player.id == (form.first ?: form.seats.first()),
                            { edit(form.copy(first = player.id)) }, { Text("${index + 1} · ${player.displayName}") })
                    }
                }
            }
            HorizontalDivider()
            Text("Game settings", style = MaterialTheme.typography.titleLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("301", "501", "701", "Custom").forEach { label ->
                    val custom = label == "Custom"
                    FilterChip(if (custom) form.custom else !form.custom && form.score == label,
                        { edit(form.copy(custom = custom, score = if (custom) form.score else label)) },
                        { Text(label) })
                }
            }
            if (form.custom) NumberField("Starting score (2–999)", form.score) { edit(form.copy(score = it)) }
            PairChoice("Straight in", "Double in", rules.entry == X01Rule.DOUBLE) {
                edit(form.copy(rules = rules.copy(entry = if (it) X01Rule.DOUBLE else X01Rule.STRAIGHT)))
            }
            PairChoice("Straight out", "Double out", rules.finish == X01Rule.DOUBLE) {
                edit(form.copy(rules = rules.copy(finish = if (it) X01Rule.DOUBLE else X01Rule.STRAIGHT)))
            }
            HorizontalDivider()
            val best = rules.format == X01Rules.Format.BEST_OF
            PairChoice("Best of", "First to", !best) {
                edit(form.copy(rules = rules.copy(format =
                    if (it) X01Rules.Format.FIRST_TO else X01Rules.Format.BEST_OF)))
            }
            PairChoice("Legs", "Sets", form.perSet != null) {
                edit(form.copy(perSet = if (it) form.perSet ?: "3" else null))
            }
            NumberField(if (form.perSet == null) "Legs" else "Sets", form.length) {
                edit(form.copy(length = it))
            }
            form.perSet?.let { value ->
                NumberField("Legs needed to win each set", value) { edit(form.copy(perSet = it)) }
            }
            PairChoice("Fixed starter", "Alternate starts", rules.alternateStarts) {
                edit(form.copy(rules = rules.copy(alternateStarts = it)))
            }
            if (form.validated() == null) Text(
                "Use 2–999 points and positive counts. Best of needs an odd number.",
                color = MaterialTheme.colorScheme.error)
            val defaults = com.evang2.dartsscorer.ui.settings.LocalOptions.current.rules
            val valid = form.validated()
            TextButton({ valid?.let(saveRules) }, enabled = !form.saving && valid != null && valid != defaults) {
                Text(if (valid == defaults) "Current defaults" else "Save as defaults")
            }
            if (form.failed) Text("Couldn’t save. Tap Start match to retry.", color = MaterialTheme.colorScheme.error)
            Button({ start(roster) }, Modifier.fillMaxWidth().heightIn(min = 56.dp),
                enabled = ready && !form.saving) { Text(if (form.saving) "Saving…" else "Start match") }
        }
    }
}

/**
 * @param left First option label.
 * @param right Second option label.
 * @param second True when the second option is selected.
 * @param choose Publish the selected side.
 */
@Composable
private fun PairChoice(left: String, right: String, second: Boolean, choose: (Boolean) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(!second, { choose(false) }, { Text(left) })
        FilterChip(second, { choose(true) }, { Text(right) })
    }
}

/**
 * @param label Accessible field name.
 * @param value Numeric text, including an empty field during editing.
 * @param change Pass only decimal digits to the draft.
 */
@Composable
private fun NumberField(label: String, value: String, change: (String) -> Unit) {
    OutlinedTextField(value, { input -> if (input.all { it in '0'..'9' }) change(input) },
        Modifier.fillMaxWidth(), label = { Text(label) }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
}
