package com.manorma.dailypilot.data.local

import androidx.room.TypeConverter
import com.manorma.dailypilot.domain.model.Priority
import com.manorma.dailypilot.domain.model.TaskSource

class Converters {
    @TypeConverter
    fun fromPriority(value: Priority): String = value.name

    @TypeConverter
    fun toPriority(value: String): Priority = Priority.valueOf(value)

    @TypeConverter
    fun fromTaskSource(value: TaskSource): String = value.name

    @TypeConverter
    fun toTaskSource(value: String): TaskSource = TaskSource.valueOf(value)
}
