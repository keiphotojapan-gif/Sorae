package com.music.sorae.ui.screens

import androidx.compose.material3.Slider
import kotlinx.coroutines.delay

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.lazy.LazyListScope

import android.Manifest
import android.content.Context
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.clickable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.music.sorae.R
import com.music.sorae.data.model.playingRowMatcher
import com.music.sorae.ui.components.IosMenuPopover
import com.music.sorae.ui.components.IosMenuRow
import com.music.sorae.ui.components.IosMenuSeparator
import com.music.sorae.ui.components.IosSwitch
import com.music.sorae.ui.components.MenuAnchor
import com.music.sorae.ui.components.MessageState
import com.music.sorae.ui.components.PAGE_GUTTER
import com.music.sorae.ui.components.ROW_DIVIDER_INSET
import com.music.sorae.ui.components.PillSegmentedControl
import com.music.sorae.ui.components.PillTextField
import com.music.sorae.ui.components.SearchField
import com.music.sorae.ui.components.SongRow
import com.music.sorae.ui.components.songListSkeleton
import com.music.sorae.ui.icons.SoraeIcons
import com.music.sorae.data.LocalMediaRepository
import com.music.sorae.data.OfflinePlaylists
import com.music.sorae.data.intelligence.IntelligenceEngine
import com.music.sorae.data.intelligence.IntelligenceCommand
import com.music.sorae.data.intelligence.SoraeDjSpeaker
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.music.sorae.data.model.Song
import com.music.sorae.data.stats.ListeningStats
import com.music.sorae.data.stats.ReplayPeriod
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDateTime

/** Uses the regular page stack and the same UI primitives as Home, Search, History and Settings.
 * Recommendation and DJ state remain Android-owned; presentation uses the shared design system.
 */
