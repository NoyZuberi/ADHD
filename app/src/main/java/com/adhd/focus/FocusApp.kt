package com.adhd.focus

import android.app.Application
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class FocusApp : Application() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        TaskRepository.init(this)
        Notifier.createChannels(this)
        // Every change to the task list (from the app or from the lock screen)
        // is mirrored to the lock-screen notifications.
        scope.launch {
            TaskRepository.tasks.collect { Notifier.syncTaskNotifications(this@FocusApp) }
        }
    }
}
