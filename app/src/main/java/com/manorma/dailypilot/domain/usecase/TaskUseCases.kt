package com.manorma.dailypilot.domain.usecase

import com.manorma.dailypilot.domain.model.Priority
import com.manorma.dailypilot.domain.model.Task
import com.manorma.dailypilot.domain.model.TaskSource
import com.manorma.dailypilot.domain.repository.TaskRepository
import kotlinx.coroutines.flow.Flow
import java.time.Instant
import javax.inject.Inject

/**
 * All the use cases below are deliberately thin wrappers around [TaskRepository].
 * They exist as a single narrow-waisted API that both:
 *  - the Compose ViewModels (human taps), and
 *  - [com.manorma.dailypilot.orchestrator.ToolExecutor] (Claude tool calls, whether
 *    triggered by voice, vision-extracted text, or a remote MCP tool)
 * call into, so business rules (e.g. "completing a task stamps completedAt") live in
 * exactly one place.
 */

class ObserveTasksUseCase @Inject constructor(
    private val repository: TaskRepository,
) {
    operator fun invoke(onlyPending: Boolean = false): Flow<List<Task>> =
        if (onlyPending) repository.observePendingTasks() else repository.observeTasks()
}

class CreateTaskUseCase @Inject constructor(
    private val repository: TaskRepository,
) {
    suspend operator fun invoke(
        title: String,
        notes: String? = null,
        dueAt: Instant? = null,
        priority: Priority = Priority.NORMAL,
        source: TaskSource = TaskSource.MANUAL,
    ): Task {
        val task = Task(
            title = title.trim(),
            notes = notes?.trim()?.takeIf { it.isNotBlank() },
            dueAt = dueAt,
            priority = priority,
            source = source,
        )
        val id = repository.upsert(task)
        return task.copy(id = id)
    }
}

class UpdateTaskUseCase @Inject constructor(
    private val repository: TaskRepository,
) {
    suspend operator fun invoke(task: Task): Task {
        val id = repository.upsert(task)
        return task.copy(id = id)
    }
}

class CompleteTaskUseCase @Inject constructor(
    private val repository: TaskRepository,
) {
    suspend operator fun invoke(taskId: Long, isCompleted: Boolean = true) {
        repository.setCompleted(taskId, isCompleted)
    }
}

class DeleteTaskUseCase @Inject constructor(
    private val repository: TaskRepository,
) {
    suspend operator fun invoke(taskId: Long) {
        repository.delete(taskId)
    }
}

class GetUpcomingTasksUseCase @Inject constructor(
    private val repository: TaskRepository,
) {
    suspend operator fun invoke(start: Instant, end: Instant): List<Task> =
        repository.getTasksDueBetween(start, end)
}
