package com.TJPK.tapsiris.data.repository

import com.TJPK.tapsiris.data.remote.ServerConfig
import com.TJPK.tapsiris.data.remote.Session
import com.TJPK.tapsiris.domain.model.*
import com.TJPK.tapsiris.domain.repository.StudyRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.URL
import java.net.URLEncoder
import javax.net.ssl.HttpsURLConnection

class StudyConflict : Exception()

object StudyApi : StudyRepository {
    private suspend fun request(path: String, body: JSONObject? = null) = withContext(Dispatchers.IO) {
        val url = URL(ServerConfig().serverUrl + "/" + path)
        require(url.protocol == "https" && url.userInfo == null)
        val conn = url.openConnection() as HttpsURLConnection
        try {
            conn.instanceFollowRedirects = false
            conn.connectTimeout = 8000
            conn.readTimeout = 10000
            conn.setRequestProperty("Authorization", "Bearer " + Session.access())
            if (body != null) {
                conn.doOutput = true
                conn.requestMethod = "POST"
                conn.setRequestProperty("Content-Type", "application/json")
                conn.outputStream.use { it.write(body.toString().toByteArray()) }
            }
            if (conn.responseCode == 409) throw StudyConflict()
            check(conn.responseCode == 200)
            conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    private fun JSONArray.strings() = List(length()) { getString(it) }

    override suspend fun list(group: String, section: Section): List<StudyItem> {
        val rows = JSONArray(request(section.path + "?groupId=" + URLEncoder.encode(group, "UTF-8")))
        return List(rows.length()) { i ->
            val row = rows.getJSONObject(i)
            StudyItem(row.getString("id"), row.getLong("version"), row.getString("title"),
                row.getString("details"), row.getString("status"),
                row.getJSONArray("actions").strings().map { StudyAction.valueOf(it) },
                row.optJSONArray("choices")?.strings().orEmpty(), row.optString("link"))
        }
    }

    override suspend fun submit(group: String, command: StudyCommand) {
        require(command.action in command.item.actions)
        request(command.action.path, JSONObject().apply {
            put("groupId", group)
            put("id", command.item.id)
            put("version", command.item.version)
            put("requestId", command.requestId)
            put("action", command.action.name)
            put("value", if (command.action == StudyAction.APPROVE) command.item.details else command.value)
            put("note", command.note)
        })
    }
}
