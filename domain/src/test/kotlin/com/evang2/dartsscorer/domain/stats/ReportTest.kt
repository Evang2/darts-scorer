/* Reference fixtures use actual X01 submissions so the report must agree with the scoreboard. */
package com.evang2.dartsscorer.domain.stats

import com.evang2.dartsscorer.domain.model.*
import com.evang2.dartsscorer.domain.x01.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

/** Exercise unknown observations, weighting, ordering and per-profile attribution. */
class ReportTest {
    /** Identical names exercise UUID isolation. */
    private val a = Player("Alex")
    /** Opposing profile with separate history. */
    private val b = Player("Alex")
    /** Stable leap day to avoid dependency on the test machine clock. */
    private val date = LocalDate.of(2024, 2, 29)

    /** @param engine Completed game. @return First player's report. */
    private fun report(engine: X01Engine) = Report(listOf(Result(Game(date, engine.match), a.id)))

    /** Three misses, two misses and a hit yield one of six, even after undo. */
    @Test fun missedAttempts() {
        val x = X01Engine(Match.start(listOf(a), rules = X01Rules(40, length = 1)))
        x.submit(0, 3)
        x.submit(20, 2)
        x.undo()
        x.redo()
        x.finish(1, 1, Dart(10, 2))
        val r = report(x)
        assertEquals(100.0 / 6, r.doubleRate!!, .0001)
        assertEquals(100.0 / 3, r.checkout!!, .0001)
        assertEquals(120.0 / 7, r.visits.average3()!!, .0001)
        assertEquals(1, r.doubles["D10"])
        assertEquals(1, r.scores["0–19"])
        assertEquals(7.0, r.metrics()["Finishing"]!!["Darts from ≤40"])
        assertNull(r.winRate)
    }

    @Test fun participantFilterKeepsMultiplayerSeparateFromDuels() {
        val c = Player("Chris")
        val game = Game(date, Match.start(listOf(a, b, c)))
        assertTrue(game.includesBoth(a.id, c.id))
        assertFalse(game.includesBoth(a.id, Player("Chris").id))
        assertNull(Result(game, a.id).opponent)
    }

    @Test fun visitAndDartAccuracy() {
        val x = X01Engine(Match.start(listOf(a), rules = X01Rules(40, length = 1)))
        x.finish(3, 3, Dart(20, 2))
        assertEquals(100.0, report(x).checkout)
        assertEquals(100.0 / 3, report(x).doubleRate!!, .0001)
        x.undo()
        assertNull(report(x).checkout)
        assertNull(report(x).doubleRate)
        x.redo()
        assertEquals(1, report(x).attemptVisits)
        x.undo()
        x.submit(0, 3)
        x.finish(2, 2)
        assertEquals(50.0, report(x).checkout)
        assertEquals(20.0, report(x).doubleRate)
        val y = X01Engine(Match.start(listOf(a), rules = X01Rules(60, length = 1)))
        y.finish(3, 2, Dart(20, 2))
        assertEquals(100.0, report(y).checkout)
        assertEquals(50.0, report(y).doubleRate)
    }

    @Test fun pooledCountsAcrossTenGames() {
        val results = List(10) { i ->
            val x = X01Engine(Match.start(listOf(a), rules = X01Rules(40, length = 1)))
            if (i < 6) x.submit(0, 3)
            x.finish(3, if (i < 7) 2 else 1)
            Result(Game(date, x.match), a.id)
        }
        val pooled = Report(results)
        assertEquals(16, pooled.attemptVisits)
        assertEquals(35, pooled.attempts)
        assertEquals(62.50, pooled.checkout)
        assertEquals(28.57, pooled.doubleRate!!, .005)
    }

    @Test fun lossesZeroBullAndOpening() {
        val x = X01Engine(Match.start(listOf(a,b), rules = X01Rules(50, length = 1)))
        x.submit(0, 3)
        x.finish(1, 1, Dart(25, 2))
        assertEquals(0.0, report(x).checkout)
        assertEquals(0.0, report(x).doubleRate)
        val bull = Report(listOf(Result(Game(date, x.match), b.id)))
        assertEquals(100.0, bull.doubleRate)
        assertEquals(1, bull.attemptVisits)
        val y = X01Engine(Match.start(listOf(a,b), rules = X01Rules(100, length = 1)))
        y.submit(60, 0)
        y.finish(2, 1)
        assertEquals(0, report(y).missing)
        assertNull(report(y).checkout)
        assertNull(report(y).doubleRate)
        val z = X01Engine(Match.start(listOf(a), rules = X01Rules(80, entry = X01Rule.DOUBLE, length = 1)))
        z.submit(40, 0)
        z.finish(1, 1)
        assertEquals(1, report(z).attempts)
        assertEquals(1, report(z).attemptVisits)
    }

