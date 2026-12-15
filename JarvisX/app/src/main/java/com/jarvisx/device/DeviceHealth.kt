package com.jarvisx.device

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.PowerManager
import android.os.StatFs
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** A reading is either measured or explicitly unavailable; nothing here is estimated or invented. */
data class Reading(val label: String, val value: String?, val note: String = "") { val available get() = value != null }

@Singleton
class DeviceHealth @Inject constructor(@ApplicationContext private val ctx: Context) {
    fun online(): Boolean {
        val cm = ctx.getSystemService(ConnectivityManager::class.java)
        val c = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return c.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) && c.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    fun networkType(): String {
        val cm = ctx.getSystemService(ConnectivityManager::class.java)
        val c = cm.getNetworkCapabilities(cm.activeNetwork) ?: return "Offline"
        return when { c.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"; c.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Mobile data"; c.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"; c.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "VPN"; else -> "Other" } +
            if (c.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) " (internet OK)" else " (no internet)"
    }

    fun batteryPercent(): Int = ctx.getSystemService(BatteryManager::class.java).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)

    fun readings(): List<Reading> {
        val out = mutableListOf<Reading>()
        val b = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val bm = ctx.getSystemService(BatteryManager::class.java)
        out += Reading("Battery", "${batteryPercent()}%" + if (bm.isCharging) " · charging" else "")
        b?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)?.takeIf { it != Int.MIN_VALUE }?.let { out += Reading("Battery temperature", "%.1f °C".format(it / 10f), "Battery sensor; Android does not give apps the CPU temperature") }
        b?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1)?.takeIf { it > 0 }?.let { out += Reading("Battery voltage", "%.2f V".format(it / 1000f)) }
        b?.getIntExtra(BatteryManager.EXTRA_HEALTH, 0)?.let { h ->
            out += Reading("Battery health", when (h) { BatteryManager.BATTERY_HEALTH_GOOD -> "Good"; BatteryManager.BATTERY_HEALTH_OVERHEAT -> "Overheating"; BatteryManager.BATTERY_HEALTH_DEAD -> "Dead"; BatteryManager.BATTERY_HEALTH_COLD -> "Cold"; BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "Over voltage"; else -> null })
        }
        val nowUa = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)
        out += Reading("Current draw", if (nowUa != 0 && nowUa != Int.MIN_VALUE) "${kotlin.math.abs(nowUa) / 1000} mA" else null, "Not reported by every phone")
        val pm = ctx.getSystemService(PowerManager::class.java)
        out += Reading("Thermal status", when (pm.currentThermalStatus) { PowerManager.THERMAL_STATUS_NONE -> "Normal"; PowerManager.THERMAL_STATUS_LIGHT -> "Light"; PowerManager.THERMAL_STATUS_MODERATE -> "Moderate"; PowerManager.THERMAL_STATUS_SEVERE -> "Severe"; else -> "Critical" })
        out += Reading("Power saver", if (pm.isPowerSaveMode) "On" else "Off")
        val mi = ActivityManager.MemoryInfo().also { ctx.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }
        out += Reading("RAM", "${mi.availMem / 1_048_576} MB free of ${mi.totalMem / 1_048_576} MB" + if (mi.lowMemory) " · LOW" else "")
        val rt = Runtime.getRuntime()
        out += Reading("Jarvis Java heap", "${(rt.totalMemory() - rt.freeMemory()) / 1_048_576} / ${rt.maxMemory() / 1_048_576} MB", "AI model memory is native and not included")
        val s = StatFs(Environment.getDataDirectory().path)
        out += Reading("Storage", "${s.availableBytes / 1_000_000_000} GB free of ${s.totalBytes / 1_000_000_000} GB")
        out += Reading("Jarvis storage", "${dirSize(ctx.filesDir.parentFile!!) / 1_048_576} MB", "Models, vault and database")
        out += Reading("CPU", "${Runtime.getRuntime().availableProcessors()} cores · ${Build.SUPPORTED_ABIS.firstOrNull()}" + (if (Build.VERSION.SDK_INT >= 31) " · ${Build.SOC_MANUFACTURER} ${Build.SOC_MODEL}" else ""))
        out += Reading("CPU usage", null, "Android 8+ does not let normal apps read system-wide CPU usage")
        out += Reading("Device", "${Build.MANUFACTURER} ${Build.MODEL}")
        out += Reading("Android", "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) · patch ${Build.VERSION.SECURITY_PATCH}")
        out += Reading("Network", networkType())
        return out
    }

    private fun dirSize(f: File): Long = if (f.isFile) f.length() else (f.listFiles()?.sumOf { dirSize(it) } ?: 0)
}
