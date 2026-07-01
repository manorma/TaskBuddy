package com.manorma.dailypilot.domain.repository

import com.manorma.dailypilot.domain.model.Task
import kotlinx.coroutines.flow.Flow
import java.time.Instant

/**
 * Single source of truth for tasks. Both the Compose UI and the LLM tool executor
 * (voice/vision driven) go through this interface, so "add a task" behaves identically
 * whether a human tapped a button or Claude decided to call the `create_task` tool.
 */
interface TaskRepository {
    fun observeTasks(): Flow<List<Task>>
    fun observePendingTasks(): Flow<List<Task>>
    suspend fun getTask(id: Long): Task?
    suspend fun upsert(task: Task): Long
    suspend fun delete(id: Long)
    suspend fun setCompleted(id: Long, isCompleted: Boolean)
    suspend fun getTasksDueBetween(start: Instant, end: Instant): List<Task>
}
