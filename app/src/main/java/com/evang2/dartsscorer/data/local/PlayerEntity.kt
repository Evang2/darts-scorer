/*
 * Room's representation of one profile. Mapping here keeps table names
 * and storage types out of the Player model used by the scoring engine.
 */
package com.evang2.dartsscorer.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import com.evang2.dartsscorer.domain.model.Player
import java.util.UUID

/**
 * One local player. Names can change and are intentionally not unique.
 *
 * @property id Original UUID stored as text so exports can reuse it directly.
 * @property name Full name entered by the player.
 * @property nickname Optional scoreboard alias.
 * @property avatarArgb Packed colour, including the alpha channel.
 * @property updatedAtMillis Time of the last local save in Unix milliseconds.
 */
@Entity(tableName = "players")
data class PlayerEntity(
    @PrimaryKey val id: String,
    val name: String,
    val nickname: String?,
    @ColumnInfo(name = "avatar_argb") val avatarArgb: Int,
    @ColumnInfo(name = "updated_at_ms") val updatedAtMillis: Long
) {
    /** @return The original profile, preserving its identity across app restarts. */
    fun toPlayer(): Player = Player(
        name = name,
        nickname = nickname,
        avatarArgb = avatarArgb,
        id = UUID.fromString(id)
    )
}

/**
 * Copy the domain profile into a row without generating another UUID.
 *
 * @param updatedAtMillis Time of this edit. Reading a row must never change this value.
 * @return Row ready for Room to insert or update.
 */
fun Player.toEntity(updatedAtMillis: Long): PlayerEntity =
    PlayerEntity(id.toString(), name, nickname, avatarArgb, updatedAtMillis)
