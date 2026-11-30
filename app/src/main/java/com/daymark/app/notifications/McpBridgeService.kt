package com.daymark.app.notifications

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import com.daymark.app.DaymarkApplication
import com.daymark.app.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.json.JSONObject
import org.json.JSONException
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.security.SecureRandom
import java.util.Base64

/** Opt-in, token-authenticated MCP Streamable HTTP endpoint for trusted local agents. */
class McpBridgeService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val requestHandler by lazy { McpRequestHandler(application as DaymarkApplication) }
    @Volatile private var server: ServerSocket? = null

    override fun onCreate() {
        super.onCreate()
        getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean(KEY_ENABLED, true).apply()
        createChannel()
        startForeground(NOTIFICATION_ID, notification())
        scope.launch { serve() }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) stopSelf()
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        server?.close()
        getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean(KEY_ENABLED, false).apply()
        scope.cancel()
        super.onDestroy()
    }

    private fun serve() {
        try {
            ServerSocket(PORT).use { socket ->
                server = socket
                while (!socket.isClosed) {
                    val client = socket.accept()
                    scope.launch { handle(client) }
                }
            }
        } catch (error: Exception) {
            if (server?.isClosed != true) {
                Log.e(TAG, "Local MCP server stopped unexpectedly.", error)
                stopSelf()
            }
        }
    }

    private suspend fun handle(client: Socket) {
        client.use { peer ->
            peer.soTimeout = 10_000
            val input = peer.getInputStream().bufferedReader(Charsets.UTF_8)
            val requestLine = input.readLine() ?: return
            val headers = mutableMapOf<String, String>()
            while (true) {
                val line = input.readLine() ?: break
                if (line.isEmpty()) break
                val split = line.indexOf(':')
                if (split > 0) headers[line.substring(0, split).trim().lowercase()] = line.substring(split + 1).trim()
            }
            val length = headers["content-length"]?.toIntOrNull()?.coerceIn(0, MAX_BODY) ?: 0
            val body = CharArray(length)
            var read = 0
            while (read < length) {
                val count = input.read(body, read, length - read)
                if (count < 0) break
                read += count
            }
            val path = requestLine.split(' ').getOrNull(1)
            val (status, response) = when {
                path != "/mcp" -> 404 to "Not found"
                headers["authorization"] != "Bearer ${bridgeToken()}" -> 401 to "Unauthorized"
                requestLine.startsWith("OPTIONS") -> 204 to ""
                !requestLine.startsWith("POST") -> 405 to "Method not allowed"
                else -> {
                    val json = try {
                        JSONObject(String(body, 0, read))
                    } catch (_: JSONException) {
                        null
                    }
                    if (json == null) {
                        400 to "Invalid MCP request"
                    } else {
                        val handled = try {
                            requestHandler.handle(json)
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (error: Exception) {
                            Log.e(TAG, "Could not process MCP request.", error)
                            McpResponse(500, "Internal server error")
                        }
                        handled.status to handled.body
                    }
                }
            }
            val bytes = response.toByteArray(Charsets.UTF_8)
            val reason = when (status) {
                200 -> "OK"
                202 -> "Accepted"
                204 -> "No Content"
                400 -> "Bad Request"
                401 -> "Unauthorized"
                404 -> "Not Found"
                405 -> "Method Not Allowed"
                else -> "Internal Server Error"
            }
            val output = peer.getOutputStream()
            output.write("HTTP/1.1 $status $reason\r\nContent-Type: application/json\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n".toByteArray())
            output.write(bytes)
            output.flush()
        }
    }

    private fun bridgeToken(): String {
        val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
        prefs.getString(KEY_TOKEN, null)?.let { return it }
        val bytes = ByteArray(32).also { SecureRandom().nextBytes(it) }
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes).also { prefs.edit().putString(KEY_TOKEN, it).apply() }
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= 26) getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "Agent bridge", NotificationManager.IMPORTANCE_LOW)
        )
    }

    private fun notification(): Notification = NotificationCompat.Builder(this, CHANNEL)
        .setSmallIcon(R.drawable.ic_stat_daymark).setContentTitle("Daymark agent bridge is on")
        .setContentText("Authenticated MCP access is available on your local network.")
        .setOngoing(true).setCategory(NotificationCompat.CATEGORY_SERVICE).build()

    companion object {
        const val ACTION_STOP = "com.daymark.app.action.STOP_MCP_BRIDGE"
        const val PORT = 8765
        private const val MAX_BODY = 1_000_000
        private const val NOTIFICATION_ID = 8765
        private const val CHANNEL = "daymark_mcp_bridge"
        private const val PREFS = "daymark_agent_bridge"
        private const val KEY_TOKEN = "token"
        private const val KEY_ENABLED = "enabled"
        private const val TAG = "McpBridgeService"

        fun isEnabled(context: android.content.Context): Boolean =
            context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE).getBoolean(KEY_ENABLED, false)

        fun token(context: android.content.Context): String {
            val prefs = context.getSharedPreferences(PREFS, MODE_PRIVATE)
            prefs.getString(KEY_TOKEN, null)?.let { return it }
            val bytes = ByteArray(32).also { SecureRandom().nextBytes(it) }
            return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes).also { prefs.edit().putString(KEY_TOKEN, it).apply() }
        }

        fun localAddress(): String? = runCatching {
            NetworkInterface.getNetworkInterfaces().toList().flatMap { it.inetAddresses.toList() }
                .filterIsInstance<Inet4Address>().firstOrNull { !it.isLoopbackAddress && it.isSiteLocalAddress }?.hostAddress
        }.getOrNull()
    }
}
