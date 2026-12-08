package com.daymark.companion

import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

class CompanionLlmClientTest {
    private lateinit var server: LocalTestHttpServer
    private lateinit var baseUrl: String

    @Before
    fun setUp() {
        server = LocalTestHttpServer()
        server.start()
        baseUrl = "http://127.0.0.1:${server.port}/v1"
    }

    @After
    fun tearDown() {
        server.stop()
    }

    @Test
    fun testModelReportsAvailabilityAndTruncatesLongModelCatalog() {
        server.handle("/v1/models") { _ ->
            val models = (1..10).map { index ->
                JSONObject().put("id", if (index == 2) "models/model-2" else "model-$index")
            }
            HttpReply(200, JSONObject().put("data", JSONArray(models)).toString())
        }

        val foundClient = CompanionLlmClient(
            CompanionConfig(mode = ModelMode.LOCAL, baseUrl = baseUrl, modelName = "model-2")
        ) { FakeBridge() }
        assertEquals("Connected. Model 'model-2' is available.", foundClient.testModel())

        val missingClient = CompanionLlmClient(
            CompanionConfig(mode = ModelMode.LOCAL, baseUrl = baseUrl, modelName = "missing")
        ) { FakeBridge() }
        val status = missingClient.testModel()
        assertTrue(status.contains("was not listed"))
        assertTrue(status.contains("(+2 more)"))
    }

    @Test
    fun testModelParsesDetailAndArrayErrors() {
        server.handle("/v1/models") { _ ->
            HttpReply(401, JSONObject().put("detail", "Invalid API key").toString())
        }

        val client = CompanionLlmClient(
            CompanionConfig(mode = ModelMode.API, baseUrl = baseUrl, modelName = "gpt-test", apiKey = "sk-test")
        ) { FakeBridge() }
        try {
            client.testModel()
            fail("Expected IOException")
        } catch (error: Exception) {
            assertEquals("Invalid API key", error.message)
        }

        server.handle("/v1/models") { _ ->
            HttpReply(
                503,
                JSONArray().put(
                    JSONObject().put("error", JSONObject().put("message", "Model overloaded"))
                ).toString()
            )
        }
        try {
            client.testModel()
            fail("Expected IOException")
        } catch (error: Exception) {
            assertEquals("Model overloaded", error.message)
        }
    }

    @Test
    fun sendHandlesContentPartsAndStripsThinkBlocks() {
        val capturedAuth = AtomicReference<String?>()
        server.handle("/v1/chat/completions") { req ->
            capturedAuth.set(req.headers["authorization"])
            val parts = JSONArray()
                .put(JSONObject().put("type", "text").put("text", "<think>hidden reasoning</think>\n"))
                .put(JSONObject().put("type", "output_text").put("text", "You have 2 tasks today."))
            val response = JSONObject().put(
                "choices",
                JSONArray().put(
                    JSONObject().put(
                        "message",
                        JSONObject().put("role", "assistant").put("content", parts)
                    )
                )
            )
            HttpReply(200, response.toString())
        }

        val client = CompanionLlmClient(
            CompanionConfig(mode = ModelMode.LOCAL, baseUrl = baseUrl, modelName = "qwen3")
        ) { FakeBridge() }
        val answer = client.send("What is on my plate?") {}
        assertEquals("You have 2 tasks today.", answer)
        assertNull(capturedAuth.get())
    }

