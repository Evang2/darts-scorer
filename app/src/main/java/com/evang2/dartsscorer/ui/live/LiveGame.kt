/* Bridge between the Room-backed session and the scoreboard. Only the engine scores visits. */
package com.evang2.dartsscorer.ui.live

import com.evang2.dartsscorer.data.MatchSession
import com.evang2.dartsscorer.domain.model.*
import com.evang2.dartsscorer.domain.x01.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.util.Locale

/**
 * @property missed Optional misses for a visit that did not win.
 * @property digits Unsubmitted visit total.
 * @property choices Legal finishes while confirmation is open.
 * @property message Feedback for the latest command.
 * @property busy Prevent duplicate commits.
 * @property redo Session history can be replayed.
 */
data class Entry(
    val base: Match? = null,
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

    fun digit(key: Char) = type(input.value.digits + key)

    fun submitDigits() {
        val current = input.value
        if (current.base === match.value) current.digits.toIntOrNull()?.let(::keypad)
    }

    /** @param digits Replacement keypad text for this turn. */
    fun type(digits: String) {
        if (!input.value.busy && digits.length <= 3 && digits.all { it in '0'..'9' })
            input.value = input.value.copy(base = match.value, digits = digits, message = "")
    }

    /** @param count Null to clear the selection. Never assume a zero. */
    fun misses(count: Int?) {
        if (!input.value.busy) input.value = input.value.copy(missed = count, message = "")
    }

    /** Optional misses are chosen before the visit. No follow-up on zero or quick keys. */
    fun keypad(total: Int) = submit(total)

    fun clear() {
        if (!input.value.busy) input.value = Entry(redo = session.canRedo)
    }

    private var lastShortcut: Int? = null
    private var lastTap = 0L

    fun quick(total: Int, now: Long = android.os.SystemClock.elapsedRealtime()) {
        val old = input.value
        if (old.busy || old.choices.isNotEmpty()) return
        if (lastShortcut != null && now - lastTap in 0L..349L) return
        lastShortcut = total
        lastTap = now
        input.value = old.copy(base = match.value, digits = if (total == 0) "" else total.toString(), message = "")
        submit(total)
    }

    fun submit(total: Int) = runCommand {
        this.submit(total, X01Engine(state.value).visitMisses(total, input.value.missed))
    }

    /** Close the prompt without recording anything. */
    fun cancel() {
        if (!input.value.busy) input.value = Entry(redo = session.canRedo)
    }

    /**
     * @param darts Winning dart index in this visit.
     * @param attempts Attempts including the hit, absent for straight out.
     * @param target Actual final double, never inferred from the recommendation.
     */
    fun finish(darts: Int, attempts: Int?, target: Dart?) =
        runCommand { this.finish(darts, attempts, target) }

    /** Keep this result locked through navigation. Failure leaves it available for retry. */
    fun rematch(open: (LiveGame) -> Unit) {
        val old = input.value
        if (old.busy || X01Engine(match.value).standings.matchWinnerId == null) return
        input.value = old.copy(busy = true, message = "")
        scope.launch {
            val next = try {
                session.rematch()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                input.value = old.copy(message = "Rematch failed · retry or check All Matches")
                return@launch
            }
            open(LiveGame(next, scope, finished))
        }
    }

    /** Restore the previous turn or leg boundary. */
    fun undo() = runCommand { lastShortcut = null; this.undo() }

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
