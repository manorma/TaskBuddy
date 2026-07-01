package com.manorma.dailypilot.data.settings

import kotlinx.serialization.Serializable
import java.util.UUID

/**
 * A single MCP server this app can connect to as an MCP *client*, e.g. a hosted
 * calendar MCP server, a personal filesystem/notes MCP server, or an internal
 * company MCP gateway. The bearer token (if any) is stored separately and
 * encrypted, see [SecureKeyStore.getMcpBearerToken].
 */
@Serializable
data class McpServerConfig(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val baseUrl: String,
    val enabled: Boolean = true,
)
