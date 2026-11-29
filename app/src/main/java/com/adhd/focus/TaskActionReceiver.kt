package com.adhd.focus

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Handles notification buttons. Broadcast actions run without unlocking the
 * phone, so tasks can be marked done straight from the lock screen.
 */
class TaskActionReceiver : BroadcastReceiver() {
    companion object {
        const val EXTRA_ID = "task_id"
        const val ACTION_DONE = "com.adhd.focus.DONE"
        const val ACTION_DONE_FROM_NUDGE = "com.adhd.focus.DONE_FROM_NUDGE"
        const val ACTION_OTHER_TASK = "com.adhd.focus.OTHER_TASK"
        const val ACTION_REPOST = "com.adhd.focus.REPOST"
    }

    override fun onReceive(context: Context, intent: Intent) {
        TaskRepository.init(context)
        val id = intent.getIntExtra(EXTRA_ID, -1)
        when (intent.action) {
            ACTION_DONE -> TaskRepository.setDone(id, true)
            ACTION_DONE_FROM_NUDGE -> {
                TaskRepository.setDone(id, true)
                Notifier.cancelNudge(context)
            }
            ACTION_OTHER_TASK -> {
                val others = TaskRepository.activeToday().filter { it.id != id }
                val current = TaskRepository.get(id)
                val next = others.randomOrNull() ?: current
                val minutes = MonitorService.lastSessionMinutes(context)
                Notifier.showNudge(context, MonitorService.lastAppName(context), minutes, next)
            }
            ACTION_REPOST -> Unit // handled by the sync below
        }
        Notifier.syncTaskNotifications(context)
    }
}
