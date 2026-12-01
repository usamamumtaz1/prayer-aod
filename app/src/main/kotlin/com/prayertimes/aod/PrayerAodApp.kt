package com.prayertimes.aod

import android.app.Application
import com.prayertimes.aod.data.AodEventLog

class PrayerAodApp : Application() {
    override fun onCreate() {
        super.onCreate()
        AodEventLog.init(this)

        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                AodEventLog.logSync(
                    this,
                    "CRASH (${thread.name}): ${throwable.javaClass.simpleName}: ${throwable.message}"
                )
            }
            previousHandler?.uncaughtException(thread, throwable)
                ?: android.os.Process.killProcess(android.os.Process.myPid())
        }
    }
}
