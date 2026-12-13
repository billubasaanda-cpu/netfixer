package com.nexusos.companion.core

import android.content.Context
import java.io.File
import java.security.MessageDigest
import java.util.UUID

class CrDroidInspector(
    private val context: Context,
    private val telemetry: SystemTelemetry,
    private val accessManager: AccessManager
) {
    private val safeReferences: Map<String, Pair<String, String>> = mapOf(
        "ro.build.type" to ("user" to "Production ROMs should run user builds; userdebug/eng enables extra debug overhead and weakens SELinux/ADB posture."),
        "ro.debuggable" to ("0" to "Global process debuggability (1) reduces isolation and increases profiling overhead."),
        "persist.sys.dalvik.vm.lib.2" to ("libart.so" to "ART (libart.so) is the only supported runtime on modern Android."),
        "ro.surface_flinger.blur_disabled_by_default" to ("false" to "Disabling blur globally is safe only as a workaround for GPU rendering artifacts."),
        "debug.sf.disable_backpressure" to ("0" to "Disabling SurfaceFlinger backpressure can cause frame pacing instability and higher power draw.")
    )

    private val candidateFiles = listOf(
        "/system/build.prop",
        "/system_ext/etc/build.prop",
        "/product/etc/build.prop",
        "/vendor/build.prop"
    )

    private val backupDir: File
        get() = File(context.filesDir, "nexus_backups").apply { mkdirs() }

    fun inspect(): CrDroidInspectionReport {
        val crDroidVer = telemetry.getProp("ro.crdroid.display.version")
            ?: telemetry.getProp("ro.crdroid.version")
        val buildType = telemetry.getProp("ro.build.type")

        val interestingKeys = listOf(
            "ro.crdroid.version",
            "ro.crdroid.display.version",
            "ro.crdroid.releasetype",
            "ro.lineage.version",
            "ro.build.type",
            "ro.build.tags",
            "ro.debuggable",
            "ro.secure",
            "ro.surface_flinger.blur_disabled_by_default",
            "persist.sys.dalvik.vm.lib.2",
            "debug.sf.disable_backpressure"
        )

        val accessibleProps = linkedMapOf<String, String>()
        for (key in interestingKeys) {
            telemetry.getProp(key)?.let { accessibleProps[key] = it }
        }

        val anomalies = mutableListOf<ConfigAnomaly>()
        val snapshots = mutableListOf<ConfigFileSnapshot>()
        val accessState = accessManager.probeAccessState()

        for (path in candidateFiles) {
            val file = File(path)
            if (!file.exists()) {
                snapshots.add(ConfigFileSnapshot(path, false, 0, null, "File does not exist on this partition layout."))
                continue
            }
            if (!file.canRead()) {
                snapshots.add(
                    ConfigFileSnapshot(
                        path, false, 0, null,
                        "SELinux/filesystem permissions prevent normal-app read access."
                    )
                )
                continue
            }

            val lines = file.readLines()
            val seenKeys = mutableMapOf<String, Int>()
            lines.forEachIndexed { idx, raw ->
                val line = raw.trim()
                if (line.isEmpty() || line.startsWith("#")) return@forEachIndexed
                val eq = line.indexOf('=')
                if (eq <= 0) {
                    anomalies.add(
                        ConfigAnomaly(
                            key = line.take(40),
                            actualValue = line,
                            safeReferenceValue = "<key>=<value>",
                            sourceFile = path,
                            lineNumber = idx + 1,
                            severity = Severity.MEDIUM,
                            explanation = "Malformed property syntax (missing '=' delimiter).",
                            canModifyDirectly = false
                        )
                    )
                } else {
                    val k = line.substring(0, eq).trim()
                    val v = line.substring(eq + 1).trim()
                    if (seenKeys.containsKey(k)) {
                        anomalies.add(
                            ConfigAnomaly(
                                key = k,
                                actualValue = "Duplicate at line ${idx + 1} (first at ${seenKeys[k]})",
                                safeReferenceValue = "Single authoritative declaration",
                                sourceFile = path,
                                lineNumber = idx + 1,
                                severity = Severity.LOW,
                                explanation = "Duplicate key inside $path can cause ambiguous property resolution.",
                                canModifyDirectly = false
                            )
                        )
                    } else {
                        seenKeys[k] = idx + 1
                    }
                    checkAgainstReference(k, v, path, idx + 1, accessState, anomalies)
                }
            }

            snapshots.add(
                ConfigFileSnapshot(
                    path = path,
                    readable = true,
                    lineCount = lines.size,
                    contentPreview = lines.take(120).joinToString("\n")
                )
            )
        }

        for ((k, v) in accessibleProps) {
            if (anomalies.none { it.key == k }) {
                checkAgainstReference(k, v, "getprop (runtime)", null, accessState, anomalies)
            }
        }

        return CrDroidInspectionReport(
            isCrDroidDetected = !crDroidVer.isNullOrBlank(),
            crDroidVersion = crDroidVer,
            buildType = buildType,
            accessibleProps = accessibleProps,
            files = snapshots,
            anomalies = anomalies
        )
    }

    private fun checkAgainstReference(
        key: String,
        actual: String,
        source: String,
        lineNumber: Int?,
        accessState: AccessState,
        out: MutableList<ConfigAnomaly>
    ) {
        val ref = safeReferences[key] ?: return
        if (actual != ref.first) {
            val isMutableRuntimeProp = key.startsWith("persist.") || key.startsWith("debug.")
            out.add(
                ConfigAnomaly(
                    key = key,
                    actualValue = actual,
                    safeReferenceValue = ref.first,
                    sourceFile = source,
                    lineNumber = lineNumber,
                    severity = if (key == "ro.debuggable") Severity.MEDIUM else Severity.INFO,
                    explanation = ref.second,
                    canModifyDirectly = isMutableRuntimeProp && (accessState.rootVerifiedUid0 || accessState.shizukuAuthorized)
                )
            )
        }
    }

    fun createBackup(target: String, currentValue: String): BackupRecord {
        val id = "bkp_${UUID.randomUUID().toString().take(8)}"
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("$target=$currentValue".toByteArray())
            .joinToString("") { "%02x".format(it) }
        val record = BackupRecord(id, System.currentTimeMillis(), target, currentValue, digest)
        File(backupDir, "$id.bak").writeText("$target\n$currentValue\n$digest")
        return record
    }

    fun listBackups(): List<BackupRecord> {
        return backupDir.listFiles { f -> f.extension == "bak" }?.mapNotNull { file ->
            val lines = file.readLines()
            if (lines.size >= 3) {
                BackupRecord(
                    backupId = file.nameWithoutExtension,
                    timestampEpochMs = file.lastModified(),
                    target = lines[0],
                    previousValue = lines[1],
                    sha256 = lines[2]
                )
            } else null
        }?.sortedByDescending { it.timestampEpochMs } ?: emptyList()
    }

    fun restoreBackup(backupId: String): RepairExecutionResult {
        val file = File(backupDir, "$backupId.bak")
        if (!file.exists()) {
            return RepairExecutionResult("RESTORE_$backupId", false, null, false, "Backup file not found", "Invalid backup ID.")
        }
        val lines = file.readLines()
        val target = lines[0]
        val previous = lines[1]

        val cmd = if (target.startsWith("settings:")) {
            val parts = target.removePrefix("settings:").split("/")
            "settings put ${parts[0]} ${parts[1]} $previous"
        } else {
            "setprop $target $previous"
        }

        val exec = accessManager.runPrivilegedCommand(cmd)
        if (exec.exitCode != 0) {
            return RepairExecutionResult("RESTORE_$backupId", false, null, false, exec.stderr, "Restore failed: ${exec.stderr}")
        }

        val actualAfter = if (target.startsWith("settings:")) {
            val parts = target.removePrefix("settings:").split("/")
            accessManager.runPrivilegedCommand("settings get ${parts[0]} ${parts[1]}").stdout
        } else {
            telemetry.getProp(target) ?: ""
        }

        val verified = actualAfter == previous
        return RepairExecutionResult(
            repairActionId = "RESTORE_$backupId",
            executed = true,
            backup = null,
            verified = verified,
            verificationEvidence = "Expected='$previous', Observed='$actualAfter'",
            message = if (verified) "Configuration restored and verified." else "Command ran, but observed value did not match backup."
        )
    }
}
