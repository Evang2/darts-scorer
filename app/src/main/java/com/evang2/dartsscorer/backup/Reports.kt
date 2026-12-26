/* Player-selected reports. Raw opponent details never enter these files. */
package com.evang2.dartsscorer.backup

import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import com.evang2.dartsscorer.domain.stats.Report
import com.evang2.dartsscorer.domain.stats.average3
import com.evang2.dartsscorer.ui.stats.fmt
import java.io.ByteArrayOutputStream

/** @return One quoted cell. Keep profile text from being interpreted as a spreadsheet formula. */
private fun String.cell(): String {
    val safe = if (trimStart().firstOrNull() in listOf('=', '+', '-', '@')) "'$this" else this
    return "\"" + safe.replace("\"", "\"\"") + "\""
}

/** @param range Selected calendar dates. @return UTF-8 spreadsheet with one section per player ID. */
fun Map<String, Report>.csv(range: String): ByteArray = buildString {
    append("\uFEFFPlayer,Player ID,Period,Section,Metric,Value\r\n")
    for ((id, report) in this@csv) {
        val name = report.games.last().game.match.players.first { it.id.toString() == id }.displayName
        val groups = report.metrics() + mapOf("Finishing doubles" to report.doubles, "Distribution" to report.scores)
        for ((group, entries) in groups) for ((metric, value) in entries) {
            append(listOf(name, id, range, group, metric, value?.toString().orEmpty())
                .joinToString(",") { it.cell() }).append("\r\n")
        }
        for (row in report.games) {
            val one = Report(listOf(row))
            for ((metric, value) in one.averages + one.finishingMetrics()) {
                append(listOf(name, id, row.game.date.toString(), row.game.match.id.toString(), metric,
                    value?.toString().orEmpty()).joinToString(",") { it.cell() }).append("\r\n")
            }
        }
    }
}.toByteArray()

/** @param range Selected dates. @return One printable summary page per player with two charts. */
fun Map<String, Report>.pdf(range: String): ByteArray {
    val out = ByteArrayOutputStream()
    val dark = Color.rgb(19, 46, 42)
    val coral = Color.rgb(191, 66, 35)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    val doc = PdfDocument()
    try {
        for ((id, r) in this) {
            val page = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, doc.pages.size + 1).create())
            val c = page.canvas
            paint.color = dark
            c.drawRect(0f, 0f, 595f, 112f, paint)
            paint.color = Color.WHITE
            paint.textSize = 14f
            c.drawText("X01    /    $range", 32f, 34f, paint)
            val player = r.games.last().game.match.players.first { it.id.toString() == id }
            paint.textSize = 27f
            c.drawText(player.displayName.take(30), 32f, 73f, paint)
            paint.textSize = 11f
            c.drawText(id, 32f, 97f, paint)
            paint.color = dark
            paint.textSize = 15f
            val summary = r.averages + mapOf("Games" to r.games.size, "Darts" to r.visits.sumOf { it.visit.dartsThrown },
                "Win %" to r.winRate, "Best leg" to r.wins.minOfOrNull { it.darts })
            for ((i, pair) in summary.entries.withIndex()) {
                val x = 32f + (i / 5) * 270
                val y = 150f + (i % 5) * 30
                c.drawText(pair.key, x, y, paint)
                c.drawText(pair.value.fmt(), x + 172, y, paint)
            }
            paint.textSize = 11f
            val coverage = if (r.missing == 0) "Exact" else "Recorded only · ${r.missing} unknown visits"
            c.drawText("CO% ${r.recordedCheckout.fmt()} (${r.hits.size}/${r.attemptVisits} visits)    " +
                "D% ${r.recordedDouble.fmt()} (${r.hits.size}/${r.attempts} darts)    $coverage", 32f, 294f, paint)
            paint.textSize = 15f
            c.drawText("Three-dart average    /    last 12 games", 32f, 325f, paint)
            val averages = r.games.takeLast(12).map { Report(listOf(it)).visits.average3() }
            val scale = averages.filterNotNull().maxOrNull()?.coerceAtLeast(1.0) ?: 1.0
            paint.textSize = 10f
            averages.forEachIndexed { i, v ->
                val x = 32f + i * 44
                paint.color = coral
                c.drawRect(x, 497f - (155 * (v ?: 0.0) / scale).toFloat(), x + 31f, 497f, paint)
                paint.color = dark
                c.drawText(v.fmt(), x, 513f, paint)
            }
            paint.textSize = 15f
            c.drawText("Visits by score", 32f, 564f, paint)
            paint.textSize = 11f
            val high = r.scores.values.maxOrNull()?.coerceAtLeast(1) ?: 1
            r.scores.entries.forEachIndexed { i, entry ->
                val y = 593f + i * 19
                c.drawText(entry.key, 32f, y, paint)
                c.drawRect(104f, y - 9, 104f + 391f * entry.value / high, y, paint)
                c.drawText(entry.value.toString(), 517f, y, paint)
            }
            c.drawText("Unknown checkout visits: ${r.missing}    /    Dashes indicate unavailable values.", 32f, 809f, paint)
            doc.finishPage(page)
        }
        doc.writeTo(out)
    } finally { doc.close() }
    return out.toByteArray()
}
