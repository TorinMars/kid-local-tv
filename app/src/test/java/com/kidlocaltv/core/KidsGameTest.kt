package com.kidlocaltv.core

import com.kidlocaltv.core.KidsGuard.MINUTE
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The driving game's fuel: earned by watching a video to its end, used up by driving. */
class KidsGameTest {
    private val day = "2026-11-05"
    private val noon = 12 * 60
    private val t0 = 1_000_000_000L
    private val rules = KidsRules(gameMinutes = 10)
    private val full = WatchState(gameLeftMs = 10 * MINUTE)

    @Test
    fun playNeededDependsOnTheLength() {
        assertEquals(9_600L, KidsGuard.playNeededMs(12_000))
        assertEquals(3 * MINUTE, KidsGuard.playNeededMs(20 * MINUTE))
        assertEquals(3 * MINUTE, KidsGuard.playNeededMs(0))
        assertEquals(3 * MINUTE, KidsGuard.playNeededMs(-1))
    }

    @Test
    fun finishedVideoFillsTheTankOnlyWhenEarned() {
        val length = 2 * MINUTE
        val needed = KidsGuard.playNeededMs(length)
        assertEquals(0L, KidsGuard.videoFinished(rules, WatchState(), needed - 1, length).gameLeftMs)
        assertEquals(10 * MINUTE, KidsGuard.videoFinished(rules, WatchState(), needed, length).gameLeftMs)
        // Resumed a few seconds before the end.
        assertEquals(0L, KidsGuard.videoFinished(rules, WatchState(), 5_000, 20 * MINUTE).gameLeftMs)
    }

    @Test
    fun finishedVideoFillsNothingWhileTheGameIsOff() {
        val off = KidsRules(gameMinutes = 0)
        assertEquals(0L, KidsGuard.videoFinished(off, WatchState(), 10 * MINUTE, 10 * MINUTE).gameLeftMs)
    }

    @Test
    fun refillingNeverAddsBeyondOneTank() {
        val partly = WatchState(gameLeftMs = 4 * MINUTE)
        val once = KidsGuard.videoFinished(rules, partly, 3 * MINUTE, 5 * MINUTE)
        val twice = KidsGuard.videoFinished(rules, once, 3 * MINUTE, 5 * MINUTE)
        assertEquals(10 * MINUTE, once.gameLeftMs)
        assertEquals(10 * MINUTE, twice.gameLeftMs)
    }

    @Test
    fun drivingUsesFuelAndCountsAsWatching() {
        val s = KidsGuard.played(rules, full, 4 * MINUTE, t0, day)
        assertEquals(6 * MINUTE, s.gameLeftMs)
        assertEquals(4 * MINUTE, s.watchedTodayMs)
        assertEquals(4 * MINUTE, s.sinceBreakMs)
        assertEquals(t0, s.lastWatchAt)
        val empty = KidsGuard.played(rules, s, 7 * MINUTE, t0 + 7 * MINUTE, day)
        assertEquals(0L, empty.gameLeftMs)
        assertEquals(11 * MINUTE, empty.watchedTodayMs)
    }

    @Test
    fun drivingBringsTheBreakAndTheDailyLimit() {
        val withBreak = rules.copy(breakEveryMin = 5, breakLengthMin = 5)
        val s = KidsGuard.played(withBreak, full, 5 * MINUTE, t0, day)
        assertEquals(Verdict.Break(t0 + 5 * MINUTE), KidsGuard.check(withBreak, s, t0, day, noon))
        val limited = rules.copy(dailyLimitMin = 5)
        assertEquals(Verdict.TimeUp, KidsGuard.check(limited, s.copy(breakUntil = 0), t0, day, noon))
    }

    @Test
    fun aSmallerTankCutsTheFuelLeft() {
        val s = KidsGuard.played(KidsRules(gameMinutes = 5), full, MINUTE, t0, day)
        assertEquals(4 * MINUTE, s.gameLeftMs)
    }

    @Test
    fun gameNeedsFuelAndToBeOn() {
        assertTrue(KidsGuard.gameAllowed(rules, full))
        assertFalse(KidsGuard.gameAllowed(rules, WatchState()))
        assertFalse(KidsGuard.gameAllowed(KidsRules(gameMinutes = 0), full))
    }

    @Test
    fun aParentCanFillTheTank() {
        assertEquals(10 * MINUTE, KidsGuard.fillGame(rules, WatchState()).gameLeftMs)
        assertEquals(10 * MINUTE, KidsGuard.fillGame(rules, full).gameLeftMs)
        assertEquals(WatchState(), KidsGuard.fillGame(KidsRules(gameMinutes = 0), WatchState()))
    }

    @Test
    fun aNewDayKeepsTheFuel() {
        val s = full.copy(day = day, watchedTodayMs = MINUTE)
        val next = KidsGuard.forDay(s, "2026-11-06")
        assertEquals(10 * MINUTE, next.gameLeftMs)
        assertEquals(0L, next.watchedTodayMs)
    }
}
