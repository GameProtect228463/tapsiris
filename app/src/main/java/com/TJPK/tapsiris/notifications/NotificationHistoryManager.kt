
package com.TJPK.tapsiris.notifications

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class NotificationHistoryItem(
    val title: String,
    val body: String,
    val type: String,
    val timestamp: Long,
    val isRead: Boolean = false
)

object NotificationHistoryManager {

    private const val PREFS_NAME = "notification_history"
    private const val HISTORY_KEY = "history"
    private const val MAX_HISTORY_SIZE = 50

    fun add(
        context: Context,
        title: String,
        body: String,
        type: String
    ) {
        val items = getAll(context).toMutableList()

        items.add(
            0,
            NotificationHistoryItem(
                title = title,
                body = body,
                type = type,
                timestamp = System.currentTimeMillis()
            )
        )

        save(context, items)
    }

    fun getAll(context: Context): List<NotificationHistoryItem> {
        val prefs = context.getSharedPreferences(
            PREFS_NAME,
            Context.MODE_PRIVATE
        )

        val json = prefs.getString(HISTORY_KEY, null)
            ?: return emptyList()

        return try {
            val jsonArray = JSONArray(json)
            val result = mutableListOf<NotificationHistoryItem>()

            for (i in 0 until jsonArray.length()) {
                val item = jsonArray.getJSONObject(i)

                result.add(
                    NotificationHistoryItem(
                        title = item.optString("title"),
                        body = item.optString("body"),
                        type = item.optString("type"),
                        timestamp = item.optLong("timestamp"),
                        isRead = item.optBoolean("isRead", false)
                    )
                )
            }

            result
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun save(
        context: Context,
        items: List<NotificationHistoryItem>
    ) {
        val jsonArray = JSONArray()

        items.take(MAX_HISTORY_SIZE).forEach { item ->
            val jsonObject = JSONObject().apply {
                put("title", item.title)
                put("body", item.body)
                put("type", item.type)
                put("timestamp", item.timestamp)
                put("isRead", item.isRead)
            }

            jsonArray.put(jsonObject)
        }

        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(HISTORY_KEY, jsonArray.toString())
            .apply()
    }

    fun markAsRead(
        context: Context,
        timestamp: Long
    ) {
        val items = getAll(context).map { item ->
            if (item.timestamp == timestamp) {
                item.copy(isRead = true)
            } else {
                item
            }
        }

        save(context, items)
    }

    fun markAllAsRead(context: Context) {
        val items = getAll(context).map {
            it.copy(isRead = true)
        }

        save(context, items)
    }

    fun getUnreadCount(context: Context): Int {
        return getAll(context).count { !it.isRead }
    }

    fun delete(
        context: Context,
        timestamp: Long
    ) {
        val items = getAll(context).filter {
            it.timestamp != timestamp
        }

        save(context, items)
    }

    fun clear(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(HISTORY_KEY)
            .apply()
    }
}
