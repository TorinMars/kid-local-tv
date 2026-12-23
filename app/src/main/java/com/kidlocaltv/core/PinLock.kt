package com.kidlocaltv.core

/**
 * Wrong parent-PIN tries, and the wait after too many of them. The caller stores it, so leaving the
 * PIN screen or restarting the app doesn't give new tries. No Android code, so it can be unit tested.
 *
 * @property wrongTries wrong PINs in a row since the last right one or the last wait.
 * @property lockedUntil end of the wait in wall-clock ms (System.currentTimeMillis()), or 0.
 */
data class PinLock(val wrongTries: Int = 0, val lockedUntil: Long = 0) {

    /**
     * The lock as it stands at [now]. A wait that is over is cleared. If the clock was moved back,
     * the wait restarts from [now], so it never lasts longer than [LOCK_MS]; store the result.
     */
    fun at(now: Long): PinLock = when {
        lockedUntil <= now -> if (lockedUntil == 0L) this else copy(lockedUntil = 0)
        lockedUntil > now + LOCK_MS -> copy(lockedUntil = now + LOCK_MS)
        else -> this
    }

    /** Milliseconds left to wait at [now]; 0 when a PIN may be entered. */
    fun remainingMs(now: Long): Long = (at(now).lockedUntil - now).coerceAtLeast(0)

    /** After a wrong PIN at [now]: one more try used, or a wait once [MAX_TRIES] are used. */
    fun wrongPin(now: Long): PinLock {
        val tries = wrongTries + 1
        return if (tries >= MAX_TRIES) PinLock(0, now + LOCK_MS) else PinLock(tries, 0)
    }

    companion object {
        const val MAX_TRIES = 5
        const val LOCK_MS = 60_000L
    }
}
