package com.prayertimes.aod.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/**
 * Persisted ring buffer of the last 30 AOD lifecycle/trigger events.
 * Stored in SharedPreferences so diagnostics survive process death.
 */
object AodEventLog {

    private const val PREFS_NAME = "prayer_aod_event_log"
    private const val KEY_EVENTS = "events_ring"
    private const val MAX_EVENTS = 30
    private const val DELIMITER = "\n"

    private val timeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss")
    private val _events = MutableStateFlow<List<String>>(emptyList())
    val events: StateFlow<List<String>> = _events.asStateFlow()

    @Volatile
    private var initialized = false

    fun init(context: Context) {
        if (!initialized) {
            synchronized(this) {
                if (!initialized) {
                    _events.value = readFromDisk(context)
                    initialized = true
                }
            }
        }
    }

    fun reload(context: Context) {
        synchronized(this) {
            _events.value = readFromDisk(context)
            initialized = true
        }
    }

    fun log(context: Context, event: String) {
        writeEvent(context, event, synchronous = false)
    }

    fun logSync(context: Context, event: String) {
        writeEvent(context, event, synchronous = true)
    }

    private fun writeEvent(context: Context, event: String, synchronous: Boolean) {
        val now = LocalTime.now().format(timeFormatter)
        val entry = "$now | $event"
        synchronized(this) {
            val current = if (initialized) _events.value else readFromDisk(context)
            val updated = (current + entry).takeLast(MAX_EVENTS)
            _events.value = updated
            initialized = true
            val editor = context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_EVENTS, updated.joinToString(DELIMITER))
            if (synchronous) {
                editor.commit()
            } else {
                editor.apply()
            }
        }
    }

    fun clear(context: Context) {
        synchronized(this) {
            _events.value = emptyList()
            initialized = true
            context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .remove(KEY_EVENTS)
                .apply()
        }
    }

    private fun readFromDisk(context: Context): List<String> {
        val raw = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_EVENTS, "")
            .orEmpty()
        if (raw.isBlank()) return emptyList()
        return raw.split(DELIMITER).filter { it.isNotBlank() }.takeLast(MAX_EVENTS)
    }
}
