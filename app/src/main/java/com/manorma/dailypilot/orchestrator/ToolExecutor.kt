package com.manorma.dailypilot.orchestrator

import com.manorma.dailypilot.domain.model.Priority
import com.manorma.dailypilot.domain.model.TaskSource
import com.manorma.dailypilot.domain.repository.TaskRepository
import com.manorma.dailypilot.domain.usecase.CompleteTaskUseCase
import com.manorma.dailypilot.domain.usecase.CreateTaskUseCase
import com.manorma.dailypilot.domain.usecase.DeleteTaskUseCase
import com.manorma.dailypilot.domain.usecase.UpdateTaskUseCase
import com.manorma.dailypilot.llm.LocalToolDefinitions
import com.manorma.dailypilot.mcp.McpToolRegistry
import com.manorma.dailypilot.notifications.ReminderScheduler
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.time.Instant
import javax.inject.Inject

data class ToolExecutionResult(val text: String, val isError: Boolean = false)

/**
 * Executes a single Claude `tool_use` block, whichever kind it is:
 *  - one of DailyPilot's own local task actions ([LocalToolDefinitions]), or
 *  - a tool namespaced `mcp_<server>_<tool>`, forwarded to [McpToolRegistry].
 *
 * This is the one place where "the LLM decided to do X" becomes "X actually happened,"
 * so every branch is defensive about malformed/missing arguments — a model can and will
 * occasionally send an incomplete tool call.
 */
class ToolExecutor @Inject constructor(
    private val taskRepository: TaskRepository,
    private val createTaskUseCase: CreateTaskUseCase,
    private val updateTaskUseCase: UpdateTaskUseCase,
    private val completeTaskUseCase: CompleteTaskUseCase,
    private val deleteTaskUseCase: DeleteTaskUseCase,
    private val mcpToolRegistry: McpToolRegistry,
    private val reminderScheduler: ReminderScheduler,
) {
    suspend fun execute(toolName: String, input: JsonObject): ToolExecutionResult = try {
        when {
            mcpToolRegistry.isMcpTool(toolName) -> {
                val result = mcpToolRegistry.callTool(toolName, input)
                ToolExecutionResult(result.textContent.ifBlank { "(no output)" }, result.isError)
            }
            toolName == LocalToolDefinitions.CREATE_TASK -> handleCreateTask(input)
            toolName == LocalToolDefinitions.LIST_TASKS -> handleListTasks(input)
            toolName == LocalToolDefinitions.COMPLETE_TASK -> handleCompleteTask(input)
            toolName == LocalToolDefinitions.DELETE_TASK -> handleDeleteTask(input)
            toolName == LocalToolDefinitions.UPDATE_TASK -> handleUpdateTask(input)
            else -> ToolExecutionResult("Unknown tool: $toolName", isError = true)
        }
    } catch (e: Exception) {
        ToolExecutionResult("Tool '$toolName' failed: ${e.message}", isError = true)
    }

    private suspend fun handleCreateTask(input: JsonObject): ToolExecutionResult {
        val title = input["title"]?.jsonPrimitive?.contentOrNull
            ?: return ToolExecutionResult("Missing required field 'title'.", isError = true)
        val notes = input["notes"]?.jsonPrimitive?.contentOrNull
        val dueAt = parseInstant(input["due_at_iso8601"]?.jsonPrimitive?.contentOrNull)
        val priority = parsePriority(input["priority"]?.jsonPrimitive?.contentOrNull)

        val task = createTaskUseCase(
            title = title,
            notes = notes,
            dueAt = dueAt,
            priority = priority ?: Priority.NORMAL,
            source = TaskSource.VOICE,
        )
        reminderScheduler.scheduleIfNeeded(task)
        val dueSuffix = dueAt?.let { " (due $it)" }.orEmpty()
        return ToolExecutionResult("Created task #${task.id}: \"${task.title}\"$dueSuffix")
    }

    private suspend fun handleListTasks(input: JsonObject): ToolExecutionResult {
        val onlyPending = input["only_pending"]?.jsonPrimitive?.booleanOrNull ?: true
        val tasks = taskRepository.observeTasks().first()
            .let { all -> if (onlyPending) all.filterNot { it.isCompleted } else all }
        if (tasks.isEmpty()) return ToolExecutionResult("No tasks found.")
        val listing = tasks.joinToString("\n") { task ->
            val box = if (task.isCompleted) "x" else " "
            val due = task.dueAt?.let { " — due $it" }.orEmpty()
            "#${task.id} [$box] ${task.title}$due"
        }
        return ToolExecutionResult(listing)
    }

    private suspend fun handleCompleteTask(input: JsonObject): ToolExecutionResult {
        val id = input["task_id"]?.jsonPrimitive?.intOrNull
            ?: return ToolExecutionResult("Missing required field 'task_id'.", isError = true)
        val isCompleted = input["is_completed"]?.jsonPrimitive?.booleanOrNull ?: true
        val existing = taskRepository.getTask(id.toLong())
            ?: return ToolExecutionResult("No task with id $id.", isError = true)
        completeTaskUseCase(id.toLong(), isCompleted)
        if (isCompleted) reminderScheduler.cancel(id.toLong()) else reminderScheduler.scheduleIfNeeded(existing)
        val verb = if (isCompleted) "Completed" else "Reopened"
        return ToolExecutionResult("$verb task #$id: \"${existing.title}\"")
    }

    private suspend fun handleDeleteTask(input: JsonObject): ToolExecutionResult {
        val id = input["task_id"]?.jsonPrimitive?.intOrNull
            ?: return ToolExecutionResult("Missing required field 'task_id'.", isError = true)
        val existing = taskRepository.getTask(id.toLong())
            ?: return ToolExecutionResult("No task with id $id.", isError = true)
        deleteTaskUseCase(id.toLong())
        reminderScheduler.cancel(id.toLong())
        return ToolExecutionResult("Deleted task #$id: \"${existing.title}\"")
    }

    private suspend fun handleUpdateTask(input: JsonObject): ToolExecutionResult {
        val id = input["task_id"]?.jsonPrimitive?.intOrNull
            ?: return ToolExecutionResult("Missing required field 'task_id'.", isError = true)
        val existing = taskRepository.getTask(id.toLong())
            ?: return ToolExecutionResult("No task with id $id.", isError = true)

        val updated = existing.copy(
            title = input["title"]?.jsonPrimitive?.contentOrNull ?: existing.title,
            notes = input["notes"]?.jsonPrimitive?.contentOrNull ?: existing.notes,
            dueAt = parseInstant(input["due_at_iso8601"]?.jsonPrimitive?.contentOrNull) ?: existing.dueAt,
            priority = parsePriority(input["priority"]?.jsonPrimitive?.contentOrNull) ?: existing.priority,
        )
        updateTaskUseCase(updated)
        reminderScheduler.scheduleIfNeeded(updated)
        return ToolExecutionResult("Updated task #$id: \"${updated.title}\"")
    }

    private fun parseInstant(iso: String?): Instant? = iso?.let { runCatching { Instant.parse(it) }.getOrNull() }

    private fun parsePriority(value: String?): Priority? = value?.let { runCatching { Priority.valueOf(it) }.getOrNull() }
}
