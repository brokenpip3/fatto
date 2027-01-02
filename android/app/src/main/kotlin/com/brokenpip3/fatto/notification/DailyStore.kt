package com.brokenpip3.fatto.notification

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import org.json.JSONArray
import java.io.IOException
import java.time.LocalDate

internal class NotificationStorageException : IOException("Unable to persist daily notification state")

internal class DailyStore(
    val prefs: SharedPreferences,
    private val commit: (SharedPreferences.Editor) -> Boolean = { it.commit() },
) {
    constructor(context: Context) : this(context.getSharedPreferences("daily_notification_runtime", Context.MODE_PRIVATE))

    val events: List<String>
        get() =
            runCatching {
                val array = JSONArray(prefs.getString("history", "[]"))
                List(minOf(30, array.length())) { array.getString(it) }
            }.getOrDefault(emptyList())

    val completed: Set<LocalDate>
        get() =
            prefs.getStringSet("completed", emptySet()).orEmpty().mapNotNull {
                runCatching { LocalDate.parse(it) }.getOrNull()
            }.toSet()

    fun record(
        event: String,
        scheduled: Boolean = false,
        change: SharedPreferences.Editor.() -> Unit = {},
    ) = synchronized(prefs) {
        val history = JSONArray((listOf(event) + events).take(30))
        val editor = prefs.edit().putString("history", history.toString())
        if (scheduled) editor.putString("lastScheduled", event)
        val stored = persist(editor.apply(change))
        if (scheduled && !stored) throw NotificationStorageException()
        stored
    }

    fun beginAttempt(
        start: Long,
        previous: Long,
    ) {
        val editor = prefs.edit().putLong("started", start).putBoolean("recovering", previous != 0L)
        if (!persist(editor)) {
            // SharedPreferences can change in memory even when its disk write fails.
            // A retry must not mistake this unposted attempt for an interrupted post.
            persist(prefs.edit().putLong("started", previous).remove("recovering"))
            throw NotificationStorageException()
        }
    }

    fun saveState(editor: SharedPreferences.Editor) {
        if (!persist(editor)) throw NotificationStorageException()
    }

    fun clear() =
        synchronized(prefs) {
            persist(prefs.edit().remove("history").remove("lastScheduled"))
        }

    private fun persist(editor: SharedPreferences.Editor): Boolean {
        val stored =
            try {
                commit(editor)
            } catch (_: IllegalStateException) {
                false
            }
        if (!stored) Log.w("DailyStore", "Unable to save notification data")
        return stored
    }
}
