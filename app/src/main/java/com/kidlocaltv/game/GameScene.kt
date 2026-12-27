package com.kidlocaltv.game

import android.view.View

/**
 * The driving game's picture, as [com.kidlocaltv.ui.GameActivity] sees it. The activity owns the
 * rules, the fuel and the remote; the scene only draws and drives. All calls are on the main thread.
 */
interface GameScene {
    /** What goes on screen. */
    val view: View

    /** The picture is there. Called on the main thread, at most once. */
    var onReady: (() -> Unit)?

    /** The game cannot run, before or after [onReady]. Called on the main thread, at most once. */
    var onFailed: ((reason: String) -> Unit)?

    fun resume()

    fun pause()

    /** -1 = left, 0 = straight, +1 = right; values in between come from a wheel or stick. */
    fun setSteer(direction: Float)

    /** +1 = next vehicle, -1 = previous. */
    fun switchVehicle(step: Int)

    fun honk()

    /** The tank is empty: roll to a stop. */
    fun runOutOfFuel()

    /** Frees the picture; the scene cannot be used afterwards. */
    fun release()
}
