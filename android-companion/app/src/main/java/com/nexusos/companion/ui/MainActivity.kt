package com.nexusos.companion.ui

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import com.nexusos.companion.bridge.LocalBridgeServer
import com.nexusos.companion.core.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    private lateinit var bridge: LocalBridgeServer

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val accessManager = AccessManager(this)
        val telemetry = SystemTelemetry(this, accessManager)
        val networkLab = NetworkLab(this)
        val crDroidInspector = CrDroidInspector(this, telemetry, accessManager)
        val scanEngine = ScanEngine(telemetry, networkLab, crDroidInspector)
        val repairEngine = RepairEngine(this, accessManager, telemetry, crDroidInspector)
        val gameDiagnostics = GameDiagnostics(this)

        bridge = LocalBridgeServer(
            accessManager, telemetry, scanEngine, crDroidInspector, repairEngine, networkLab, gameDiagnostics
        )

        setContent {
            val darkColors = darkColorScheme(
                background = Color(0xFF000000),
                surface = Color(0xFF0D0D0D),
                onBackground = Color(0xFFF5F5F5),
                onSurface = Color(0xFFF5F5F5),
                outline = Color(0xFF262626)
            )
            MaterialTheme(colorScheme = darkColors) {
                NexusCompanionScreen(
                    accessManager = accessManager,
                    telemetry = telemetry,
                    scanEngine = scanEngine,
                    bridge = bridge,
                    onToggleBridge = { enabled ->
                        if (enabled) bridge.start(lifecycleScope) else bridge.stop()
                    },
                    onOpenSettings = { action ->
                        runCatching { startActivity(Intent(action)) }
                    }
                )
            }
        }
    }

    override fun onDestroy() {
        bridge.stop()
        super.onDestroy()
    }
}

@Composable
fun NexusCompanionScreen(
    accessManager: AccessManager,
    telemetry: SystemTelemetry,
    scanEngine: ScanEngine,
    bridge: LocalBridgeServer,
    onToggleBridge: (Boolean) -> Unit,
    onOpenSettings: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    var device by remember { mutableStateOf(telemetry.collect()) }
    var access by remember { mutableStateOf(accessManager.probeAccessState()) }
    var bridgeActive by remember { mutableStateOf(false) }
    var lastScan by remember { mutableStateOf<ScanReport?>(null) }
    var scanning by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text("NEXUS OS", fontSize = 20.sp, fontWeight = FontWeight.Medium, letterSpacing = 2.sp, color = Color.White)
        Text("NATIVE DIAGNOSTICS COMPANION · v1.0.0", fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = Color(0xFF888888))

        NexusCard("LOCAL ADB BRIDGE") {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Column(Modifier.weight(1f)) {
                    Text(if (bridgeActive) "Listening on 127.0.0.1:${bridge.port}" else "Bridge Stopped", color = Color.White, fontSize = 14.sp)
                    Text("Run: adb forward tcp:8765 tcp:8765", fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = Color(0xFF888888))
                }
                Switch(checked = bridgeActive, onCheckedChange = {
                    bridgeActive = it
                    onToggleBridge(it)
                })
            }
            if (bridgeActive) {
                Spacer(Modifier.height(8.dp))
                Text("SESSION TOKEN", fontSize = 10.sp, color = Color(0xFF888888), fontFamily = FontFamily.Monospace)
                Text(bridge.sessionToken, fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = Color.White)
            }
        }

        NexusCard("DEVICE TELEMETRY (LIVE)") {
            MetricRow("Model", "${device.manufacturer} ${device.model}")
            MetricRow("Android", "${device.androidVersion} (SDK ${device.sdkInt})")
            MetricRow("ROM", "${device.romName} [${device.romType}]")
            MetricRow("Kernel", device.kernelVersion ?: "Restricted")
            MetricRow("RAM Free", "%.2f / %.2f GB".format(device.ramAvailableBytes / 1e9, device.ramTotalBytes / 1e9))
            MetricRow("Storage Free", "%.2f / %.2f GB".format(device.storageAvailableBytes / 1e9, device.storageTotalBytes / 1e9))
            MetricRow("Battery", "${device.batteryLevelPct}% · ${device.batteryTempC?.let { "%.1f°C".format(it) } ?: "N/A"}")
            MetricRow("Thermal", device.thermalStatus)
            MetricRow("Privilege", access.effectivePrivilege.name)

            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    device = telemetry.collect()
                    access = accessManager.probeAccessState()
                }) { Text("Refresh", color = Color.White) }

                OutlinedButton(
                    enabled = !scanning,
                    onClick = {
                        scanning = true
                        scope.launch {
                            lastScan = withContext(Dispatchers.IO) { scanEngine.runFullScan() }
                            scanning = false
                        }
                    }
                ) { Text(if (scanning) "Scanning..." else "Run Scan", color = Color.White) }
            }
        }

        if (access.shizukuBinderAlive && !access.shizukuAuthorized) {
            NexusCard("SHIZUKU DETECTED") {
                Text("Authorize Shizuku for non-root privileged configuration inspection and verified repairs.", color = Color(0xFFCCCCCC), fontSize = 13.sp)
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = { accessManager.requestShizukuPermission() }) {
                    Text("Authorize Shizuku", color = Color.White)
                }
            }
        }

        lastScan?.let { report ->
            NexusCard("SCAN FINDINGS (${report.findings.size})") {
                if (report.findings.isEmpty()) {
                    Text("No anomalies detected across System, Network, ROM, and Thermal checks.", color = Color(0xFFAAAAAA), fontSize = 13.sp)
                } else {
                    report.findings.forEach { finding ->
                        Column(Modifier.padding(vertical = 6.dp)) {
                            Text("[${finding.severity}] ${finding.title}", color = Color.White, fontWeight = FontWeight.Medium, fontSize = 13.sp)
                            Text(finding.evidence, fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = Color(0xFF999999))
                            finding.settingsIntentAction?.let { action ->
                                TextButton(onClick = { onOpenSettings(action) }) {
                                    Text("Open Android Settings ->", color = Color.White, fontSize = 12.sp)
                                }
                            }
                        }
                        HorizontalDivider(color = Color(0xFF222222))
                    }
                }
            }
        }
    }
}

@Composable
private fun NexusCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = Color(0xFF0D0D0D),
        border = BorderStroke(1.dp, Color(0xFF262626)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = Color(0xFF888888), letterSpacing = 1.sp)
            Spacer(Modifier.height(2.dp))
            content()
        }
    }
}

@Composable
private fun MetricRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, fontSize = 13.sp, color = Color(0xFF888888))
        Text(value, fontSize = 13.sp, fontFamily = FontFamily.Monospace, color = Color.White)
    }
}