    @Test
    fun sendNormalizesBlankAndNullToolArgumentsAndSendsBearerAuthInApiMode() {
        val round = AtomicInteger(0)
        val capturedAuth = AtomicReference<String?>()
        val round2Request = AtomicReference<JSONObject>()
        val bridge = FakeBridge()
        server.handle("/v1/chat/completions") { req ->
            capturedAuth.set(req.headers["authorization"])
            val currentRound = round.incrementAndGet()
            val message = if (currentRound == 1) {
                JSONObject()
                    .put("role", "assistant")
                    .put("content", JSONObject.NULL)
                    .put(
                        "tool_calls",
                        JSONArray()
                            .put(
                                JSONObject()
                                    .put("id", "call_1")
                                    .put("type", "function")
                                    .put(
                                        "extra_content",
                                        JSONObject().put("google", JSONObject().put("thought_signature", "sig_123"))
                                    )
                                    .put(
                                        "function",
                                        JSONObject()
                                            .put("name", "list_tasks")
                                            .put("arguments", "")
                                    )
                            )
                            .put(
                                JSONObject()
                                    .put("id", "call_2")
                                    .put("type", "function")
                                    .put(
                                        "function",
                                        JSONObject()
                                            .put("name", "complete_task")
                                            .put("arguments", """{"taskId": null, "titleQuery": "Buy milk"}""")
                                    )
                            )
                    )
            } else {
                round2Request.set(JSONObject(req.body))
                JSONObject()
                    .put("role", "assistant")
                    .put("content", "Listed tasks and completed Buy milk.")
            }
            HttpReply(
                200,
                JSONObject().put("choices", JSONArray().put(JSONObject().put("message", message))).toString()
            )
        }

        val executions = mutableListOf<CompanionToolExecution>()
        val client = CompanionLlmClient(
            CompanionConfig(mode = ModelMode.API, baseUrl = baseUrl, modelName = "gpt-test", apiKey = "secret-key")
        ) { bridge }
        val answer = client.send("Check and complete Buy milk") { executions += it }

        assertEquals("Bearer secret-key", capturedAuth.get())
        assertEquals("Listed tasks and completed Buy milk.", answer)
        assertEquals(2, executions.size)
        assertEquals(listOf("list_tasks", "complete_task"), bridge.calls.map { it.first })
        assertEquals("{}", bridge.calls[0].second.toString())
        assertFalse(bridge.calls[1].second.has("taskId"))
        assertEquals("Buy milk", bridge.calls[1].second.getString("titleQuery"))
        val echoedToolCall = round2Request.get()
            .getJSONArray("messages")
            .getJSONObject(2)
            .getJSONArray("tool_calls")
            .getJSONObject(0)
        assertEquals(
            "sig_123",
            echoedToolCall.getJSONObject("extra_content").getJSONObject("google").getString("thought_signature")
        )
    }

    @Test
    fun sendParsesMarkdownFencedFallbackToolCallAndRollsBackFailedTurns() {
        val attempt = AtomicInteger(0)
        val observedMessages = CopyOnWriteArrayList<JSONArray>()
        val bridge = FakeBridge()
        server.handle("/v1/chat/completions") { req ->
            observedMessages += JSONObject(req.body).getJSONArray("messages")
            when (attempt.incrementAndGet()) {
                1 -> HttpReply(
                    500,
                    JSONObject().put("error", JSONObject().put("message", "Server busy")).toString()
                )
                2 -> HttpReply(
                    200,
                    JSONObject().put(
                        "choices",
                        JSONArray().put(
                            JSONObject().put(
                                "message",
                                JSONObject().put("role", "assistant").put(
                                    "content",
                                    """<tool_call>
```json
{"name": "list_tasks", "arguments": {}}
```
</tool_call>"""
                                )
                            )
                        )
                    ).toString()
                )
                else -> HttpReply(
                    200,
                    JSONObject().put(
                        "choices",
                        JSONArray().put(
                            JSONObject().put(
                                "message",
                                JSONObject().put("role", "assistant").put("content", "Done.")
                            )
                        )
                    ).toString()
                )
            }
        }

        val client = CompanionLlmClient(
            CompanionConfig(mode = ModelMode.LOCAL, baseUrl = baseUrl, modelName = "qwen3")
        ) { bridge }

        try {
            client.send("First failed prompt") {}
            fail("Expected IOException")
        } catch (error: Exception) {
            assertEquals("Server busy", error.message)
        }

        val answer = client.send("Second prompt") {}
        assertEquals("Done.", answer)
        val secondAttemptMessages = observedMessages[1]
        assertEquals(2, secondAttemptMessages.length())
        assertEquals("system", secondAttemptMessages.getJSONObject(0).getString("role"))
        assertTrue(secondAttemptMessages.getJSONObject(1).getString("content").endsWith("Second prompt"))
    }

