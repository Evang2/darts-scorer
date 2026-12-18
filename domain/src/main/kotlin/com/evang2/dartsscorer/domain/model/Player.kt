/*
 * Player identity in the domain layer. The same profile can appear in many
 * matches, so scores and turn order belong to the match instead of the player.
 */
package com.evang2.dartsscorer.domain.model

import java.util.UUID

/**
 * A saved profile, also used as a snapshot of the player when a match starts.
 *
 * @property name Player's name. Two players can share a name.
 * @property nickname Optional scoreboard name.
 * @property avatarArgb Packed alpha, red, green and blue bytes, independent of Compose.
 * @property id Stable identifier. Reuse it when loading, renaming or restoring a profile.
 */
data class Player(
    val name: String,
    val nickname: String? = null,
    val avatarArgb: Int = 0xFFE58B32.toInt(),
    val id: UUID = UUID.randomUUID()
) {
    init {
        require(name.isNotBlank()) { "A player needs a name" }
    }

    /** Clearing the nickname in the editor should restore the regular name. */
    val displayName: String
        get() = nickname?.trim()?.takeIf { it.isNotEmpty() } ?: name.trim()
}
