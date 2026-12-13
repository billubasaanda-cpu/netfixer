package com.nexusos.companion.core

import kotlinx.serialization.Serializable

@Serializable
enum class AccessLevel { NORMAL, ADB, SHIZUKU, ROOT }

@Serializable
enum class Severity { INFO, LOW, MEDIUM, HIGH, CRITICAL }

@Serializable
enum class ScanCategory { SYSTEM, NETWORK, CUSTOM_ROM, GAMING }

@Serializable
data class AccessState(
    val normalApiAvailable: Boolean = true,
    val adbEnabled: Boolean,
    val shizukuBinderAlive: Boolean,
    val shizukuAuthorized: Boolean,
    val rootBinaryPresent: Boolean,
    val rootVerifiedUid0: Boolean,
    val effectivePrivilege: AccessLevel
)

@Serializable
data class DeviceTelemetry(
    val timestampEpochMs: Long,
    val manufacturer: String,
    val model: String,
    val androidVersion: String,
    val sdkInt: Int,
    val securityPatch: String,
    val romName: String,
    val romType: String,
    val kernelVersion: String?,
    val cpuArchitecture: String,
    val ramAvailableBytes: Long,
    val ramTotalBytes: Long,
    val lowMemoryState: Boolean,
    val storageAvailableBytes: Long,
    val storageTotalBytes: Long,
    val batteryLevelPct: Int,
    val batteryTempC: Double?,
    val batteryStatus: String,
    val thermalStatus: String,
    val networkTransport: String,
    val networkValidated: Boolean,
    val vpnActive: Boolean
)

@Serializable
data class DiagnosticFinding(
    val id: String,
    val category: ScanCategory,
    val title: String,
    val severity: Severity,
    val evidence: String,
    val explanation: String,
    val recommendation: String,
    val requiredAccess: AccessLevel,
    val repairActionId: String? = null,
    val settingsIntentAction: String? = null
)

@Serializable
data class ScanReport(
    val scanId: String,
    val timestampEpochMs: Long,
    val durationMs: Long,
    val findings: List<DiagnosticFinding>
)

@Serializable
data class ConfigAnomaly(
    val key: String,
    val actualValue: String,
    val safeReferenceValue: String,
    val sourceFile: String,
    val lineNumber: Int?,
    val severity: Severity,
    val explanation: String,
    val canModifyDirectly: Boolean
)

@Serializable
data class ConfigFileSnapshot(
    val path: String,
    val readable: Boolean,
    val lineCount: Int,
    val contentPreview: String?,
    val errorReason: String? = null
)

@Serializable
data class CrDroidInspectionReport(
    val isCrDroidDetected: Boolean,
    val crDroidVersion: String?,
    val buildType: String?,
    val accessibleProps: Map<String, String>,
    val files: List<ConfigFileSnapshot>,
    val anomalies: List<ConfigAnomaly>
)

@Serializable
data class BackupRecord(
    val backupId: String,
    val timestampEpochMs: Long,
    val target: String,
    val previousValue: String,
    val sha256: String
)

@Serializable
data class RepairExecutionResult(
    val repairActionId: String,
    val executed: Boolean,
    val backup: BackupRecord?,
    val verified: Boolean,
    val verificationEvidence: String,
    val message: String,
    val fallbackSettingsAction: String? = null
)

@Serializable
data class NetworkProbeResult(
    val timestampEpochMs: Long,
    val targetHost: String,
    val dnsResolvedIps: List<String>,
    val dnsLatencyMs: Double?,
    val probesSent: Int,
    val probesSucceeded: Int,
    val packetLossPct: Double,
    val avgRttMs: Double?,
    val minRttMs: Double?,
    val maxRttMs: Double?,
    val jitterMs: Double?,
    val wifiRssiDbm: Int?,
    val wifiLinkSpeedMbps: Int?,
    val wifiFrequencyMhz: Int?,
    val wifiPermissionMissing: Boolean,
    val transport: String,
    val vpnActive: Boolean
)

@Serializable
data class InstalledGameInfo(
    val packageName: String,
    val label: String,
    val versionName: String,
    val targetSdk: Int
)
