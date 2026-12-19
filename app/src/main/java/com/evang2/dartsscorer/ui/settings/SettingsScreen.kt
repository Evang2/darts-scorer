/* Settings are immediate. Clearing the local database requires a separate typed confirmation. */
package com.evang2.dartsscorer.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.work.WorkManager
import com.evang2.dartsscorer.backup.settings
import com.evang2.dartsscorer.data.local.DatabaseProvider
import com.evang2.dartsscorer.domain.model.X01Rules
import com.evang2.dartsscorer.ui.stats.ChipLine
import kotlinx.coroutines.*

/** @param title Accessible label. @param checked Current value. @param change New switch value. */
@Composable
private fun Toggle(title: String, checked: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).toggleable(checked, role = Role.Switch,
        onValueChange = change), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f))
        Switch(checked, null)
    }
}

/** @param save Write preferences. @param storage Open backup controls. @param leave Return to Players. */
@Composable
fun SettingsScreen(save: (Preferences) -> Unit, storage: () -> Unit, leave: () -> Unit) {
    val p = LocalOptions.current
    val app = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    var confirm by remember { mutableStateOf(false) }
    var text by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    BackHandler { if (!busy) leave() }
    Scaffold { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)) {
            TextButton(leave) { Text("‹ Players") }
            Text("Settings", style = MaterialTheme.typography.headlineLarge)
            ChipLine(ThemeMode.entries.map { it.name }, p.theme.name) { save(p.copy(theme = ThemeMode.valueOf(it))) }
            Toggle("Keep screen awake during play", p.awake) { save(p.copy(awake = it)) }
            Toggle("Checkout suggestions", p.routes) { save(p.copy(routes = it)) }
            Toggle("Animated score callouts", p.motion) { save(p.copy(motion = it)) }
            HorizontalDivider()
            Text("Visit feedback", style = MaterialTheme.typography.titleLarge)
            Toggle("Haptics", p.haptic) { save(p.copy(haptic = it)) }
            Toggle("Confirmation sound", p.sound) { save(p.copy(sound = it)) }
            Toggle("Announce scores", p.voice) { save(p.copy(voice = it)) }
            if (p.voice) Text("Requires an English offline voice installed on this device.")
            HorizontalDivider()
            Text("New matches", style = MaterialTheme.typography.titleLarge)
            Text("${p.rules.startingScore} · ${p.rules.entry} in · ${p.rules.finish} out")
            Text("Choose Save as defaults in New match to remember the format and rules.")
            OutlinedButton({ save(p.copy(rules = X01Rules())) }) { Text("Reset match defaults") }
            HorizontalDivider()
            Button(storage) { Text("Reports, backups & Drive") }
            TextButton({ text = ""; confirm = true }) { Text("Delete all local games and players", color = MaterialTheme.colorScheme.error) }
            Text(message)
        }
    }
    if (confirm) AlertDialog(onDismissRequest = { if (!busy) confirm = false },
        title = { Text("Delete local data?") },
        text = {
            Column {
                Text("All local players, statistics and games will be erased. Automatic backup will be disabled. Drive files stay in place. Type DELETE to confirm.")
                OutlinedTextField(text, { text = it }, singleLine = true, enabled = !busy, label = { Text("Confirmation") })
            }
        },
        confirmButton = {
            Button({
                busy = true
                scope.launch {
                    try {
                        withContext(Dispatchers.IO) {
                            check(app.settings().edit().putBoolean("auto", false).commit())
                            WorkManager.getInstance(app).cancelUniqueWork("darts-drive").result.get()
                            DatabaseProvider.get(app).clearAllTables()
                        }
                        message = "Local games and profiles cleared."
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        message = "Couldn’t complete deletion. Check Players and backup settings."
                    } finally { busy = false; confirm = false }
                }
            }, enabled = !busy && text == "DELETE") { Text("Delete permanently") }
        },
        dismissButton = { TextButton({ confirm = false }, enabled = !busy) { Text("Cancel") } })
}
