/* Explicit, versioned JSON keys keep release obfuscation from changing the backup format. */
package com.evang2.dartsscorer.backup

import com.evang2.dartsscorer.data.local.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.InputStream

/** Keep reads bounded even if a document provider reports an incorrect length. */
const val MAX_BYTES = 16 * 1024 * 1024

/** @return File contents or an error before a large document can exhaust the heap. */
fun InputStream.bounded(): ByteArray {
    val out = java.io.ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    while (true) {
        val n = read(buffer)
        if (n < 0) return out.toByteArray()
        require(out.size() + n <= MAX_BYTES) { "File exceeds 16 MiB" }
        out.write(buffer, 0, n)
    }
}

/** @param encode Row encoder. @return A JSON array preserving turn order. */
private fun <T> List<T>.array(encode: (T) -> JSONObject) =
    JSONArray().also { a -> forEach { a.put(encode(it)) } }

/** @param name Required array. @param read Row decoder. @return Ordered rows. */
private fun <T> JSONObject.rows(name: String, read: (JSONObject) -> T): List<T> {
    val array = getJSONArray(name)
    return List(array.length()) { read(array.getJSONObject(it)) }
}

/** @param archive Database snapshot. @return Portable UTF-8 data including unfinished matches. */
fun encodeBackup(archive: Archive): ByteArray = JSONObject()
    .put("format", "darts-scorer").put("version", 1)
    .put("players", archive.players.array { it.json() })
    .put("games", archive.games.array { game ->
        JSONObject().put("header", game.header.json()).put("roster", game.roster.array { it.json() })
            .put("legs", game.legs.array { it.json() }).put("visits", game.visits.array { it.json() })
            .put("darts", game.darts.array { it.json() })
    }).toString().toByteArray().also { require(it.size <= MAX_BYTES) { "Backup exceeds 16 MiB" } }

/** @param bytes UTF-8 file. @return Validated preview, without modifying Room. */
fun decodeBackup(bytes: ByteArray): Archive {
    require(bytes.size <= MAX_BYTES)
    val root = JSONObject(String(bytes, Charsets.UTF_8))
    require(root.getString("format") == "darts-scorer" && root.getInt("version") == 1)
    return Archive(root.rows("players") { it.player() }, root.rows("games") {
        GameRows(it.getJSONObject("header").match(), it.rows("roster") { r -> r.matchPlayer() },
            it.rows("legs") { r -> r.leg() }, it.rows("visits") { r -> r.visit() },
            it.rows("darts") { r -> r.dart() })
    }).also { it.validate() }
}

/** @return Stable storage keys for PlayerEntity. */
private fun PlayerEntity.json() = JSONObject()
    .put("id", id)
    .put("name", name)
    .put("nickname", nickname ?: JSONObject.NULL)
    .put("avatarArgb", avatarArgb)
    .put("updatedAtMillis", updatedAtMillis)

/** @return A decoded PlayerEntity with its original keys. */
private fun JSONObject.player() = PlayerEntity(
    getString("id"),
    getString("name"),
    if (isNull("nickname")) null else getString("nickname"),
    getInt("avatarArgb"),
    getLong("updatedAtMillis"),
)

/** @return Stable storage keys for MatchEntity. */
private fun MatchEntity.json() = JSONObject()
    .put("id", id)
    .put("startingScore", startingScore)
    .put("entry", entry)
    .put("finish", finish)
    .put("format", format)
    .put("length", length)
    .put("legsPerSetToWin", legsPerSetToWin ?: JSONObject.NULL)
    .put("alternateStarts", alternateStarts)
    .put("winByTwo", winByTwo)
    .put("startedAt", startedAt)
    .put("updatedAt", updatedAt)
    .put("winnerId", winnerId ?: JSONObject.NULL)
    .put("revision", revision)

/** @return A decoded MatchEntity with its original keys. */
private fun JSONObject.match() = MatchEntity(
    getString("id"),
    getInt("startingScore"),
    getString("entry"),
    getString("finish"),
    getString("format"),
    getInt("length"),
    if (isNull("legsPerSetToWin")) null else getInt("legsPerSetToWin"),
    getBoolean("alternateStarts"),
    getBoolean("winByTwo"),
    getLong("startedAt"),
    getLong("updatedAt"),
    if (isNull("winnerId")) null else getString("winnerId"),
    getLong("revision"),
)

/** @return Stable storage keys for MatchPlayerEntity. */
private fun MatchPlayerEntity.json() = JSONObject()
    .put("matchId", matchId)
    .put("seat", seat)
    .put("playerId", playerId)
    .put("name", name)
    .put("nickname", nickname ?: JSONObject.NULL)
    .put("avatarArgb", avatarArgb)

/** @return A decoded MatchPlayerEntity with its original keys. */
private fun JSONObject.matchPlayer() = MatchPlayerEntity(
    getString("matchId"),
    getInt("seat"),
    getString("playerId"),
    getString("name"),
    if (isNull("nickname")) null else getString("nickname"),
    getInt("avatarArgb"),
)

/** @return Stable storage keys for LegEntity. */
private fun LegEntity.json() = JSONObject()
    .put("id", id)
    .put("matchId", matchId)
    .put("position", position)
    .put("setNumber", setNumber)
    .put("starterId", starterId)

/** @return A decoded LegEntity with its original keys. */
private fun JSONObject.leg() = LegEntity(
    getString("id"),
    getString("matchId"),
    getInt("position"),
    getInt("setNumber"),
    getString("starterId"),
)

/** @return Stable storage keys for VisitEntity. */
private fun VisitEntity.json() = JSONObject()
    .put("legId", legId)
    .put("position", position)
    .put("playerId", playerId)
    .put("kind", kind)
    .put("total", total)
    .put("dartsThrown", dartsThrown)
    .put("doubleAttempts", doubleAttempts ?: JSONObject.NULL)

/** @return A decoded VisitEntity with its original keys. */
private fun JSONObject.visit() = VisitEntity(
    getString("legId"),
    getInt("position"),
    getString("playerId"),
    getString("kind"),
    getInt("total"),
    getInt("dartsThrown"),
    if (isNull("doubleAttempts")) null else getInt("doubleAttempts"),
)

/** @return Stable storage keys for DartEntity. */
private fun DartEntity.json() = JSONObject()
    .put("legId", legId)
    .put("visitIndex", visitIndex)
    .put("dartNumber", dartNumber)
    .put("number", number)
    .put("multiplier", multiplier)

/** @return A decoded DartEntity with its original keys. */
private fun JSONObject.dart() = DartEntity(
    getString("legId"),
    getInt("visitIndex"),
    getInt("dartNumber"),
    getInt("number"),
    getInt("multiplier"),
)