    @Test
    fun cancelAbortsInFlightRequestAndLeavesHistoryClean() {
        val requestArrived = CountDownLatch(1)
        val allowServerFinish = CountDownLatch(1)
        val callCount = AtomicInteger(0)
        server.handle("/v1/chat/completions") { _ ->
            val n = callCount.incrementAndGet()
            if (n == 1) {
                requestArrived.countDown()
                allowServerFinish.await(3, TimeUnit.SECONDS)
                HttpReply(
                    200,
                    JSONObject().put(
                        "choices",
                        JSONArray().put(
                            JSONObject().put(
                                "message",
                                JSONObject().put("role", "assistant").put("content", "Late")
                            )
                        )
                    ).toString()
                )
            } else {
                HttpReply(
                    200,
                    JSONObject().put(
                        "choices",
                        JSONArray().put(
                            JSONObject().put(
                                "message",
                                JSONObject().put("role", "assistant").put("content", "Fresh reply")
                            )
                        )
                    ).toString()
                )
            }
        }

        val client = CompanionLlmClient(
            CompanionConfig(mode = ModelMode.LOCAL, baseUrl = baseUrl, modelName = "qwen3")
        ) { FakeBridge() }

        val thrown = AtomicReference<Throwable?>()
        val finished = CountDownLatch(1)
        val thread = Thread {
            try {
                client.send("Slow prompt") {}
            } catch (error: Throwable) {
                thrown.set(error)
            } finally {
                finished.countDown()
            }
        }
        thread.start()
        assertTrue(requestArrived.await(2, TimeUnit.SECONDS))
        client.cancel()
        assertTrue(finished.await(2, TimeUnit.SECONDS))
        allowServerFinish.countDown()

        assertTrue(thrown.get() is CompanionCancelledException)
        assertEquals("Fresh reply", client.send("New prompt") {})
    }

    private data class HttpRequest(
        val path: String,
        val headers: Map<String, String>,
        val body: String
    )

    private data class HttpReply(val status: Int, val body: String)

    private class LocalTestHttpServer {
        private val socket = ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"))
        private val handlers = mutableMapOf<String, (HttpRequest) -> HttpReply>()
        private val executor = Executors.newCachedThreadPool()
        @Volatile
        private var running = false

        val port: Int get() = socket.localPort

        fun handle(path: String, handler: (HttpRequest) -> HttpReply) {
            handlers[path] = handler
        }

        fun start() {
            running = true
            executor.execute {
                while (running) {
                    val client = try {
                        socket.accept()
                    } catch (_: Exception) {
                        break
                    }
                    executor.execute { serveClient(client) }
                }
            }
        }

        fun stop() {
            running = false
            runCatching { socket.close() }
            executor.shutdownNow()
        }

        private fun serveClient(client: Socket) {
            client.use { conn ->
                val input = BufferedInputStream(conn.getInputStream())
                val requestLine = readLine(input) ?: return
                val parts = requestLine.split(" ")
                if (parts.size < 2) return
                val path = parts[1].substringBefore("?")
                val headers = mutableMapOf<String, String>()
                while (true) {
                    val line = readLine(input) ?: break
                    if (line.isEmpty()) break
                    val colon = line.indexOf(':')
                    if (colon > 0) {
                        headers[line.substring(0, colon).trim().lowercase()] =
                            line.substring(colon + 1).trim()
                    }
                }
                val contentLength = headers["content-length"]?.toIntOrNull() ?: 0
                val bodyBytes = ByteArray(contentLength)
                var read = 0
                while (read < contentLength) {
                    val count = input.read(bodyBytes, read, contentLength - read)
                    if (count < 0) break
                    read += count
                }
                val body = bodyBytes.decodeToString()
                val reply = handlers[path]?.invoke(HttpRequest(path, headers, body))
                    ?: HttpReply(404, """{"error":{"message":"Not found"}}""")
                val responseBytes = reply.body.toByteArray(Charsets.UTF_8)
                val header = buildString {
                    append("HTTP/1.1 ${reply.status} OK\r\n")
                    append("Content-Type: application/json\r\n")
                    append("Content-Length: ${responseBytes.size}\r\n")
                    append("Connection: close\r\n\r\n")
                }.toByteArray(Charsets.US_ASCII)
                val out = conn.getOutputStream()
                out.write(header)
                out.write(responseBytes)
                out.flush()
            }
        }

        private fun readLine(input: BufferedInputStream): String? {
            val out = ByteArrayOutputStream()
            while (true) {
                val b = input.read()
                if (b == -1) return if (out.size() == 0) null else out.toString(Charsets.US_ASCII.name())
                if (b == '\n'.code) break
                if (b != '\r'.code) out.write(b)
            }
            return out.toString(Charsets.US_ASCII.name())
        }
    }

