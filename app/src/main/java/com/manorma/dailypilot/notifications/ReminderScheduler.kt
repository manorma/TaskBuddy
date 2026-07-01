package com.manorma.dailypilot.notifications

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.manorma.dailypilot.domain.model.Task
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Schedules/cancels exact alarms for tasks with a due time. Kept intentionally simple
 * (one alarm per task, fired by [ReminderAlarmReceiver]) rather than a foreground service,
 * since reminders are lightweight, occasional events, not continuous work.
 */
@Singleton
class ReminderScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val alarmManager: AlarmManager
        get() = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

    fun scheduleIfNeeded(task: Task) {
        val dueAt = task.dueAt ?: return cancel(task.id)
        if (task.isCompleted || dueAt.isBefore(Instant.now())) return cancel(task.id)

        val pendingIntent = buildPendingIntent(task)
        runCatching {
            alarmManager.setExactAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                dueAt.toEpochMilli(),
                pendingIntent,
            )
        }
    }

    fun cancel(taskId: Long) {
        val intent = Intent(context, ReminderAlarmReceiver::class.java)
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            taskId.toInt(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        alarmManager.cancel(pendingIntent)
    }

    private fun buildPendingIntent(task: Task): PendingIntent {
        val intent = Intent(context, ReminderAlarmReceiver::class.java).apply {
            putExtra(ReminderAlarmReceiver.EXTRA_TASK_ID, task.id)
            putExtra(ReminderAlarmReceiver.EXTRA_TITLE, task.title)
            putExtra(ReminderAlarmReceiver.EXTRA_NOTES, task.notes)
        }
        return PendingIntent.getBroadcast(
            context,
            task.id.toInt(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}
