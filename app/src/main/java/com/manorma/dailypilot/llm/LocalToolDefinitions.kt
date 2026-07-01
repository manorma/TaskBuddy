package com.manorma.dailypilot.llm

import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/**
 * JSON-Schema tool definitions for DailyPilot's own built-in task actions. These are
 * always offered to Claude alongside whatever tools the configured MCP servers expose
 * (see [com.manorma.dailypilot.mcp.McpToolRegistry]), so the model can freely mix
 * "create a local task" with "also create an event on my MCP-connected calendar" in a
 * single turn.
 */
object LocalToolDefinitions {

    const val CREATE_TASK = "create_task"
    const val LIST_TASKS = "list_tasks"
    const val COMPLETE_TASK = "complete_task"
    const val DELETE_TASK = "delete_task"
    const val UPDATE_TASK = "update_task"

    val all: List<ToolDefinition> = listOf(
        ToolDefinition(
            name = CREATE_TASK,
            description = "Create a new task/reminder for the user. Use this for any actionable " +
                "item the user mentions wanting to do or be reminded about.",
            input_schema = buildJsonObject {
                put("type", "object")
                putJsonObject("properties") {
                    putJsonObject("title") {
                        put("type", "string")
                        put("description", "Short, human-readable task title.")
                    }
                    putJsonObject("notes") {
                        put("type", "string")
                        put("description", "Optional extra detail about the task.")
                    }
                    putJsonObject("due_at_iso8601") {
                        put("type", "string")
                        put(
                            "description",
                            "Optional ISO-8601 due date/time, e.g. 2026-07-02T09:00:00Z. " +
                                "Resolve relative phrases like 'tomorrow morning' against the " +
                                "current time given in the system prompt.",
                        )
                    }
                    putJsonObject("priority") {
                        put("type", "string")
                        putJsonArray("enum") { add("LOW"); add("NORMAL"); add("HIGH") }
                    }
                }
                putJsonArray("required") { add("title") }
            },
        ),
        ToolDefinition(
            name = LIST_TASKS,
            description = "List the user's current tasks, optionally only the ones still pending.",
            input_schema = buildJsonObject {
                put("type", "object")
                putJsonObject("properties") {
                    putJsonObject("only_pending") {
                        put("type", "boolean")
                        put("description", "If true, exclude already-completed tasks. Defaults to true.")
                    }
                }
            },
        ),
        ToolDefinition(
            name = COMPLETE_TASK,
            description = "Mark a task as completed (or, if is_completed=false, reopen it).",
            input_schema = buildJsonObject {
                put("type", "object")
                putJsonObject("properties") {
                    putJsonObject("task_id") { put("type", "integer") }
                    putJsonObject("is_completed") { put("type", "boolean") }
                }
                putJsonArray("required") { add("task_id") }
            },
        ),
        ToolDefinition(
            name = DELETE_TASK,
            description = "Permanently delete a task.",
            input_schema = buildJsonObject {
                put("type", "object")
                putJsonObject("properties") {
                    putJsonObject("task_id") { put("type", "integer") }
                }
                putJsonArray("required") { add("task_id") }
            },
        ),
        ToolDefinition(
            name = UPDATE_TASK,
            description = "Update fields of an existing task (title, notes, due date, priority).",
            input_schema = buildJsonObject {
                put("type", "object")
                putJsonObject("properties") {
                    putJsonObject("task_id") { put("type", "integer") }
                    putJsonObject("title") { put("type", "string") }
                    putJsonObject("notes") { put("type", "string") }
                    putJsonObject("due_at_iso8601") { put("type", "string") }
                    putJsonObject("priority") {
                        put("type", "string")
                        putJsonArray("enum") { add("LOW"); add("NORMAL"); add("HIGH") }
                    }
                }
                putJsonArray("required") { add("task_id") }
            },
        ),
    )
}
