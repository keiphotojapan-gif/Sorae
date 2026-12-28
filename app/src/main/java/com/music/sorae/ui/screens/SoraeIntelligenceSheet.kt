package com.music.sorae.ui.screens

import android.Manifest
import android.content.Context
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.music.sorae.R
import com.music.sorae.data.LocalMediaRepository
import com.music.sorae.data.OfflinePlaylists
import com.music.sorae.data.intelligence.IntelligenceEngine
import com.music.sorae.data.model.Song
import com.music.sorae.data.stats.ListeningStats
import com.music.sorae.data.stats.ReplayPeriod
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDateTime

@Composable
fun SoraeIntelligenceEntry(onClick: () -> Unit) {
    OutlinedCard(onClick = onClick, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Sorae Intelligence", style = MaterialTheme.typography.titleLarge)
            Text(stringResource(R.string.intelligence_entry), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SoraeIntelligenceSheet(
    onDismiss: () -> Unit,
    onPlay: (List<Song>, Int) -> Unit,
    onSaved: (String, String) -> Unit,
    canPlay: Boolean,
) {
    val context = LocalContext.current
    val prefs = remember(context) { context.applicationContext.getSharedPreferences("sorae_intelligence", Context.MODE_PRIVATE) }
    fun readTaste() = IntelligenceEngine.Taste(
        learn = prefs.getBoolean("learn", true),
        preferredArtists = prefs.getStringSet("preferred", emptySet()).orEmpty().toSet(),
        excludedArtists = prefs.getStringSet("excluded_artists", emptySet()).orEmpty().toSet(),
        excludedTracks = prefs.getStringSet("excluded_tracks", emptySet()).orEmpty().toSet(),
    )
    var taste by remember { mutableStateOf(readTaste()) }
    fun update(value: IntelligenceEngine.Taste) {
        taste = value
        prefs.edit().putBoolean("learn", value.learn)
            .putStringSet("preferred", value.preferredArtists)
            .putStringSet("excluded_artists", value.excludedArtists)
            .putStringSet("excluded_tracks", value.excludedTracks).apply()
    }
    var permission by remember { mutableStateOf(LocalMediaRepository.hasStoragePermission(context)) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        permission = LocalMediaRepository.hasStoragePermission(context)
    }
    var catalog by remember { mutableStateOf<List<Song>>(emptyList()) }
    var recent by remember { mutableStateOf<List<IntelligenceEngine.Listen>>(emptyList()) }
    var allTime by remember { mutableStateOf<List<IntelligenceEngine.Listen>>(emptyList()) }
    var historyReady by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(true) }
    var refresh by remember { mutableIntStateOf(0) }
    var query by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var mode by remember { mutableStateOf(IntelligenceEngine.Mode.PERSONAL) }
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    val liked by OfflinePlaylists.liked.collectAsState()
    LaunchedEffect(permission, taste.learn, refresh) {
        loading = true
        historyReady = false
        recent = emptyList()
        allTime = emptyList()
        try {
            catalog = if (permission) LocalMediaRepository.getLocalMusic(context) else emptyList()
            if (taste.learn && permission) {
                recent = ListeningStats.summary(ReplayPeriod.THIS_MONTH).songs.map {
                    IntelligenceEngine.Listen(it.song.videoId, it.plays, it.ms)
                }
                allTime = ListeningStats.summary(ReplayPeriod.ALL_TIME).songs.map {
                    IntelligenceEngine.Listen(it.song.videoId, it.plays, it.ms)
                }
                historyReady = true
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Toast.makeText(context, R.string.intelligence_load_error, Toast.LENGTH_SHORT).show()
        } finally {
            loading = false
        }
    }
    var picks by remember { mutableStateOf<List<IntelligenceEngine.Pick>>(emptyList()) }
    var ranking by remember { mutableStateOf(true) }
    LaunchedEffect(catalog, recent, allTime, liked, taste, mode, query, now, historyReady) {
        ranking = true
        picks = if (mode == IntelligenceEngine.Mode.UNPLAYED && !historyReady) emptyList()
        else withContext(Dispatchers.Default) {
            IntelligenceEngine.recommend(catalog, recent, allTime, liked, taste, mode, query, now)
        }
        ranking = false
    }
    val ready = !loading && !ranking
    val songs = if (ready) picks.map { it.song } else emptyList()
    val localName = stringResource(R.string.intelligence_playlist_name)
    val savedMessage = stringResource(R.string.intelligence_saved)
    val modeLabels = listOf(R.string.intelligence_personal, R.string.intelligence_time_mix,
        R.string.intelligence_unplayed, R.string.intelligence_recent)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        LazyColumn(
            modifier = Modifier.fillMaxWidth().heightIn(max = 720.dp),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Text("Sorae Intelligence", style = MaterialTheme.typography.headlineSmall)
                Text(stringResource(R.string.intelligence_privacy), style = MaterialTheme.typography.bodySmall)
            }
            if (!permission) item {
                Button(onClick = {
                    launcher.launch(if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO
                        else Manifest.permission.READ_EXTERNAL_STORAGE)
                }) { Text(stringResource(R.string.intelligence_permission)) }
            }
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(stringResource(R.string.intelligence_learn), modifier = Modifier.weight(1f))
                    Switch(checked = taste.learn, onCheckedChange = {
                        if (!it && mode == IntelligenceEngine.Mode.UNPLAYED) mode = IntelligenceEngine.Mode.PERSONAL
                        update(taste.copy(learn = it))
                    })
                }
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    IntelligenceEngine.Mode.entries.forEachIndexed { index, value ->
                        FilterChip(selected = mode == value, onClick = { mode = value; now = LocalDateTime.now() },
                            enabled = value != IntelligenceEngine.Mode.UNPLAYED || taste.learn && historyReady,
                            label = { Text(stringResource(modeLabels[index])) })
                    }
                }
                if (mode == IntelligenceEngine.Mode.TIME_MIX) {
                    Text(stringResource(R.string.intelligence_time_hint), style = MaterialTheme.typography.bodySmall)
                }
                OutlinedTextField(value = query, onValueChange = { query = it.take(180) },
                    modifier = Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text(stringResource(R.string.intelligence_query)) })
                OutlinedTextField(value = name, onValueChange = { name = it.take(80) },
                    modifier = Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text(stringResource(R.string.intelligence_playlist_label)) })
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(enabled = songs.isNotEmpty() && canPlay, onClick = { onPlay(songs, 0) }) {
                        Text(stringResource(R.string.intelligence_play))
                    }
                    OutlinedButton(enabled = songs.isNotEmpty(), onClick = {
                        val playlist = OfflinePlaylists.create(name.trim().ifBlank { localName }, songs)
                        Toast.makeText(context, savedMessage, Toast.LENGTH_SHORT).show()
                        onSaved(playlist.browseId, playlist.title)
                    }) { Text(stringResource(R.string.intelligence_save)) }
                }
                Row {
                    TextButton(onClick = { now = LocalDateTime.now(); refresh++ }) {
                        Text(stringResource(R.string.intelligence_refresh))
                    }
                    TextButton(onClick = { update(IntelligenceEngine.Taste(learn = taste.learn)) }) {
                        Text(stringResource(R.string.intelligence_reset))
                    }
                }
                Text(stringResource(R.string.intelligence_preferences,
                    taste.preferredArtists.size, taste.excludedTracks.size + taste.excludedArtists.size),
                    style = MaterialTheme.typography.bodySmall)
                if (!canPlay) Text(stringResource(R.string.intelligence_play_unavailable), style = MaterialTheme.typography.bodySmall)
            }
            if (!ready) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            else if (songs.isEmpty()) item { Text(stringResource(R.string.intelligence_empty)) }
            items(songs, key = { it.videoId }) { song ->
                val artist = IntelligenceEngine.artistKey(song.artist)
                Column {
                    Text(song.title, style = MaterialTheme.typography.titleMedium)
                    Text(song.artist, style = MaterialTheme.typography.bodySmall)
                    Row(Modifier.horizontalScroll(rememberScrollState())) {
                        TextButton(enabled = canPlay, onClick = { onPlay(songs, songs.indexOf(song)) }) {
                            Text(stringResource(R.string.intelligence_play))
                        }
                        TextButton(onClick = {
                            update(taste.copy(preferredArtists = if (artist in taste.preferredArtists)
                                taste.preferredArtists - artist else taste.preferredArtists + artist))
                        }) { Text(stringResource(if (artist in taste.preferredArtists) R.string.intelligence_unprefer else R.string.intelligence_prefer)) }
                        TextButton(onClick = { update(taste.copy(excludedTracks = taste.excludedTracks + song.videoId)) }) {
                            Text(stringResource(R.string.intelligence_exclude_track))
                        }
                        TextButton(onClick = { update(taste.copy(excludedArtists = taste.excludedArtists + artist)) }) {
                            Text(stringResource(R.string.intelligence_exclude_artist))
                        }
                    }
                    HorizontalDivider()
                }
            }
        }
    }
}
