package com.kidlocaltv.game

import android.annotation.SuppressLint
import android.annotation.TargetApi
import android.content.Context
import android.content.pm.ApplicationInfo
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.webkit.ConsoleMessage
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import com.kidlocaltv.data.AppPrefs
import com.kidlocaltv.diag.Journal
import java.util.Locale

/**
 * The game's picture: the WebGL page `assets/game/index.html` in a WebView. The page reports back
 * through the object `KidTv`; the app drives it through `window.kidGame`.
 */
class WebScene private constructor(private val web: WebView, private val prefs: AppPrefs) : GameScene {

    override val view: View get() = web
    override var onReady: (() -> Unit)? = null
    override var onFailed: ((reason: String) -> Unit)? = null

    private val handler = Handler(Looper.getMainLooper())
    private var ready = false
    private var failed = false
    private var released = false
    private var destroyed = false
    private var loaded = false
    private var resumed = false
    private var rendererGone = false
    private val timeout = Runnable { fail("timeout") }

    init {
        setUp()
        loadWhenShown()
    }

    /**
     * Loads the page once the view is on screen and laid out. An old single-process WebView can
     * refuse a WebGL context to a page that starts before the view has drawn.
     */
    private fun loadWhenShown() {
        web.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(view: View) {
                view.removeOnAttachStateChangeListener(this)
                view.viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
                    override fun onPreDraw(): Boolean {
                        view.viewTreeObserver.removeOnPreDrawListener(this)
                        handler.post { load() }
                        return true
                    }
                })
            }

            override fun onViewDetachedFromWindow(view: View) = Unit
        })
    }

    private fun load() {
        if (released || loaded) return
        loaded = true
        val lang = if (Locale.getDefault().language == Locale.CHINESE.language) "zh" else "en"
        web.loadUrl("$PAGE#tv=1&v=${prefs.gameVehicle}&lang=$lang")
        startTimeout()
    }

    /** The wait for the page starts when it is loaded and only counts while it can draw. */
    private fun startTimeout() {
        handler.removeCallbacks(timeout)
        if (loaded && resumed && !ready && !failed) handler.postDelayed(timeout, TIMEOUT_MS)
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun setUp() {
        web.settings.apply {
            javaScriptEnabled = true
            mediaPlaybackRequiresUserGesture = false
            blockNetworkLoads = true
            allowFileAccess = false // the app's assets stay readable
            allowContentAccess = false
            textZoom = 100
            setSupportZoom(false)
            builtInZoomControls = false
            displayZoomControls = false
        }
        // The activity keeps the remote keys.
        web.isFocusable = false
        web.isFocusableInTouchMode = false
        web.isVerticalScrollBarEnabled = false
        web.isHorizontalScrollBarEnabled = false
        web.overScrollMode = View.OVER_SCROLL_NEVER
        web.setBackgroundColor(SKY)
        web.addJavascriptInterface(Bridge(), BRIDGE)
        web.webViewClient = Client()
        web.webChromeClient = object : WebChromeClient() {
            override fun onConsoleMessage(message: ConsoleMessage): Boolean {
                val priority = if (message.messageLevel() == ConsoleMessage.MessageLevel.ERROR) Log.ERROR else Log.INFO
                Log.println(priority, TAG, message.message())
                return true
            }
        }
    }

    override fun resume() {
        if (released) return
        web.onResume()
        call("setPaused(false)")
        resumed = true
        startTimeout()
    }

    override fun pause() {
        if (released) return
        resumed = false
        handler.removeCallbacks(timeout)
        call("setPaused(true)")
        web.onPause()
    }

    override fun setSteer(direction: Float) = call("setSteer($direction)")

    override fun switchVehicle(step: Int) = call("switchVehicle($step)")

    override fun honk() = call("honk()")

    override fun runOutOfFuel() = call("runOutOfFuel()")

    override fun release() {
        if (released) return
        released = true
        handler.removeCallbacksAndMessages(null)
        (web.parent as? ViewGroup)?.removeView(web)
        if (ready && !rendererGone) {
            // The page gives its WebGL context back first, so that contexts do not pile up.
            web.evaluateJavascript("window.kidGame&&kidGame.dispose()") { handler.post { destroy() } }
            handler.postDelayed({ destroy() }, DISPOSE_WAIT_MS)
        } else {
            destroy()
        }
    }

    private fun destroy() {
        if (destroyed) return
        destroyed = true
        web.removeJavascriptInterface(BRIDGE)
        web.destroy()
    }

    private fun call(method: String) {
        if (!released) web.evaluateJavascript("window.kidGame&&kidGame.$method", null)
    }

    private fun pageReady() {
        if (released || ready || failed) return
        ready = true
        handler.removeCallbacks(timeout)
        onReady?.invoke()
    }

    private fun fail(reason: String) {
        if (failed) return
        failed = true
        Journal.event("game_failed", "reason" to reason)
        handler.removeCallbacks(timeout)
        onFailed?.invoke(reason)
    }

    /** `window.KidTv` in the page. Called on a WebView thread. */
    private inner class Bridge {
        @JavascriptInterface
        fun ready() {
            handler.post { pageReady() }
        }

        @JavascriptInterface
        fun failed(reason: String?) {
            handler.post { if (!released) fail(reason ?: "unknown") }
        }

        @JavascriptInterface
        fun saveVehicle(index: Int) {
            handler.post { prefs.gameVehicle = index }
        }
    }

    private inner class Client : WebViewClient() {
        /** The game is the only page. */
        @Suppress("OVERRIDE_DEPRECATION")
        override fun shouldOverrideUrlLoading(view: WebView, url: String): Boolean = true

        @TargetApi(Build.VERSION_CODES.M)
        override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
            if (request.isForMainFrame) fail("load error: ${error.description}")
        }

        /** Android 5: only called for the page itself. */
        @Suppress("OVERRIDE_DEPRECATION", "DEPRECATION")
        override fun onReceivedError(view: WebView, errorCode: Int, description: String?, failingUrl: String?) {
            fail("load error: $description")
        }

        /** Returning true keeps the app alive; the dead WebView must then go. */
        @TargetApi(Build.VERSION_CODES.O)
        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            rendererGone = true
            release()
            // Crashed by itself, or stopped by the system to free memory.
            fail(if (detail.didCrash()) "render process gone (crashed)" else "render process gone (killed)")
            return true
        }
    }

    companion object {
        private const val TAG = "KidGame"
        private const val PAGE = "file:///android_asset/game/index.html"
        private const val BRIDGE = "KidTv"
        private const val TIMEOUT_MS = 20_000L
        private const val DISPOSE_WAIT_MS = 500L
        /** The sky at the top of the page. */
        const val SKY = 0xFF6EC1F0.toInt()

        /** Null when this device cannot create a WebView (no WebView package). */
        fun create(context: Context, prefs: AppPrefs): WebScene? = try {
            if (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0) {
                WebView.setWebContentsDebuggingEnabled(true)
            }
            WebScene(WebView(context), prefs)
        } catch (e: Exception) {
            Log.w(TAG, "No WebView", e)
            null
        }
    }
}
