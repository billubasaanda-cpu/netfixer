package com.nexusos.companion.core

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
import android.system.Os
import java.io.File

class SystemTelemetry(
    private val context: Context,
    private val accessManager: AccessManager
) {
    fun getProp(key: String): String? {
        val res = accessManager.runNormalCommand("getprop", key)
        return if (res.exitCode == 0 && res.stdout.isNotBlank()) res.stdout else null
    }

    fun collect(): DeviceTelemetry {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val memInfo = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }

        val statFs = StatFs(Environment.getDataDirectory().path)

        val batteryIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val batteryPct = if (level >= 0 && scale > 0) (level * 100) / scale else -1
        val tempTenths = batteryIntent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
        val tempC = if (tempTenths != null && tempTenths != Int.MIN_VALUE) tempTenths / 10.0 else null
        val batteryStatus = when (batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1)) {
            BatteryManager.BATTERY_STATUS_CHARGING -> "Charging"
            BatteryManager.BATTERY_STATUS_DISCHARGING -> "Discharging"
            BatteryManager.BATTERY_STATUS_FULL -> "Full"
            BatteryManager.BATTERY_STATUS_NOT_CHARGING -> "Not Charging"
            else -> "Unknown"
        }

        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        val thermalStatus = when (pm.currentThermalStatus) {
            PowerManager.THERMAL_STATUS_NONE -> "Nominal"
            PowerManager.THERMAL_STATUS_LIGHT -> "Light"
            PowerManager.THERMAL_STATUS_MODERATE -> "Moderate"
            PowerManager.THERMAL_STATUS_SEVERE -> "Severe"
            PowerManager.THERMAL_STATUS_CRITICAL -> "Critical"
            PowerManager.THERMAL_STATUS_EMERGENCY -> "Emergency"
            PowerManager.THERMAL_STATUS_SHUTDOWN -> "Shutdown Imminent"
            else -> "Unavailable"
        }

        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val caps = cm.getNetworkCapabilities(cm.activeNetwork)
        val transport = when {
            caps == null -> "Offline"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Cellular"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
            else -> "Other"
        }
        val validated = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
        val vpnActive = caps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true

        val (romType, romName) = detectRom()

        val kernel = try {
            Os.uname().release
        } catch (_: Exception) {
            File("/proc/version").takeIf { it.canRead() }?.readText()?.trim()
        }

        return DeviceTelemetry(
            timestampEpochMs = System.currentTimeMillis(),
            manufacturer = Build.MANUFACTURER,
            model = Build.MODEL,
            androidVersion = Build.VERSION.RELEASE,
            sdkInt = Build.VERSION.SDK_INT,
            securityPatch = Build.VERSION.SECURITY_PATCH,
            romName = romName,
            romType = romType,
            kernelVersion = kernel,
            cpuArchitecture = Build.SUPPORTED_ABIS.firstOrNull() ?: "Unknown",
            ramAvailableBytes = memInfo.availMem,
            ramTotalBytes = memInfo.totalMem,
            lowMemoryState = memInfo.lowMemory,
            storageAvailableBytes = statFs.availableBytes,
            storageTotalBytes = statFs.totalBytes,
            batteryLevelPct = batteryPct,
            batteryTempC = tempC,
            batteryStatus = batteryStatus,
            thermalStatus = thermalStatus,
            networkTransport = transport,
            networkValidated = validated,
            vpnActive = vpnActive
        )
    }

    private fun detectRom(): Pair<String, String> {
        val crDroid = getProp("ro.crdroid.display.version") ?: getProp("ro.crdroid.version")
        if (!crDroid.isNullOrBlank()) return "crDroid" to "crDroid $crDroid"

        val lineage = getProp("ro.lineage.display.version") ?: getProp("ro.lineage.version")
        if (!lineage.isNullOrBlank()) return "LineageOS" to "LineageOS $lineage"

        val evolution = getProp("ro.evolution.display.version")
        if (!evolution.isNullOrBlank()) return "Evolution X" to "Evolution X $evolution"

        val modVersion = getProp("ro.modversion")
        if (!modVersion.isNullOrBlank()) return "Custom ROM" to modVersion

        return "Stock / AOSP" to Build.DISPLAY
    }
}
