package com.kidlocaltv.ui

import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.animation.ValueAnimator
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.kidlocaltv.R
import com.kidlocaltv.core.KidsGuard
import com.kidlocaltv.core.KidsRules
import com.kidlocaltv.core.Verdict
import com.kidlocaltv.core.WatchState
import com.kidlocaltv.data.AppPrefs
import com.kidlocaltv.data.KidsStore
import com.kidlocaltv.diag.Journal
import com.kidlocaltv.game.GameScene
import com.kidlocaltv.game.WebScene
import kotlin.math.abs

/**
 * The driving game, opened from the player with Back once a video has been watched to its end.
 *
 * Remote controls:
 *  - Left / Right       steer while held
 *  - Up / Down          next / previous vehicle
 *  - OK                 horn
 *  - Back               back to the videos; the fuel left is kept
 *  - Menu               parent screen (PIN)
 *
 * Driving uses up the fuel and counts as watch time ([KidsGuard.played]). The game closes by itself
 * when the tank is empty, or when a break, bedtime or the daily limit applies (the player then
 * shows its rest screen).
 *
 * Fuel is only used once the picture is there. If the game cannot run on this device, a message
 * shows for a moment and the screen closes.
 */
class GameActivity : Activity() {

    private lateinit var kids: KidsStore
    /** Null when this device cannot create the picture. */
    private var scene: GameScene? = null
    private lateinit var root: FrameLayout
    private lateinit var loading: View
    private var pulse: ObjectAnimator? = null
    private var ready = false
    private var failed = false
    private lateinit var fuelBar: FuelBar
    private lateinit var banner: View

    private var rules = KidsRules()
    private var watch = WatchState()
    private val handler = Handler(Looper.getMainLooper())
    private var resumed = false
    /** Fuel is being used: the game is in front and has the remote. */
    private var driving = false
    private var outOfFuel = false
    /** Why the game is closing, for the journal; null when it was not one of the known reasons. */
    private var closeReason: String? = null
    private var lastTickAt = 0L
    private var lastSavedAt = 0L

    private var leftHeld = false
    private var rightHeld = false
    /** From a game controller or steering wheel; used when neither arrow is held. */
    private var stick = 0f

