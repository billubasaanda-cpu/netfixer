package com.nexusos.companion.core

import android.content.Context
import android.provider.Settings

class RepairEngine(
    private val context: Context,
    private val accessManager: AccessManager,
    private val telemetry: SystemTelemetry,
    private val crDroidInspector: CrDroidInspector
) {
    fun executeRepair(repairActionId: String): RepairExecutionResult {
        return when {
            repairActionId == "TRIM_CACHES" -> {
                val beforeFree = telemetry.collect().storageAvailableBytes
                context.cacheDir.deleteRecursively()
                val priv = accessManager.runPrivilegedCommand("pm trim-caches 512M")
                val afterFree = telemetry.collect().storageAvailableBytes
                if (priv.exitCode == 0) {
                    RepairExecutionResult(
                        repairActionId = repairActionId,
                        executed = true,
                        backup = null,
                        verified = afterFree >= beforeFree,
                        verificationEvidence = "Storage before: ${beforeFree / 1_048_576} MB, after: ${afterFree / 1_048_576} MB (via ${priv.executedVia})",
                        message = "System cache trim completed and storage headroom re-measured."
                    )
                } else {
                    RepairExecutionResult(
                        repairActionId = repairActionId,
                        executed = false,
                        backup = null,
                        verified = false,
                        verificationEvidence = priv.stderr,
                        message = "Android restricts global cache trimming without Shizuku/Root. Cleared companion cache only; use Android Storage Settings for system-wide cleanup.",
                        fallbackSettingsAction = Settings.ACTION_INTERNAL_STORAGE_SETTINGS
                    )
                }
            }

            repairActionId == "CONFIGURE_PRIVATE_DNS_CLOUDFLARE" -> {
                val currentMode = accessManager.runPrivilegedCommand("settings get global private_dns_mode").stdout.ifBlank { "opportunistic" }
                val backup = crDroidInspector.createBackup("settings:global/private_dns_mode", currentMode)

                val setMode = accessManager.runPrivilegedCommand("settings put global private_dns_mode hostname")
                val setHost = accessManager.runPrivilegedCommand("settings put global private_dns_specifier one.one.one.one")

                if (setMode.exitCode != 0 || setHost.exitCode != 0) {
                    return RepairExecutionResult(
                        repairActionId = repairActionId,
                        executed = false,
                        backup = backup,
                        verified = false,
                        verificationEvidence = setMode.stderr.ifBlank { setHost.stderr },
                        message = "Requires Shizuku or Root to write Settings.Global. Open Network Settings to set Private DNS manually.",
                        fallbackSettingsAction = Settings.ACTION_WIRELESS_SETTINGS
                    )
                }

                val verifyMode = accessManager.runPrivilegedCommand("settings get global private_dns_mode").stdout
                val verifyHost = accessManager.runPrivilegedCommand("settings get global private_dns_specifier").stdout
                val verified = verifyMode == "hostname" && verifyHost == "one.one.one.one"

                RepairExecutionResult(
                    repairActionId = repairActionId,
                    executed = true,
                    backup = backup,
                    verified = verified,
                    verificationEvidence = "private_dns_mode='$verifyMode', private_dns_specifier='$verifyHost'",
                    message = if (verified) "Private DNS configured and verified." else "Write executed but verification mismatch occurred."
                )
            }

            repairActionId.startsWith("RESTORE_PROP:") -> {
                val parts = repairActionId.split(":")
                if (parts.size != 3) {
                    return RepairExecutionResult(repairActionId, false, null, false, "Malformed action", "Invalid property repair payload.")
                }
                val key = parts[1]
                val safeVal = parts[2]
                val currentVal = telemetry.getProp(key) ?: ""
                val backup = crDroidInspector.createBackup(key, currentVal)

                val exec = accessManager.runPrivilegedCommand("setprop $key $safeVal")
                if (exec.exitCode != 0) {
                    return RepairExecutionResult(repairActionId, false, backup, false, exec.stderr, "Failed to update $key: ${exec.stderr}")
                }
                val verifiedVal = telemetry.getProp(key)
                val ok = verifiedVal == safeVal
                RepairExecutionResult(
                    repairActionId = repairActionId,
                    executed = true,
                    backup = backup,
                    verified = ok,
                    verificationEvidence = "getprop $key => '$verifiedVal' (expected '$safeVal')",
                    message = if (ok) "Property restored and verified." else "setprop ran, but property remained '$verifiedVal' (may require reboot or read-only partition)."
                )
            }

            else -> RepairExecutionResult(
                repairActionId = repairActionId,
                executed = false,
                backup = null,
                verified = false,
                verificationEvidence = "Action not implemented",
                message = "No verified repair handler exists for '$repairActionId'."
            )
        }
    }
}
