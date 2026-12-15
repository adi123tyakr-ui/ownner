package com.jarvisx

import android.app.Application
import android.os.Build
import dagger.hilt.android.HiltAndroidApp
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter

@HiltAndroidApp
class JarvisApp : Application() {
    override fun onCreate() {
        super.onCreate()
        installCrashRecorder(this)
    }

    companion object {
        fun crashFile(app: Application) = File(app.filesDir, "last_crash.txt")

        /**
         * Saves the stack trace of a crash on the phone only (never uploaded), so the next start can show it.
         * Stack traces contain code locations, not user data.
         */
        private fun installCrashRecorder(app: Application) {
            val previous = Thread.getDefaultUncaughtExceptionHandler()
            Thread.setDefaultUncaughtExceptionHandler { t, e ->
                try {
                    val sw = StringWriter(); e.printStackTrace(PrintWriter(sw))
                    crashFile(app).writeText("Jarvis X ${BuildConfig.VERSION_NAME} · Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) · ${Build.MANUFACTURER} ${Build.MODEL}\nThread: ${t.name}\n\n" + sw.toString().take(12_000))
                } catch (_: Throwable) { }
                previous?.uncaughtException(t, e)
            }
        }
    }
}
