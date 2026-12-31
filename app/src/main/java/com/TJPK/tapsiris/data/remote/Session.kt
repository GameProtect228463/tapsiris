package com.TJPK.tapsiris.data.remote

import android.content.Context
import com.TJPK.tapsiris.data.local.UserProfile
import com.TJPK.tapsiris.data.local.UserRole
import kotlinx.coroutines.*
import org.json.JSONObject
import java.net.URL
import javax.net.ssl.HttpsURLConnection

class LicenseDenied : Exception()

object Session {
    private data class Tokens(val access: String, val refresh: String, val until: Long)
    @Volatile private var tokens: Tokens? = null
    private val refreshLock = Any()

    private fun post(path: String, body: JSONObject, bearer: String? = null): JSONObject {
        val url = URL(ServerConfig().serverUrl + "/auth/" + path)
        require(url.protocol == "https" && url.userInfo == null)
        val conn = url.openConnection() as HttpsURLConnection
        try {
            conn.instanceFollowRedirects = false
            conn.connectTimeout = 8000
            conn.readTimeout = 10000
            conn.requestMethod = "POST"
            if (bearer != null) conn.setRequestProperty("Authorization", "Bearer $bearer")
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json")
            conn.outputStream.use { it.write(body.toString().toByteArray()) }
            if (conn.responseCode == 402) throw LicenseDenied()
            if (conn.responseCode == 403) throw SecurityException()
            check(conn.responseCode == 200)
            return JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
        } finally {
            conn.disconnect()
        }
    }

    private fun parse(json: JSONObject) = Tokens(
        json.getString("accessToken").also { require(it.isNotBlank()) },
        json.getString("refreshToken").also { require(it.isNotBlank()) },
        System.currentTimeMillis() + json.getLong("expiresIn") * 1000
    )

    // Called by the HTTP client on Dispatchers.IO only.
    fun access(): String = synchronized(refreshLock) {
        val old = checkNotNull(tokens)
        if (old.until > System.currentTimeMillis() + 10000) {
            old.access
        } else {
            renew(old)
        }
    }

    private fun renew(old: Tokens): String {
        val next = parse(post("refresh", JSONObject().put("refreshToken", old.refresh)))
        synchronized(this) {
            check(tokens === old)
            tokens = next
        }
        return next.access
    }

    suspend fun nonce() = withContext(Dispatchers.IO) {
        post("nonce", JSONObject()).getString("nonce").also { require(it.isNotBlank()) }
    }

    suspend fun login(login: String, password: String) =
        exchange("login", JSONObject().put("login", login.trim()).put("password", password))

    suspend fun link(token: String) = withContext(Dispatchers.IO) {
        post("google/link", JSONObject().put("idToken", token), access())
    }

    suspend fun google(token: String) = exchange("google", JSONObject().put("idToken", token))

    private suspend fun exchange(path: String, body: JSONObject) = withContext(Dispatchers.IO) {
        runCatching {
            val json = post(path, body)
            val profile = UserProfile(
                json.getString("fullName"), json.getString("login"),
                UserRole.entries.single { it.code == json.getString("role") },
                json.optString("groupName"), json.optString("groupId"), json.optString("department")
            )
            require(profile.role != UserRole.STUDENT || profile.groupId.isNotBlank())
            ensureActive()
            tokens = parse(json)
            profile
        }
    }

    @Synchronized fun logout(context: Context, scope: CoroutineScope) {
        val old = tokens ?: return
        tokens = null
        scope.launch(Dispatchers.IO) {
            runCatching { post("logout", JSONObject().put("refreshToken", old.refresh)) }
        }
        scope.launch { runCatching { GoogleSignIn.clear(context) } }
    }
}