@Composable
fun SoraeIntelligenceScreen(
    contentPadding: PaddingValues,
    active: Boolean,
    currentSong: Song?,
    isPlaying: Boolean,
    onPlay: (List<Song>, Int) -> Unit,
    onSaved: (String, String) -> Unit,
    canPlay: Boolean,
    canAdd: Boolean,
    canDj: Boolean,
    onAddRecommendations: (List<Song>) -> Unit,
    onDjPlay: (List<Song>) -> Unit,
    hazeState: dev.chrisbanes.haze.HazeState,
    showMoodFeed: Boolean = false,
    moodSelectionKey: Any? = null,
    onExitMoodFeed: () -> Unit = {},
    moodItems: LazyListScope.() -> Unit = {},
    startDaylist: Boolean = false,
    cloudDj: (suspend (String, String) -> String)? = null,
) {
    val context = LocalContext.current
    val prefs = remember(context) { context.applicationContext.getSharedPreferences("sorae_intelligence", Context.MODE_PRIVATE) }
    fun readTaste() = IntelligenceEngine.Taste(
        learn = prefs.getBoolean("learn", true),
        preferredArtists = prefs.getStringSet("preferred", emptySet()).orEmpty().toSet(),
        excludedArtists = prefs.getStringSet("excluded_artists", emptySet()).orEmpty().toSet(),
        excludedTracks = prefs.getStringSet("excluded_tracks", emptySet()).orEmpty().toSet(),
        discovery = prefs.getInt("discovery", 0).coerceIn(0, 100),
    )
    var taste by remember { mutableStateOf(readTaste()) }
    fun update(value: IntelligenceEngine.Taste) {
        taste = value
        prefs.edit().putBoolean("learn", value.learn)
            .putStringSet("preferred", value.preferredArtists)
            .putStringSet("excluded_artists", value.excludedArtists)
            .putStringSet("excluded_tracks", value.excludedTracks)
            .putInt("discovery", value.discovery.coerceIn(0, 100)).apply()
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
    var prompt by remember { mutableStateOf("") }
    var promptError by remember { mutableStateOf(false) }
    var appliedCommand by remember { mutableStateOf<IntelligenceCommand.Request?>(null) }
    var field by remember { mutableStateOf(IntelligenceCommand.Field.ANY) }
    var limit by remember { mutableIntStateOf(30) }
    var favoritesOnly by remember { mutableStateOf(false) }
    var hourOverride by remember { mutableStateOf<Int?>(null) }
    var name by remember { mutableStateOf("") }
    var mode by remember { mutableStateOf(if (startDaylist) IntelligenceEngine.Mode.TIME_MIX else IntelligenceEngine.Mode.PERSONAL) }
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(active, mode, hourOverride) {
        if (!active || mode != IntelligenceEngine.Mode.TIME_MIX || hourOverride != null) return@LaunchedEffect
        while (true) {
            val current = LocalDateTime.now()
            if (current.toLocalDate() != now.toLocalDate() || current.hour / 6 != now.hour / 6) now = current
            delay(60_000)
        }
    }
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
    var computedToken by remember { mutableStateOf<Any?>(null) }
    val rankToken = remember(catalog, recent, allTime, liked, taste, mode, query, now, historyReady,
        field, limit, favoritesOnly, hourOverride, permission, loading) { Any() }
    LaunchedEffect(rankToken) {
        picks = if (!permission || loading || (mode == IntelligenceEngine.Mode.UNPLAYED && !historyReady)) emptyList()
        else withContext(Dispatchers.Default) {
            val selectionTime = hourOverride?.let { now.withHour(it) } ?: now
            IntelligenceEngine.recommend(catalog, recent, allTime, liked, taste, mode, query, selectionTime,
                limit, field, favoritesOnly)
        }
        computedToken = rankToken
    }
    val ready = !loading && computedToken === rankToken
    val songs = if (ready && permission) picks.map { it.song } else emptyList()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val locale = context.resources.configuration.locales[0]
    var dj by remember { mutableStateOf<SoraeDjSpeaker?>(null) }
    var djState by remember { mutableStateOf(SoraeDjSpeaker.State.LOADING) }
    val currentCanDj by rememberUpdatedState(canDj && active)
    val currentToken by rememberUpdatedState(rankToken)
    val currentDjPlay by rememberUpdatedState(onDjPlay)
    val currentCloudDj by rememberUpdatedState(cloudDj)
    val cloudScope = rememberCoroutineScope()
    var cloudJob by remember { mutableStateOf<Job?>(null) }
    var cloudBusy by remember { mutableStateOf(false) }
    DisposableEffect(context, locale, lifecycle) {
        val speaker = SoraeDjSpeaker(context, locale) { djState = it }
        dj = speaker
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) speaker.cancel()
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            speaker.close()
            dj = null
        }
    }
    LaunchedEffect(rankToken, canDj, active, cloudDj == null) {
        cloudJob?.cancel(); cloudBusy = false; dj?.cancel()
    }
    val localName = stringResource(R.string.intelligence_playlist_name)
    val savedMessage = stringResource(R.string.intelligence_saved)
    val modeLabels = listOf(R.string.intelligence_personal, R.string.intelligence_time_mix,
        R.string.intelligence_unplayed, R.string.intelligence_recent)
    val focus = LocalFocusManager.current
    val listState = rememberLazyListState()
    BackHandler(enabled = showMoodFeed, onBack = onExitMoodFeed)
    LaunchedEffect(moodSelectionKey) { listState.scrollToItem(0) }
    LaunchedEffect(showMoodFeed) { if (showMoodFeed) dj?.cancel() }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var showSaveName by rememberSaveable { mutableStateOf(false) }
    var menuSong by remember { mutableStateOf<Song?>(null) }
    var menuAnchor by remember { mutableStateOf<Rect?>(null) }
    val speaking = djState == SoraeDjSpeaker.State.SPEAKING
    val playable = active && canPlay && songs.isNotEmpty() && !speaking && !cloudBusy
    val canSave = active && songs.isNotEmpty() && !speaking && !cloudBusy
    val currentRow = playingRowMatcher(songs, currentSong)
    val modeTitles = modeLabels.mapIndexed { index, label ->
        if (index == IntelligenceEngine.Mode.TIME_MIX.ordinal) "Daylist" else stringResource(label)
    }
    val shares = remember(catalog, recent, taste) { IntelligenceEngine.artistShares(catalog, recent, taste) }
    val submit: () -> Unit = {
        val request = IntelligenceCommand.parse(prompt)
        if (request == null || !permission || loading ||
            (request.mode == IntelligenceEngine.Mode.UNPLAYED && (!taste.learn || !historyReady))) {
            promptError = true
        } else {
            appliedCommand = request
            promptError = false
            mode = request.mode
            query = request.query
            field = request.field
            limit = request.count
            favoritesOnly = request.favoritesOnly
            hourOverride = request.hourOverride
            now = LocalDateTime.now()
        }
    }
    val resetRequest: () -> Unit = {
        prompt = ""; query = ""; promptError = false; appliedCommand = null
        field = IntelligenceCommand.Field.ANY; favoritesOnly = false
        limit = 30; hourOverride = null; mode = IntelligenceEngine.Mode.PERSONAL
    }
    val savePlaylist: () -> Unit = {
        if (canSave) {
            val playlist = OfflinePlaylists.create(name.trim().ifBlank { localName }, songs)
            Toast.makeText(context, savedMessage, Toast.LENGTH_SHORT).show()
            showSaveName = false
            onSaved(playlist.browseId, playlist.title)
        }
    }
    val startDj: (Boolean) -> Unit = { useCloud ->
        if (active && canDj && songs.isNotEmpty() && !cloudBusy && djState == SoraeDjSpeaker.State.READY) {
            val snapshot = songs.toList()
            val token = rankToken
            val first = snapshot.first()
            val localIntro = context.getString(R.string.intelligence_dj_intro,
                first.artist.take(100), first.title.take(160), snapshot.size)
            fun speak(intro: String) {
                if (!currentCanDj || currentToken !== token ||
                    !lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) return
                val started = dj?.speak(intro) { success ->
                    if (success && currentCanDj && currentToken === token &&
                        lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
                        currentDjPlay(snapshot)
                    } else if (!success) {
                        Toast.makeText(context, R.string.intelligence_dj_error, Toast.LENGTH_SHORT).show()
                    }
                } == true
                if (!started) Toast.makeText(context, R.string.intelligence_dj_error, Toast.LENGTH_SHORT).show()
            }
            val provider = currentCloudDj
            if (useCloud && provider != null) {
                // No prompt, song, title, history, account ID or exact time goes to Gemini.
                val cue = when {
                    favoritesOnly -> "favorites"
                    mode == IntelligenceEngine.Mode.UNPLAYED -> "unplayed"
                    mode == IntelligenceEngine.Mode.RECENTLY_ADDED -> "recent"
                    mode == IntelligenceEngine.Mode.TIME_MIX -> when (hourOverride ?: now.hour) {
                        in 5..10 -> "morning"
                        in 11..16 -> "afternoon"
                        in 17..21 -> "evening"
                        else -> "night"
                    }
                    else -> "personal"
                }
                cloudBusy = true
                cloudJob = cloudScope.launch {
                    try {
                        val intro = try {
                            provider(cue, if (locale.language == "ja") "ja" else "en")
                        } catch (e: CancellationException) { throw e }
                        catch (_: Exception) {
                            Toast.makeText(context,R.string.intelligence_cloud_fallback,Toast.LENGTH_SHORT).show()
                            ""
                        }
                        if (currentCanDj && currentToken === token && currentCloudDj != null) {
                            speak(if (intro.isBlank()) localIntro else intro + " " + localIntro)
                        }
                    } finally { cloudBusy = false }
                }
            } else speak(localIntro)
        }
    }
    LaunchedEffect(active, ready, songs) {
        if (!active || !ready || menuSong?.let { selected -> songs.none { it.videoId == selected.videoId } } == true) {
            menuSong = null
        }
    }
    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = contentPadding,
        ) {
            moodItems()
            if (!showMoodFeed) {
            item(key = "intelligence:request") {
                Column(Modifier.fillMaxWidth().padding(horizontal = PAGE_GUTTER),
                    verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(stringResource(R.string.intelligence_request_title),
                        style = MaterialTheme.typography.headlineLarge,
                        color = MaterialTheme.colorScheme.onBackground)
                    SearchField(query = prompt, onQueryChange = {
                            prompt = it.take(180); promptError = false
                        }, onSubmit = submit,
                        placeholder = stringResource(R.string.intelligence_request))
                    Text(stringResource(R.string.intelligence_request_examples),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (promptError) Text(stringResource(R.string.intelligence_request_error),
                        color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                    PillSegmentedControl(
                        options = modeTitles,
                        selectedIndex = mode.ordinal,
                        disabled = if (taste.learn && historyReady) emptySet() else setOf(IntelligenceEngine.Mode.UNPLAYED.ordinal),
                        onSelect = { index ->
                            mode = IntelligenceEngine.Mode.entries[index]
                            now = LocalDateTime.now()
                            hourOverride = null; appliedCommand = null
                        },
                    )
                    if (mode == IntelligenceEngine.Mode.TIME_MIX) {
                        Text(stringResource(R.string.intelligence_time_hint),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodyMedium)
                    }
                    appliedCommand?.let { request ->
                        val fieldLabel = when (request.field) {
                            IntelligenceCommand.Field.ANY -> stringResource(R.string.intelligence_any_field)
                            IntelligenceCommand.Field.ARTIST -> stringResource(R.string.intelligence_artist_field)
                            IntelligenceCommand.Field.TITLE -> stringResource(R.string.intelligence_title_field)
                            IntelligenceCommand.Field.ALBUM -> stringResource(R.string.intelligence_album_field)
                        }
                        Text(stringResource(R.string.intelligence_request_summary,
                            modeTitles[request.mode.ordinal], fieldLabel, request.count),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (request.favoritesOnly) Text(stringResource(R.string.intelligence_favorites_only),
                            style = MaterialTheme.typography.bodyMedium)
                        request.hourOverride?.let {
                            Text(stringResource(R.string.intelligence_request_hour, it),
                                style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
            if (!permission) {
                item(key = "intelligence:permission") {
                    MessageState(
                        message = stringResource(R.string.intelligence_empty),
                        actionLabel = stringResource(R.string.intelligence_permission),
                        onAction = { launcher.launch(if (Build.VERSION.SDK_INT >= 33)
                            Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE) },
                    )
                }
            }
            item(key = "intelligence:actions") {
                SettingsGroup(
                    header = stringResource(R.string.intelligence_actions_title),
                    footer = if (!canPlay) stringResource(R.string.intelligence_play_unavailable)
                        else stringResource(R.string.intelligence_queue_hint),
                ) {
                    SettingsRow(icon = SoraeIcons.Play,
                        title = stringResource(R.string.intelligence_play),
                        enabled = playable, onClick = { if (playable) onPlay(songs, 0) })
                    RowDivider()
                    SettingsRow(icon = SoraeIcons.Queue,
                        title = "Smart Shuffle · " + stringResource(R.string.intelligence_add_queue),
                        enabled = canSave && canAdd, onClick = { if (canSave && canAdd) onAddRecommendations(songs) })
                    RowDivider()
                    SettingsRow(icon = SoraeIcons.Plus,
                        title = stringResource(R.string.intelligence_save),
                        enabled = canSave, onClick = { showSaveName = !showSaveName })
                    if (showSaveName) {
                        Column(Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            PillTextField(value = name, onValueChange = { name = it.take(80) },
                                placeholder = stringResource(R.string.intelligence_playlist_label),
                                container = MaterialTheme.colorScheme.surface, enabled = canSave)
                            SettingsRow(icon = SoraeIcons.Check,
                                title = stringResource(R.string.intelligence_save),
                                enabled = canSave, onClick = savePlaylist)
                        }
                    }
                    RowDivider()
                    val djStatus = when {
                        djState == SoraeDjSpeaker.State.LOADING -> stringResource(R.string.intelligence_dj_loading)
                        djState == SoraeDjSpeaker.State.UNAVAILABLE -> stringResource(R.string.intelligence_dj_unavailable)
                        speaking -> null
                        !canDj -> stringResource(R.string.intelligence_dj_pause_first)
                        else -> stringResource(R.string.intelligence_dj_hint)
                    }
                    SettingsRow(icon = SoraeIcons.MusicNote,
                        title = stringResource(if (speaking) R.string.intelligence_dj_stop else R.string.intelligence_dj_play),
                        subtitle = djStatus,
                        enabled = speaking || (canSave && canDj && djState == SoraeDjSpeaker.State.READY),
                        onClick = { if (speaking) dj?.cancel() else startDj(false) })
                    RowDivider()
                    SettingsRow(title = stringResource(if (cloudBusy) R.string.intelligence_cloud_cancel else R.string.intelligence_cloud_dj),
                        subtitle = stringResource(if (cloudBusy) R.string.intelligence_cloud_loading else
                            if (cloudDj == null) R.string.intelligence_cloud_sign_in else R.string.intelligence_cloud_notice),
                        enabled = cloudBusy || (cloudDj != null && canSave && canDj && djState == SoraeDjSpeaker.State.READY),
                        onClick = { if (cloudBusy) cloudJob?.cancel() else startDj(true) })
                }
            }
            item(key = "intelligence:settings") {
                SettingsGroup(header = stringResource(R.string.intelligence_preferences_title),
                    footer = if (showSettings) stringResource(R.string.intelligence_privacy) else null) {
                    SettingsRow(icon = SoraeIcons.Star,
                        title = stringResource(R.string.intelligence_preferences_title),
                        subtitle = stringResource(R.string.intelligence_preferences,
                            taste.preferredArtists.size, taste.excludedTracks.size + taste.excludedArtists.size),
                        onClick = { showSettings = !showSettings })
                    if (showSettings) {
                        Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Taste Profile", style = MaterialTheme.typography.titleLarge)
                            Text("端末内の楽曲・今月の再生履歴のみ。学習を無効にすると集計しません。",
                                style = MaterialTheme.typography.bodySmall)
                            val total = shares.sumOf { it.milliseconds }.coerceAtLeast(1L)
                            shares.take(5).forEach { share ->
                                Text(share.name + "  " + (100.0 * share.milliseconds / total).toInt() + "%",
                                    style = MaterialTheme.typography.bodyMedium)
                            }
                            if (shares.isEmpty()) Text("集計対象の聴取履歴がありません。", style = MaterialTheme.typography.bodySmall)
                            Text("未再生曲の推薦を強める  " + taste.discovery + "%")
                            Slider(value = taste.discovery.toFloat(), onValueChange = { update(taste.copy(discovery = it.toInt())) },
                                valueRange = 0f..100f, steps = 19, enabled = taste.learn)
                        }
                        RowDivider()
                        SettingsRow(title = stringResource(R.string.intelligence_learn),
                            trailing = {
                                IosSwitch(checked = taste.learn, onCheckedChange = {
                                    if (!it && mode == IntelligenceEngine.Mode.UNPLAYED) {
                                        mode = IntelligenceEngine.Mode.PERSONAL
                                        appliedCommand = null
                                    }
                                    update(taste.copy(learn = it))
                                })
                            })
                        RowDivider()
                        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                            PillTextField(value = query, onValueChange = {
                                query = it.take(180); field = IntelligenceCommand.Field.ANY; appliedCommand = null
                            }, placeholder = stringResource(R.string.intelligence_query),
                                container = MaterialTheme.colorScheme.surface)
                        }
                        RowDivider()
                        SettingsRow(title = stringResource(R.string.intelligence_clear_request),
                            onClick = { focus.clearFocus(); resetRequest() })
                        RowDivider()
                        SettingsRow(icon = SoraeIcons.Clock,
                            title = stringResource(R.string.intelligence_refresh),
                            onClick = { now = LocalDateTime.now(); refresh++ })
                        RowDivider()
                        SettingsRow(title = stringResource(R.string.intelligence_reset),
                            onClick = { update(IntelligenceEngine.Taste(learn = taste.learn)) })
                    }
                }
            }
            item(key = "intelligence:results-header") {
                Row(Modifier.fillMaxWidth().padding(start = PAGE_GUTTER, end = PAGE_GUTTER,
                    top = 26.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.intelligence_results), style = MaterialTheme.typography.headlineMedium,
                        modifier = Modifier.weight(1f))
                    if (ready) Text(songs.size.toString(), style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (!ready) songListSkeleton(count = 6, keyPrefix = "intelligence:skeleton")
            else if (permission && songs.isEmpty()) item(key = "intelligence:empty") {
                MessageState(message = stringResource(R.string.intelligence_empty),
                    actionLabel = stringResource(R.string.intelligence_clear_request), onAction = resetRequest)
            }
            items(songs, key = { "intelligence:track:" + it.videoId }) { song ->
                SongRow(
                    song = song,
                    onClick = { if (playable) onPlay(songs, songs.indexOf(song)) },
                    onMore = {
                        menuAnchor = MenuAnchor.consume()
                        menuSong = song
                    },
                    isCurrent = currentRow(song),
                    isPlaying = currentRow(song) && isPlaying,
                    searchPlayingStyle = true,
                )
                if (song != songs.lastOrNull()) HorizontalDivider(
                    modifier = Modifier.padding(start = ROW_DIVIDER_INSET),
                    thickness = 0.5.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                )
            }
            }
        }
        IosMenuPopover(
            item = menuSong.takeIf { active && !showMoodFeed },
            anchor = menuAnchor,
            onDismiss = { menuSong = null },
            hazeState = hazeState,
        ) { song ->
            val artist = IntelligenceEngine.artistKey(song.artist)
            IosMenuRow(label = stringResource(R.string.intelligence_play), icon = SoraeIcons.Play,
                enabled = playable, onClick = {
                    menuSong = null
                    if (playable) onPlay(songs, songs.indexOf(song))
                })
            IosMenuSeparator()
            IosMenuRow(label = stringResource(if (artist in taste.preferredArtists)
                R.string.intelligence_unprefer else R.string.intelligence_prefer),
                icon = if (artist in taste.preferredArtists) SoraeIcons.StarFilled else SoraeIcons.Star,
                onClick = {
                    menuSong = null
                    update(taste.copy(preferredArtists = if (artist in taste.preferredArtists)
                        taste.preferredArtists - artist else taste.preferredArtists + artist))
                })
            IosMenuRow(label = stringResource(R.string.intelligence_exclude_track),
                icon = SoraeIcons.MusicNote, onClick = {
                    menuSong = null
                    update(taste.copy(excludedTracks = taste.excludedTracks + song.videoId))
                })
            IosMenuRow(label = stringResource(R.string.intelligence_exclude_artist),
                icon = SoraeIcons.Star, onClick = {
                    menuSong = null
                    update(taste.copy(excludedArtists = taste.excludedArtists + artist))
                })
        }
    }
}
