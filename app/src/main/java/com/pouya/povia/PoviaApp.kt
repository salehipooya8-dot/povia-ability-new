package com.pouya.povia

import android.app.Application

class PoviaApp : Application() {
    lateinit var controller: AssistantController
        private set

    override fun onCreate() {
        super.onCreate()
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            try {
                java.io.File(filesDir, "last_crash.txt")
                    .writeText(java.util.Date().toString() + "\n" + android.util.Log.getStackTraceString(e))
            } catch (x: Exception) {
                // nothing more to do
            }
            previous?.uncaughtException(t, e)
        }
        com.pouya.povia.skills.Store.init(this)
        com.pouya.povia.skills.ReminderScheduler.rescheduleAll(this)
        controller = AssistantController(this)
    }
}
