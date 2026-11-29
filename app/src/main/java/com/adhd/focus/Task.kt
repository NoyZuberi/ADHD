package com.adhd.focus

import java.time.LocalDate

data class Task(
    val id: Int,
    val title: String,
    /** The day the task belongs to. "Today" tasks simply get today's date. */
    val date: LocalDate,
    val done: Boolean = false,
    val doneAt: Long? = null,
) {
    /** Due today or earlier and not done yet: these stay on the lock screen. */
    fun isActive(today: LocalDate = LocalDate.now()): Boolean = !done && !date.isAfter(today)
    fun isOverdue(today: LocalDate = LocalDate.now()): Boolean = !done && date.isBefore(today)
}
