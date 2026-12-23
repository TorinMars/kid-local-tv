package com.kidlocaltv.core

import org.junit.Assert.assertEquals
import org.junit.Test

class PinLockTest {
    private val now = 1_800_000_000_000L

    private fun lockedAt(time: Long) =
        (1..PinLock.MAX_TRIES).fold(PinLock()) { lock, _ -> lock.wrongPin(time) }

    @Test
    fun `fewer than five wrong tries do not lock`() {
        val lock = (1..4).fold(PinLock()) { l, _ -> l.wrongPin(now) }
        assertEquals(PinLock(wrongTries = 4), lock)
        assertEquals(0L, lock.remainingMs(now))
    }

    @Test
    fun `the fifth wrong try locks for 60 seconds`() {
        val lock = lockedAt(now)
        assertEquals(60_000L, lock.remainingMs(now))
        assertEquals(1L, lock.remainingMs(now + 59_999))
        assertEquals(0L, lock.remainingMs(now + 60_000))
    }

    @Test
    fun `after the wait there are five new tries`() {
        val lock = lockedAt(now).at(now + 60_000)
        assertEquals(PinLock(), lock)
        assertEquals(PinLock(wrongTries = 1), lock.wrongPin(now + 60_000))
    }

    @Test
    fun `moving the clock back restarts the wait but never makes it longer`() {
        val back = now - 86_400_000
        val lock = lockedAt(now).at(back)
        assertEquals(60_000L, lock.remainingMs(back))
        assertEquals(0L, lock.remainingMs(back + 60_000))
    }
}
