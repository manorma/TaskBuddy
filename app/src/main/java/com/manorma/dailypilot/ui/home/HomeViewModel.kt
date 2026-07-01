package com.manorma.dailypilot.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.manorma.dailypilot.domain.model.Task
import com.manorma.dailypilot.domain.usecase.CompleteTaskUseCase
import com.manorma.dailypilot.domain.usecase.CreateTaskUseCase
import com.manorma.dailypilot.domain.usecase.DeleteTaskUseCase
import com.manorma.dailypilot.domain.usecase.ObserveTasksUseCase
import com.manorma.dailypilot.notifications.ReminderScheduler
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class HomeViewModel @Inject constructor(
    observeTasksUseCase: ObserveTasksUseCase,
    private val createTaskUseCase: CreateTaskUseCase,
    private val completeTaskUseCase: CompleteTaskUseCase,
    private val deleteTaskUseCase: DeleteTaskUseCase,
    private val reminderScheduler: ReminderScheduler,
) : ViewModel() {

    val tasks: StateFlow<List<Task>> = observeTasksUseCase(onlyPending = false)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun quickAddTask(title: String) {
        addTask(title)
    }

    fun addTask(title: String, notes: String? = null, dueAt: java.time.Instant? = null) {
        if (title.isBlank()) return
        viewModelScope.launch {
            val task = createTaskUseCase(title = title, notes = notes, dueAt = dueAt)
            reminderScheduler.scheduleIfNeeded(task)
        }
    }

    fun toggleCompleted(task: Task) {
        viewModelScope.launch {
            val newCompleted = !task.isCompleted
            completeTaskUseCase(task.id, newCompleted)
            if (newCompleted) reminderScheduler.cancel(task.id) else reminderScheduler.scheduleIfNeeded(task)
        }
    }

    fun deleteTask(task: Task) {
        viewModelScope.launch {
            deleteTaskUseCase(task.id)
            reminderScheduler.cancel(task.id)
        }
    }
}
