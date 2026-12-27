package com.kidlocaltv.game

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.View

/** Stands in until the 3D scene exists: writes what it was told, so the keys can be checked. */
class PlaceholderScene(context: Context) : View(context), GameScene {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
        textSize = 48f * resources.displayMetrics.density
    }
    private var steer = 0f
    private var vehicle = 0
    private var honks = 0
    private var stopped = false

    override val view: View get() = this

    override fun resume() = Unit

    override fun pause() = Unit

    override fun setSteer(direction: Float) {
        steer = direction
        invalidate()
    }

    override fun switchVehicle(step: Int) {
        vehicle = (vehicle + step).mod(VEHICLES)
        invalidate()
    }

    override fun honk() {
        honks++
        invalidate()
    }

    override fun runOutOfFuel() {
        stopped = true
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val x = width / 2f
        val line = paint.textSize * 1.6f
        var y = height / 2f - line
        canvas.drawText("Steer: %+.2f".format(steer), x, y, paint)
        y += line
        canvas.drawText("Vehicle: ${vehicle + 1} of $VEHICLES", x, y, paint)
        y += line
        canvas.drawText("Honks: $honks" + if (stopped) "  (stopped)" else "", x, y, paint)
    }

    private companion object {
        const val VEHICLES = 4
    }
}
