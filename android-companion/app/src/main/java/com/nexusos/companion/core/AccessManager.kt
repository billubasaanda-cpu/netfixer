package com.nexusos.companion.core

import android.content.Context
import android.content.pm.PackageManager
import android.provider.Settings
import rikka.shizuku.Shizuku
import java.io.File

data class CommandResult(
    val exitCode: Int,
    val stdout: String,
    val stderr: String,
    val executedVia: AccessLevel
)

class AccessManager(private val context: Context) {

    fun probeAccessState(): AccessState {
        val adbEnabled = try {
            Settings.Global.getInt(context.contentResolver, Settings.Global.ADB_ENABLED, 0) == 1
        } catch (_: Exception) {
            false
        }

        val shizukuAlive = try {
            Shizuku.pingBinder()
        } catch (_: Throwable) {
            false
        }

        val shizukuAuthorized = shizukuAlive && try {
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        } catch (_: Throwable) {
            false
        }

        val suPaths = listOf("/system/bin/su", "/system/xbin/su", "/sbin/su", "/su/bin/su")
        val rootBinaryPresent = suPaths.any { File(it).exists() }
        val rootVerified = if (rootBinaryPresent) verifyRootUid0() else false

        val effective = when {
            rootVerified -> AccessLevel.ROOT
            shizukuAuthorized -> AccessLevel.SHIZUKU
            adbEnabled -> AccessLevel.ADB
            else -> AccessLevel.NORMAL
        }

        return AccessState(
            normalApiAvailable = true,
            adbEnabled = adbEnabled,
            shizukuBinderAlive = shizukuAlive,
            shizukuAuthorized = shizukuAuthorized,
            rootBinaryPresent = rootBinaryPresent,
            rootVerifiedUid0 = rootVerified,
            effectivePrivilege = effective
        )
    }

    fun requestShizukuPermission(requestCode: Int = 9001): Boolean {
        return try {
            if (Shizuku.pingBinder() && Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) {
                Shizuku.requestPermission(requestCode)
                true
            } else false
        } catch (_: Throwable) {
            false
        }
    }

    private fun verifyRootUid0(): Boolean {
        return try {
            val proc = ProcessBuilder("su", "-c", "id").redirectErrorStream(true).start()
            val out = proc.inputStream.bufferedReader().readText()
            proc.waitFor() == 0 && out.contains("uid=0")
        } catch (_: Exception) {
            false
        }
    }

    fun runNormalCommand(vararg args: String): CommandResult {
        return try {
            val proc = ProcessBuilder(*args).start()
            val stdout = proc.inputStream.bufferedReader().readText().trim()
            val stderr = proc.errorStream.bufferedReader().readText().trim()
            val code = proc.waitFor()
            CommandResult(code, stdout, stderr, AccessLevel.NORMAL)
        } catch (e: Exception) {
            CommandResult(-1, "", e.message ?: "Execution failed", AccessLevel.NORMAL)
        }
    }

    fun runPrivilegedCommand(command: String): CommandResult {
        val state = probeAccessState()
        if (state.rootVerifiedUid0) {
            return try {
                val proc = ProcessBuilder("su", "-c", command).start()
                val stdout = proc.inputStream.bufferedReader().readText().trim()
                val stderr = proc.errorStream.bufferedReader().readText().trim()
                CommandResult(proc.waitFor(), stdout, stderr, AccessLevel.ROOT)
            } catch (e: Exception) {
                CommandResult(-1, "", e.message ?: "Root command failed", AccessLevel.ROOT)
            }
        }

        if (state.shizukuAuthorized) {
            return try {
                val method = Shizuku::class.java.getDeclaredMethod(
                    "newProcess",
                    Array<String>::class.java,
                    Array<String>::class.java,
                    String::class.java
                )
                method.isAccessible = true
                val proc = method.invoke(null, arrayOf("sh", "-c", command), null, null) as Process
                val stdout = proc.inputStream.bufferedReader().readText().trim()
                val stderr = proc.errorStream.bufferedReader().readText().trim()
                CommandResult(proc.waitFor(), stdout, stderr, AccessLevel.SHIZUKU)
            } catch (e: Throwable) {
                CommandResult(-1, "", "Shizuku execution error: ${e.message}", AccessLevel.SHIZUKU)
            }
        }

        return CommandResult(
            exitCode = 126,
            stdout = "",
            stderr = "Privileged access unavailable. Authorize Shizuku or Root to run: $command",
            executedVia = AccessLevel.NORMAL
        )
    }
}
