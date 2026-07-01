package com.manorma.dailypilot.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface TaskDao {

    @Query("SELECT * FROM tasks ORDER BY isCompleted ASC, dueAtEpochMillis IS NULL, dueAtEpochMillis ASC, createdAtEpochMillis DESC")
    fun observeAll(): Flow<List<TaskEntity>>

    @Query("SELECT * FROM tasks WHERE isCompleted = 0 ORDER BY dueAtEpochMillis IS NULL, dueAtEpochMillis ASC, createdAtEpochMillis DESC")
    fun observePending(): Flow<List<TaskEntity>>

    @Query("SELECT * FROM tasks WHERE id = :id")
    suspend fun getById(id: Long): TaskEntity?

    @Query("SELECT * FROM tasks WHERE dueAtEpochMillis BETWEEN :startMillis AND :endMillis ORDER BY dueAtEpochMillis ASC")
    suspend fun getDueBetween(startMillis: Long, endMillis: Long): List<TaskEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: TaskEntity): Long

    @Update
    suspend fun update(entity: TaskEntity)

    @Query("UPDATE tasks SET isCompleted = :isCompleted, completedAtEpochMillis = :completedAtEpochMillis WHERE id = :id")
    suspend fun setCompleted(id: Long, isCompleted: Boolean, completedAtEpochMillis: Long?)

    @Query("DELETE FROM tasks WHERE id = :id")
    suspend fun delete(id: Long)
}
