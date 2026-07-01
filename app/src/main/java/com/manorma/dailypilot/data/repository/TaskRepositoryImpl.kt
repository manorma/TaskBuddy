package com.manorma.dailypilot.data.repository

import com.manorma.dailypilot.data.local.TaskDao
import com.manorma.dailypilot.data.local.toDomain
import com.manorma.dailypilot.data.local.toEntity
import com.manorma.dailypilot.domain.model.Task
import com.manorma.dailypilot.domain.repository.TaskRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.Instant
import javax.inject.Inject

class TaskRepositoryImpl @Inject constructor(
    private val dao: TaskDao,
) : TaskRepository {

    override fun observeTasks(): Flow<List<Task>> =
        dao.observeAll().map { list -> list.map { it.toDomain() } }

    override fun observePendingTasks(): Flow<List<Task>> =
        dao.observePending().map { list -> list.map { it.toDomain() } }

    override suspend fun getTask(id: Long): Task? = dao.getById(id)?.toDomain()

    override suspend fun upsert(task: Task): Long = dao.upsert(task.toEntity())

    override suspend fun delete(id: Long) = dao.delete(id)

    override suspend fun setCompleted(id: Long, isCompleted: Boolean) {
        dao.setCompleted(
            id = id,
            isCompleted = isCompleted,
            completedAtEpochMillis = if (isCompleted) Instant.now().toEpochMilli() else null,
        )
    }

    override suspend fun getTasksDueBetween(start: Instant, end: Instant): List<Task> =
        dao.getDueBetween(start.toEpochMilli(), end.toEpochMilli()).map { it.toDomain() }
}
