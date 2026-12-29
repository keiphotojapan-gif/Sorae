package com.music.sorae.data.discovery

import com.music.sorae.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONObject
import java.util.concurrent.TimeUnit

internal object DiscoveryClient {
    private val client = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
        .callTimeout(16, TimeUnit.SECONDS).build()
    private val kinds = setOf("events", "charts", "genres", "recordings", "dna", "clips", "interview", "feature", "behind", "upcoming")
    suspend fun load(kind: String, params: Map<String, String> = emptyMap()): JSONObject = withContext(Dispatchers.IO) {
        require(kind in kinds)
        val base = BuildConfig.LISTEN_TOGETHER_SERVER.trim().trimEnd('/')
        val origin = base.toHttpUrlOrNull()
        if (origin == null || !origin.isHttps || origin.host.endsWith(".invalid") ||
            origin.username.isNotEmpty() || origin.password.isNotEmpty() || origin.query != null || origin.fragment != null)
            error("discovery_not_configured")
        val url = (base + "/api/discovery/" + kind).toHttpUrlOrNull()!!.newBuilder()
        params.forEach { (key, value) -> if (value.isNotBlank()) url.addQueryParameter(key, value) }
        client.newCall(Request.Builder().url(url.build()).get().build()).execute().use { response ->
            val data = runCatching { JSONObject(response.body?.string().orEmpty()) }.getOrNull()
            if (!response.isSuccessful) error(data?.optString("error")?.takeIf { it.isNotBlank() } ?: "provider_unavailable")
            data ?: error("provider_invalid_response")
        }
    }
}
internal fun JSONObject.discoveryItems(): List<JSONObject> =
    optJSONArray("items")?.let { array -> (0 until array.length()).mapNotNull { array.optJSONObject(it) } }.orEmpty()
internal fun discoveryFailure(e: Exception): String = when (e.message) {
    "musicbrainz_not_configured" -> "MusicBrainzの利用設定が必要です。"
    "ticketmaster_not_configured" -> "公演情報APIの利用設定が必要です。"
    "apple_music_not_configured" -> "Apple MusicのチャートAPIの利用設定が必要です。"
    "youtube_not_configured" -> "公式Clipsの動画APIの利用設定が必要です。"
    "editorial_not_configured" -> "公式情報の掲載データがまだ設定されていません。"
    "discovery_not_configured" -> "Soraeの情報サーバーが未設定です。"
    "provider_rate_limit" -> "情報取得の回数制限に達しました。少し時間をおいて再試行してください。"
    "invalid_query" -> "検索条件を確認してください。"
    else -> "情報を取得できませんでした。サーバーの設定や接続をご確認ください。"
}
