package com.music.sorae.ui.screens

import android.content.Intent
import android.net.Uri
import android.provider.CalendarContract
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.music.sorae.data.discovery.*
import com.music.sorae.data.discovery.ReleaseReminders
import com.music.sorae.data.model.Song
import com.music.sorae.ui.components.PAGE_GUTTER
import com.music.sorae.ui.components.contentGlassPanel
import com.music.sorae.ui.components.PillSegmentedControl
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.time.LocalDate
import java.time.ZoneOffset

internal enum class DiscoveryMode(val label: String, val kind: String) {
    CLIPS("Clips", "clips"), EVENTS("Live Events", "events"),
    UPCOMING("Upcoming", "upcoming"), INTERVIEW("インタビュー", "interview"),
    FEATURE("特集", "feature"), CHARTS("Charts", "charts")
}
internal data class DiscoveryTarget(
    val artistId: String = "", val artistName: String = "",
    val initial: DiscoveryMode = DiscoveryMode.EVENTS,
)

private fun openOfficial(context: android.content.Context, raw: String) {
    val uri = Uri.parse(raw)
    if (uri.scheme != "https" || uri.host.isNullOrBlank() || uri.userInfo != null) return
    try { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
    catch (_: Exception) { Toast.makeText(context, "リンクを開けませんでした。", Toast.LENGTH_SHORT).show() }
}
@Composable private fun DiscoveryPanel(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = PAGE_GUTTER, vertical = 4.dp)
        .contentGlassPanel(RoundedCornerShape(18.dp), MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .40f))
        .padding(14.dp), verticalArrangement = Arrangement.spacedBy(7.dp), content = content)
}

