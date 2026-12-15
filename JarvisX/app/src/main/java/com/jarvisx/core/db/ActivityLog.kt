package com.jarvisx.core.db

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/** Writes user-visible activity and security events. Never pass secrets, PINs or message bodies here. */
@Singleton
class ActivityLog @Inject constructor(private val db: AppDatabase) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    fun log(category: String, text: String, ok: Boolean = true) {
        scope.launch {
            try { db.activity().insert(ActivityEntry(category = category, text = text.take(300), ok = ok)); db.activity().trim() }
            catch (e: Exception) { android.util.Log.w("JarvisX", "activity log write failed", e) }
        }
    }
}
