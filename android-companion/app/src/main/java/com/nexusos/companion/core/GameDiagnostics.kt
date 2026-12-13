package com.nexusos.companion.core

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager

class GameDiagnostics(private val context: Context) {
    fun listInstalledGames(): List<InstalledGameInfo> {
        val pm = context.packageManager
        val apps = pm.getInstalledApplications(PackageManager.GET_META_DATA)
        return apps
            .filter { it.category == ApplicationInfo.CATEGORY_GAME }
            .map { app ->
                val pkgInfo = try {
                    pm.getPackageInfo(app.packageName, 0)
                } catch (_: Exception) {
                    null
                }
                InstalledGameInfo(
                    packageName = app.packageName,
                    label = pm.getApplicationLabel(app).toString(),
                    versionName = pkgInfo?.versionName ?: "Unknown",
                    targetSdk = app.targetSdkVersion
                )
            }
            .sortedBy { it.label.lowercase() }
    }
}
