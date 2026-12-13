package com.nexusos.companion.core

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import androidx.core.content.ContextCompat
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import kotlin.math.abs

class NetworkLab(private val context: Context) {

    fun runProbe(host: String = "1.1.1.1", port: Int = 443, count: Int = 6, timeoutMs: Int = 2000): NetworkProbeResult {
        val dnsStart = System.nanoTime()
        val resolvedIps = try {
            InetAddress.getAllByName(host).mapNotNull { it.hostAddress }.distinct()
        } catch (_: Exception) {
            emptyList()
        }
        val dnsLatencyMs = if (resolvedIps.isNotEmpty()) (System.nanoTime() - dnsStart) / 1_000_000.0 else null

        val rtts = mutableListOf<Double>()
        val targetIp = resolvedIps.firstOrNull() ?: host
        repeat(count) {
            try {
                val t0 = System.nanoTime()
                Socket().use { socket ->
                    socket.connect(InetSocketAddress(targetIp, port), timeoutMs)
                }
                rtts.add((System.nanoTime() - t0) / 1_000_000.0)
            } catch (_: Exception) {
                // Counted as probe loss
            }
        }

        val lossPct = ((count - rtts.size).toDouble() / count.toDouble()) * 100.0
        val avg = if (rtts.isNotEmpty()) rtts.average() else null
        val jitter = if (rtts.size >= 2) {
            rtts.zipWithNext { a, b -> abs(b - a) }.average()
        } else null

        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val caps = cm.getNetworkCapabilities(cm.activeNetwork)
        val transport = when {
            caps == null -> "Offline"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Cellular"
            else -> "Other"
        }
        val vpnActive = caps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true

        val hasLocation = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        var rssi: Int? = null
        var linkSpeed: Int? = null
        var freq: Int? = null

        if (transport == "Wi-Fi" && hasLocation) {
            val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            @Suppress("DEPRECATION")
            val info = wm.connectionInfo
            if (info != null && info.rssi != -127) {
                rssi = info.rssi
                linkSpeed = info.linkSpeed
                freq = info.frequency
            }
        }

        return NetworkProbeResult(
            timestampEpochMs = System.currentTimeMillis(),
            targetHost = host,
            dnsResolvedIps = resolvedIps,
            dnsLatencyMs = dnsLatencyMs?.let { Math.round(it * 100.0) / 100.0 },
            probesSent = count,
            probesSucceeded = rtts.size,
            packetLossPct = Math.round(lossPct * 10.0) / 10.0,
            avgRttMs = avg?.let { Math.round(it * 100.0) / 100.0 },
            minRttMs = rtts.minOrNull()?.let { Math.round(it * 100.0) / 100.0 },
            maxRttMs = rtts.maxOrNull()?.let { Math.round(it * 100.0) / 100.0 },
            jitterMs = jitter?.let { Math.round(it * 100.0) / 100.0 },
            wifiRssiDbm = rssi,
            wifiLinkSpeedMbps = linkSpeed,
            wifiFrequencyMhz = freq,
            wifiPermissionMissing = transport == "Wi-Fi" && !hasLocation,
            transport = transport,
            vpnActive = vpnActive
        )
    }
}
