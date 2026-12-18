/*
 * Pure Kotlin domain model for checkout suggestions and known dart hits.
 * A visit total alone cannot tell us which segments the player hit.
 */
package com.evang2.dartsscorer.domain.model

/**
 * Represents a single dartboard result.
 *
 * @property number Board number 1–20, 25 for bull, or 0 for a miss.
 * @property multiplier 1 for single, 2 for double, or 3 for treble.
 */
data class Dart(val number: Int, val multiplier: Int = 1) {

    init {
        // A miss has one representation, and the bull has no treble ring.
        val valid = when (number) {
            0 -> multiplier == 1
            in 1..20 -> multiplier in 1..3
            25 -> multiplier in 1..2
            else -> false
        }

        require(valid) {
            "Invalid dart: number=$number, multiplier=$multiplier"
        }
    }

    /** Points scored before any game-specific rules apply. */
    val points: Int = number * multiplier

    /** The inner bull counts as a double for both opening and finishing. */
    val isDouble: Boolean = multiplier == 2

    /** Label used in a checkout route, such as 20, D20 or T20. */
    val notation: String = when {
        number == 0 -> "MISS"
        number == 25 && isDouble -> "BULL"
        isDouble -> "D$number"
        multiplier == 3 -> "T$number"
        else -> number.toString()
    }
}