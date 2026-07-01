package com.manorma.dailypilot.mcp

import com.manorma.dailypilot.data.settings.McpServerConfig
import com.manorma.dailypilot.data.settings.SecureKeyStore
import com.manorma.dailypilot.data.settings.SettingsDataStore
import com.manorma.dailypilot.llm.ToolDefinition
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.JsonObject
import okhttp3.OkHttpClient
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Aggregates every configured, enabled MCP server into one place: refreshing their tool
 * lists, exposing them to [com.manorma.dailypilot.llm.ClaudeApiClient] as ordinary Claude
 * [ToolDefinition]s, and routing `tool_use` calls back to the right [McpClient].
 *
 * Tool names are namespaced as `mcp_<server>_<tool>` (mirroring the `mcp__server__tool`
 * convention used by Claude Code / Claude Desktop) so identically named tools from two
 * different MCP servers never collide.
 */
@Singleton
class McpToolRegistry @Inject constructor(
    private val settingsDataStore: SettingsDataStore,
    private val secureKeyStore: SecureKeyStore,
    private val httpClient: OkHttpClient,
    private val json: Json,
) {
    private val clientsByServerId = mutableMapOf<String, McpClient>()
    private val configsByServerId = mutableMapOf<String, McpServerConfig>()
    private val toolsByServerId = mutableMapOf<String, List<McpTool>>()

    /** Re-initializes and re-lists tools for every enabled server. Safe to call repeatedly. */
    suspend fun refreshAll(): List<McpRefreshResult> = coroutineScope {
        val servers = settingsDataStore.mcpServers.first().filter { it.enabled }
        val currentIds = servers.map { it.id }.toSet()
        // Drop cached state for servers the user removed/disabled since the last refresh.
        clientsByServerId.keys.retainAll(currentIds)
        configsByServerId.keys.retainAll(currentIds)
        toolsByServerId.keys.retainAll(currentIds)

        servers.map { config ->
            async {
                configsByServerId[config.id] = config
                runCatching {
                    val client = clientsByServerId.getOrPut(config.id) {
                        McpClient(config, secureKeyStore.getMcpBearerToken(config.id), httpClient, json)
                    }
                    client.initialize()
                    val tools = client.listTools()
                    toolsByServerId[config.id] = tools
                    McpRefreshResult(config.id, config.name, tools.size, null)
                }.getOrElse { error ->
                    toolsByServerId.remove(config.id)
                    McpRefreshResult(config.id, config.name, 0, error.message ?: "Failed to connect")
                }
            }
        }.map { it.await() }
    }

    /** Every currently-known MCP tool, converted into the shape Claude's `tools` param expects. */
    fun toolDefinitionsForClaude(): List<ToolDefinition> =
        toolsByServerId.flatMap { (serverId, tools) ->
            val serverName = configsByServerId[serverId]?.name ?: serverId
            tools.map { tool ->
                ToolDefinition(
                    name = qualifiedName(serverId, tool.name),
                    description = "[$serverName] ${tool.description}",
                    input_schema = tool.inputSchema,
                )
            }
        }

    suspend fun callTool(qualifiedToolName: String, arguments: JsonObject): McpToolCallResult {
        val (serverId, toolName) = splitQualifiedName(qualifiedToolName)
            ?: throw McpException("Not a recognized MCP tool name: $qualifiedToolName")
        val client = clientsByServerId[serverId]
            ?: throw McpException("MCP server is not connected: $serverId")
        return client.callTool(toolName, arguments)
    }

    fun isMcpTool(toolName: String): Boolean = toolName.startsWith(PREFIX)

    private fun qualifiedName(serverId: String, toolName: String): String =
        "$PREFIX${sanitize(serverId)}_${sanitize(toolName)}"

    /**
     * Best-effort reverse mapping. Server ids are sanitized without a fixed-width
     * separator, so we resolve by finding which known, sanitized server id the
     * qualified name starts with rather than doing a naive split on "_".
     */
    private fun splitQualifiedName(qualifiedName: String): Pair<String, String>? {
        if (!qualifiedName.startsWith(PREFIX)) return null
        val remainder = qualifiedName.removePrefix(PREFIX)
        val match = configsByServerId.keys.firstOrNull { serverId ->
            remainder.startsWith("${sanitize(serverId)}_")
        } ?: return null
        val toolPart = remainder.removePrefix("${sanitize(match)}_")
        return match to toolPart
    }

    private fun sanitize(value: String): String = value.replace(Regex("[^a-zA-Z0-9]"), "")

    private companion object {
        const val PREFIX = "mcp_"
    }
}
