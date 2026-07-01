package com.manorma.dailypilot.domain.model

import java.time.Instant

/**
 * Core domain model for a single daily task/reminder.
 *
 * This is the one model every entry point in the app funnels through:
 * a manual tap in [com.manorma.dailypilot.ui.home.HomeScreen], a voice
 * command resolved by the [com.manorma.dailypilot.orchestrator.AssistantOrchestrator],
 * a photo scanned in [com.manorma.dailypilot.ui.vision.VisionCaptureScreen], or a
 * tool call coming back from a remote MCP server.
 */
data class Task(
    val id: Long = 0L,
    val title: String,
    val notes: String? = null,
    val dueAt: Instant? = null,
    val priority: Priority = Priority.NORMAL,
    val isCompleted: Boolean = false,
    val source: TaskSource = TaskSource.MANUAL,
    val createdAt: Instant = Instant.now(),
    val completedAt: Instant? = null,
)

enum class Priority {
    LOW,
    NORMAL,
    HIGH,
}

/** Where a task originated from — useful for analytics and for the assistant's own context. */
enum class TaskSource {
    MANUAL,
    VOICE,
    VISION,
    MCP,
}
