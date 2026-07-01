package com.manorma.dailypilot.llm

import com.manorma.dailypilot.data.settings.SecureKeyStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.sse.EventSource
import okhttp3.sse.EventSourceListener
import okhttp3.sse.EventSources
import javax.inject.Inject
import javax.inject.Singleton

class ClaudeApiException(message: String, val statusCode: Int? = null) : Exception(message)

sealed interface ClaudeStreamEvent {
    data class TextDelta(val text: String) : ClaudeStreamEvent
    data class MessageComplete(val response: ClaudeResponse) : ClaudeStreamEvent
    data class StreamError(val message: String) : ClaudeStreamEvent
}

/**
 * Client for the Anthropic Claude Messages API. This is DailyPilot's reasoning engine:
 * every voice command and every vision capture eventually turns into one or more calls
 * here, with a `tools` list built from local task actions AND whatever tools the
 * connected MCP servers (see [com.manorma.dailypilot.mcp.McpClient]) currently expose.
 */
@Singleton
class ClaudeApiClient @Inject constructor(
    private val httpClient: OkHttpClient,
    private val secureKeyStore: SecureKeyStore,
    private val json: Json,
) {
    /** Non-streaming call: simplest and most robust path, used by the orchestrator's tool loop. */
    suspend fun sendMessage(
        system: String?,
        messages: List<ClaudeMessage>,
        tools: List<ToolDefinition> = emptyList(),
        model: String = DEFAULT_MODEL,
        maxTokens: Int = 1024,
    ): ClaudeResponse = withContext(Dispatchers.IO) {
        val apiKey = requireApiKey()
        val requestBody = ClaudeRequest(
            model = model,
            max_tokens = maxTokens,
            system = system,
            messages = messages,
            tools = tools,
        )
        val bodyJson = json.encodeToString(ClaudeRequest.serializer(), requestBody)

        val request = Request.Builder()
            .url(MESSAGES_URL)
            .addHeader("x-api-key", apiKey)
            .addHeader("anthropic-version", ANTHROPIC_VERSION)
            .addHeader("content-type", "application/json")
            .post(bodyJson.toRequestBody(JSON_MEDIA_TYPE))
            .build()

        httpClient.newCall(request).execute().use { response ->
            val raw = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val message = runCatching {
                    json.decodeFromString(ClaudeErrorEnvelope.serializer(), raw).error?.message
                }.getOrNull() ?: raw
                throw ClaudeApiException(message, response.code)
            }
            json.decodeFromString(ClaudeResponse.serializer(), raw)
        }
    }

    /**
     * Streaming call: emits [ClaudeStreamEvent.TextDelta] as tokens arrive (for a live
     * "typing" UI) and a final [ClaudeStreamEvent.MessageComplete] once the whole message —
     * including any tool_use blocks — has been reassembled.
     */
    fun sendMessageStream(
        system: String?,
        messages: List<ClaudeMessage>,
        tools: List<ToolDefinition> = emptyList(),
        model: String = DEFAULT_MODEL,
        maxTokens: Int = 1024,
    ): Flow<ClaudeStreamEvent> = callbackFlow {
        val apiKey = requireApiKey()
        val requestBody = ClaudeRequest(
            model = model,
            max_tokens = maxTokens,
            system = system,
            messages = messages,
            tools = tools,
            stream = true,
        )
        val bodyJson = json.encodeToString(ClaudeRequest.serializer(), requestBody)
        val request = Request.Builder()
            .url(MESSAGES_URL)
            .addHeader("x-api-key", apiKey)
            .addHeader("anthropic-version", ANTHROPIC_VERSION)
            .addHeader("content-type", "application/json")
            .post(bodyJson.toRequestBody(JSON_MEDIA_TYPE))
            .build()

        val assembler = StreamingResponseAssembler()

        val listener = object : EventSourceListener() {
            override fun onEvent(eventSource: EventSource, id: String?, type: String?, data: String) {
                when (type) {
                    "content_block_start" -> assembler.onContentBlockStart(json.parseToJsonElement(data).jsonObject)
                    "content_block_delta" -> {
                        val delta = json.parseToJsonElement(data).jsonObject
                        assembler.onContentBlockDelta(delta) { text -> trySend(ClaudeStreamEvent.TextDelta(text)) }
                    }
                    "content_block_stop" -> assembler.onContentBlockStop(json.parseToJsonElement(data).jsonObject)
                    "message_delta" -> assembler.onMessageDelta(json.parseToJsonElement(data).jsonObject)
                    "message_stop" -> {
                        trySend(ClaudeStreamEvent.MessageComplete(assembler.build()))
                        close()
                    }
                    "error" -> {
                        val message = runCatching {
                            json.parseToJsonElement(data).jsonObject["error"]
                                ?.jsonObject?.get("message")?.jsonPrimitive?.content
                        }.getOrNull() ?: "Unknown streaming error"
                        trySend(ClaudeStreamEvent.StreamError(message))
                        close()
                    }
                    else -> Unit // "ping", "message_start" — no-op, handled implicitly
                }
            }

            override fun onFailure(eventSource: EventSource, t: Throwable?, response: okhttp3.Response?) {
                trySend(ClaudeStreamEvent.StreamError(t?.message ?: "Stream connection failed"))
                close(t)
            }
        }

        val eventSource = EventSources.createFactory(httpClient).newEventSource(request, listener)
        awaitClose { eventSource.cancel() }
    }

    private fun requireApiKey(): String =
        secureKeyStore.getClaudeApiKey()?.takeIf { it.isNotBlank() }
            ?: throw ClaudeApiException("No Claude API key configured. Add one in Settings.")

    companion object {
        private const val MESSAGES_URL = "https://api.anthropic.com/v1/messages"
        private const val ANTHROPIC_VERSION = "2023-06-01"

        /**
         * Default model slug. Anthropic periodically ships new model versions — check
         * https://docs.claude.com/en/docs/about-claude/models for the current recommended
         * slug and update here (or override per-request / in Settings) if needed.
         */
        const val DEFAULT_MODEL = "claude-sonnet-4-20250514"

        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}

