package com.jarvisx.core.security

import android.content.Context
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.jarvisx.core.db.ActivityLog
import com.jarvisx.core.prefs.Settings
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject
import javax.inject.Singleton

sealed interface PinResult {
    data object Ok : PinResult
    data class Wrong(val attemptsLeft: Int) : PinResult
    data class LockedOut(val untilMs: Long) : PinResult
}

/** PIN + biometric app lock, session timeout and lockout after repeated failures. */
@Singleton
class AuthManager @Inject constructor(
    @ApplicationContext private val ctx: Context,
    private val settings: Settings,
    private val log: ActivityLog,
) {
    private val _unlocked = MutableStateFlow(false)
    val unlocked: StateFlow<Boolean> = _unlocked
    private var lastActive = 0L
    private var lastStrongAuth = 0L

    suspend fun hasPin() = settings.get(Settings.PIN_HASH, "").isNotEmpty()

    suspend fun setPin(pin: CharArray) {
        require(pin.size in 4..12 && pin.all { it.isDigit() }) { "PIN must be 4-12 digits" }
        settings.set(Settings.PIN_HASH, PasswordCrypto.hashPin(pin))
        pin.fill('0')
        log.log("security", "PIN set or changed")
    }

    suspend fun verifyPin(pin: CharArray): PinResult {
        val now = System.currentTimeMillis()
        val until = settings.get(Settings.LOCKED_UNTIL, 0L)
        if (until > now) return PinResult.LockedOut(until)
        val ok = PasswordCrypto.verifyPin(pin, settings.get(Settings.PIN_HASH, ""))
        pin.fill('0')
        if (ok) {
            settings.set(Settings.FAILED, 0)
            markUnlocked()
            return PinResult.Ok
        }
        val failed = settings.get(Settings.FAILED, 0) + 1
        settings.set(Settings.FAILED, failed)
        log.log("security", "Wrong PIN entered ($failed in a row)", ok = false)
        if (failed % 5 == 0) {
            // 30 s, 2 min, 8 min, ... capped at 1 h
            val lock = (30_000L shl (2 * (failed / 5 - 1)).coerceAtMost(14)).coerceAtMost(3_600_000L)
            settings.set(Settings.LOCKED_UNTIL, now + lock)
            log.log("security", "App locked for ${lock / 1000}s after $failed failed attempts", ok = false)
            return PinResult.LockedOut(now + lock)
        }
        return PinResult.Wrong(5 - failed % 5)
    }

    fun markUnlocked() { _unlocked.value = true; lastActive = System.currentTimeMillis(); lastStrongAuth = lastActive }
    fun touch() { if (_unlocked.value) lastActive = System.currentTimeMillis() }
    fun lock() { _unlocked.value = false }

    suspend fun checkTimeout() {
        val t = settings.get(Settings.LOCK_TIMEOUT_S, 60) * 1000L
        if (_unlocked.value && System.currentTimeMillis() - lastActive > t) lock()
    }

    /** Sensitive operations (vault export, backup restore, security changes) need auth within the last 2 minutes. */
    fun recentlyAuthenticated(windowMs: Long = 120_000) = System.currentTimeMillis() - lastStrongAuth < windowMs

    fun biometricAvailable() = BiometricManager.from(ctx).canAuthenticate(BIOMETRIC_STRONG) == BiometricManager.BIOMETRIC_SUCCESS

    fun biometricPrompt(activity: FragmentActivity, title: String, onResult: (Boolean, String?) -> Unit) {
        val prompt = BiometricPrompt(activity, ContextCompat.getMainExecutor(activity), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                markUnlocked(); log.log("security", "Unlocked with biometrics"); onResult(true, null)
            }
            override fun onAuthenticationError(code: Int, msg: CharSequence) { onResult(false, msg.toString()) }
            override fun onAuthenticationFailed() { log.log("security", "Biometric not recognised", ok = false) }
        })
        prompt.authenticate(
            BiometricPrompt.PromptInfo.Builder().setTitle(title).setSubtitle("Use your fingerprint or face")
                .setNegativeButtonText("Use PIN").setAllowedAuthenticators(BIOMETRIC_STRONG).build()
        )
    }
}
