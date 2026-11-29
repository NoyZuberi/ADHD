package com.adhd.focus

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import java.time.LocalDate
import java.time.format.DateTimeFormatter

object Notifier {
    const val CH_TASKS = "tasks"
    const val CH_NUDGE = "nudge"
    const val CH_MONITOR = "monitor"

    const val TAG_TASK = "task"
    const val ID_MONITOR = 1
    const val ID_NUDGE = 2

    private const val GROUP_TASKS = "com.adhd.focus.TODAY"

    fun createChannels(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CH_TASKS, "משימות להיום", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "המשימות של היום, מוצמדות למסך הנעילה עד שמסמנים אותן כבוצעו"
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                setSound(null, null)
                enableVibration(false)
                setShowBadge(true)
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_NUDGE, "תזכורת מרשתות חברתיות", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "קופצת אחרי רבע שעה ב-Instagram, X או TikTok"
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_MONITOR, "שירות רקע", NotificationManager.IMPORTANCE_MIN).apply {
                description = "נדרשת על ידי אנדרואיד כדי שהאפליקציה תמשיך לפעול ברקע"
                setShowBadge(false)
            }
        )
    }

    private fun canNotify(ctx: Context) =
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED

    private fun openAppIntent(ctx: Context): PendingIntent =
        PendingIntent.getActivity(
            ctx, 0,
            Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    private fun broadcast(ctx: Context, action: String, taskId: Int): PendingIntent =
        PendingIntent.getBroadcast(
            ctx, action.hashCode() * 31 + taskId,
            Intent(ctx, TaskActionReceiver::class.java).setAction(action).putExtra(TaskActionReceiver.EXTRA_ID, taskId),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    private val dateFmt = DateTimeFormatter.ofPattern("d/M")

    /**
     * One ongoing notification per active task (due today or overdue, not done).
     * Each one has a "done" button that works straight from the lock screen.
     * Notifications for tasks that are done / not yet due are removed.
     */
    @Synchronized
    fun syncTaskNotifications(ctx: Context) {
        if (!canNotify(ctx)) return
        val nm = ctx.getSystemService(NotificationManager::class.java)
        val today = LocalDate.now()
        val active = TaskRepository.activeToday(today)
        val activeIds = active.map { it.id }.toSet()

        nm.activeNotifications
            .filter { it.tag == TAG_TASK && it.id !in activeIds }
            .forEach { nm.cancel(TAG_TASK, it.id) }

        active.forEachIndexed { index, task -> nm.notify(TAG_TASK, task.id, buildTask(ctx, task, today, index)) }

        if (active.isEmpty()) {
            nm.cancel(TAG_TASK, 0)
        } else {
            // Group summary, so the tasks are shown together on the lock screen.
            val summary = NotificationCompat.Builder(ctx, CH_TASKS)
                .setSmallIcon(R.drawable.ic_task)
                .setContentTitle("${active.size} משימות להיום")
                .setStyle(NotificationCompat.InboxStyle().also { s -> active.take(6).forEach { s.addLine("• ${it.title}") } })
                .setGroup(GROUP_TASKS)
                .setGroupSummary(true)
                .setOngoing(true)
                .setSilent(true)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setContentIntent(openAppIntent(ctx))
                .build()
            nm.notify(TAG_TASK, 0, summary)
        }
    }

    private fun buildTask(ctx: Context, task: Task, today: LocalDate, index: Int): Notification {
        val subtitle = if (task.isOverdue(today)) "⚠️ נדחתה מ-${task.date.format(dateFmt)}" else "להיום"
        return NotificationCompat.Builder(ctx, CH_TASKS)
            .setSmallIcon(R.drawable.ic_task)
            .setContentTitle(task.title)
            .setContentText(subtitle)
            .setGroup(GROUP_TASKS)
            .setSortKey("%04d".format(index))
            .setOngoing(true)                 // can't be swiped away
            .setAutoCancel(false)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)  // full text on the lock screen
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setContentIntent(openAppIntent(ctx))
            // Android 14+ lets users swipe away "ongoing" notifications while unlocked;
            // if that happens we simply post it again.
            .setDeleteIntent(broadcast(ctx, TaskActionReceiver.ACTION_REPOST, task.id))
            .addAction(0, "✓ בוצע", broadcast(ctx, TaskActionReceiver.ACTION_DONE, task.id))
            .build()
    }

    fun monitorNotification(ctx: Context): Notification =
        NotificationCompat.Builder(ctx, CH_MONITOR)
            .setSmallIcon(R.drawable.ic_task)
            .setContentTitle("פוקוס פועל ברקע")
            .setContentText("שומר על המשימות במסך הנעילה")
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setVisibility(NotificationCompat.VISIBILITY_SECRET)
            .setOngoing(true)
            .setContentIntent(openAppIntent(ctx))
            .build()

    /** The "you've been scrolling for 15 minutes" pop-up. */
    fun showNudge(ctx: Context, appName: String, minutes: Long, task: Task?) {
        if (!canNotify(ctx)) return
        val nm = ctx.getSystemService(NotificationManager::class.java)
        val b = NotificationCompat.Builder(ctx, CH_NUDGE)
            .setSmallIcon(R.drawable.ic_task)
            .setContentTitle("כבר $minutes דקות ב-$appName 👀")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .setContentIntent(openAppIntent(ctx))
        if (task != null) {
            b.setContentText("אולי במקום זה: ${task.title}?")
                .setStyle(NotificationCompat.BigTextStyle().bigText("אולי במקום זה: ${task.title}?\nזה הזמן לסמן עוד וי אחד 💪"))
                .addAction(0, "✓ עשיתי את זה", broadcast(ctx, TaskActionReceiver.ACTION_DONE_FROM_NUDGE, task.id))
                .addAction(0, "משימה אחרת", broadcast(ctx, TaskActionReceiver.ACTION_OTHER_TASK, task.id))
        } else {
            b.setContentText("אין משימות פתוחות להיום — אולי הפסקה קטנה מהמסך? 🙂")
        }
        nm.notify(ID_NUDGE, b.build())
    }

    fun cancelNudge(ctx: Context) =
        ctx.getSystemService(NotificationManager::class.java).cancel(ID_NUDGE)
}
