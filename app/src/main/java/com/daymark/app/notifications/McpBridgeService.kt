package com.daymark.app.notifications

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import com.daymark.app.DaymarkApplication
import com.daymark.app.R
import com.daymark.app.data.AiIntegrationConfig
import com.daymark.app.data.AiIntegrationConfigStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.util.concurrent.Semaphore

enum class McpServerState {
    STOPPED,
    RUNNING,
    BIND_ERROR
}

data class McpServerStatus(
    val state: McpServerState = McpServerState.STOPPED,
    val boundAddress: String? = null,
    val port: Int? = null,
    val errorMessage: String? = null
)

/** Opt-in, token-authenticated MCP Streamable HTTP endpoint. */
class McpBridgeService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val configurationMutex = Mutex()
    private val requestHandler by lazy {
        val registry = (application as DaymarkApplication).toolRegistry
        McpRequestHandler(registry::definitions, registry::execute)
    }
    private val connectionSlots = Semaphore(MAX_CONCURRENT_CONNECTIONS)
    @Volatile private var server: ServerSocket? = null
    private var serverJob: Job? = null
    private var boundConfiguration: BindingConfiguration? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
        if (AiIntegrationConfigStore.snapshot(this).mcpEnabled) {
            startForeground(NOTIFICATION_ID, notification())
        } else {
            stopSelf()
            return
        }
        scope.launch {
            AiIntegrationConfigStore.observe(this@McpBridgeService).collect { config ->
                applyConfiguration(config)
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                AiIntegrationConfigStore.update(this) { it.copy(mcpEnabled = false) }
                stopSelf(startId)
            }
            ACTION_RESTART -> scope.launch {
                applyConfiguration(AiIntegrationConfigStore.snapshot(this@McpBridgeService), forceRestart = true)
            }
        }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        server?.close()
        server = null
        serverJob?.cancel()
        mutableServerStatus.value = McpServerStatus()
        scope.cancel()
        super.onDestroy()
    }

    private suspend fun applyConfiguration(
        config: AiIntegrationConfig,
        forceRestart: Boolean = false
    ) = configurationMutex.withLock {
        if (!config.mcpEnabled) {
            server?.close()
            server = null
            serverJob?.cancelAndJoin()
            serverJob = null
            boundConfiguration = null
            mutableServerStatus.value = McpServerStatus()
            stopSelf()
            return@withLock
        }

        val nextBinding = BindingConfiguration(config.mcpAllowLan, config.mcpPort)
        if (!forceRestart && nextBinding == boundConfiguration && serverJob?.isActive == true) return@withLock

        server?.close()
        server = null
        serverJob?.cancelAndJoin()
        boundConfiguration = nextBinding
        serverJob = scope.launch { serve(nextBinding) }
    }

    private suspend fun serve(configuration: BindingConfiguration) {
        val host = if (configuration.allowLan) ANY_ADDRESS else LOOPBACK_ADDRESS
        val coroutineContext = currentCoroutineContext()
        try {
            val socket = ServerSocket().apply {
                reuseAddress = true
                bind(InetSocketAddress(InetAddress.getByName(host), configuration.port))
            }
            server = socket
            mutableServerStatus.value = McpServerStatus(
                state = McpServerState.RUNNING,
                boundAddress = socket.inetAddress.hostAddress,
                port = socket.localPort
            )
            while (coroutineContext.isActive && !socket.isClosed) {
                val client = socket.accept()
                if (!connectionSlots.tryAcquire()) {
                    // Too many concurrent clients: refuse fast instead of queueing unbounded work.
                    runCatching { client.close() }
                    continue
                }
                scope.launch {
                    try {
                        handle(client)
                    } finally {
                        connectionSlots.release()
                    }
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: SocketException) {
            if (server?.isClosed != true && coroutineContext.isActive) {
                publishBindError(host, configuration.port, error)
            }
        } catch (error: IOException) {
            if (coroutineContext.isActive) publishBindError(host, configuration.port, error)
        } finally {
            server?.close()
            server = null
        }
    }

    private fun publishBindError(host: String, port: Int, error: Exception) {
        Log.e(TAG, "MCP server could not bind to $host:$port.", error)
        mutableServerStatus.value = McpServerStatus(
            state = McpServerState.BIND_ERROR,
            boundAddress = host,
            port = port,
            errorMessage = error.message ?: "Could not bind the MCP server."
        )
    }

    private suspend fun handle(client: Socket) {
        try {
            client.use { peer ->
                peer.soTimeout = 10_000
                val input = peer.getInputStream().buffered()
                val requestLine = readHttpLine(input) ?: return
                var headerBytes = requestLine.length
                val headers = mutableMapOf<String, String>()
                while (true) {
                    val line = readHttpLine(input) ?: break
                    headerBytes += line.length
                    if (headerBytes > MAX_HEADER_BYTES) throw IOException("HTTP headers exceeded the size limit.")
                    if (line.isEmpty()) break
                    val split = line.indexOf(':')
                    if (split > 0) {
                        headers[line.substring(0, split).trim().lowercase()] = line.substring(split + 1).trim()
                    }
                }
                val lengthHeader = headers["content-length"]
                val parsedLength = lengthHeader?.toIntOrNull()
                val invalidLength = lengthHeader != null && (parsedLength == null || parsedLength < 0)
                val tooLarge = parsedLength != null && parsedLength > MAX_BODY
                val length = if (invalidLength || tooLarge) 0 else parsedLength ?: 0
                val body = ByteArray(length)
                var read = 0
                while (read < length) {
                    val count = input.read(body, read, length - read)
                    if (count < 0) break
                    read += count
                }
                val method = requestLine.substringBefore(' ').uppercase()
                val path = requestLine.split(' ').getOrNull(1)?.substringBefore('?')
                val authorization = headers["authorization"]?.takeIf {
                    it.startsWith("Bearer ", ignoreCase = true)
                }?.substringAfter(' ')
                val origin = headers["origin"]
                val response: McpResponse = when {
                    path != "/mcp" -> httpError(404, "Not found.")
                    // Browsers must not reach this server from web pages (DNS-rebinding defence).
                    origin != null && !isAllowedOrigin(origin) -> httpError(403, "Origin not allowed.")
                    method == "OPTIONS" -> McpResponse(204, "", mapOf("Allow" to "POST, OPTIONS"))
                    !AiIntegrationConfigStore.tokenMatches(this, authorization.orEmpty()) ->
                        httpError(401, "Missing or invalid bearer token.", mapOf("WWW-Authenticate" to "Bearer"))
                    method != "POST" -> httpError(405, "Use POST.", mapOf("Allow" to "POST, OPTIONS"))
                    invalidLength -> httpError(400, "Invalid Content-Length.")
                    tooLarge -> httpError(413, "Request body is too large.")
                    read != length -> httpError(400, "Incomplete request body.")
                    else -> try {
                        requestHandler.handle(String(body, Charsets.UTF_8))
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        Log.e(TAG, "Could not process MCP request.", error)
                        McpRequestHandler.error(null, INTERNAL_ERROR, "Internal server error.", 500)
                    }
                }
                val bytes = response.body.toByteArray(Charsets.UTF_8)
                val reason = REASONS[response.status] ?: "Internal Server Error"
                val extraHeaders = response.headers.entries.joinToString("") { (name, value) -> "$name: $value$CRLF" }
                val contentType = if (bytes.isEmpty()) "" else "Content-Type: application/json$CRLF"
                val output = peer.getOutputStream()
                output.write(
                    ("HTTP/1.1 ${response.status} $reason$CRLF$contentType$extraHeaders" +
                        "Content-Length: ${bytes.size}${CRLF}Connection: close$CRLF$CRLF").toByteArray()
                )
                output.write(bytes)
                output.flush()
            }
        } catch (error: IOException) {
            Log.w(TAG, "Closed an incomplete MCP HTTP connection.", error)
        }
    }

    private fun httpError(status: Int, message: String, headers: Map<String, String> = emptyMap()): McpResponse =
        McpRequestHandler.error(null, if (status == 401) UNAUTHORIZED_ERROR else INVALID_REQUEST_ERROR, message, status)
            .copy(headers = headers)

    private fun isAllowedOrigin(origin: String): Boolean {
        val host = runCatching { java.net.URI(origin).host }.getOrNull()?.lowercase()?.removeSurrounding("[", "]")
            ?: return false
        return host == "localhost" || host == "127.0.0.1" || host == "::1"
    }

    private fun readHttpLine(input: InputStream): String? {
        val bytes = ByteArrayOutputStream()
        while (bytes.size() < MAX_HEADER_LINE_BYTES) {
            val next = input.read()
            if (next < 0) return if (bytes.size() == 0) null else String(bytes.toByteArray(), Charsets.UTF_8)
            if (next == NEW_LINE_BYTE) {
                val line = bytes.toByteArray()
                val length = if (line.lastOrNull() == CARRIAGE_RETURN_BYTE.toByte()) line.size - 1 else line.size
                return String(line, 0, length, Charsets.UTF_8)
            }
            bytes.write(next)
        }
        throw IOException("HTTP header line exceeded the size limit.")
    }

    private fun createChannel() {
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "Agent bridge", NotificationManager.IMPORTANCE_LOW)
        )
    }

    private fun notification(): Notification = NotificationCompat.Builder(this, CHANNEL)
        .setSmallIcon(R.drawable.ic_stat_daymark)
        .setContentTitle("Daymark MCP bridge is on")
        .setContentText("Authenticated MCP access is available while enabled.")
        .setOngoing(true)
        .setCategory(NotificationCompat.CATEGORY_SERVICE)
        .build()

    private data class BindingConfiguration(val allowLan: Boolean, val port: Int)

    companion object {
        const val ACTION_STOP = "com.daymark.app.action.STOP_MCP_BRIDGE"
        const val ACTION_RESTART = "com.daymark.app.action.RESTART_MCP_BRIDGE"
        private const val ANY_ADDRESS = "0.0.0.0"
        private const val LOOPBACK_ADDRESS = "127.0.0.1"
        private const val MAX_BODY = 1_000_000
        private const val MAX_CONCURRENT_CONNECTIONS = 8
        private const val CRLF = "\r\n"
        private const val INTERNAL_ERROR = -32603
        private const val INVALID_REQUEST_ERROR = -32600
        private const val UNAUTHORIZED_ERROR = -32001
        private val REASONS = mapOf(
            200 to "OK", 202 to "Accepted", 204 to "No Content", 400 to "Bad Request",
            401 to "Unauthorized", 403 to "Forbidden", 404 to "Not Found",
            405 to "Method Not Allowed", 413 to "Payload Too Large"
        )
        private const val MAX_HEADER_BYTES = 16_384
        private const val MAX_HEADER_LINE_BYTES = 8_192
        private const val NEW_LINE_BYTE = 10
        private const val CARRIAGE_RETURN_BYTE = 13
        private const val NOTIFICATION_ID = 8765
        private const val CHANNEL = "daymark_mcp_bridge"
        private const val TAG = "McpBridgeService"

        private val mutableServerStatus = kotlinx.coroutines.flow.MutableStateFlow(McpServerStatus())
        val serverStatus: StateFlow<McpServerStatus> = mutableServerStatus.asStateFlow()

        fun localAddress(): String? = runCatching {
            NetworkInterface.getNetworkInterfaces().toList()
                .flatMap { it.inetAddresses.toList() }
                .filterIsInstance<Inet4Address>()
                .firstOrNull { !it.isLoopbackAddress && it.isSiteLocalAddress }
                ?.hostAddress
        }.getOrNull()
    }
}
