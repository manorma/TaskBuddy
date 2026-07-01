package com.manorma.dailypilot.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.manorma.dailypilot.domain.model.Priority
import com.manorma.dailypilot.domain.model.Task
import com.manorma.dailypilot.domain.model.TaskSource
import java.time.Instant

@Entity(tableName = "tasks")
data class TaskEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val notes: String?,
    val dueAtEpochMillis: Long?,
    val priority: Priority,
    val isCompleted: Boolean,
    val source: TaskSource,
    val createdAtEpochMillis: Long,
    val completedAtEpochMillis: Long?,
)

fun TaskEntity.toDomain(): Task = Task(
    id = id,
    title = title,
    notes = notes,
    dueAt = dueAtEpochMillis?.let(Instant::ofEpochMilli),
    priority = priority,
    isCompleted = isCompleted,
    source = source,
    createdAt = Instant.ofEpochMilli(createdAtEpochMillis),
    completedAt = completedAtEpochMillis?.let(Instant::ofEpochMilli),
)

fun Task.toEntity(): TaskEntity = TaskEntity(
    id = id,
    title = title,
    notes = notes,
    dueAtEpochMillis = dueAt?.toEpochMilli(),
    priority = priority,
    isCompleted = isCompleted,
    source = source,
    createdAtEpochMillis = createdAt.toEpochMilli(),
    completedAtEpochMillis = completedAt?.toEpochMilli(),
)