@Composable
internal fun DiscoveryScreen(target: DiscoveryTarget) {
    val context = LocalContext.current
    // The unscoped Music Discovery entry is public events/charts only.
    // Artist editorial modes require a real artist identity.
    val modes = remember(target) {
        if (target.artistId.isBlank()) listOf(DiscoveryMode.EVENTS, DiscoveryMode.CHARTS)
        else DiscoveryMode.entries.filter { it != DiscoveryMode.CHARTS }
    }
    var mode by remember(target) { mutableStateOf(target.initial.takeIf { it in modes } ?: modes.first()) }
    var query by remember(target) { mutableStateOf(target.artistName) }
    var country by remember(target) { mutableStateOf("JP") }
    var city by remember(target) { mutableStateOf("") }
    var region by remember(target) { mutableStateOf("jp") }
    var genre by remember(target) { mutableStateOf("") }
    var genres by remember(target) { mutableStateOf<List<JSONObject>>(emptyList()) }
    var genreRequest by remember(target) { mutableIntStateOf(0) }
    var request by remember(target) { mutableIntStateOf(0) }
    var rows by remember(target) { mutableStateOf<List<JSONObject>>(emptyList()) }
    var source by remember(target) { mutableStateOf("") }
    var busy by remember(target) { mutableStateOf(false) }
    var error by remember(target) { mutableStateOf<String?>(null) }
    LaunchedEffect(target, mode, request) {
        rows = emptyList(); source = ""; busy = true; error = null
        try {
            val params = when (mode) {
                DiscoveryMode.EVENTS -> mapOf("q" to query, "country" to country, "city" to city)
                DiscoveryMode.CHARTS -> mapOf("region" to region, "genre" to genre)
                else -> mapOf("artist" to target.artistId)
            }
            val data = DiscoveryClient.load(mode.kind, params)
            rows = data.discoveryItems(); source = data.optString("source")
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { error = discoveryFailure(e) }
        finally { busy = false }
    }
    LaunchedEffect(target, genreRequest) {
        if (genreRequest == 0) return@LaunchedEffect
        try { genres = DiscoveryClient.load("genres", mapOf("region" to region)).discoveryItems() }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) { error = discoveryFailure(e) }
    }
    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 640.dp), contentPadding = PaddingValues(bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp)) {
        item {
            Text(target.artistName.ifBlank { "Music Discovery" }, style = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = PAGE_GUTTER, vertical = 8.dp))
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = PAGE_GUTTER),
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                modes.forEach { tab ->
                    FilterChip(selected = mode == tab, onClick = { mode = tab }, label = { Text(tab.label) })
                }
            }
        }
        if (mode == DiscoveryMode.EVENTS) item {
            DiscoveryPanel {
                OutlinedTextField(query, { query = it.take(120) }, label = { Text("アーティスト・公演名") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(country, { country = it.take(2).uppercase() }, label = { Text("国コード（JP、US、空欄は世界）") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(city, { city = it.take(80) }, label = { Text("都市（任意）") }, modifier = Modifier.fillMaxWidth())
                Button(onClick = { request++ }, enabled = !busy) { Text("公演を検索") }
                Text("Ticketmaster掲載分のみ。日本国内の公演を網羅するものではありません。", style = MaterialTheme.typography.bodySmall)
            }
        }
        if (mode == DiscoveryMode.CHARTS) item {
            DiscoveryPanel {
                OutlinedTextField(region, { region = it.take(2).lowercase(); genre = ""; genres = emptyList() },
                    label = { Text("ストア地域（jp、usなど）") }, modifier = Modifier.fillMaxWidth())
                TextButton(onClick = { genreRequest++ }) { Text("ジャンルを取得") }
                if (genres.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = genre.isEmpty(), onClick = { genre = "" }, label = { Text("すべて") })
                    genres.forEach { g ->
                        FilterChip(selected = genre == g.optString("id"), onClick = { genre = g.optString("id") },
                            label = { Text(g.optString("title")) })
                    }
                }
                Button(onClick = { request++ }, enabled = !busy) { Text("チャートを表示") }
                Text("Apple Musicの現行ランキング。年代別の過去順位は推定しません。", style = MaterialTheme.typography.bodySmall)
            }
        }
        if (busy) item { LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = PAGE_GUTTER)) }
        if (error != null) item { DiscoveryPanel { Text(error.orEmpty()); TextButton(onClick = { request++ }) { Text("再試行") } } }
        if (!busy && error == null && rows.isEmpty()) item { DiscoveryPanel { Text("条件に一致する掲載情報はありません。") } }
        if (source.isNotEmpty()) item { Text("情報提供: " + source, style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(horizontal = PAGE_GUTTER)) }
        items(rows) { row ->
            DiscoveryPanel {
                val title = row.optString("title")
                Text(if (mode == DiscoveryMode.CHARTS) row.optInt("rank").toString() + ". " + title else title,
                    style = MaterialTheme.typography.titleLarge)
                if (row.optString("artist").isNotBlank()) Text(row.optString("artist"))
                when (mode) {
                    DiscoveryMode.EVENTS -> {
                        Text(listOf("date", "time", "timezone", "venue", "city", "country").map { row.optString(it) }
                            .filter { it.isNotBlank() }.joinToString(" · "))
                        Text("販売状況: " + row.optString("status").ifBlank { "不明" })
                        TextButton(onClick = { openOfficial(context, row.optString("url")) }) { Text("公式チケット情報") }
                    }
                    DiscoveryMode.CLIPS -> {
                        Text("公式短尺動画 · " + row.optInt("seconds") + "秒")
                        TextButton(onClick = { openOfficial(context, row.optString("url")) }) { Text("公式YouTubeで見る") }
                        TextButton(onClick = { openOfficial(context, row.optString("source")) }) { Text("公式出典") }
                    }
                    DiscoveryMode.CHARTS -> TextButton(onClick = { openOfficial(context, row.optString("url")) }) { Text("Apple Musicで確認") }
                    else -> {
                        if (row.optString("date").isNotBlank()) Text(row.optString("date"))
                        if (row.optString("summary").isNotBlank()) Text(row.optString("summary"))
                        TextButton(onClick = { openOfficial(context, row.optString("source")) }) { Text("公式情報を読む") }
                        if (mode == DiscoveryMode.UPCOMING) TextButton(onClick = {
                            val day = runCatching { LocalDate.parse(row.optString("date")) }.getOrNull()
                            if (day != null) {
                                val from = day.atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli()
                                val intent = Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI)
                                    .putExtra(CalendarContract.Events.TITLE, title)
                                    .putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, true)
                                    .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, from)
                                    .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, from + 86_400_000L)
                                    .putExtra(CalendarContract.Events.DESCRIPTION, row.optString("source"))
                                try { context.startActivity(intent) }
                                catch (_: Exception) { Toast.makeText(context, "カレンダーを開けませんでした。", Toast.LENGTH_SHORT).show() }
                            }
                        }) { Text("カレンダーに発売日を追加") }
                        if (mode == DiscoveryMode.UPCOMING) ReleaseReminderButton(title, row.optString("date"), row.optString("source"))
                    }
                }
            }
        }
    }
}

