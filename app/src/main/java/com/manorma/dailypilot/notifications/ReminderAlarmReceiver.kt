package com.manorma.dailypilot.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Fired by [android.app.AlarmManager] exactly when a task's due time arrives. */
class ReminderAlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val taskId = intent.getLongExtra(EXTRA_TASK_ID, -1L)
        val title = intent.getStringExtra(EXTRA_TITLE) ?: return
        val notes = intent.getStringExtra(EXTRA_NOTES)
        if (taskId < 0) return

        NotificationHelper.ensureChannel(context)
        NotificationHelper.showTaskReminder(context, taskId, title, notes)
    }

    companion object {
        const val EXTRA_TASK_ID = "extra_task_id"
        const val EXTRA_TITLE = "extra_title"
        const val EXTRA_NOTES = "extra_notes"
    }
}
