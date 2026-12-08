package com.daymark.companion

import java.io.InputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Behaviour that matters most for small on-device models: prompt size, caching and retries. */
class LocalModelBehaviourTest {
    private lateinit var server: ServerSocket
    private lateinit var baseUrl: String
    private val requests = CopyOnWriteArrayList<JSONObject>()
    private val replies = ArrayDeque<JSONObject>()

    @Before
    fun setUp() {
        server = ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"))
        baseUrl = "http://127.0.0.1:${server.localPort}/v1"
        thread(isDaemon = true) {
            while (!server.isClosed) {
                val socket = runCatching { server.accept() }.getOrNull() ?: break
                socket.use { client ->
                    val input = client.getInputStream().buffered()
                    var contentLength = 0
                    while (true) {
                        val line = readLine(input)
                        if (line.isEmpty()) break
                        if (line.lowercase().startsWith("content-length:")) {
                            contentLength = line.substringAfter(':').trim().toInt()
                        }
                    }
                    val body = ByteArray(contentLength).also { buffer ->
                        var read = 0
                        while (read < contentLength) read += input.read(buffer, read, contentLength - read)
                    }.toString(Charsets.UTF_8)
                    if (body.isNotBlank()) requests += JSONObject(body)
                    val message = synchronized(replies) { replies.removeFirstOrNull() } ?: text("Done.")
                    val bytes = JSONObject()
                        .put("choices", JSONArray().put(JSONObject().put("message", message)))
                        .toString().toByteArray()
                    val crlf = "\r\n"
                    val out = client.getOutputStream()
                    out.write(
                        ("HTTP/1.1 200 OK" + crlf + "Content-Type: application/json" + crlf +
                            "Content-Length: ${bytes.size}" + crlf + "Connection: close" + crlf + crlf).toByteArray()
                    )
                    out.write(bytes)
                    out.flush()
                }
            }
        }
    }

    @After
    fun tearDown() = server.close()

    @Test
    fun compactModeSendsOnlyCoreToolsToLocalModels() {
        val bridge = RecordingBridge()
        CompanionLlmClient(config(compact = true)) { bridge }.send("Hi") {}
        val compactNames = toolNames(requests.last())
        assertTrue("add_task" in compactNames)
        assertFalse("add_goal" in compactNames)

        CompanionLlmClient(config(compact = false)) { bridge }.send("Hi") {}
        assertTrue("add_goal" in toolNames(requests.last()))

        // Hosted APIs always get the full set.
        CompanionLlmClient(config(compact = true).copy(mode = ModelMode.API, apiKey = "k")) { bridge }.send("Hi") {}
        assertTrue("add_goal" in toolNames(requests.last()))
    }

    @Test
    fun identicalFailedCallIsNotRunTwice() {
        val bridge = RecordingBridge(failing = true)
        synchronized(replies) {
            replies += toolCall("c1", "add_task", """{"title":"Lab report","project":"Course Project"}""")
            replies += toolCall("c2", "add_task", """{"title":"Lab report","project":"Course Project"}""")
            replies += text("Sorry, that project doesn't exist.")
        }
        val answer = CompanionLlmClient(config(compact = true)) { bridge }.send("Add lab report") {}

        assertEquals("Sorry, that project doesn't exist.", answer)
        assertEquals(1, bridge.calls.size)
        val messages = requests.last().getJSONArray("messages")
        val lastToolMessage = messages.getJSONObject(messages.length() - 1)
        assertTrue(lastToolMessage.getString("content").contains("REPEATED_FAILURE"))
    }

    @Test
    fun systemPromptStaysIdenticalBetweenCallsSoServersCanCache() {
        val client = CompanionLlmClient(config(compact = true)) { RecordingBridge() }
        client.send("First") {}
        Thread.sleep(5)
        client.send("Second") {}
        fun system(request: JSONObject) = request.getJSONArray("messages").getJSONObject(0).getString("content")
        assertEquals(system(requests[0]), system(requests[1]))
        // The precise time rides on the user message instead.
        val messages = requests[1].getJSONArray("messages")
        val user = messages.getJSONObject(messages.length() - 1).getString("content")
        assertTrue(user.endsWith("Second"))
        assertTrue(user.startsWith("[Context: local time "))
    }

    @Test
    fun loneClosingThinkTagIsStrippedFromReply() {
        synchronized(replies) { replies += text("</think>\n\nYou have nothing due this week.") }
        val answer = CompanionLlmClient(config(compact = true)) { RecordingBridge() }.send("What's due?") {}
        assertEquals("You have nothing due this week.", answer)
    }

    @Test
    fun appearanceSnapshotParsesAndResolvesSystemMode() {
        val roles = JSONObject().apply {
            listOf(
                "background", "surface", "surfaceVariant", "onSurface", "onSurfaceVariant",
                "outline", "primary", "onPrimary", "primaryContainer", "error"
            ).forEachIndexed { index, key -> put(key, index) }
        }
        val json = JSONObject()
            .put("ok", true).put("mode", "SYSTEM").put("headingFont", "NEWSREADER").put("bodyFont", "FIGTREE")
            .put("cardRadiusDp", 18).put("controlRadiusDp", 12)
            .put("light", roles).put("dark", roles)
            .toString()
        val appearance = DaymarkAppearance.parse(json)
        assertNotNull(appearance)
        assertEquals("NEWSREADER", appearance!!.headingFont)
        assertEquals(18, appearance.cardRadiusDp)
        assertTrue(appearance.isDark(systemDark = true))
        assertFalse(appearance.isDark(systemDark = false))
        assertTrue(appearance.copy(mode = "DARK").isDark(systemDark = false))

        assertNull(DaymarkAppearance.parse("""{"ok":false,"error":"UNAUTHORIZED"}"""))
        assertNull(DaymarkAppearance.parse("not json"))
        assertNull(DaymarkAppearance.parse(null))
    }

    private fun readLine(input: InputStream): String {
        val line = StringBuilder()
        while (true) {
            val next = input.read()
            if (next == -1 || next == '\n'.code) break
            if (next != '\r'.code) line.append(next.toChar())
        }
        return line.toString()
    }

    private fun config(compact: Boolean) = CompanionConfig(
        mode = ModelMode.LOCAL,
        baseUrl = baseUrl,
        modelName = "qwen3-1.7b",
        compactLocalTools = compact
    )

    private fun toolNames(request: JSONObject): Set<String> {
        val tools = request.getJSONArray("tools")
        return (0 until tools.length()).map { tools.getJSONObject(it).getJSONObject("function").getString("name") }.toSet()
    }

    private fun text(content: String) = JSONObject().put("role", "assistant").put("content", content)

    private fun toolCall(id: String, name: String, arguments: String) = JSONObject()
        .put("role", "assistant")
        .put("content", JSONObject.NULL)
        .put(
            "tool_calls",
            JSONArray().put(
                JSONObject().put("id", id).put("type", "function")
                    .put("function", JSONObject().put("name", name).put("arguments", arguments))
            )
        )

    private class RecordingBridge(private val failing: Boolean = false) : CompanionToolBridge {
        val calls = CopyOnWriteArrayList<String>()

        override fun listTools(): List<CompanionTool> = listOf("get_overview", "add_task", "add_goal").map { name ->
            CompanionTool(name, name, JSONObject().put("type", "object").put("properties", JSONObject()))
        }

        override fun callTool(name: String, arguments: JSONObject): String {
            calls += name
            return if (failing) {
                """{"ok":false,"error":"NOT_FOUND","message":"No project matched."}"""
            } else {
                """{"ok":true}"""
            }
        }
    }
}