@Composable
internal fun MusicDnaPanel(song: Song, onBack: () -> Unit) {
    val context = LocalContext.current
    var request by remember(song.videoId) { mutableIntStateOf(0) }
    var mode by remember(song.videoId) { mutableIntStateOf(0) }
    var selected by remember(song.videoId) { mutableStateOf<JSONObject?>(null) }
    var rows by remember(song.videoId) { mutableStateOf<List<JSONObject>>(emptyList()) }
    var error by remember(song.videoId) { mutableStateOf<String?>(null) }
    var busy by remember(song.videoId) { mutableStateOf(false) }
    LaunchedEffect(song.videoId, request, mode, selected?.optString("id")) {
        rows = emptyList(); error = null
        if (request == 0) return@LaunchedEffect
        busy = true
        try {
            val data = if (mode == 1) {
                // A local file ID can include a device path. Never send it upstream.
                if (!song.videoId.matches(Regex("[A-Za-z0-9_-]{11}"))) error("invalid_query")
                DiscoveryClient.load("behind", mapOf("track" to song.videoId))
            }
            else if (selected != null) DiscoveryClient.load("dna", mapOf("id" to selected!!.optString("id")))
            else DiscoveryClient.load("recordings", mapOf("title" to song.title, "artist" to song.artist))
            rows = data.discoveryItems()
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { error = discoveryFailure(e) }
        finally { busy = false }
    }
    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 520.dp), contentPadding = PaddingValues(bottom = 10.dp)) {
        item {
            Text("Music DNA", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(16.dp))
            Text(song.title + " · " + song.artist, modifier = Modifier.padding(horizontal = 16.dp))
            PillSegmentedControl(options = listOf("制作クレジット", "制作背景"), selectedIndex = mode,
                onSelect = { mode = it; selected = null; request = 0 }, modifier = Modifier.padding(12.dp))
            if (mode == 0) Text("MusicBrainzの候補から正しい録音を選択します。曲名とアーティスト名のみを送信します。",
                style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp))
            TextButton(onClick = { request++ }, enabled = !busy) { Text(if (request == 0) "情報を取得" else "再取得") }
        }
        if (busy) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
        if (error != null) item { Text(error.orEmpty(), color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(16.dp)) }
        if (request > 0 && !busy && error == null && rows.isEmpty()) item { Text("確認できる情報がありません。", modifier = Modifier.padding(16.dp)) }
        if (mode == 0 && selected != null) item {
            DiscoveryPanel {
                Text(selected!!.optString("title"), style = MaterialTheme.typography.titleLarge)
                Text("MusicBrainz · " + selected!!.optString("artist"))
                TextButton(onClick = { selected = null }) { Text("別の録音を選ぶ") }
            }
        }
        items(rows) { row ->
            DiscoveryPanel {
                when {
                    mode == 1 -> {
                        Text(row.optString("title"), style = MaterialTheme.typography.titleMedium)
                        Text(row.optString("summary"))
                        TextButton(onClick = { openOfficial(context, row.optString("source")) }) { Text("公式出典") }
                    }
                    selected == null -> {
                        Text(row.optString("title"), style = MaterialTheme.typography.titleMedium)
                        Text(listOf(row.optString("artist"), row.optString("date"), row.optString("detail"))
                            .filter { it.isNotBlank() }.joinToString(" · "))
                        TextButton(onClick = { selected = row }) { Text("この録音の関係を表示") }
                    }
                    else -> {
                        Text(row.optString("role"), style = MaterialTheme.typography.labelMedium)
                        Text(row.optString("name"), style = MaterialTheme.typography.titleMedium)
                        TextButton(onClick = { openOfficial(context, row.optString("url")) }) { Text("MusicBrainzの関係先を開く") }
                    }
                }
            }
        }
        item { TextButton(onClick = onBack, modifier = Modifier.fillMaxWidth()) { Text("楽曲情報へ戻る") } }
    }
}

@Composable
private fun ReleaseReminderButton(title: String, date: String, source: String) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var scheduled by remember(title, date, source) { mutableStateOf(false) }
    var working by remember(title, date, source) { mutableStateOf(true) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) Toast.makeText(context, "通知の許可が必要です。", Toast.LENGTH_SHORT).show()
    }
    LaunchedEffect(title, date, source) {
        try { scheduled = ReleaseReminders.isScheduled(context, title, date, source) }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { }
        finally { working = false }
    }
    if (ReleaseReminders.isFutureDate(date) || scheduled) TextButton(enabled = !working, onClick = {
        if (!scheduled && android.os.Build.VERSION.SDK_INT >= 33 &&
            androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            permission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        } else {
            scope.launch {
                working = true
                try {
                    if (scheduled) ReleaseReminders.cancel(context, title, date, source)
                    else ReleaseReminders.schedule(context, title, date, source)
                    scheduled = !scheduled
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) { Toast.makeText(context, "通知を設定できませんでした。", Toast.LENGTH_SHORT).show() }
                finally { working = false }
            }
        }
    }) { Text(if (scheduled) "発売日通知を解除" else "発売日に通知（端末内）") }
}
