/* Verify that saved rules and announcements match the scoring model without using a device. */
package com.evang2.dartsscorer.ui.settings

import com.evang2.dartsscorer.domain.model.*
import com.evang2.dartsscorer.ui.live.cue
import org.junit.Assert.*
import org.junit.Test

/** Check persistent defaults and feedback text independently of device hardware. */
class PreferencesTest {
    /** Custom scores and sets survive conversion, with no players carried over. */
    @Test fun customDefaults() {
        val rules = X01Rules(170, X01Rule.DOUBLE, X01Rule.STRAIGHT,
            X01Rules.Format.FIRST_TO, 2, 3, alternateStarts = false)
        val form = Preferences(rules = rules).newGame()
        assertTrue(form.custom)
        assertTrue(form.seats.isEmpty())
        assertNull(form.started)
        assertEquals(rules, form.validated())
    }

    /** Default match stays at 501 and all audible feedback starts off. */
    @Test fun quietByDefault() {
        val p = Preferences()
        assertFalse(p.voice || p.sound || p.haptic)
        assertEquals(ThemeMode.Dark, p.theme)
        assertEquals(X01Rules(), p.newGame().validated())
    }

    /** A zero shortcut never claims to know why no points were scored. */
    @Test fun zeros() {
        assertEquals("No score", Visit.NoScoreOrBust.cue("A", false).words)
        assertEquals("Bust", Visit.Bust(60).cue("A", false).banner)
    }

    /** Win cues take priority over a high checkout total. */
    @Test fun winners() {
        val finish = Visit.DoubleOut(170, 3, 1, Dart(25, 2))
        assertEquals("Ace wins the leg", finish.cue("Ace", false).banner)
        assertEquals("Ace wins the match", finish.cue("Ace", true).words)
    }

    /** Low scores are spoken without the large milestone treatment. */
    @Test fun scoreBands() {
        assertNull(Visit.Score(99).cue("A", false).banner)
        for (score in listOf(100, 140, 180)) assertEquals("$score!", Visit.Score(score).cue("A", false).banner)
    }
}
