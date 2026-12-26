/* One screen for Android file pickers, selective reports and optional Drive consent. */
package com.evang2.dartsscorer.backup

import android.app.Activity
import androidx.credentials.exceptions.*
import com.google.android.gms.common.api.ApiException
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException
import android.content.SharedPreferences
import android.net.Uri
import androidx.activity.compose.*
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.work.WorkManager
import com.evang2.dartsscorer.BuildConfig
import com.evang2.dartsscorer.data.local.*
import com.evang2.dartsscorer.domain.model.Player
import com.evang2.dartsscorer.domain.stats.*
import com.evang2.dartsscorer.ui.stats.CalendarButton
import com.google.android.gms.auth.api.identity.Identity
import kotlinx.coroutines.*
import java.time.LocalDate
import java.time.ZoneId
import java.util.Date

/**
 * @param host Activity used only for foreground consent and Android document access.
 * @param players Current profiles for report selection.
 * @param leave Return to the roster.
 */
@Composable
fun StorageScreen(host: Activity, players: List<Player>, leave: () -> Unit) {
    val dao = remember { DatabaseProvider.get(host).matchDao() }
    val prefs = remember { host.settings() }
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var message by rememberSaveable { mutableStateOf("") }
    var preview by remember { mutableStateOf<Archive?>(null) }
    var conflicts by remember { mutableStateOf(emptyList<String>()) }
    suspend fun review(archive: Archive) {
        conflicts = dao.conflicts(archive)
        preview = archive
    }
    var chosen by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    var start by rememberSaveable { mutableStateOf("") }
    var end by rememberSaveable { mutableStateOf(LocalDate.now().toString()) }
    var confirmUpload by rememberSaveable { mutableStateOf(false) }
    var downloading by rememberSaveable { mutableStateOf(false) }
    var account by remember { mutableStateOf(prefs.getString("account", null)) }
    var auto by remember { mutableStateOf(prefs.getBoolean("auto", false)) }
    var wifi by remember { mutableStateOf(prefs.getBoolean("wifi", true)) }
    var last by remember { mutableLongStateOf(prefs.getLong("last", 0)) }
    var status by remember { mutableStateOf(prefs.getString("status", "")) }
    DisposableEffect(prefs) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { p, _ ->
            last = p.getLong("last", 0)
            status = p.getString("status", "")
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    BackHandler { if (!busy) leave() }

    /** @param block One user action. Clear busy state on cancellation and hide private exception details. */
    fun runAction(block: suspend () -> String) {
        if (busy) return
        busy = true
        message = ""
        scope.launch {
            try {
                message = block()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: GetCredentialException) {
                // Expose useful status codes without logging credentials or account details.
                val code = Regex("""\b(10|16|12500|12501|28444)\b""").find(e.message.orEmpty())?.value
                message = when {
                    code == "10" || code == "28444" || code == "12500" ||
                        e.message.orEmpty().contains("developer", ignoreCase = true) ->
                        "Google configuration error. Verify the signed APK SHA-1, package and Web client ID in the same project."
                    e is NoCredentialException -> "No eligible Google account. Try the other picker or check Play services."
                    e is GetCredentialCancellationException -> "Sign-in cancelled. If you selected an account, check the release SHA-1 and Web client ID."
                    e is GetCredentialProviderConfigurationException -> "Google credential provider unavailable. Check Google Play services."
                    e is GetCredentialInterruptedException -> "Sign-in interrupted. Please try again."
                    else -> "Google sign-in failed · ${e.javaClass.simpleName}"
                } + (code?.let { " ($it)" } ?: "")
            } catch (_: GoogleIdTokenParsingException) {
                message = "Couldn’t read the Google credential. Try the other picker."
            } catch (e: ApiException) {
                message = "Google Play services error ${e.statusCode}. Check OAuth configuration and Drive access."
            } catch (e: DriveFailure) {
                message = "Drive error ${e.status}. Check access and retry."
            } catch (_: java.io.IOException) {
                message = "Couldn’t read or write. Check storage or network and retry."
            } catch (_: Exception) {
                message = "Action cancelled or failed. Check the file, account and permissions."
            } finally { busy = false }
        }
    }

    /** @param uri Destination selected by the user. @param format Output type, independent of the file extension. */
    fun save(uri: Uri?, format: String) {
        if (uri == null) return
        val ids = chosen.toSet()
        val from = start
        val through = end
        runAction {
            withContext(Dispatchers.IO) {
                val bytes = if (format == "JSON") encodeBackup(dao.snapshot()) else {
                    val range = if (from.isEmpty()) "Lifetime" else "$from to $through"
                    val reports = timelines(dao.history(), ZoneId.systemDefault())
                        .filterKeys { it.toString() in ids }.mapKeys { it.key.toString() }
                        .mapValues { (_, rows) -> Report(rows.filter {
                            from.isEmpty() || it.game.date in LocalDate.parse(from)..LocalDate.parse(through)
                        }) }.filterValues { it.games.isNotEmpty() }
                    if (reports.isEmpty()) return@withContext "No completed games in this selection."
                    if (format == "CSV") reports.csv(range) else reports.pdf(range)
                }
                checkNotNull(host.contentResolver.openOutputStream(uri, "wt")).use { it.write(bytes) }
                "$format saved · ${bytes.size} bytes"
            }
        }
    }

    val json = rememberLauncherForActivityResult(CreateDocument("application/json")) { save(it, "JSON") }
    val csv = rememberLauncherForActivityResult(CreateDocument("text/csv")) { save(it, "CSV") }
    val pdf = rememberLauncherForActivityResult(CreateDocument("application/pdf")) { save(it, "PDF") }
    val open = rememberLauncherForActivityResult(OpenDocument()) { uri ->
        if (uri != null) runAction {
            review(withContext(Dispatchers.IO) {
                decodeBackup(checkNotNull(host.contentResolver.openInputStream(uri)).use { it.bounded() })
            })
            "Review the backup before restoring."
        }
    }

    /** @param token Temporary Drive token. @return Short success or preview message. */
    suspend fun transfer(token: String): String {
        if (downloading) {
            review(host.authorized(token) { decodeBackup(it.download()) })
            return "Review the backup before restoring."
        }
        host.uploadSnapshot(token)
        return "Backup saved to Darts App."
    }

    val consent = rememberLauncherForActivityResult(StartIntentSenderForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) runAction {
            val grant = Identity.getAuthorizationClient(host).getAuthorizationResultFromIntent(result.data)
            transfer(requireNotNull(grant.accessToken))
        } else message = "Drive permission cancelled."
    }

    /** @param restore True for a preview. Background workers cannot show a permission prompt. */
    fun drive(restore: Boolean) {
        if (busy) return
        downloading = restore
        runAction {
            val response = grant(host, requireNotNull(account))
            if (response.hasResolution()) {
                consent.launch(IntentSenderRequest.Builder(requireNotNull(response.pendingIntent)).build())
                "Waiting for Drive permission."
            } else transfer(requireNotNull(response.accessToken))
        }
    }

    Scaffold { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            TextButton(leave, enabled = !busy) { Text("‹ Players") }
            Text("Storage & export", style = MaterialTheme.typography.headlineMedium)
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (message.isNotEmpty()) Text(message, color = MaterialTheme.colorScheme.secondary)
            Text("Full backup", style = MaterialTheme.typography.titleLarge)
            Text("JSON includes all profiles and games, including unfinished games. Store it privately. Limit 16 MiB.")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button({ json.launch("Darts-${LocalDate.now()}.json") }, enabled = !busy) { Text("Save JSON") }
                OutlinedButton({ open.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) },
                    enabled = !busy) { Text("Restore file") }
            }
            HorizontalDivider()
            Text("Player reports", style = MaterialTheme.typography.titleLarge)
            Text("Select one or more players. Reports include completed matches only. Choose Drive in the file picker if available.")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (p in players) {
                    val id = p.id.toString()
                    FilterChip(id in chosen, {
                        chosen = ArrayList(if (id in chosen) chosen - id else chosen + id)
                    }, { Text(p.displayName + " · " + id.take(4)) })
                }
            }
            FlowRow {
                FilterChip(start.isEmpty(), { start = "" }, { Text("Lifetime") })
                CalendarButton(if (start.isEmpty()) LocalDate.now() else LocalDate.parse(start)) {
                    start = it.toString()
                    end = maxOf(start, end)
                }
                if (start.isNotEmpty()) CalendarButton(LocalDate.parse(end)) {
                    end = it.toString()
                    start = minOf(start, end)
                }
            }
            if (start.isEmpty()) Text("Tap the date to set a custom range.")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button({ csv.launch("Darts-report.csv") }, enabled = !busy && chosen.isNotEmpty()) { Text("Save CSV") }
                Button({ pdf.launch("Darts-report.pdf") }, enabled = !busy && chosen.isNotEmpty()) { Text("Save PDF") }
            }
            HorizontalDivider()
            Text("Google Drive", style = MaterialTheme.typography.titleLarge)
            if (BuildConfig.WEB_CLIENT_ID.isBlank()) {
                Text("Optional. Configure the Google web client ID and rebuild to connect.")
            } else if (account == null) {
                if (busy) Text("Waiting for Google…") else if (message.isNotBlank()) Text(message)
                for (alternate in listOf(false, true)) {
                    Button({ runAction {
                        val email = chooseAccount(host, alternate)
                        prefs.edit().putString("account", email).apply()
                        account = email
                        "Account selected. Tap Back up now or Restore from Drive to authorize."
                    } }, enabled = !busy) {
                        Text(if (alternate) "Try alternate account picker" else "Sign in with Google")
                    }
                }
            } else {
                Text(account.orEmpty())
                Text("Last Drive backup · " + if (last == 0L) "Never" else Date(last).toString())
                Text(status.orEmpty())
                Text("Back up now replaces Darts App/DartsScorer.json. Restore first on a new device.")
                Button({ confirmUpload = true }, enabled = !busy && players.isNotEmpty()) { Text("Back up now") }
                OutlinedButton({ drive(true) }, enabled = !busy) { Text("Restore from Drive") }
                Text("Automatic backup after matches")
                Switch(auto, { enabled ->
                    auto = enabled
                    prefs.edit().putBoolean("auto", enabled).apply()
                    if (!enabled) WorkManager.getInstance(host).cancelUniqueWork("darts-drive")
                }, enabled = !busy && last > 0L)
                if (last == 0L) Text("Make a manual backup to enable automatic backups.")
                if (auto) {
                    Text("Wi-Fi only for automatic backups")
                    Switch(wifi, { wifi = it; prefs.edit().putBoolean("wifi", it).apply() })
                }
                TextButton({
                    WorkManager.getInstance(host).cancelUniqueWork("darts-drive")
                    prefs.edit().clear().apply()
                    auto = false
                    wifi = true
                    account = null
                    message = "Disconnected on this device."
                }, enabled = !busy) { Text("Disconnect") }
                if (busy) Text("Working…") else Text(message)
            }
        }
    }
    if (confirmUpload) {
        AlertDialog(onDismissRequest = { confirmUpload = false },
            title = { Text("Back up all players?") },
            text = { Text("This replaces the current DartsScorer.json in $account with the games on this device. Restore first if you need to merge another device’s history.") },
            confirmButton = { Button({ confirmUpload = false; drive(false) }) { Text("Back up") } },
            dismissButton = { TextButton({ confirmUpload = false }) { Text("Cancel") } })
    }
    preview?.let { archive ->
        AlertDialog(onDismissRequest = { preview = null }, title = { Text("Merge backup?") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text("${archive.players.size} profiles · ${archive.games.size} games. Existing match IDs stay local. Newer profile edits win.")
                    if (conflicts.isNotEmpty()) {
                        Text("${conflicts.size} conflicting matches will be skipped. Preserve both copies.")
                        conflicts.forEach { Text(it) }
                    }
                }
            },
            confirmButton = { Button({
                preview = null
                runAction {
                    val count = withContext(Dispatchers.IO) { dao.merge(archive) }
                    "Restore complete · $count new games."
                }
            }) { Text("Merge") } },
            dismissButton = { TextButton({ preview = null }) { Text("Cancel") } })
    }
}
