package com.music.sorae.data.social

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.music.sorae.BuildConfig
import com.music.sorae.auth.EncryptedPrefs
import com.music.sorae.data.model.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/** Social credentials never enter the YouTube cookie jar or custom Jam servers. */
internal class SocialClient(context: Context, musicAccount: String?) {
    private val store = EncryptedPrefs.openSecure(context.applicationContext, "sorae_social_secure")
    private val key = "session_" + MessageDigest.getInstance("SHA-256")
        .digest((musicAccount ?: "standalone").toByteArray()).joinToString("") { "%02x".format(it) }
    var token by mutableStateOf(store?.getString(key, null))
        private set
    var me by mutableStateOf<JSONObject?>(null)
        private set

    private fun base(): String {
        val raw = BuildConfig.LISTEN_TOGETHER_SERVER.trim().trimEnd('/')
        require(raw.startsWith("https://") && !raw.endsWith(".invalid")) { "social_not_configured" }
        return raw
    }
    suspend fun clientId(): String = transport(Request.Builder().url(base() + "/api/social/config").get().build())
        .getString("clientId")

    suspend fun login(idToken: String) {
        val result = call("login", JSONObject().put("token", idToken), authenticated = false)
        val value = result.getString("token")
        store?.edit()?.putString(key, value)?.apply()
        token = value
        me = result.getJSONObject("me")
    }
    suspend fun restore() {
        if (token != null) me = call("me").getJSONObject("me")
    }
    suspend fun update(data: JSONObject) {
        me = call("update", data).getJSONObject("me")
    }
    private fun clear() {
        store?.edit()?.remove(key)?.apply()
        token = null
        me = null
    }
    suspend fun logout() {
        try { if (token != null) call("logout") } finally { clear() }
    }
    suspend fun deleteAccount() { call("delete_account"); clear() }

    suspend fun call(action: String, data: JSONObject = JSONObject(), authenticated: Boolean = true): JSONObject {
        val sentToken = token
        val request = Request.Builder().url(base() + "/api/social")
            .post(data.put("action", action).toString().toRequestBody("application/json".toMediaType()))
            .apply { if (authenticated) header("Authorization", "Bearer " + (sentToken ?: error("sign_in_required"))) }
            .build()
        try {
            val result = transport(request)
            if (authenticated && token != sentToken) error("sign_in_required")
            return result
        } catch (e: SocialFailure) {
            if (authenticated && e.status == 401 && token == sentToken) clear()
            throw e
        }
    }

    /** Send only a fixed cue and language to our configured authenticated backend.
     * The existing social token is never forwarded to Gemini by the server. */
    suspend fun geminiDjIntro(cue: String, language: String): String {
        require(cue in setOf("personal", "morning", "afternoon", "evening", "night", "favorites", "unplayed", "recent"))
        require(language == "ja" || language == "en")
        val sentToken = token ?: error("sign_in_required")
        val origin = base().toHttpUrlOrNull() ?: error("social_not_configured")
        require(origin.isHttps && origin.username.isEmpty() && origin.password.isEmpty() &&
            origin.query == null && origin.fragment == null && origin.encodedPath == "/")
        val request = Request.Builder().url(origin.newBuilder().addPathSegments("api/intelligence/dj").build())
            .header("Authorization", "Bearer " + sentToken)
            .post(JSONObject().put("cue",cue).put("language",language).toString()
                .toRequestBody("application/json".toMediaType())).build()
        val result = transport(request)
        if (token != sentToken) error("sign_in_required")
        require(result.optString("source") == "gemini")
        return result.getString("intro").trim().also { require(it.length in 4..160) }
    }

    private suspend fun transport(request: Request): JSONObject = withContext(Dispatchers.IO) {
        http.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            val value = runCatching { JSONObject(body) }.getOrNull()
            if (!response.isSuccessful) throw SocialFailure(response.code, value?.optString("error") ?: "connection_failed")
            value ?: error("invalid_response")
        }
    }

    companion object {
        // Never redirect an authorization header, nor share an authenticated YouTube client.
        private val http = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
            .callTimeout(15, TimeUnit.SECONDS).build()
    }
}
internal class SocialFailure(val status: Int, code: String) : Exception(code)

internal fun JSONObject.objects(key: String): List<JSONObject> =
    optJSONArray(key)?.let { list -> (0 until list.length()).mapNotNull { list.optJSONObject(it) } }.orEmpty()
internal fun List<JSONObject>.socialArray(): JSONArray = JSONArray().also { arr -> forEach { arr.put(it) } }
internal fun Song.socialTrack(): JSONObject? = videoId.takeIf { it.matches(Regex("[A-Za-z0-9_-]{11}")) }
    ?.let { JSONObject().put("id", it).put("title", title).put("artist", artist) }
internal fun JSONObject.socialSong(): Song? {
    val id = optString("id")
    if (!id.matches(Regex("[A-Za-z0-9_-]{11}"))) return null
    return Song(videoId = id, title = optString("title"), artist = optString("artist"),
        thumbnailUrl = "https://i.ytimg.com/vi/$id/hqdefault.jpg")
}
internal fun socialErrorText(e: Exception): String = when (e.message) {
    "social_not_configured" -> "Soraeの交流サーバーはまだ設定されていません。"
    "sign_in_required", "google_verification_failed" -> "Googleでの認証が必要です。再ログインしてください。"
    "handle_taken" -> "このSorae IDはすでに使用されています。"
    "invalid_profile" -> "IDは英小文字・数字・_の3〜24文字、名前は必須です。"
    "not_allowed" -> "公開設定またはフォロー状態により利用できません。"
    "rate_limit" -> "操作が多すぎます。少し時間をおいて再試行してください。"
    "storage_unavailable", "capacity", "message_limit", "follow_limit" -> "サーバーの保存上限または保存エラーです。"
    else -> "接続または操作に失敗しました。もう一度お試しください。"
}
