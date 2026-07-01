package com.manorma.dailypilot.data.settings

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Android Keystore-backed storage for secrets: the Anthropic Claude API key and any
 * per-MCP-server bearer tokens. Deliberately kept separate from [SettingsDataStore],
 * which only ever holds non-sensitive preferences (DataStore preferences are NOT
 * encrypted at rest).
 */
@Singleton
class SecureKeyStore @Inject constructor(
    @ApplicationContext context: Context,
) {
    private val masterKey = MasterKey.Builder(context)
        .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
        .build()

    private val prefs: SharedPreferences = EncryptedSharedPreferences.create(
        context,
        "dailypilot_secure_prefs",
        masterKey,
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
    )

    private val _hasClaudeApiKey = MutableStateFlow(prefs.contains(KEY_CLAUDE_API_KEY))
    val hasClaudeApiKey: StateFlow<Boolean> = _hasClaudeApiKey.asStateFlow()

    fun getClaudeApiKey(): String? = prefs.getString(KEY_CLAUDE_API_KEY, null)

    fun setClaudeApiKey(apiKey: String) {
        prefs.edit().putString(KEY_CLAUDE_API_KEY, apiKey).apply()
        _hasClaudeApiKey.value = apiKey.isNotBlank()
    }

    fun clearClaudeApiKey() {
        prefs.edit().remove(KEY_CLAUDE_API_KEY).apply()
        _hasClaudeApiKey.value = false
    }

    fun getMcpBearerToken(serverId: String): String? = prefs.getString(mcpTokenKey(serverId), null)

    fun setMcpBearerToken(serverId: String, token: String?) {
        if (token.isNullOrBlank()) {
            prefs.edit().remove(mcpTokenKey(serverId)).apply()
        } else {
            prefs.edit().putString(mcpTokenKey(serverId), token).apply()
        }
    }

    private fun mcpTokenKey(serverId: String) = "mcp_token_$serverId"

    private companion object {
        const val KEY_CLAUDE_API_KEY = "claude_api_key"
    }
}
