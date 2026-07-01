package com.manorma.dailypilot.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.manorma.dailypilot.data.settings.McpServerConfig
import com.manorma.dailypilot.data.settings.SecureKeyStore
import com.manorma.dailypilot.data.settings.SettingsDataStore
import com.manorma.dailypilot.mcp.McpRefreshResult
import com.manorma.dailypilot.mcp.McpToolRegistry
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val secureKeyStore: SecureKeyStore,
    private val settingsDataStore: SettingsDataStore,
    private val mcpToolRegistry: McpToolRegistry,
) : ViewModel() {

    val hasApiKey: StateFlow<Boolean> = secureKeyStore.hasClaudeApiKey

    val mcpServers: StateFlow<List<McpServerConfig>> = settingsDataStore.mcpServers
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val speakResponsesEnabled: StateFlow<Boolean> = settingsDataStore.speakResponsesEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)

    private val _isRefreshingMcp = MutableStateFlow(false)
    val isRefreshingMcp: StateFlow<Boolean> = _isRefreshingMcp.asStateFlow()

    private val _mcpRefreshResults = MutableStateFlow<List<McpRefreshResult>>(emptyList())
    val mcpRefreshResults: StateFlow<List<McpRefreshResult>> = _mcpRefreshResults.asStateFlow()

    fun saveApiKey(key: String) {
        if (key.isNotBlank()) secureKeyStore.setClaudeApiKey(key.trim())
    }

    fun clearApiKey() = secureKeyStore.clearClaudeApiKey()

    fun setSpeakResponsesEnabled(enabled: Boolean) {
        viewModelScope.launch { settingsDataStore.setSpeakResponsesEnabled(enabled) }
    }

    fun addMcpServer(name: String, baseUrl: String, bearerToken: String?) {
        if (name.isBlank() || baseUrl.isBlank()) return
        viewModelScope.launch {
            val config = McpServerConfig(name = name.trim(), baseUrl = baseUrl.trim())
            settingsDataStore.addOrUpdateServer(config)
            if (!bearerToken.isNullOrBlank()) secureKeyStore.setMcpBearerToken(config.id, bearerToken.trim())
        }
    }

    fun removeMcpServer(server: McpServerConfig) {
        viewModelScope.launch {
            settingsDataStore.removeServer(server.id)
            secureKeyStore.setMcpBearerToken(server.id, null)
        }
    }

    fun refreshMcpServers() {
        viewModelScope.launch {
            _isRefreshingMcp.value = true
            _mcpRefreshResults.value = mcpToolRegistry.refreshAll()
            _isRefreshingMcp.value = false
        }
    }
}
