package com.daymark.app.notifications

import com.daymark.app.ai.tools.DaymarkToolDefinition
import com.daymark.app.ai.tools.ToolParameter
import com.daymark.app.ai.tools.ToolResult
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class McpRequestHandlerTest {
    private val echo = DaymarkToolDefinition(
        name = "echo",
        description = "Echo text.",
        parameters = listOf(ToolParameter("text", "string", "Text.", required = true))
    ) { ToolResult.success() }

    private var lastCall: Pair<String, JsonObject>? = null
    private val handler = McpRequestHandler(
        definitions = { listOf(echo) },
        execute = { name, args ->
            lastCall = name to args
            ToolResult.success(mapOf("echo" to (args["text"] ?: JsonPrimitive(""))))
        }
    )

    private suspend fun call(body: String): Pair<Int, JSONObject?> {
        val response = handler.handle(body)
        return response.status to response.body.takeIf(String::isNotEmpty)?.let(::JSONObject)
    }

    @Test
    fun initializeEchoesSupportedVersionAndFallsBackOtherwise() = runTest {
        val (_, known) = call("""{"jsonrpc":"2.0","id":1,"method":"initialize","params":{"protocolVersion":"2025-03-26"}}""")
        assertEquals("2025-03-26", known!!.getJSONObject("result").getString("protocolVersion"))
        val (_, unknown) = call("""{"jsonrpc":"2.0","id":2,"method":"initialize","params":{"protocolVersion":"1999-01-01"}}""")
        assertEquals(McpRequestHandler.SUPPORTED_VERSIONS.first(), unknown!!.getJSONObject("result").getString("protocolVersion"))
    }

    @Test
    fun notificationsGet202WithoutBody() = runTest {
        val (status, body) = call("""{"jsonrpc":"2.0","method":"notifications/initialized"}""")
        assertEquals(202, status)
        assertEquals(null, body)
    }

    @Test
    fun batchesAndBadJsonGetJsonRpcErrors() = runTest {
        val (batchStatus, batch) = call("""[{"jsonrpc":"2.0","id":1,"method":"ping"}]""")
        assertEquals(400, batchStatus)
        assertEquals(McpRequestHandler.INVALID_REQUEST, batch!!.getJSONObject("error").getInt("code"))
        val (parseStatus, parse) = call("{not json")
        assertEquals(400, parseStatus)
        assertEquals(McpRequestHandler.PARSE_ERROR, parse!!.getJSONObject("error").getInt("code"))
    }

    @Test
    fun unknownMethodAndToolAreErrors() = runTest {
        val (_, method) = call("""{"jsonrpc":"2.0","id":3,"method":"resources/list"}""")
        assertEquals(McpRequestHandler.METHOD_NOT_FOUND, method!!.getJSONObject("error").getInt("code"))
        val (_, tool) = call("""{"jsonrpc":"2.0","id":4,"method":"tools/call","params":{"name":"nope"}}""")
        assertEquals(McpRequestHandler.INVALID_PARAMS, tool!!.getJSONObject("error").getInt("code"))
    }

    @Test
    fun toolsListAndCallRoundTrip() = runTest {
        val (_, list) = call("""{"jsonrpc":"2.0","id":5,"method":"tools/list"}""")
        val tool = list!!.getJSONObject("result").getJSONArray("tools").getJSONObject(0)
        assertEquals("echo", tool.getString("name"))
        assertEquals("text", tool.getJSONObject("inputSchema").getJSONArray("required").getString(0))

        val (status, result) = call("""{"jsonrpc":"2.0","id":"x","method":"tools/call","params":{"name":"echo","arguments":{"text":"hi"}}}""")
        assertEquals(200, status)
        assertEquals("x", result!!.getString("id"))
        val payload = result.getJSONObject("result")
        assertFalse(payload.getBoolean("isError"))
        assertEquals("hi", payload.getJSONObject("structuredContent").getString("echo"))
        assertTrue(lastCall!!.first == "echo")
    }
}
