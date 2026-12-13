package com.nexusos.companion.bridge

import com.nexusos.companion.core.*
import kotlinx.coroutines.*
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.PrintWriter
import java.net.InetAddress
import java.net.ServerSocket
import java.security.SecureRandom

class LocalBridgeServer(
    private val accessManager: AccessManager,
    private val telemetry: SystemTelemetry,
    private val scanEngine: ScanEngine,
    private val crDroidInspector: CrDroidInspector,
    private val repairEngine: RepairEngine,
    private val networkLab: NetworkLab,
    private val gameDiagnostics: GameDiagnostics
) {
    val port = 8765
    val sessionToken: String = ByteArray(16).also { SecureRandom().nextBytes(it) }
        .joinToString("") { "%02x".format(it) }

    private val json = Json { prettyPrint = false; encodeDefaults = true }
    private var serverSocket: ServerSocket? = null
    private var job: Job? = null

    fun start(scope: CoroutineScope) {
        if (serverSocket != null) return
        job = scope.launch(Dispatchers.IO) {
            serverSocket = ServerSocket(port, 16, InetAddress.getByName("127.0.0.1"))
            while (isActive) {
                val client = try { serverSocket?.accept() } catch (_: Exception) { break } ?: continue
                launch { handleClient(client) }
            }
        }
    }

    fun stop() {
        job?.cancel()
        runCatching { serverSocket?.close() }
        serverSocket = null
    }

    private fun handleClient(socket: java.net.Socket) {
        socket.use { s ->
            val reader = BufferedReader(InputStreamReader(s.getInputStream()))
            val writer = PrintWriter(s.getOutputStream(), true)

            val requestLine = reader.readLine() ?: return
            val parts = requestLine.split(" ")
            if (parts.size < 2) return
            val method = parts[0]
            val fullPath = parts[1]
            val path = fullPath.substringBefore("?")
            val query = fullPath.substringAfter("?", "")

            val headers = mutableMapOf<String, String>()
            while (true) {
                val line = reader.readLine() ?: break
                if (line.isBlank()) break
                val idx = line.indexOf(':')
                if (idx > 0) {
                    headers[line.substring(0, idx).trim().lowercase()] = line.substring(idx + 1).trim()
                }
            }

            val origin = headers["origin"] ?: ""
            val allowedOrigin = if (origin.startsWith("http://localhost") || origin.startsWith("http://127.0.0.1")) origin else "http://localhost:5173"
            if (method == "OPTIONS") {
                sendResponse(writer, 204, "", allowedOrigin)
                return
            }

            if (headers["x-nexus-token"] != sessionToken) {
                sendResponse(writer, 401, """{"error":"Unauthorized: Invalid X-Nexus-Token"}""", allowedOrigin)
                return
            }

            val (status, body) = try {
                when ("$method $path") {
                    "GET /api/health" -> 200 to """{"status":"ok","version":"1.0.0"}"""
                    "GET /api/access" -> 200 to json.encodeToString(accessManager.probeAccessState())
                    "GET /api/telemetry" -> 200 to json.encodeToString(telemetry.collect())
                    "POST /api/scan" -> 200 to json.encodeToString(scanEngine.runFullScan())
                    "GET /api/crdroid/inspect" -> 200 to json.encodeToString(crDroidInspector.inspect())
                    "GET /api/backups" -> 200 to json.encodeToString(crDroidInspector.listBackups())
                    "POST /api/network/probe" -> {
                        val host = parseQueryParam(query, "host") ?: "1.1.1.1"
                        200 to json.encodeToString(networkLab.runProbe(host = host))
                    }
                    "GET /api/games" -> 200 to json.encodeToString(gameDiagnostics.listInstalledGames())
                    "POST /api/repair/execute" -> {
                        val actionId = parseQueryParam(query, "actionId") ?: ""
                        200 to json.encodeToString(repairEngine.executeRepair(actionId))
                    }
                    "POST /api/repair/restore" -> {
                        val backupId = parseQueryParam(query, "backupId") ?: ""
                        200 to json.encodeToString(crDroidInspector.restoreBackup(backupId))
                    }
                    else -> 404 to """{"error":"Endpoint not found"}"""
                }
            } catch (e: Exception) {
                500 to """{"error":"${e.message?.replace("\"", "'") ?: "Internal error"}"}"""
            }

            sendResponse(writer, status, body, allowedOrigin)
        }
    }

    private fun parseQueryParam(query: String, key: String): String? {
        return query.split("&").mapNotNull {
            val kv = it.split("=")
            if (kv.size == 2 && kv[0] == key) java.net.URLDecoder.decode(kv[1], "UTF-8") else null
        }.firstOrNull()
    }

    private fun sendResponse(writer: PrintWriter, status: Int, body: String, origin: String) {
        val statusText = when (status) {
            200 -> "OK"
            204 -> "No Content"
            401 -> "Unauthorized"
            404 -> "Not Found"
            else -> "Error"
        }
        writer.print("HTTP/1.1 $status $statusText\r\n")
        writer.print("Content-Type: application/json\r\n")
        writer.print("Access-Control-Allow-Origin: $origin\r\n")
        writer.print("Access-Control-Allow-Headers: X-Nexus-Token, Content-Type\r\n")
        writer.print("Access-Control-Allow-Methods: GET, POST, OPTIONS\r\n")
        writer.print("Content-Length: ${body.toByteArray().size}\r\n")
        writer.print("Connection: close\r\n\r\n")
        writer.print(body)
        writer.flush()
    }
}
