package com.custom.jarvis

import android.content.Context
import android.content.Intent
import java.text.SimpleDateFormat
import java.util.*

object JarvisLogger {

    const val ACTION_LOG_UPDATED = "com.custom.jarvis.LOG_UPDATED"
    private val logs = mutableListOf<String>()
    private val timeFormat = SimpleDateFormat("HH:mm:ss", Locale.getDefault())

    @Synchronized
    fun log(context: Context?, tag: String, message: String) {
        val stamp = timeFormat.format(Date())
        val entry = "[$stamp] [$tag] $message"
        logs.add(entry)
        if (logs.size > 200) {
            logs.removeAt(0)
        }
        context?.sendBroadcast(Intent(ACTION_LOG_UPDATED))
    }

    @Synchronized
    fun getAll(): List<String> = logs.toList()

    @Synchronized
    fun clear(context: Context?) {
        logs.clear()
        context?.sendBroadcast(Intent(ACTION_LOG_UPDATED))
    }
}
