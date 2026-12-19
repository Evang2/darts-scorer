/*
 * Android entry point. The activity wires Room to the player ViewModel.
 * Compose observes state, keeping database work outside the UI.
 */
package com.evang2.dartsscorer

import android.graphics.Color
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

    /** @param savedInstanceState State Android retained from a previous activity instance. */
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val bars = SystemBarStyle.dark(Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
        setContent {
            DartsScorerTheme {
                val state by profiles.state.collectAsStateWithLifecycle()
                PlayersScreen(
                    state = state,
                    onEdit = profiles::edit,
                    onSave = profiles::save,
                    onRetry = profiles::reload
                )
            }
        }
    }
}
