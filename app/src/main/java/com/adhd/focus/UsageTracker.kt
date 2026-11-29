package com.adhd.focus

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Build
import android.os.Process

/**
 * Works out how long the user has been continuously using a social app,
 * using Android's usage-events log (needs the "Usage access" permission).
 */
object UsageTracker {
    /** Package name -> name shown in the pop-up. Add apps here to watch them too. */
    val SOCIAL_APPS = mapOf(
        "com.instagram.android" to "Instagram",
        "com.twitter.android" to "X (טוויטר)",
        "com.zhiliaoapp.musically" to "TikTok",
        "com.ss.android.ugc.trill" to "TikTok",
    )

    /** Leaving for less than this (e.g. to answer a message) doesn't reset the timer. */
    private const val MAX_GAP_MS = 60_000L
    private const val LOOKBACK_MS = 3 * 60 * 60 * 1000L

    data class Session(val startMs: Long, val packageName: String) {
        val appName get() = SOCIAL_APPS[packageName] ?: packageName
    }

    fun hasPermission(ctx: Context): Boolean {
        val ops = ctx.getSystemService(AppOpsManager::class.java)
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName)
        } else {
            @Suppress("DEPRECATION")
            ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName)
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    /** The social session that is going on right now, or null if no social app is in front. */
    @Suppress("DEPRECATION") // MOVE_TO_FOREGROUND/BACKGROUND == ACTIVITY_RESUMED/PAUSED, available from API 21
    fun currentSession(ctx: Context, now: Long = System.currentTimeMillis()): Session? {
        if (!hasPermission(ctx)) return null
        val usm = ctx.getSystemService(UsageStatsManager::class.java)
        val events = usm.queryEvents(now - LOOKBACK_MS, now)
        val e = UsageEvents.Event()

        var sessionStart: Long? = null   // start of the current run of social use
        var lastEnd = 0L                 // when social use was last interrupted
        var openPkg: String? = null      // social activity in front right now
        var openClass: String? = null

        fun close(ts: Long) {
            if (openPkg != null) { lastEnd = ts; openPkg = null; openClass = null }
        }

        while (events.hasNextEvent()) {
            events.getNextEvent(e)
            when (e.eventType) {
                UsageEvents.Event.MOVE_TO_FOREGROUND -> {
                    if (e.packageName in SOCIAL_APPS) {
                        if (openPkg == null && (sessionStart == null || e.timeStamp - lastEnd > MAX_GAP_MS)) {
                            sessionStart = e.timeStamp
                        }
                        openPkg = e.packageName
                        openClass = e.className
                    } else {
                        close(e.timeStamp)
                    }
                }
                UsageEvents.Event.MOVE_TO_BACKGROUND -> {
                    if (e.packageName == openPkg && e.className == openClass) close(e.timeStamp)
                }
                UsageEvents.Event.SCREEN_NON_INTERACTIVE -> close(e.timeStamp)
            }
        }
        val pkg = openPkg ?: return null
        return Session(sessionStart ?: now, pkg)
    }
}