/** Reassembles a full [ClaudeResponse] out of Anthropic's incremental SSE delta events. */
private class StreamingResponseAssembler {
    private data class InProgressBlock(var type: String = "", var id: String = "", var name: String = "", val text: StringBuilder = StringBuilder(), val partialJson: StringBuilder = StringBuilder())

    private val blocks = mutableMapOf<Int, InProgressBlock>()
    private var stopReason: String? = null

    fun onContentBlockStart(event: JsonObject) {
        val index = event["index"]?.jsonPrimitive?.content?.toIntOrNull() ?: return
        val block = event["content_block"]?.jsonObject ?: return
        blocks[index] = InProgressBlock(
            type = block["type"]?.jsonPrimitive?.content.orEmpty(),
            id = block["id"]?.jsonPrimitive?.content.orEmpty(),
            name = block["name"]?.jsonPrimitive?.content.orEmpty(),
        )
    }

    fun onContentBlockDelta(event: JsonObject, onText: (String) -> Unit) {
        val index = event["index"]?.jsonPrimitive?.content?.toIntOrNull() ?: return
        val delta = event["delta"]?.jsonObject ?: return
        val block = blocks[index] ?: return
        when (delta["type"]?.jsonPrimitive?.content) {
            "text_delta" -> {
                val text = delta["text"]?.jsonPrimitive?.content.orEmpty()
                block.text.append(text)
                if (text.isNotEmpty()) onText(text)
            }
            "input_json_delta" -> {
                block.partialJson.append(delta["partial_json"]?.jsonPrimitive?.content.orEmpty())
            }
        }
    }

    fun onContentBlockStop(event: JsonObject) {
        // Nothing extra to do — finalization happens in build().
    }

    fun onMessageDelta(event: JsonObject) {
        stopReason = event["delta"]?.jsonObject?.get("stop_reason")?.jsonPrimitive?.content
    }

    fun build(): ClaudeResponse {
        val json = Json { ignoreUnknownKeys = true }
        val content = blocks.toSortedMap().values.map { block ->
            when (block.type) {
                "tool_use" -> buildJsonObject {
                    put("type", "tool_use")
                    put("id", block.id)
                    put("name", block.name)
                    val parsedInput = runCatching {
                        json.parseToJsonElement(block.partialJson.toString().ifBlank { "{}" }).jsonObject
                    }.getOrElse { JsonObject(emptyMap()) }
                    put("input", parsedInput)
                }
                else -> textBlock(block.text.toString())
            }
        }
        return ClaudeResponse(content = content, stop_reason = stopReason)
    }
}
