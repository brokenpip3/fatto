package com.brokenpip3.fatto.notification

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import org.json.JSONArray
import java.time.LocalDate

internal class DailyStore(val prefs: SharedPreferences) {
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
        check(editor.apply(change).commit())
    }

    fun clear() =
        synchronized(prefs) {
            prefs.edit(commit = true) {
                remove("history")
                remove("lastScheduled")
            }
        }
}
