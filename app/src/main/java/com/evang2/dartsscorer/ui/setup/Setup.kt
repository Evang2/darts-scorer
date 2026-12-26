/* Translate partially typed X01 settings into valid domain rules before writing to Room. */
package com.evang2.dartsscorer.ui.setup

import com.evang2.dartsscorer.ui.live.LiveGame
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.evang2.dartsscorer.data.MatchRepository
import com.evang2.dartsscorer.domain.model.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.util.UUID

/**
 * @property seats IDs in selection order, independent of the database sort.
 * @property first Selected starter. Null defaults to the first seat.
 * @property score Starting points as text so the field can be cleared.
 * @property custom Whether to show the custom score field.
 * @property length Number of legs or sets for the chosen format.
 * @property perSet Legs needed per set, or null for legs only.
 * @property rules Remaining options and defaults from the scoring engine.
 * @property saving Prevent repeat taps while Room writes.
 * @property failed Whether to show the retry message.
 * @property resumeFailed Show a loading error rather than a blank new game.
 * @property started Saved opening position for the next screen.
 */
data class Setup(
    val seats: List<UUID> = emptyList(),
    val first: UUID? = null,
    val score: String = "501",
    val custom: Boolean = false,
    val length: String = "5",
    val perSet: String? = null,
    val rules: X01Rules = X01Rules(),
    val saving: Boolean = false,
    val failed: Boolean = false,
    val resumeFailed: Boolean = false,
    val started: LiveGame? = null
) {
    /**
     * @param id Profile tapped in the roster.
     * @return Updated order, resetting the starter if removed.
     */
    fun toggle(id: UUID): Setup = when {
        id in seats -> copy(seats = seats - id, first = first?.takeUnless { it == id })
        seats.size >= 8 -> this
        else -> copy(seats = seats + id)
    }

    /** @return Valid settings or null while any numeric input is incomplete or invalid. */
    fun validated(): X01Rules? {
        val points = score.toIntOrNull() ?: return null
        val games = length.toIntOrNull() ?: return null
        val legs = if (perSet == null) null else perSet.toIntOrNull() ?: return null
        return try {
            // Keep the domain constructor authoritative for odd lengths and score limits.
            rules.copy(startingScore = points, length = games, legsPerSetToWin = legs)
        } catch (_: IllegalArgumentException) {
            null
        }
    }
}

/** @param matches Offline sessions. @param finished Schedule optional backup after a win. */
class SetupViewModel(private val matches: MatchRepository, private val finished: () -> Unit = {}) : ViewModel() {
    /** Null returns the user to the profile list. */
    private val current = MutableStateFlow<Setup?>(null)
    /** Read-only snapshot observed by the activity. */
    val state = current.asStateFlow()

    private val retries = MutableStateFlow(0)
    @OptIn(ExperimentalCoroutinesApi::class)
    val pending = retries.flatMapLatest {
        matches.unfinishedIds.map { Result.success(it) }.catch { emit(Result.failure(it)) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), Result.success(emptyList()))
    fun retryPending() { retries.value++ }

    fun resume(id: UUID? = null) {
        if (current.value != null) return
        current.value = Setup(saving = true)
        viewModelScope.launch {
            try {
                val session = if (id == null) matches.resumeLatest() else requireNotNull(matches.load(id))
                require(session?.state?.value?.let {
                    com.evang2.dartsscorer.domain.x01.X01Engine(it).standings.matchWinnerId
                } == null)
                current.value = session?.let { Setup(started = LiveGame(it, viewModelScope, finished)) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                current.value = Setup(resumeFailed = true)
            }
        }
    }

    /** @param next New form, or null to leave setup. */
    fun edit(next: Setup?) {
        if (current.value?.saving != true) current.value = next?.copy(failed = false)
    }

    /** @param roster Latest saved profiles, resolved by ID to preserve throwing order. */
    fun start(roster: List<Player>) {
        val form = current.value ?: return
        if (form.saving || form.started != null || form.seats.isEmpty()) return
        val rules = form.validated() ?: return
        val players = form.seats.map { id -> roster.find { it.id == id } ?: return }
        current.value = form.copy(saving = true, failed = false)
        viewModelScope.launch {
            try {
                val session = matches.start(players, form.first, rules)
                current.value = form.copy(started = LiveGame(session, viewModelScope, finished), failed = false)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                current.value = form.copy(failed = true)
            }
        }
    }
}
