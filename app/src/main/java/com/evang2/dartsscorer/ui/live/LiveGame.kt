/* Bridge between the Room-backed session and the scoreboard. Only the engine scores visits. */
package com.evang2.dartsscorer.ui.live

import com.evang2.dartsscorer.data.MatchSession
import com.evang2.dartsscorer.domain.model.*
import com.evang2.dartsscorer.domain.x01.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.util.Locale

/**
 * @property pending Uncommitted keypad score awaiting the missed double count.
 * @property missed Optional misses for a visit that did not win.
 * @property digits Unsubmitted visit total.
 * @property choices Legal finishes while confirmation is open.
 * @property message Feedback for the latest command.
 * @property busy Prevent duplicate commits.
 * @property redo Session history can be replayed.
 */
data class Entry(
    val pending: Int? = null,
    val missed: Int? = null,
    val digits: String = "",
    val choices: List<CheckoutOption> = emptyList(),
    val message: String = "",
    val busy: Boolean = false,
    val redo: Boolean = false
)

/**
 * @param visits One player's visits this leg, including zero scores.
 * @return Three-dart average weighted by actual darts used on the winning visit.
 */
fun average(visits: List<Visit>): String {
    val darts = visits.sumOf { it.dartsThrown }
    return if (darts == 0) "0.00" else
        String.format(Locale.ROOT, "%.2f", visits.sumOf { it.points } * 3.0 / darts)
}

/**
 * @param session Authoritative match and persistent operations.
 * @param finished Notify the optional backup scheduler after a saved win.
 * @param scope ViewModel lifetime keeps saves running across rotation.
 */
class LiveGame(private val session: MatchSession, private val scope: CoroutineScope, private val finished: () -> Unit = {}) {
    /** Buffer a single commit event without replaying it on rotation. */
    private val feedback = MutableSharedFlow<Cue>(extraBufferCapacity = 1)
    /** Only the visible scoreboard listens for audio and haptics. */
    val cues = feedback.asSharedFlow()

    /** Each new snapshot has already been saved. */
    val match = session.state
    /** Mutable input stays outside match history until submitted. */
    private val input = MutableStateFlow(Entry())
    /** Read-only keypad and dialog state. */
    val entry = input.asStateFlow()

    /** @param digits Replacement keypad text after typing or deleting. */
    fun type(digits: String) {
        if (!input.value.busy && digits.length <= 3 && digits.all { it in '0'..'9' })
            input.value = input.value.copy(digits = digits, message = "")
    }

    /** @param count Null to clear the selection. Never assume a zero. */
    fun misses(count: Int?) {
        if (!input.value.busy) input.value = input.value.copy(missed = count)
    }

    /** @param total Keypad total. Preview the outcome before advancing the turn in Room. */
    fun keypad(total: Int) {
        val old = input.value
        if (old.busy) return
        val preview = X01Engine(match.value)
        if (old.missed == null && preview.checkoutOptions().any { it.maxAttempts > 0 } &&
            preview.submit(total) is Submission.Recorded) {
            input.value = old.copy(pending = total, message = "")
        } else submit(total)
    }

    /** @param count Confirmed misses or null if the player chooses to skip. */
    fun confirmMisses(count: Int?) {
        val old = input.value
        val total = old.pending ?: return
        if (old.busy) return
        input.value = old.copy(pending = null, missed = count)
        submit(total)
    }

    /** @param total Zero is the combined No Score / Bust shortcut. */
    fun submit(total: Int) = runCommand { this.submit(total, input.value.missed) }

    /** Close the prompt without recording anything. */
    fun cancel() {
        if (!input.value.busy) input.value = input.value.copy(choices = emptyList(), pending = null)
    }

    /**
     * @param darts Winning dart index in this visit.
     * @param attempts Attempts including the hit, absent for straight out.
     * @param target Actual final double, never inferred from the recommendation.
     */
    fun finish(darts: Int, attempts: Int?, target: Dart?) =
        runCommand { this.finish(darts, attempts, target) }

    /** Restore the previous turn or leg boundary. */
    fun undo() = runCommand { this.undo() }

    /** Replay the last undone action. */
    fun redo() = runCommand { this.redo() }

    /** Advance only after a leg win. */
    fun next() = runCommand { this.nextLeg() }

    /** @param action A session operation. Preserve input if storage rejects a write. */
    private fun runCommand(action: suspend MatchSession.() -> Any) {
        val old = input.value
        if (old.busy) return
        input.value = old.copy(busy = true, message = "")
        scope.launch {
            try {
                val before = match.value
                val result = session.action()
                input.value = when (result) {
                    is Submission.NeedsCheckout -> old.copy(choices = result.options, message = "")
                    is Submission.Invalid -> old.copy(message = result.reason)
                    is Submission.Recorded -> Entry(message = when (val v = result.visit) {
                        is Visit.Bust -> "Bust"
                        Visit.NoScoreOrBust -> "No score / bust"
                        else -> if (v.points >= 100) "${v.points}!" else ""
                    }, redo = session.canRedo)
                    else -> Entry(redo = session.canRedo)
                }
                if (result is Submission.Recorded) {
                    feedback.tryEmit(result.visit.cue(before.currentPlayer?.displayName.orEmpty(),
                        result.visit is Visit.Checkout && X01Engine(match.value).standings.matchWinnerId != null))
                }
                // A scheduling failure must never make the player re-enter a saved checkout.
                if (before !== match.value && match.value.currentLeg.winnerId != null &&
                    X01Engine(match.value).standings.matchWinnerId != null) {
                    try { finished() } catch (_: Exception) {
                        input.value = input.value.copy(message = "Match saved · backup scheduling failed")
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                input.value = old.copy(message = "Couldn’t save. Retry or reopen the match.")
            }
        }
    }
}
