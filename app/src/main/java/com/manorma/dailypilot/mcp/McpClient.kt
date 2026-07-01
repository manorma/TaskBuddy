package com.manorma.dailypilot.mcp

import com.manorma.dailypilot.data.settings.McpServerConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.atomic.AtomicLong

/**
 * A single connection to one remote MCP server, speaking JSON-RPC 2.0 over the MCP
 * "Streamable HTTP" transport (https://modelcontextprotocol.io): every call is a plain
 * HTTP POST to the server's endpoint; the server may answer either with a single JSON
 * object or with a `text/event-stream` response carrying one or more JSON-RPC messages.
 *
 * This client implements the request/response subset of the transport that a task
 * assistant needs (`initialize`, `tools/list`, `tools/call`). It does not open a
 * standalone server-initiated notification stream — a reasonable scope cut for a
 * mobile client that only ever calls tools synchronously in response to a user's
 * voice command or photo capture.
 */
class McpClient(
    private val config: McpServerConfig,
    private val bearerToken: String?,
    private val httpClient: OkHttpClient,
    private val json: Json,
) {
    private val requestId = AtomicLong(1)
    private var sessionId: String? = null

    suspend fun initialize(): Unit = withContext(Dispatchers.IO) {
        val params = buildJsonObject {
            put("protocolVersion", PROTOCOL_VERSION)
            put("capabilities", buildJsonObject { })
            put("clientInfo", buildJsonObject {
                put("name", "DailyPilot")
                put("version", "1.0.0")
            })
        }
        sendRequest("initialize", params)
        // Per spec: after a successful initialize, the client must send this notification
        // before issuing any other request.
        sendNotification("notifications/initialized", null)
    }

    suspend fun listTools(): List<McpTool> = withContext(Dispatchers.IO) {
        val result = sendRequest("tools/list", buildJsonObject { })
        val toolsJson = result["tools"]?.jsonArray.orEmpty()
        toolsJson.map { it.jsonObject }.map { tool ->
            McpTool(
                name = tool["name"]?.jsonPrimitive?.content.orEmpty(),
                description = tool["description"]?.jsonPrimitive?.content.orEmpty(),
                inputSchema = (tool["inputSchema"] as? JsonObject) ?: buildJsonObject { put("type", "object") },
            )
        }
    }

    suspend fun callTool(name: String, arguments: JsonObject): McpToolCallResult = withContext(Dispatchers.IO) {
        val params = buildJsonObject {
            put("name", name)
            put("arguments", arguments)
        }
        val result = sendRequest("tools/call", params)
        val contentBlocks = result["content"]?.jsonArray.orEmpty()
        val text = contentBlocks.joinToString("\n") { block ->
            block.jsonObject["text"]?.jsonPrimitive?.content ?: block.toString()
        }
        val isError = result["isError"]?.jsonPrimitive?.content?.toBooleanStrictOrNull() ?: false
        McpToolCallResult(textContent = text, isError = isError)
    }

    private fun sendRequest(method: String, params: JsonObject?): JsonObject {
        val id = requestId.getAndIncrement()
        val body = buildJsonObject {
            put("jsonrpc", "2.0")
            put("id", id)
            put("method", method)
            if (params != null) put("params", params)
        }
        val response = executeCall(body)
        val error = response["error"]?.jsonObject
        if (error != null) {
            val message = error["message"]?.jsonPrimitive?.content ?: "Unknown MCP error"
            throw McpException(message, config.name)
        }
        return (response["result"] as? JsonObject) ?: buildJsonObject { }
    }

    private fun sendNotification(method: String, params: JsonObject?) {
        val body = buildJsonObject {
            put("jsonrpc", "2.0")
            put("method", method)
            if (params != null) put("params", params)
        }
        val request = buildHttpRequest(body)
        httpClient.newCall(request).execute().close()
    }

    /** POSTs one JSON-RPC message and returns the JSON-RPC response object matching its id. */
    private fun executeCall(requestBody: JsonObject): JsonObject {
        val id = requestBody["id"]?.jsonPrimitive?.content
        val httpRequest = buildHttpRequest(requestBody)

        httpClient.newCall(httpRequest).execute().use { response ->
            if (!response.isSuccessful) {
                throw McpException("HTTP ${response.code} from MCP server ${config.name}", config.name)
            }
            response.header("Mcp-Session-Id")?.let { sessionId = it }

            val contentType = response.header("Content-Type").orEmpty()
            val rawBody = response.body?.string().orEmpty()

            return if (contentType.contains("text/event-stream")) {
                parseSseForResponse(rawBody, id)
                    ?: throw McpException("MCP server ${config.name} closed the stream without a response", config.name)
            } else {
                json.parseToJsonElement(rawBody.ifBlank { "{}" }).jsonObject
            }
        }
    }

    /** Parses an SSE body (`event: message\ndata: {...}\n\n` blocks) for the message matching [id]. */
    private fun parseSseForResponse(body: String, id: String?): JsonObject? {
        val events = body.split("\n\n")
        for (event in events) {
            val dataLines = event.lines().filter { it.startsWith("data:") }
            if (dataLines.isEmpty()) continue
            val data = dataLines.joinToString("\n") { it.removePrefix("data:").trim() }
            val parsed = runCatching { json.parseToJsonElement(data).jsonObject }.getOrNull() ?: continue
            val parsedId = parsed["id"]?.jsonPrimitive?.content
            if (id == null || parsedId == id) return parsed
        }
        return null
    }

    private fun buildHttpRequest(body: JsonObject): Request {
        val builder = Request.Builder()
            .url(config.baseUrl)
            .addHeader("Content-Type", "application/json")
            .addHeader("Accept", "application/json, text/event-stream")
            .post(json.encodeToString(JsonObject.serializer(), body).toRequestBody(JSON_MEDIA_TYPE))

        bearerToken?.takeIf { it.isNotBlank() }?.let { builder.addHeader("Authorization", "Bearer $it") }
        sessionId?.let { builder.addHeader("Mcp-Session-Id", it) }
        return builder.build()
    }

    private companion object {
        const val PROTOCOL_VERSION = "2025-03-26"
        val JSON_MEDIA_TYPE = "application/json".toMediaType()
    }
}
