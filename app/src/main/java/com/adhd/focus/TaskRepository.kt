package com.adhd.focus

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.LocalDate

/** Stores tasks in a small JSON file in the app's private storage. */
object TaskRepository {
    private lateinit var file: File
    private val _tasks = MutableStateFlow<List<Task>>(emptyList())
    val tasks: StateFlow<List<Task>> = _tasks

    @Synchronized
    fun init(context: Context) {
        if (::file.isInitialized) return
        file = File(context.filesDir, "tasks.json")
        _tasks.value = load()
    }

    fun activeToday(today: LocalDate = LocalDate.now()): List<Task> =
        _tasks.value.filter { it.isActive(today) }.sortedWith(compareBy({ it.date }, { it.id }))

    fun get(id: Int): Task? = _tasks.value.firstOrNull { it.id == id }

    @Synchronized
    fun add(title: String, date: LocalDate) {
        val nextId = (_tasks.value.maxOfOrNull { it.id } ?: 0) + 1
        save(_tasks.value + Task(nextId, title.trim(), date))
    }

    @Synchronized
    fun setDone(id: Int, done: Boolean) {
        save(_tasks.value.map {
            if (it.id == id) it.copy(done = done, doneAt = if (done) System.currentTimeMillis() else null) else it
        })
    }

    @Synchronized
    fun delete(id: Int) = save(_tasks.value.filterNot { it.id == id })

    private fun save(list: List<Task>) {
        _tasks.value = list
        val arr = JSONArray()
        list.forEach { t ->
            arr.put(JSONObject().apply {
                put("id", t.id)
                put("title", t.title)
                put("date", t.date.toEpochDay())
                put("done", t.done)
                t.doneAt?.let { put("doneAt", it) }
            })
        }
        val tmp = File(file.parentFile, "tasks.json.tmp")
        tmp.writeText(arr.toString())
        tmp.renameTo(file)
    }

    private fun load(): List<Task> {
        if (!file.exists()) return emptyList()
        return try {
            val arr = JSONArray(file.readText())
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                Task(
                    id = o.getInt("id"),
                    title = o.getString("title"),
                    date = LocalDate.ofEpochDay(o.getLong("date")),
                    done = o.optBoolean("done"),
                    doneAt = if (o.has("doneAt")) o.getLong("doneAt") else null,
                )
            }
        } catch (e: Exception) {
            emptyList()
        }
    }
}
