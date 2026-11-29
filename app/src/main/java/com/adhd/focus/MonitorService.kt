package com.adhd.focus

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.time.LocalDate

/**
 * Runs in the background:
 *  - once a minute checks whether a social app has been open for 15+ minutes
 *    and, if so, pops up one of today's tasks;
 *  - at midnight refreshes the lock screen so tasks dated for the new day appear.
 */
class MonitorService : Service() {
    companion object {
        const val THRESHOLD_MIN = 15L
        private const val CHECK_EVERY_MS = 60_000L
        private const val PREFS = "monitor"

        fun start(ctx: Context) {
            try {
                ContextCompat.startForegroundService(ctx, Intent(ctx, MonitorService::class.java))
            } catch (e: Exception) {
                // Starting from the background can be refused on some Android versions;
                // it will be started next time the app is opened.
            }
        }

        fun lastSessionMinutes(ctx: Context): Long =
            ctx.getSharedPreferences(PREFS, MODE_PRIVATE).getLong("last_minutes", THRESHOLD_MIN)

        fun lastAppName(ctx: Context): String =
            ctx.getSharedPreferences(PREFS, MODE_PRIVATE).getString("last_app", "רשתות חברתיות")!!
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var loopStarted = false
    private var lastDate: LocalDate = LocalDate.now()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        ServiceCompat.startForeground(this, Notifier.ID_MONITOR, Notifier.monitorNotification(this), type)

        if (!loopStarted) {
            loopStarted = true
            scope.launch {
                while (isActive) {
                    tick()
                    delay(CHECK_EVERY_MS)
                }
            }
        }
        return START_STICKY
    }

    private fun tick() {
        val today = LocalDate.now()
        if (today != lastDate) {
            lastDate = today
            Notifier.syncTaskNotifications(this)
        }

        val now = System.currentTimeMillis()
        val session = UsageTracker.currentSession(this, now) ?: return
        val minutes = (now - session.startMs) / 60_000
        if (minutes < THRESHOLD_MIN) return

        // Nudge at 15, 30, 45... minutes of the same session, not every minute.
        val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
        val sameSession = prefs.getLong("nudge_session", -1) == session.startMs
        val nudgesSoFar = if (sameSession) prefs.getInt("nudge_count", 0) else 0
        if (minutes < THRESHOLD_MIN * (nudgesSoFar + 1)) return

        prefs.edit()
            .putLong("nudge_session", session.startMs)
            .putInt("nudge_count", nudgesSoFar + 1)
            .putLong("last_minutes", minutes)
            .putString("last_app", session.appName)
            .apply()

        val task = TaskRepository.activeToday().randomOrNull()
        Notifier.showNudge(this, session.appName, minutes, task)
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
