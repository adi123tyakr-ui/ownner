package com.jarvisx.core.security

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings as SysSettings
import com.jarvisx.core.db.ActivityLog
import com.jarvisx.core.prefs.Capability
import com.jarvisx.core.prefs.Settings
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import java.io.File
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

data class SecurityCheck(val title: String, val ok: Boolean, val detail: String, val severity: Int = 1)

/**
 * Best-effort device and app integrity checks. None of these can guarantee safety: a determined attacker
 * with root can hide from any app-level check. The screen says so.
 */
@Singleton
class SecurityMonitor @Inject constructor(
    @ApplicationContext private val ctx: Context,
    private val settings: Settings,
    private val log: ActivityLog,
) {
    fun signerSha256(): String? = try {
        val info = ctx.packageManager.getPackageInfo(ctx.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
        val signers = info.signingInfo?.apkContentsSigners ?: emptyArray()
        signers.firstOrNull()?.toByteArray()?.let { MessageDigest.getInstance("SHA-256").digest(it).hex() }
    } catch (e: Exception) { null }

    private fun rootHints(): List<String> {
        val hints = mutableListOf<String>()
        val paths = listOf("/system/bin/su", "/system/xbin/su", "/sbin/su", "/su/bin/su", "/data/local/xbin/su", "/data/local/bin/su", "/system/app/Superuser.apk", "/data/adb/magisk", "/data/adb/ksu")
        paths.filter { File(it).exists() }.forEach { hints += "Found $it" }
        if (Build.TAGS?.contains("test-keys") == true) hints += "Firmware signed with test keys"
        val pkgs = listOf("com.topjohnwu.magisk", "eu.chainfire.supersu", "me.weishu.kernelsu", "de.robv.android.xposed.installer", "org.lsposed.manager")
        for (p in pkgs) try { ctx.packageManager.getPackageInfo(p, 0); hints += "Root/hook app installed: $p" } catch (_: Exception) { }
        return hints
    }

    suspend fun run(): List<SecurityCheck> = try { runChecks() } catch (e: Exception) {
        listOf(SecurityCheck("Security checks", false, "Could not run all checks on this phone: ${e.javaClass.simpleName}", 1))
    }

    private suspend fun runChecks(): List<SecurityCheck> {
        val out = mutableListOf<SecurityCheck>()
        val root = rootHints()
        out += SecurityCheck("Root / tampering signs", root.isEmpty(), if (root.isEmpty()) "No common root signs found (this cannot prove the phone is clean)" else root.joinToString("; "), 3)

        val signer = signerSha256()
        val known = settings.get(Settings.SIGNER, "")
        if (known.isEmpty() && signer != null) settings.set(Settings.SIGNER, signer)
        val sigOk = signer != null && (known.isEmpty() || known == signer)
        if (!sigOk) log.log("security", "App signature changed since first run", ok = false)
        out += SecurityCheck("App signature", sigOk, if (sigOk) "Signed by the same key as on first run (${signer?.take(16)}…)" else "Signature differs from first run: this copy may be modified", 3)

        val debuggable = (ctx.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        out += SecurityCheck("Release build", !debuggable, if (debuggable) "Debug build: use the signed release APK for real use" else "Not debuggable", 2)

        val adb = runCatching { SysSettings.Global.getInt(ctx.contentResolver, SysSettings.Global.ADB_ENABLED, 0) == 1 }.getOrDefault(false)
        out += SecurityCheck("USB debugging", !adb, if (adb) "USB debugging is ON: anyone with your unlocked phone and a cable can read app data on some builds" else "Off", 2)

        val km = ctx.getSystemService(android.app.KeyguardManager::class.java)
        out += SecurityCheck("Screen lock", km.isDeviceSecure, if (km.isDeviceSecure) "Phone has a PIN, pattern or password" else "No screen lock: Android cannot protect your data at rest", 3)

        val patch = Build.VERSION.SECURITY_PATCH
        out += SecurityCheck("Security patch", true, "Android ${Build.VERSION.RELEASE}, patch $patch", 1)

        out += SecurityCheck("App PIN", settings.get(Settings.PIN_HASH, "").isNotEmpty(), "Jarvis lock is required for vault, backups and settings", 2)


        // Configuration change detection: hash of app-level capabilities.
        val p = settings.data.first()
        val cfg = Capability.entries.joinToString(",") { "${it.name}=${settings.capEnabled(p, it)}" }
        val h = PasswordCrypto.sha256(cfg.toByteArray())
        val old = settings.get(Settings.CONFIG_HASH, "")
        if (old.isNotEmpty() && old != h) log.log("security", "Access settings changed since last check")
        settings.set(Settings.CONFIG_HASH, h)
        return out
    }
}
