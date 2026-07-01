package com.manorma.dailypilot.llm

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Wire models for the Anthropic Messages API (https://docs.claude.com/en/api/messages),
 * plus small helpers for building content blocks. Tool schemas are dynamic JSON Schema
 * documents (both DailyPilot's own local tools and whatever an MCP server advertises),
 * so content blocks are modeled as raw [JsonObject]s rather than a closed sealed hierarchy —
 * that keeps this client agnostic to exactly which tools exist.
 */

@Serializable
data class ClaudeMessage(
    val role: String,
    val content: JsonElement,
)

@Serializable
data class ToolDefinition(
    val name: String,
    val description: String,
    val input_schema: JsonObject,
)

@Serializable
data class ClaudeRequest(
    val model: String,
    val max_tokens: Int,
    val system: String? = null,
    val messages: List<ClaudeMessage>,
    val tools: List<ToolDefinition> = emptyList(),
    val stream: Boolean = false,
)

@Serializable
data class ClaudeUsage(
    val input_tokens: Int = 0,
    val output_tokens: Int = 0,
)

@Serializable
data class ClaudeResponse(
    val id: String = "",
    val role: String = "assistant",
    val content: List<JsonObject> = emptyList(),
    val stop_reason: String? = null,
    val usage: ClaudeUsage? = null,
)

@Serializable
data class ClaudeErrorEnvelope(
    val type: String = "error",
    val error: ClaudeErrorDetail? = null,
)

@Serializable
data class ClaudeErrorDetail(
    val type: String = "",
    val message: String = "",
)

/** A parsed, ergonomic view over one of Claude's raw content blocks. */
sealed interface ClaudeContentBlock {
    data class Text(val text: String) : ClaudeContentBlock
    data class ToolUse(val id: String, val name: String, val input: JsonObject) : ClaudeContentBlock
    data class Other(val raw: JsonObject) : ClaudeContentBlock
}

fun JsonObject.toClaudeContentBlock(): ClaudeContentBlock {
    return when (this["type"]?.let { (it as? kotlinx.serialization.json.JsonPrimitive)?.content }) {
        "text" -> ClaudeContentBlock.Text(
            (this["text"] as? kotlinx.serialization.json.JsonPrimitive)?.content.orEmpty(),
        )
        "tool_use" -> ClaudeContentBlock.ToolUse(
            id = (this["id"] as? kotlinx.serialization.json.JsonPrimitive)?.content.orEmpty(),
            name = (this["name"] as? kotlinx.serialization.json.JsonPrimitive)?.content.orEmpty(),
            input = (this["input"] as? JsonObject) ?: JsonObject(emptyMap()),
        )
        else -> ClaudeContentBlock.Other(this)
    }
}

fun List<JsonObject>.toClaudeContentBlocks(): List<ClaudeContentBlock> = map { it.toClaudeContentBlock() }

/** Builds a plain user/assistant text turn, e.g. [userTextMessage("remind me to call mom tomorrow")]. */
fun userTextMessage(text: String): ClaudeMessage = ClaudeMessage(
    role = "user",
    content = buildJsonArray { add(textBlock(text)) },
)

fun assistantMessageFromBlocks(blocks: List<JsonObject>): ClaudeMessage = ClaudeMessage(
    role = "assistant",
    content = buildJsonArray { blocks.forEach { add(it) } },
)

/** Builds the user-role message that reports one or more tool results back to Claude. */
fun toolResultMessage(results: List<Triple<String, String, Boolean>>): ClaudeMessage = ClaudeMessage(
    role = "user",
    content = buildJsonArray {
        results.forEach { (toolUseId, content, isError) ->
            add(toolResultBlock(toolUseId, content, isError))
        }
    },
)

fun textBlock(text: String): JsonObject = buildJsonObject {
    put("type", "text")
    put("text", text)
}

fun toolResultBlock(toolUseId: String, content: String, isError: Boolean = false): JsonObject = buildJsonObject {
    put("type", "tool_result")
    put("tool_use_id", toolUseId)
    put("content", content)
    put("is_error", isError)
}

fun imageBlock(base64Data: String, mediaType: String = "image/jpeg"): JsonObject = buildJsonObject {
    put("type", "image")
    put("source", buildJsonObject {
        put("type", "base64")
        put("media_type", mediaType)
        put("data", base64Data)
    })
}
