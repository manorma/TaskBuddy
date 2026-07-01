package com.manorma.dailypilot.data.settings

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

private val Context.dataStore by preferencesDataStore(name = "dailypilot_settings")

/**
 * Non-sensitive app preferences: the list of configured MCP servers, and small
 * assistant behavior toggles. Secrets (API key, MCP bearer tokens) live in
 * [SecureKeyStore] instead.
 */
@Singleton
class SettingsDataStore @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val json = Json { ignoreUnknownKeys = true }

    private object Keys {
        val MCP_SERVERS = stringPreferencesKey("mcp_servers_json")
        val SPEAK_RESPONSES = booleanPreferencesKey("speak_responses")
        val WAKE_ON_OPEN = booleanPreferencesKey("wake_on_open")
    }

    val mcpServers: Flow<List<McpServerConfig>> = context.dataStore.data.map { prefs ->
        val raw = prefs[Keys.MCP_SERVERS] ?: return@map emptyList()
        runCatching { json.decodeFromString<List<McpServerConfig>>(raw) }.getOrDefault(emptyList())
    }

    val speakResponsesEnabled: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[Keys.SPEAK_RESPONSES] ?: true
    }

    val listenImmediatelyOnOpen: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[Keys.WAKE_ON_OPEN] ?: false
    }

    suspend fun addOrUpdateServer(config: McpServerConfig) {
        val current = mcpServers.first().toMutableList()
        val index = current.indexOfFirst { it.id == config.id }
        if (index >= 0) current[index] = config else current.add(config)
        persistServers(current)
    }

    suspend fun removeServer(id: String) {
        val current = mcpServers.first().filterNot { it.id == id }
        persistServers(current)
    }

    private suspend fun persistServers(servers: List<McpServerConfig>) {
        context.dataStore.edit { prefs ->
            prefs[Keys.MCP_SERVERS] = json.encodeToString(servers)
        }
    }

    suspend fun setSpeakResponsesEnabled(enabled: Boolean) {
        context.dataStore.edit { prefs -> prefs[Keys.SPEAK_RESPONSES] = enabled }
    }

    suspend fun setListenImmediatelyOnOpen(enabled: Boolean) {
        context.dataStore.edit { prefs -> prefs[Keys.WAKE_ON_OPEN] = enabled }
    }
}
