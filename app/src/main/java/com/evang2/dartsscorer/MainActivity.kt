/*
 * Android entry point. The activity wires Room to the player ViewModel.
 * Compose observes state, keeping database work outside the UI.
 */
package com.evang2.dartsscorer

import android.graphics.Color
import androidx.compose.foundation.isSystemInDarkTheme
import com.evang2.dartsscorer.ui.settings.*
import com.evang2.dartsscorer.backup.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import com.evang2.dartsscorer.ui.stats.Dashboard
import com.evang2.dartsscorer.ui.setup.*
import com.evang2.dartsscorer.data.MatchRepository
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.evang2.dartsscorer.data.PlayerRepository
import com.evang2.dartsscorer.data.local.DatabaseProvider
import com.evang2.dartsscorer.ui.players.PlayerViewModel
import com.evang2.dartsscorer.ui.players.PlayersScreen
import com.evang2.dartsscorer.ui.theme.DartsScorerTheme

/** Hosts the player list and keeps its ViewModel across rotations. */
class MainActivity : ComponentActivity() {
    /** Use the process-wide Room instance so recreating the activity keeps the same data. */
    private val profiles by viewModels<PlayerViewModel> {
        viewModelFactory {
            initializer {
                val dao = DatabaseProvider.get(applicationContext).playerDao()
                PlayerViewModel(PlayerRepository(dao))
            }
        }
    }

    /** Retain the match form through rotation without sharing editor state. */
    private val setup by viewModels<SetupViewModel> {
        viewModelFactory {
            initializer {
                val app = applicationContext
                SetupViewModel(MatchRepository(DatabaseProvider.get(app).matchDao())) { scheduleBackup(app) }
            }
        }
    }

    /** @param savedInstanceState State Android retained from a previous activity instance. */
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val store = getSharedPreferences("preferences", MODE_PRIVATE)
        setContent {
            var prefs by remember { mutableStateOf(store.options()) }
            val save: (Preferences) -> Unit = { prefs = it; it.save(store) }
            val dark = when (prefs.theme) {
                ThemeMode.System -> isSystemInDarkTheme()
                ThemeMode.Dark -> true
                ThemeMode.Light -> false
            }
            DisposableEffect(dark) {
                val bars = if (dark) SystemBarStyle.dark(Color.TRANSPARENT)
                    else SystemBarStyle.light(Color.TRANSPARENT, Color.DKGRAY)
                enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
                onDispose { }
            }
            CompositionLocalProvider(LocalOptions provides prefs) {
                DartsScorerTheme(dark) {
                    val state by profiles.state.collectAsStateWithLifecycle()
                    val pending by setup.pending.collectAsStateWithLifecycle()
                    val form by setup.state.collectAsStateWithLifecycle()
                    var stats by rememberSaveable { mutableStateOf(false) }
                    var storage by rememberSaveable { mutableStateOf(false) }
                    var settings by rememberSaveable { mutableStateOf(false) }
                    var inventory by rememberSaveable { mutableStateOf(false) }
                    val repo = remember { MatchRepository(DatabaseProvider.get(applicationContext).matchDao()) }
                    if (inventory) {
                        AllMatches(repo, { inventory = false }) { id ->
                            inventory = false
                            setup.resume(id)
                        }
                    } else if (storage) {
                        StorageScreen(this@MainActivity, state.players.orEmpty()) { storage = false }
                    } else if (settings) {
                        SettingsScreen(save, { storage = true }) { settings = false }
                    } else if (stats) {
                        Dashboard(state.players.orEmpty(), repo) { stats = false }
                    } else if (form != null) SetupScreen(
                        requireNotNull(form), state.players.orEmpty(), setup::edit, setup::start,
                        saveRules = { save(prefs.copy(rules = it)) }
                    ) else PlayersScreen(
                        state = state,
                        onEdit = profiles::edit,
                        onSave = profiles::save,
                        onRetry = profiles::reload,
                        onSettings = { settings = true },
                        onStorage = { storage = true },
                        onStats = { stats = true },
                        onAllMatches = { inventory = true },
                        onRetryMatches = if (pending.isFailure) setup::retryPending else null,
                        onResume = if (pending.getOrNull().isNullOrEmpty()) null else ({ setup.resume() }),
                        onMatch = { setup.edit(prefs.newGame()) }
                    )
                }
            }
        }
    }
}
