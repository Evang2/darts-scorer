/* Local display and scoring preferences. Match history and OAuth settings stay separate. */
package com.evang2.dartsscorer.ui.settings

import android.content.SharedPreferences
import androidx.compose.runtime.staticCompositionLocalOf
import com.evang2.dartsscorer.domain.model.*
import com.evang2.dartsscorer.ui.setup.Setup

/** Application palette policy. */
enum class ThemeMode { Dark, Light, System }

/**
 * @property theme Device colour preference or a fixed palette.
 * @property awake Prevent dimming only while playing.
 * @property haptic Physical confirmation of an accepted visit.
 * @property sound Short confirmation tone.
 * @property voice Offline English score announcements.
 * @property routes Show suggested checkouts and setup shots.
 * @property motion Show animated high scores, busts and wins.
 * @property rules Starting point for new games only.
 */
data class Preferences(
    val theme: ThemeMode = ThemeMode.Dark,
    val awake: Boolean = true,
    val haptic: Boolean = false,
    val sound: Boolean = false,
    val voice: Boolean = false,
    val routes: Boolean = true,
    val motion: Boolean = true,
    val rules: X01Rules = X01Rules()
) {
    /** @return A fresh setup without the last game's players or saved session. */
    fun newGame() = Setup(
        score = rules.startingScore.toString(),
        custom = rules.startingScore !in listOf(301, 501, 701),
        length = rules.length.toString(), perSet = rules.legsPerSetToWin?.toString(), rules = rules
    )

    /** @param store Private application preferences. Persist a coherent set of defaults. */
    fun save(store: SharedPreferences) {
        store.edit().putString("theme", theme.name).putBoolean("awake", awake)
            .putBoolean("haptic", haptic).putBoolean("sound", sound).putBoolean("voice", voice)
            .putBoolean("routes", routes).putBoolean("motion", motion)
            .putInt("score", rules.startingScore).putInt("length", rules.length)
            .putInt("perSet", rules.legsPerSetToWin ?: 0).putString("format", rules.format.name)
            .putString("entry", rules.entry.name).putString("finish", rules.finish.name)
            .putBoolean("alternate", rules.alternateStarts).putBoolean("margin", rules.winByTwo).apply()
    }
}

/** @return Stored settings, falling back safely if a future version changes an enum. */
fun SharedPreferences.options(): Preferences = try {
    Preferences(
        ThemeMode.valueOf(getString("theme", "Dark")!!), getBoolean("awake", true),
        getBoolean("haptic", false), getBoolean("sound", false), getBoolean("voice", false),
        getBoolean("routes", true), getBoolean("motion", true),
        X01Rules(getInt("score", 501), X01Rule.valueOf(getString("entry", "STRAIGHT")!!),
            X01Rule.valueOf(getString("finish", "DOUBLE")!!),
            X01Rules.Format.valueOf(getString("format", "BEST_OF")!!), getInt("length", 5),
            getInt("perSet", 0).takeIf { it > 0 }, getBoolean("alternate", true), getBoolean("margin", false))
    )
} catch (_: RuntimeException) { Preferences() }

/** Screens can read display settings without referencing an Android activity. */
val LocalOptions = staticCompositionLocalOf { Preferences() }