    /** Earlier builds did not report misses. An unknown count must suppress the rate. */
    @Test fun historicalCoverage() {
        val x = X01Engine(Match.start(listOf(a), rules = X01Rules(60, length = 1)))
        assertTrue(x.submit(0, 3) is Submission.Invalid)
        x.submit(0)
        x.finish(3, 2)
        val r = report(x)
        assertNull(r.checkout)
        assertEquals(1, r.missing)
        assertEquals(50.0, r.recordedDouble)
        assertEquals(100.0, r.recordedCheckout)
        assertNull(r.doubleRate)
        assertEquals(2, r.visits.first().limit)
        assertTrue(r.doubles.isEmpty())
    }

    /** A player can lose before throwing. The empty average must stay undefined. */
    @Test fun orderAndIdentity() {
        val x = X01Engine(Match.start(listOf(a, b), rules = X01Rules(40, length = 1)))
        assertTrue(timelines(listOf(0L to x.match), ZoneOffset.UTC).isEmpty())
        x.finish(1, 1, Dart(20, 2))
        val rows = timelines(listOf(0L to x.match), ZoneOffset.ofHours(-1))
        val winner = Report(rows.getValue(a.id))
        val loser = Report(rows.getValue(b.id))
        assertEquals(LocalDate.of(1969, 12, 31), winner.games.single().game.date)
        assertEquals(100.0, winner.winRate)
        assertEquals(0.0, loser.winRate)
        assertEquals(1, winner.metrics()["Legs"]!!["Holds"])
        assertEquals(100.0, winner.metrics()["Overview"]!!["Deciding leg %"])
        assertNull(loser.visits.average3())
        assertNull(loser.checkout)
    }

    /** First-nine windows restart each leg and exclude the fourth visit. */
    @Test fun scoring() {
        val x = X01Engine(Match.start(listOf(a), rules = X01Rules(501, length = 3)))
        repeat(2) {
            x.submit(180)
            x.submit(180)
            x.submit(101, 0)
            x.finish(1, 1, Dart(20, 2))
            if (it == 0) x.nextLeg()
        }
        val r = report(x)
        assertEquals(461.0 / 3, r.firstNine!!, .0001)
        assertEquals(4, r.scores["180"])
        assertEquals(2, r.lengths["10–12"])
        val scoring = r.metrics().getValue("Scoring")
        assertEquals(6, scoring["100+"])
        assertEquals(50.0, scoring["180 %"])
        assertEquals(1002, scoring["Points"])
        assertEquals(20, scoring["Darts"])
        assertEquals(100.0, r.checkout)
    }

    /** Straight-out is a leg finish without a double attempt. */
    @Test fun straight() {
        val x = X01Engine(Match.start(listOf(a), rules = X01Rules(60, finish = X01Rule.STRAIGHT, length = 1)))
        x.finish(1)
        val r = report(x)
        assertNull(r.checkout)
        assertEquals(0, r.missing)
        assertEquals(60, r.metrics()["Finishing"]!!["Highest checkout"])
    }

    /** Previous calendar periods should cross month and year boundaries exactly. */
    @Test fun windows() {
        assertEquals(date, Window(Period.Day, date.plusDays(1)).move(-1).start)
        assertEquals(date, Window(Period.Month, date.plusDays(1)).move(-1).last)
        assertEquals(LocalDate.of(2023, 12, 31), Window(Period.Year, date).move(-1).last)
        assertEquals(LocalDate.of(2024, 2, 26), Window(Period.Week, date).start)
        val earlier = Window(Period.Custom, date, date.plusDays(2)).move(-1)
        assertEquals(date.minusDays(3), earlier.start)
        assertFalse(earlier.includes(date))
    }

    /** Exactly 170 and 100 end the scoring windows. A two-dart finish counts only twice. */
    @Test fun fiveAverages() {
        val x = X01Engine(Match.start(listOf(a), rules = X01Rules(501, length = 1)))
        for (total in listOf(100, 100, 100, 31, 70)) x.submit(total)
        x.finish(2, 1, Dart(20, 2))
        val r = report(x)
        assertEquals(501.0 * 3 / 17, r.visits.average3()!!, .00001)
        assertEquals(100.0, r.firstNine)
        assertEquals(82.75, r.firstTwelve)
        assertEquals(82.75, r.until170)
        assertEquals(80.2, r.until100)
        for (tab in listOf("Overview", "Scoring"))
            assertEquals(r.averages, r.metrics().getValue(tab).filterKeys { it in r.averages })
    }

    /** Short legs restart the opening windows and targets already reached have no sample. */
    @Test fun shortLegsAndCrossing() {
        val x = X01Engine(Match.start(listOf(a), rules = X01Rules(170, length = 3)))
        repeat(2) {
            x.submit(130)
            x.finish(1, 1, Dart(20, 2))
            if (it == 0) x.nextLeg()
        }
        val r = report(x)
        assertNull(r.until170)
        assertEquals(130.0, r.until100)
        assertEquals(127.5, r.firstTwelve)
        assertEquals(127.5, r.firstNine)
        assertTrue(Report(emptyList()).averages.values.all { it == null })
    }
}