    @Test
    fun userOnlyToolsAreHiddenFromModelAndRefusedIfCalled() {
        val round = AtomicInteger(0)
        val firstRequest = AtomicReference<JSONObject>()
        val secondRequest = AtomicReference<JSONObject>()
        val bridge = FakeBridge(includeUserOnly = true)
        server.handle("/v1/chat/completions") { req ->
            val message = if (round.incrementAndGet() == 1) {
                firstRequest.set(JSONObject(req.body))
                JSONObject()
                    .put("role", "assistant")
                    .put("content", JSONObject.NULL)
                    .put(
                        "tool_calls",
                        JSONArray().put(
                            JSONObject()
                                .put("id", "call_1")
                                .put("type", "function")
                                .put(
                                    "function",
                                    JSONObject().put("name", "confirm_action").put("arguments", """{"confirmationId":"abc"}""")
                                )
                        )
                    )
            } else {
                secondRequest.set(JSONObject(req.body))
                JSONObject().put("role", "assistant").put("content", "Please tap Confirm.")
            }
            HttpReply(200, JSONObject().put("choices", JSONArray().put(JSONObject().put("message", message))).toString())
        }

        val client = CompanionLlmClient(
            CompanionConfig(mode = ModelMode.LOCAL, baseUrl = baseUrl, modelName = "qwen3")
        ) { bridge }
        val executions = mutableListOf<CompanionToolExecution>()
        val answer = client.send("Yes, delete it") { executions += it }

        val offeredTools = firstRequest.get().getJSONArray("tools")
        val offeredNames = (0 until offeredTools.length()).map {
            offeredTools.getJSONObject(it).getJSONObject("function").getString("name")
        }
        assertFalse("confirm_action" in offeredNames)
        assertTrue("list_tasks" in offeredNames)
        assertTrue(bridge.calls.none { it.first == "confirm_action" })
        assertEquals("Please tap Confirm.", answer)
        assertEquals(1, executions.size)
        assertFalse(ToolDebugSummary.isSuccessResult(executions[0].result))
        assertTrue(executions[0].result.contains("USER_ONLY"))

        // The overlay's own Confirm button goes straight to the bridge.
        client.resolveConfirmation("abc", approve = true)
        assertEquals("confirm_action" to "abc", bridge.calls.last().let { it.first to it.second.getString("confirmationId") })
    }

    @Test
    fun recordUserActionKeepsRolesAlternating() {
        val captured = AtomicReference<JSONObject>()
        server.handle("/v1/chat/completions") { req ->
            captured.set(JSONObject(req.body))
            HttpReply(
                200,
                JSONObject().put(
                    "choices",
                    JSONArray().put(JSONObject().put("message", JSONObject().put("role", "assistant").put("content", "OK")))
                ).toString()
            )
        }
        val client = CompanionLlmClient(
            CompanionConfig(mode = ModelMode.LOCAL, baseUrl = baseUrl, modelName = "qwen3")
        ) { FakeBridge() }
        client.recordUserAction("I confirmed: Delete note 'Groceries' (done)")
        client.send("Thanks") {}

        val messages = captured.get().getJSONArray("messages")
        val roles = (0 until messages.length()).map { messages.getJSONObject(it).getString("role") }
        assertEquals(listOf("system", "user", "assistant", "user"), roles)
        assertTrue(messages.getJSONObject(1).getString("content").contains("Groceries"))
    }

    @Test
    fun pendingConfirmationParsesOnlyConfirmationResults() {
        val pending = PendingConfirmation.from(
            """{"ok":false,"error":"CONFIRMATION_REQUIRED","confirmationId":"c1","summary":"Delete task 'Pay rent'"}"""
        )
        assertEquals(PendingConfirmation("c1", "Delete task 'Pay rent'"), pending)
        assertNull(PendingConfirmation.from("""{"ok":false,"error":"NOT_FOUND"}"""))
        assertNull(PendingConfirmation.from("""{"ok":false,"error":"CONFIRMATION_REQUIRED"}"""))
        assertNull(PendingConfirmation.from("not json"))
    }

    private class FakeBridge(private val includeUserOnly: Boolean = false) : CompanionToolBridge {
        val calls = mutableListOf<Pair<String, JSONObject>>()

        override fun listTools(): List<CompanionTool> = baseTools() + if (includeUserOnly) {
            listOf(
                CompanionTool(
                    "confirm_action",
                    "Confirm a pending action",
                    JSONObject().put("type", "object").put("properties", JSONObject()),
                    userOnly = true
                )
            )
        } else {
            emptyList()
        }

        private fun baseTools(): List<CompanionTool> = listOf(
            CompanionTool("list_tasks", "List tasks", JSONObject().put("type", "object").put("properties", JSONObject())),
            CompanionTool(
                "complete_task",
                "Complete task",
                JSONObject()
                    .put("type", "object")
                    .put(
                        "properties",
                        JSONObject()
                            .put("taskId", JSONObject().put("type", "string"))
                            .put("titleQuery", JSONObject().put("type", "string"))
                    )
            )
        )

        override fun callTool(name: String, arguments: JSONObject): String {
            calls += name to arguments
            return JSONObject().put("ok", true).put("tool", name).toString()
        }
    }
}
