package com.manorma.dailypilot.notifications

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.manorma.dailypilot.domain.repository.TaskRepository
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.flow.first

/**
 * Safety net that re-schedules alarms for every still-pending, future-dated task —
 * run once after boot (device reboots clear all previously-set [android.app.AlarmManager]
 * alarms) and periodically in the background in case an alarm silently failed to fire.
 */
@HiltWorker
class ReminderRescheduleWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val taskRepository: TaskRepository,
    private val reminderScheduler: ReminderScheduler,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val pending = taskRepository.observePendingTasks().first()
        pending.filter { it.dueAt != null }.forEach { reminderScheduler.scheduleIfNeeded(it) }
        return Result.success()
    }

    companion object {
        const val UNIQUE_PERIODIC_WORK_NAME = "reminder_reschedule_periodic"
        const val UNIQUE_ONE_TIME_WORK_NAME = "reminder_reschedule_boot"
    }
}
