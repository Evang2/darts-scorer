/*
 * Holds the editable form while Room remains the source of truth for saved
 * profiles. Changes to a draft are isolated until Save succeeds.
 */
package com.evang2.dartsscorer.ui.players

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.evang2.dartsscorer.data.PlayerRepository
import com.evang2.dartsscorer.domain.model.Player
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.util.UUID

/**
 * @property id Generated once for a new player or copied from the edited player.
 * @property name Full name, temporarily allowed to be empty while typing.
 * @property nickname Optional alias.
 * @property colour Packed ARGB avatar colour.
 * @property editing Whether this form edits an existing profile.
 */
data class PlayerDraft(
    val id: UUID = UUID.randomUUID(),
    val name: String = "",
    val nickname: String = "",
    val colour: Int = 0xFFE58B32.toInt(),
    val editing: Boolean = false
) {
    /** @return A validated profile with whitespace trimmed and the same UUID. */
    fun toPlayer(): Player = Player(name.trim(), nickname.trim().ifEmpty { null }, colour, id)
}

/**
 * @property players Saved rows, or null until the first database response.
 * @property draft Active form, or null while browsing.
 * @property saving Prevent double taps during a write.
 * @property readFailed Whether the list needs a retry.
 * @property saveFailed Whether to keep the draft visible with an error.
 */
data class PlayersState(
    val players: List<Player>? = null,
    val draft: PlayerDraft? = null,
    val saving: Boolean = false,
    val readFailed: Boolean = false,
    val saveFailed: Boolean = false
)

/** @param repository Offline profile storage shared with match setup. */
class PlayerViewModel(private val repository: PlayerRepository) : ViewModel() {
    /** Only this ViewModel can publish a changed screen state. */
    private val current = MutableStateFlow(PlayersState())

    /** The screen collects this stream while its activity is visible. */
    val state = current.asStateFlow()

    /** Cancelling the old collector avoids duplicate subscriptions on retry. */
    private var observer: Job? = null

    init { reload() }

    /** Listen to inserts and edits, including updates from other screens. */
    fun reload() {
        observer?.cancel()
        current.update { it.copy(readFailed = false) }
        observer = viewModelScope.launch {
            repository.players.catch {
                current.update { it.copy(readFailed = true) }
            }.collect { rows -> current.update { it.copy(players = rows) } }
        }
    }

    /** @param draft The new form state, or null to discard unsaved changes. */
    fun edit(draft: PlayerDraft?) {
        current.update { if (it.saving) it else it.copy(draft = draft, saveFailed = false) }
    }

    /** Persist the draft once. On failure keep the original ID and input for retry. */
    fun save() {
        val form = state.value.draft ?: return
        if (form.name.isBlank() || state.value.saving) return
        current.update { it.copy(saving = true, saveFailed = false) }
        viewModelScope.launch {
            try {
                repository.save(form.toPlayer())
                current.update { it.copy(draft = null, saving = false) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                current.update { it.copy(saving = false, saveFailed = true) }
            }
        }
    }
}

/** @return A separate editable copy that retains the saved profile's identity. */
fun Player.toDraft(): PlayerDraft =
    PlayerDraft(id, name, nickname.orEmpty(), avatarArgb, editing = true)
