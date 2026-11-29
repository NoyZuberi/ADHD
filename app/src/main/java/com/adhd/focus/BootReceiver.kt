package com.adhd.focus

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Restores the lock-screen tasks and the usage monitor after a reboot or app update. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        TaskRepository.init(context)
        Notifier.syncTaskNotifications(context)
        MonitorService.start(context)
    }
}
