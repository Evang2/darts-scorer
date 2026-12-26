/* One-shot feedback for committed visits. Rotation, reopening a game and undo never replay audio. */
package com.evang2.dartsscorer.ui.live

import android.media.AudioManager
import android.media.ToneGenerator
import android.speech.tts.TextToSpeech
import android.view.HapticFeedbackConstants
import androidx.compose.animation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import com.evang2.dartsscorer.domain.model.Visit
import com.evang2.dartsscorer.ui.settings.LocalOptions
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

/** @property words Spoken score. @property banner Optional high-score, bust or win callout. */
data class Cue(val words: String, val banner: String?)

/** @param winner Name for a checkout. @param matchWon Whether this finish ends the match. @return Truthful feedback from the accepted result. */
fun Visit.cue(winner: String, matchWon: Boolean): Cue {
    val text = when (this) {
        is Visit.Checkout -> "$winner wins the " + if (matchWon) "match" else "leg"
        Visit.NoScoreOrBust -> "No score"
        is Visit.Bust -> "Bust"
        else -> points.toString()
    }
    return Cue(text, when {
        this is Visit.Checkout || this is Visit.Bust -> text
        points >= 100 -> "$points!"
        else -> null
    })
}

/** @param game Active session. Dispose sound resources and screen flags on navigation away. */
@Composable
fun VisitFeedback(game: LiveGame, showBanner: Boolean, fallback: @Composable () -> Unit) {
    val p = LocalOptions.current
    val view = LocalView.current
    val owner = LocalLifecycleOwner.current
    val context = LocalContext.current.applicationContext
    var voice by remember { mutableStateOf<TextToSpeech?>(null) }
    var unavailable by remember { mutableStateOf(false) }
    var tone by remember { mutableStateOf<ToneGenerator?>(null) }
    var banner by remember { mutableStateOf<String?>(null) }
    DisposableEffect(view, p.awake) {
        val old = view.keepScreenOn
        if (p.awake) view.keepScreenOn = true
        onDispose { view.keepScreenOn = old }
    }
    DisposableEffect(p.sound) {
        val player = if (p.sound) runCatching { ToneGenerator(AudioManager.STREAM_MUSIC, 35) }.getOrNull() else null
        tone = player
        onDispose { player?.release() }
    }
    DisposableEffect(p.voice) {
        var active = true
        var engine: TextToSpeech? = null
        if (p.voice) {
            engine = TextToSpeech(context) { result ->
                view.post {
                    if (active) {
                        val tts = engine
                        val installed = if (result == TextToSpeech.SUCCESS) tts?.voices?.firstOrNull {
                            it.locale.language == "en" && !it.isNetworkConnectionRequired &&
                                "notInstalled" !in it.features.orEmpty()
                        } else null
                        if (installed != null && tts?.setVoice(installed) == TextToSpeech.SUCCESS) voice = tts
                        else unavailable = true
                    }
                }
            }
        }
        onDispose { active = false; engine?.stop(); engine?.shutdown() }
    }
    LaunchedEffect(game, p, owner) {
        game.cues.collectLatest { cue ->
            if (owner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
                if (p.haptic) view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                tone?.startTone(ToneGenerator.TONE_PROP_BEEP, 80)
                voice?.speak(cue.words, TextToSpeech.QUEUE_FLUSH, null, "visit")
                banner = cue.banner
                delay(1600)
                banner = null
            }
        }
    }
    LaunchedEffect(unavailable) {
        if (unavailable) {
            banner = "English offline voice unavailable"
            delay(1800)
            if (banner == "English offline voice unavailable") banner = null
        }
    }
    if (showBanner && banner != null) {
        Surface(color = MaterialTheme.colorScheme.secondary, shape = MaterialTheme.shapes.medium) {
            Text(banner.orEmpty(), Modifier.fillMaxWidth().padding(horizontal = 8.dp)
                .semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.titleMedium, maxLines = 1)
        }
    } else fallback()
}
