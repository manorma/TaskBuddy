package com.manorma.dailypilot.orchestrator

import com.manorma.dailypilot.data.settings.SettingsDataStore
import com.manorma.dailypilot.llm.ClaudeApiClient
import com.manorma.dailypilot.llm.ClaudeContentBlock
import com.manorma.dailypilot.llm.ClaudeMessage
import com.manorma.dailypilot.llm.LocalToolDefinitions
import com.manorma.dailypilot.llm.assistantMessageFromBlocks
import com.manorma.dailypilot.llm.toClaudeContentBlocks
import com.manorma.dailypilot.llm.toolResultMessage
import com.manorma.dailypilot.llm.userTextMessage
import com.manorma.dailypilot.mcp.McpToolRegistry
import com.manorma.dailypilot.speech.TextToSpeechManager
import kotlinx.coroutines.flow.first
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import javax.inject.Inject
import javax.inject.Singleton

/** One user-visible outcome of a voice command or vision capture. */
data class AssistantTurnResult(
    val responseText: String,
    val toolCallsMade: Int,
)

/**
 * The brain of DailyPilot: takes a piece of user intent — either spoken text (already
 * transcribed by [com.manorma.dailypilot.speech.SpeechRecognitionManager]) or text OCR'd
 * from a photo — and drives Claude through a tool-use loop against both local task tools
 * and any connected MCP servers' tools, until it produces a final natural-language answer.
 *
 * Keeps a rolling in-memory conversation so follow-up voice commands ("mark that one done")
 * can refer back to what was just discussed. Call [resetConversation] to start fresh
 * (e.g. when the Assistant screen is dismissed).
 */
@Singleton
class AssistantOrchestrator @Inject constructor(
    private val claudeApiClient: ClaudeApiClient,
    private val toolExecutor: ToolExecutor,
    private val mcpToolRegistry: McpToolRegistry,
    private val textToSpeechManager: TextToSpeechManager,
    private val settingsDataStore: SettingsDataStore,
) {
    private val conversation = mutableListOf<ClaudeMessage>()

    suspend fun handleUserUtterance(text: String, speakResponse: Boolean = true): AssistantTurnResult =
        runTurn(userTextMessage(text), speakResponse)

    /**
     * Turns OCR'd photo text (plus optional scene labels from ML Kit image labeling) into
     * tasks by asking Claude to extract actionable items and call `create_task` for each.
     */
    suspend fun handleVisionCapture(
        extractedText: String,
        sceneLabels: List<String> = emptyList(),
        speakResponse: Boolean = true,
    ): AssistantTurnResult {
        val labelsHint = if (sceneLabels.isNotEmpty()) "\nDetected scene labels: ${sceneLabels.joinToString()}" else ""
        val prompt = """
            The user just photographed a note/whiteboard/receipt. Here is the raw OCR text:
            ---
            $extractedText
            ---$labelsHint
            Identify every distinct actionable item and create a task for each using the
            create_task tool. If nothing actionable is present, say so instead of inventing tasks.
        """.trimIndent()
        return runTurn(userTextMessage(prompt), speakResponse)
    }

    fun resetConversation() {
        conversation.clear()
    }

    private suspend fun runTurn(entryMessage: ClaudeMessage, speakResponse: Boolean): AssistantTurnResult {
        conversation.add(entryMessage)
        val tools = LocalToolDefinitions.all + mcpToolRegistry.toolDefinitionsForClaude()

        var toolCallCount = 0
        val finalText = StringBuilder()

        for (hop in 0 until MAX_TOOL_HOPS) {
            val response = claudeApiClient.sendMessage(
                system = buildSystemPrompt(),
                messages = conversation,
                tools = tools,
            )
            conversation.add(assistantMessageFromBlocks(response.content))

            val blocks = response.content.toClaudeContentBlocks()
            val toolUses = blocks.filterIsInstance<ClaudeContentBlock.ToolUse>()
            blocks.filterIsInstance<ClaudeContentBlock.Text>()
                .forEach { if (it.text.isNotBlank()) finalText.append(it.text) }

            if (toolUses.isEmpty()) break
            toolCallCount += toolUses.size

            val results = toolUses.map { toolUse ->
                val result = toolExecutor.execute(toolUse.name, toolUse.input)
                Triple(toolUse.id, result.text, result.isError)
            }
            conversation.add(toolResultMessage(results))
        }

        val responseText = finalText.toString().trim().ifBlank { "Done." }
        if (speakResponse && settingsDataStore.speakResponsesEnabled.first()) {
            textToSpeechManager.speak(responseText)
        }
        return AssistantTurnResult(responseText, toolCallCount)
    }

    private fun buildSystemPrompt(): String {
        val now = Instant.now()
        val readableNow = DateTimeFormatter.ofPattern("EEEE, MMMM d yyyy 'at' h:mm a")
            .withZone(ZoneId.systemDefault())
            .format(now)
        return """
            You are DailyPilot, a helpful, concise personal task assistant living inside an
            Android app. The user talks to you by voice or shows you photos of notes; you
            help them capture, organize, and complete daily tasks.

            Current date/time: $readableNow (ISO instant: $now, zone: ${ZoneId.systemDefault()}).
            Resolve relative dates ("tomorrow", "next Monday") against this.

            You have tools to manage a local task list, and possibly additional tools from
            the user's connected MCP servers (calendars, notes, etc.) — use whichever tool
            best fits the request, and feel free to call more than one tool in a turn.
            Keep your spoken final answer short: one or two sentences, no markdown, since it
            may be read aloud by text-to-speech.
        """.trimIndent()
    }

    private companion object {
        const val MAX_TOOL_HOPS = 6
    }
}
