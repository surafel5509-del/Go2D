package com.go2d.studio

import android.app.Application
import com.go2d.core.util.Logger

/** Application entry point: configures logging and shared engine services. */
class Go2DApplication : Application() {

    override fun onCreate() {
        super.onCreate()
        Logger.d("Go2D", "Studio starting on ${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}")
        instance = this
    }

    companion object {
        @Volatile
        private var instance: Go2DApplication? = null

        fun get(): Go2DApplication? = instance
    }
}
