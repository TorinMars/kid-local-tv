package com.kidlocaltv

import android.app.Application
import android.content.ComponentCallbacks2
import com.kidlocaltv.diag.Journal

class KidApp : Application() {

    override fun onCreate() {
        super.onCreate()
        Journal.start(this)
    }

    @Suppress("DEPRECATION") // the running levels are still sent to older Android versions
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        Journal.memoryWarning(
            when (level) {
                ComponentCallbacks2.TRIM_MEMORY_RUNNING_MODERATE -> "RUNNING_MODERATE"
                ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW -> "RUNNING_LOW"
                ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL -> "RUNNING_CRITICAL"
                ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN -> "UI_HIDDEN"
                ComponentCallbacks2.TRIM_MEMORY_BACKGROUND -> "BACKGROUND"
                ComponentCallbacks2.TRIM_MEMORY_MODERATE -> "MODERATE"
                ComponentCallbacks2.TRIM_MEMORY_COMPLETE -> "COMPLETE"
                else -> level.toString()
            },
        )
    }

    override fun onLowMemory() {
        super.onLowMemory()
        Journal.memoryWarning("LOW_MEMORY")
    }
}