    private val tick = object : Runnable {
        override fun run() {
            countDriving()
            if (SystemClock.elapsedRealtime() - lastSavedAt >= SAVE_EVERY_MS) save()
            when {
                !rulesAllow() -> {
                    closeReason = "rules"
                    save()
                    finish()
                }
                watch.gameLeftMs <= 0 -> stopForLackOfFuel()
                else -> handler.postDelayed(this, TICK_MS)
            }
        }
    }
    private val leave = Runnable { finish() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Journal.event("game_open")
        kids = KidsStore(this)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        scene = WebScene.create(this, AppPrefs(this))

        root = FrameLayout(this).apply { setBackgroundColor(WebScene.SKY) }
        scene?.let { root.addView(it.view, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT)) }
        loading = loadingView()
        root.addView(loading, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))

        val hud = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundResource(R.drawable.overlay_bg)
            setPadding(dp(14), dp(8), dp(16), dp(8))
        }
        hud.addView(text("⛽", 22f))
        fuelBar = FuelBar(this)
        hud.addView(fuelBar, LinearLayout.LayoutParams(dp(220), dp(18)).apply { marginStart = dp(10) })
        root.addView(hud, FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.TOP or Gravity.START).apply {
            marginStart = resources.getDimensionPixelSize(R.dimen.safe_h)
            topMargin = resources.getDimensionPixelSize(R.dimen.safe_v)
        })

        banner = text(getString(R.string.game_out_of_fuel), 34f).apply {
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setBackgroundResource(R.drawable.overlay_bg)
            setPadding(dp(36), dp(20), dp(36), dp(20))
            visibility = View.GONE
        }
        root.addView(banner, FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.CENTER))
        setContentView(root)

        val picture = scene
        if (picture == null) {
            Journal.event("game_failed", "reason" to "no WebView")
            fail("no WebView")
        } else {
            picture.onReady = ::showPicture
            picture.onFailed = ::fail
        }
    }

    override fun onStart() {
        super.onStart()
        // The parent screen may have changed both since the last time.
        rules = kids.rules
        watch = kids.state
        if (!rulesAllow() || !KidsGuard.gameAllowed(rules, watch)) {
            closeReason = "rules"
            finish()
            return
        }
        showFuel()
    }

    override fun onResume() {
        super.onResume()
        resumed = true
        scene?.resume()
        if (hasWindowFocus()) startDriving()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            if (resumed) startDriving()
        } else {
            releaseSteering()
            stopDriving()
        }
    }

    /** Saved here and not only in onStop: the player reads the state before this screen is stopped. */
    override fun onPause() {
        resumed = false
        releaseSteering()
        stopDriving()
        scene?.pause()
        super.onPause()
    }

    /** The Home key, or another screen on top. */
    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        Journal.event("user_leave", "activity" to "GameActivity")
    }

    @Deprecated("Deprecated in Java")
    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        closeReason = closeReason ?: "back"
        super.onBackPressed()
    }

    override fun onDestroy() {
        Journal.event("game_close", "reason" to (closeReason ?: if (isFinishing) "unknown" else "system"))
        handler.removeCallbacksAndMessages(null)
        pulse?.cancel()
        scene?.release()
        super.onDestroy()
    }

    // ---- loading and failure ----

    private fun loadingView(): View {
        val truck = text("🚚", 72f)
        pulse = ObjectAnimator.ofPropertyValuesHolder(
            truck,
            PropertyValuesHolder.ofFloat(View.SCALE_X, 1f, 1.25f),
            PropertyValuesHolder.ofFloat(View.SCALE_Y, 1f, 1.25f),
        ).apply {
            duration = PULSE_MS
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.REVERSE
            start()
        }
        return FrameLayout(this).apply {
            setBackgroundColor(WebScene.SKY)
            addView(truck, FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.CENTER))
        }
    }

    private fun showPicture() {
        ready = true
        pulse?.cancel()
        loading.visibility = View.GONE
        if (resumed && hasWindowFocus()) startDriving()
    }

    private fun fail(reason: String) {
        if (failed || isFinishing) return
        stopDriving() // saves the fuel used so far
        failed = true
        closeReason = "failed"
        Log.w("KidGame", "Game unavailable: $reason")
        handler.removeCallbacks(leave)
        pulse?.cancel()
        loading.visibility = View.GONE
        banner.visibility = View.GONE
        scene?.view?.visibility = View.GONE
        val message = text(getString(R.string.game_unavailable), 30f).apply {
            gravity = Gravity.CENTER
            setBackgroundResource(R.drawable.overlay_bg)
            setPadding(dp(36), dp(20), dp(36), dp(20))
        }
        root.addView(message, FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.CENTER))
        handler.postDelayed(leave, UNAVAILABLE_MS)
    }

    // ---- fuel and rules ----

    private fun startDriving() {
        if (!ready || failed || driving || outOfFuel || isFinishing) return
        driving = true
        lastTickAt = SystemClock.elapsedRealtime()
        lastSavedAt = lastTickAt
        handler.postDelayed(tick, TICK_MS)
    }

    private fun stopDriving() {
        if (!driving) return
        handler.removeCallbacks(tick)
        countDriving()
        driving = false
        save()
    }

    /** Adds the time driven since the last count. */
    private fun countDriving() {
        val nowElapsed = SystemClock.elapsedRealtime()
        // Capped, so a stall of the main thread or a sleeping TV is not counted.
        val delta = (nowElapsed - lastTickAt).coerceIn(0, 2 * TICK_MS)
        lastTickAt = nowElapsed
        val now = System.currentTimeMillis()
        watch = KidsGuard.played(rules, watch, delta, now, KidsStore.dayOf(now))
        showFuel()
    }

    private fun rulesAllow(): Boolean {
        val now = System.currentTimeMillis()
        return KidsGuard.check(rules, watch, now, KidsStore.dayOf(now), KidsStore.minuteOfDay(now)) == Verdict.Allowed
    }

    private fun save() {
        lastSavedAt = SystemClock.elapsedRealtime()
        kids.state = watch
    }

    private fun showFuel() {
        val tank = KidsGuard.tankMs(rules)
        fuelBar.set(if (tank > 0) watch.gameLeftMs.toFloat() / tank else 0f)
    }

    private fun stopForLackOfFuel() {
        driving = false
        outOfFuel = true
        closeReason = "out_of_fuel"
        save()
        releaseSteering()
        scene?.runOutOfFuel()
        banner.visibility = View.VISIBLE
        handler.postDelayed(leave, OUT_OF_FUEL_MS)
    }

    // ---- controls ----

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        val firstPress = event.repeatCount == 0
        when (keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT -> if (firstPress) { leftHeld = true; steer() }
            KeyEvent.KEYCODE_DPAD_RIGHT -> if (firstPress) { rightHeld = true; steer() }
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_CHANNEL_UP ->
                if (firstPress && !stopped()) scene?.switchVehicle(1)
            KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_CHANNEL_DOWN ->
                if (firstPress && !stopped()) scene?.switchVehicle(-1)
            // No long-press action: a child holds the horn.
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER,
            KeyEvent.KEYCODE_SPACE -> if (firstPress && !stopped()) scene?.honk()
            KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_SETTINGS ->
                if (firstPress && !stopped()) startActivity(ParentActivity.intent(this))
            // Back finishes, the default.
            else -> return super.onKeyDown(keyCode, event)
        }
        return true
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        when (keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT -> leftHeld = false
            KeyEvent.KEYCODE_DPAD_RIGHT -> rightHeld = false
            else -> return super.onKeyUp(keyCode, event)
        }
        steer()
        return true
    }

    override fun onGenericMotionEvent(event: MotionEvent): Boolean {
        if (!event.isFromSource(InputDevice.SOURCE_JOYSTICK) || event.action != MotionEvent.ACTION_MOVE) {
            return super.onGenericMotionEvent(event)
        }
        val x = event.getAxisValue(MotionEvent.AXIS_X)
        val value = if (abs(x) > DEAD_ZONE) x else event.getAxisValue(MotionEvent.AXIS_HAT_X)
        stick = if (abs(value) > DEAD_ZONE) value.coerceIn(-1f, 1f) else 0f
        steer()
        return true
    }

    private fun steer() {
        if (stopped()) return
        val keys = (if (rightHeld) 1f else 0f) - (if (leftHeld) 1f else 0f)
        scene?.setSteer(if (leftHeld || rightHeld) keys else stick)
    }

    /** A key released while another screen has the remote is never reported. */
    private fun releaseSteering() {
        leftHeld = false
        rightHeld = false
        stick = 0f
        scene?.setSteer(0f)
    }

    /** The remote no longer drives: the tank is empty or the game cannot run. */
    private fun stopped() = outOfFuel || failed

    // ---- helpers ----

    private fun text(value: String, sizeSp: Float) = TextView(this).apply {
        text = value
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
        setTextColor(getColor(R.color.text))
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    /** A rounded bar for the fuel left: green, orange when getting low, red when nearly empty. */
    private class FuelBar(context: Context) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val box = RectF()
        private var fraction = 0f

        fun set(value: Float) {
            fraction = value.coerceIn(0f, 1f)
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            val r = height / 2f
            paint.color = 0xFF2C3449.toInt()
            box.set(0f, 0f, width.toFloat(), height.toFloat())
            canvas.drawRoundRect(box, r, r, paint)
            if (fraction <= 0f) return
            paint.color = when {
                fraction < RED_BELOW -> 0xFFE53935.toInt()
                fraction < ORANGE_BELOW -> 0xFFFB8C00.toInt()
                else -> 0xFF43A047.toInt()
            }
            box.set(0f, 0f, maxOf(height.toFloat(), width * fraction), height.toFloat())
            canvas.drawRoundRect(box, r, r, paint)
        }
    }

    companion object {
        private const val TICK_MS = 1_000L
        private const val SAVE_EVERY_MS = 15_000L
        private const val OUT_OF_FUEL_MS = 4_000L
        private const val UNAVAILABLE_MS = 3_000L
        private const val PULSE_MS = 600L
        private const val DEAD_ZONE = 0.15f
        private const val ORANGE_BELOW = 0.3f
        private const val RED_BELOW = 0.1f

        fun intent(context: Context): Intent = Intent(context, GameActivity::class.java)
    }
}
