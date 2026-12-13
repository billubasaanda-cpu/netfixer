package com.nexusos.companion.core

import android.provider.Settings
import java.util.UUID

class ScanEngine(
    private val telemetry: SystemTelemetry,
    private val networkLab: NetworkLab,
    private val crDroidInspector: CrDroidInspector
) {
    fun runFullScan(): ScanReport {
        val start = System.currentTimeMillis()
        val findings = mutableListOf<DiagnosticFinding>()
        val t = telemetry.collect()

        val freeStoragePct = if (t.storageTotalBytes > 0) (t.storageAvailableBytes * 100.0) / t.storageTotalBytes else 100.0
        if (freeStoragePct < 15.0) {
            findings.add(
                DiagnosticFinding(
                    id = "sys_low_storage",
                    category = ScanCategory.SYSTEM,
                    title = "Low Internal Storage Headroom",
                    severity = if (freeStoragePct < 7.0) Severity.CRITICAL else Severity.HIGH,
                    evidence = "Available: %.2f GB / %.2f GB (%.1f%% free)".format(
                        t.storageAvailableBytes / 1e9, t.storageTotalBytes / 1e9, freeStoragePct
                    ),
                    explanation = "Flash storage (UFS/eMMC) suffers severe write amplification and ART compilation stalls below 15% free space.",
                    recommendation = "Clear unused app caches and offload large media files.",
                    requiredAccess = AccessLevel.NORMAL,
                    repairActionId = "TRIM_CACHES",
                    settingsIntentAction = Settings.ACTION_INTERNAL_STORAGE_SETTINGS
                )
            )
        }

        val freeRamPct = if (t.ramTotalBytes > 0) (t.ramAvailableBytes * 100.0) / t.ramTotalBytes else 100.0
        if (t.lowMemoryState || freeRamPct < 18.0) {
            findings.add(
                DiagnosticFinding(
                    id = "sys_ram_pressure",
                    category = ScanCategory.SYSTEM,
                    title = "Elevated Memory Pressure",
                    severity = if (t.lowMemoryState) Severity.HIGH else Severity.MEDIUM,
                    evidence = "Available RAM: %.2f GB / %.2f GB (%.1f%% free), lowMemory=${t.lowMemoryState}".format(
                        t.ramAvailableBytes / 1e9, t.ramTotalBytes / 1e9, freeRamPct
                    ),
                    explanation = "Low memory triggers aggressive LMKD background process kills and increases app cold-start latency.",
                    recommendation = "Inspect high-memory background services in Android Developer Options -> Running Services.",
                    requiredAccess = AccessLevel.NORMAL,
                    repairActionId = null,
                    settingsIntentAction = Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS
                )
            )
        }

        if (t.batteryTempC != null && t.batteryTempC >= 40.0) {
            findings.add(
                DiagnosticFinding(
                    id = "sys_battery_thermal",
                    category = ScanCategory.SYSTEM,
                    title = "Elevated Battery Temperature",
                    severity = if (t.batteryTempC >= 44.0) Severity.CRITICAL else Severity.HIGH,
                    evidence = "Battery Temp: %.1f°C | PowerManager Thermal: ${t.thermalStatus} | Status: ${t.batteryStatus}".format(t.batteryTempC),
                    explanation = "Sustained temperatures above 40°C trigger SoC thermal throttling and accelerate Li-ion electrolyte degradation.",
                    recommendation = "Avoid fast-charging under heavy workloads; allow passive cooling.",
                    requiredAccess = AccessLevel.NORMAL,
                    repairActionId = null
                )
            )
        }

        val probe = networkLab.runProbe(host = "1.1.1.1", port = 443, count = 5)
        if (!t.networkValidated || probe.packetLossPct > 0.0 || (probe.avgRttMs != null && probe.avgRttMs > 120.0)) {
            findings.add(
                DiagnosticFinding(
                    id = "net_instability",
                    category = ScanCategory.NETWORK,
                    title = "Network Latency or Packet Loss Detected",
                    severity = if (probe.packetLossPct >= 20.0 || !t.networkValidated) Severity.HIGH else Severity.MEDIUM,
                    evidence = "Transport=${probe.transport}, Validated=${t.networkValidated}, Loss=${probe.packetLossPct}%, AvgRTT=${probe.avgRttMs ?: "N/A"}ms, Jitter=${probe.jitterMs ?: "N/A"}ms",
                    explanation = "Unstable routing, congested Wi-Fi channels, or slow ISP DNS increases TCP handshake times and retransmissions.",
                    recommendation = "Switch to verified DoT Private DNS (dns.quad9.net or one.one.one.one) or move to 5 GHz Wi-Fi.",
                    requiredAccess = AccessLevel.SHIZUKU,
                    repairActionId = "CONFIGURE_PRIVATE_DNS_CLOUDFLARE",
                    settingsIntentAction = Settings.ACTION_WIRELESS_SETTINGS
                )
            )
        }

        val romReport = crDroidInspector.inspect()
        for (anomaly in romReport.anomalies) {
            findings.add(
                DiagnosticFinding(
                    id = "rom_${anomaly.key.replace('.', '_')}",
                    category = ScanCategory.CUSTOM_ROM,
                    title = "ROM Property Deviation: ${anomaly.key}",
                    severity = anomaly.severity,
                    evidence = "${anomaly.sourceFile}${anomaly.lineNumber?.let { ":$it" } ?: ""} -> actual='${anomaly.actualValue}', reference='${anomaly.safeReferenceValue}'",
                    explanation = anomaly.explanation,
                    recommendation = if (anomaly.canModifyDirectly) "Backup current value and restore documented reference." else "Read-only partition property; verify ROM build provenance.",
                    requiredAccess = AccessLevel.SHIZUKU,
                    repairActionId = if (anomaly.canModifyDirectly) "RESTORE_PROP:${anomaly.key}:${anomaly.safeReferenceValue}" else null
                )
            )
        }

        if (t.thermalStatus != "Nominal" && t.thermalStatus != "Light") {
            findings.add(
                DiagnosticFinding(
                    id = "game_thermal_throttle",
                    category = ScanCategory.GAMING,
                    title = "Thermal Headroom Constrained for Sustained Load",
                    severity = Severity.HIGH,
                    evidence = "Android Thermal API: ${t.thermalStatus}, Battery: ${t.batteryTempC ?: "N/A"}°C",
                    explanation = "Android thermal HAL reports active throttling; GPU/CPU clocks will cap frame rates during sustained rendering.",
                    recommendation = "Pause charging, reduce display brightness/refresh rate, and cool device before launching demanding games.",
                    requiredAccess = AccessLevel.NORMAL,
                    repairActionId = null
                )
            )
        }

        return ScanReport(
            scanId = "scan_${UUID.randomUUID().toString().take(8)}",
            timestampEpochMs = System.currentTimeMillis(),
            durationMs = System.currentTimeMillis() - start,
            findings = findings
        )
    }
}
