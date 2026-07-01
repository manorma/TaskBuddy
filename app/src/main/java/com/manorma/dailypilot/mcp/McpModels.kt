package com.manorma.dailypilot.mcp

import kotlinx.serialization.json.JsonObject

/** One tool advertised by a remote MCP server via `tools/list`. */
data class McpTool(
    val name: String,
    val description: String,
    val inputSchema: JsonObject,
)

/** The outcome of a `tools/call` invocation against a remote MCP server. */
data class McpToolCallResult(
    val textContent: String,
    val isError: Boolean,
)

/** Summary of one server's refresh attempt, surfaced in the Settings screen. */
data class McpRefreshResult(
    val serverId: String,
    val serverName: String,
    val toolCount: Int,
    val errorMessage: String?,
)

class McpException(message: String, val serverName: String? = null) : Exception(message)
