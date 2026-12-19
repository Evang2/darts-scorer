/*
 * Room rows for X01 history. A match owns its seating order and its legs.
 * A visit belongs to one leg. Only darts actually identified by the player
 * get their own rows. A total alone cannot identify the segments hit.
 */
package com.evang2.dartsscorer.data.local

import androidx.room.*

/**
 * @property id Match UUID.
 * @property startingScore Initial points for every leg.
 * @property entry Opening rule name.
 * @property finish Checkout rule name.
 * @property format Best-of or first-to.
 * @property length Target specified in setup.
 * @property legsPerSetToWin Null in leg-only play.
 * @property alternateStarts Whether the starter rotates each leg.
 * @property winByTwo Whether a two-unit lead is required.
 * @property startedAt Start time in Unix milliseconds.
 * @property updatedAt Last accepted change in Unix milliseconds.
 * @property winnerId Null while this match can be resumed.
 * @property revision Incremented on each edit to detect a stale session.
 */
@Entity(tableName = "matches", indices = [Index("winnerId", "updatedAt")])
data class MatchEntity(
    @PrimaryKey val id: String,
    val startingScore: Int,
    val entry: String,
    val finish: String,
    val format: String,
    val length: Int,
    val legsPerSetToWin: Int?,
    val alternateStarts: Boolean,
    val winByTwo: Boolean,
    val startedAt: Long,
    val updatedAt: Long,
    val winnerId: String?,
    val revision: Long
)

/**
 * @property matchId Owner of this roster.
 * @property seat Zero-based throwing order.
 * @property playerId Stable link to the current profile.
 * @property name Display details are frozen at match start for historical scoreboards.
 * @property nickname Optional alias at match start.
 * @property avatarArgb Original avatar colour.
 */
@Entity(
    tableName = "match_players",
    primaryKeys = ["matchId", "seat"],
    indices = [Index("playerId", "matchId", unique = true)],
    foreignKeys = [
        ForeignKey(MatchEntity::class, ["id"], ["matchId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(PlayerEntity::class, ["id"], ["playerId"])
    ]
)
data class MatchPlayerEntity(
    val matchId: String,
    val seat: Int,
    val playerId: String,
    val name: String,
    val nickname: String?,
    val avatarArgb: Int
)

/**
 * @property id Original leg UUID, including when a leg is empty.
 * @property matchId Owning match.
 * @property position Zero-based leg order across sets.
 * @property setNumber One-based set number.
 * @property starterId Profile that threw first.
 */
@Entity(
    tableName = "legs",
    indices = [Index("matchId", "position", unique = true)],
    foreignKeys = [ForeignKey(MatchEntity::class, ["id"], ["matchId"], onDelete = ForeignKey.CASCADE)]
)
data class LegEntity(
    @PrimaryKey val id: String,
    val matchId: String,
    val position: Int,
    val setNumber: Int,
    val starterId: String
)

/**
 * @property legId The leg UUID and position together identify this visit.
 * @property position Zero-based visit index within the leg.
 * @property playerId Profile that threw.
 * @property kind Distinguishes confirmed busts, unknown zeros, scores and both finishes.
 * @property total Submitted points before cancelling a bust.
 * @property dartsThrown Count used for the player's average.
 * @property doubleAttempts Confirmed attempts including the hit, otherwise unknown.
 */
@Entity(
    tableName = "visits",
    primaryKeys = ["legId", "position"],
    indices = [Index("playerId")],
    foreignKeys = [
        ForeignKey(LegEntity::class, ["id"], ["legId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(PlayerEntity::class, ["id"], ["playerId"])
    ]
)
data class VisitEntity(
    val legId: String,
    val position: Int,
    val playerId: String,
    val kind: String,
    val total: Int,
    val dartsThrown: Int,
    val doubleAttempts: Int?
)

/**
 * @property legId Parent leg.
 * @property visitIndex Parent turn within the leg.
 * @property dartNumber One-based position in the visit.
 * @property number Reported segment, with 25 for bull.
 * @property multiplier Ring multiplier. Never inferred from a suggested route.
 */
@Entity(
    tableName = "darts",
    primaryKeys = ["legId", "visitIndex", "dartNumber"],
    foreignKeys = [ForeignKey(
        VisitEntity::class, ["legId", "position"], ["legId", "visitIndex"],
        onDelete = ForeignKey.CASCADE
    )]
)
data class DartEntity(
    val legId: String,
    val visitIndex: Int,
    val dartNumber: Int,
    val number: Int,
    val multiplier: Int
)
