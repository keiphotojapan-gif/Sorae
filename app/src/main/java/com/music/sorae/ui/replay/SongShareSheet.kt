package com.music.sorae.ui.replay

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.music.sorae.R
import com.music.sorae.data.lyrics.EmbeddedLyrics
import com.music.sorae.data.lyrics.LyricLine
import com.music.sorae.data.lyrics.LyricsRepository
import com.music.sorae.data.model.Song
import com.music.sorae.data.model.durationMillis
import com.music.sorae.data.settings.AppSettings
import com.music.sorae.ui.components.BrowseTarget
import com.music.sorae.ui.components.PillSegmentedControl
import com.music.sorae.ui.player.saveVideoToGallery
import com.music.sorae.ui.player.shareVideoIntent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File

/** Preserve the existing renderer entry point for callers/tests. */
internal suspend fun renderSongPoster(context: Context,song: Song,excerpt: String=""): Bitmap {
    val target=StoryTarget.song(song)
    val assets=storyAssets(context,target)
    return withContext(Dispatchers.Default) {
        SpatialStoryScene(context,target,assets,StoryBackground.DYNAMIC,excerpt).still()
    }
}

private suspend fun songShareLines(context: Context, song: Song): List<String> {
    if (!AppSettings.syncedLyrics.value) return emptyList()
    val sources = AppSettings.lyricsSources.value
    if (sources.isEmpty()) return emptyList()
    val embedded = song.localUri?.let { EmbeddedLyrics.forUri(context, it) }
    if (!embedded.isNullOrEmpty()) return storyLyricsOptions(embedded)
    val recent = LyricsRepository.recent(song.videoId)?.let { pending ->
        try { withTimeoutOrNull(900L) { pending.await() } }
        catch (cancel: CancellationException) {
            // A provider's old shared lookup can be cancelled independently.
            kotlinx.coroutines.currentCoroutineContext().ensureActive()
            null
        }
    }?.takeIf { it.source in sources }
    val result = recent ?: song.durationMillis().takeIf { it > 0L }?.let { duration ->
        withTimeoutOrNull(6500L) {
            LyricsRepository.lyrics(
                song.videoId, song.title, song.artist, duration, song.albumName,
                sources, AppSettings.lyricsSourceOrder.value, AppSettings.prioritizeSyllableSync.value,
            )
        }
    }
    return storyLyricsOptions(result?.lines.orEmpty())
}

internal fun excerptOf(lines: List<LyricLine>): String =
    lines.asSequence().filter { !it.isGap && it.timingSource == null }
        .map { it.text.trim() }.filter { it.isNotBlank() }.distinct().take(2).joinToString("\n")

internal fun storyLyricsOptions(lines: List<LyricLine>): List<String> =
    lines.asSequence().filter { !it.isGap && it.timingSource == null }
        .map { it.text.trim() }.filter { it.isNotBlank() }.distinct().take(400).toList()

internal fun selectedStoryLyrics(lines: List<String>, selected: Set<Int>): String =
    selected.sorted().take(2).mapNotNull { lines.getOrNull(it) }.joinToString("\n")


@Composable
fun SongShareSheet(song: Song,onDismiss: () -> Unit,onShareToFriends: (() -> Unit)?=null) {
    val target=remember(song) { StoryTarget.song(song) }
    SpatialStoryShareSheet(target,onDismiss,onShareToFriends)
}

@Composable
fun BrowseStoryShareSheet(target: BrowseTarget,onDismiss: () -> Unit) {
    val story=remember(target) { StoryTarget.browse(target) }
    SpatialStoryShareSheet(story,onDismiss)
}

@Composable
private fun SpatialStoryShareSheet(target: StoryTarget,onDismiss: () -> Unit,onShareToFriends: (() -> Unit)?=null) {
    val context=LocalContext.current
    val scope=rememberCoroutineScope()
    var assets by remember(target) { mutableStateOf<StoryAssets?>(null) }
    var loadFailed by remember(target) { mutableStateOf(false) }
    var retry by remember(target) { mutableIntStateOf(0) }
    var background by remember(target) { mutableStateOf(StoryBackground.DYNAMIC) }
    var videoMode by remember(target) { mutableStateOf(false) }
    var lyrics by remember(target) { mutableStateOf<List<String>>(emptyList()) }
    var lyricsLoading by remember(target) { mutableStateOf(target.song!=null) }
    var selected by remember(target) { mutableStateOf<Set<Int>>(emptySet()) }
    var editingLyrics by remember(target) { mutableStateOf(false) }
    var busy by remember(target) { mutableStateOf(false) }
    var job by remember(target) { mutableStateOf<Job?>(null) }
    LaunchedEffect(target,retry) {
        loadFailed=false
        assets=null
        try { assets=storyAssets(context,target) }
        catch(e: CancellationException) { throw e }
        catch(_: Exception) { loadFailed=true }
    }
    LaunchedEffect(target) {
        val song=target.song ?: return@LaunchedEffect
        try { lyrics=songShareLines(context,song) }
        catch(e: CancellationException) { throw e }
        catch(_: Exception) { lyrics=emptyList() }
        finally { lyricsLoading=false }
    }
    val excerpt=remember(lyrics,selected) { selectedStoryLyrics(lyrics,selected) }
    val source=assets
    var scene by remember(target,source,background,excerpt) { mutableStateOf<SpatialStoryScene?>(null) }
    var poster by remember(target,source,background,excerpt) { mutableStateOf<Bitmap?>(null) }
    var renderFailed by remember(target,source,background,excerpt) { mutableStateOf(false) }
    var saved by remember(target,source,background,excerpt,videoMode) { mutableStateOf(false) }
    var exported by remember(target,source,background,excerpt) { mutableStateOf<File?>(null) }
    LaunchedEffect(target,source,background,excerpt) {
        if(source==null)return@LaunchedEffect
        try {
            val made=withContext(Dispatchers.Default) {
                val renderer=SpatialStoryScene(context,target,source,background,excerpt)
                renderer to renderer.still()
            }
            scene=made.first
            poster=made.second
        } catch(e: CancellationException) { throw e }
        catch(_: Exception) { renderFailed=true }
    }
    fun output(share: Boolean) {
        if(busy)return
        val image=poster ?: return
        val renderer=scene ?: return
        val video=videoMode
        val label=target.id.hashCode().toUInt().toString(16)
        busy=true
        job=scope.launch {
            try {
                if(video) {
                    val file=exported?.takeIf { it.isFile && it.length()>0L }
                        ?: exportSpatialStoryVideo(context,renderer)?.also { exported=it }
                        ?: error("video export failed")
                    if(share) {
                        val intent=shareVideoIntent(context,file) ?: error("share URI")
                        context.startActivity(Intent.createChooser(intent,target.title))
                        onDismiss()
                    } else {
                        saved=saveVideoToGallery(context,file,label,prefix="sorae-story")
                        check(saved)
                    }
                } else if(share) {
                    val uri=cacheForSharing(context,image,fileName="story-"+java.util.UUID.randomUUID()+".png")
                        ?: error("image share failed")
                    context.startActivity(Intent.createChooser(sendIntent(uri),target.title))
                    onDismiss()
                } else {
                    saved=saveToGallery(context,image,label,prefix="sorae-story")
                    check(saved)
                }
            } catch(e: CancellationException) { throw e }
            catch(_: Exception) {
                Toast.makeText(context,if(video) R.string.story_video_failed else R.string.couldnt_draw_picture,Toast.LENGTH_SHORT).show()
            } finally { busy=false }
        }
    }
    val failed=loadFailed||renderFailed
    if(editingLyrics) {
        var draft by remember { mutableStateOf(selected) }
        AlertDialog(
            onDismissRequest={editingLyrics=false},
            title={Text(stringResource(R.string.story_lyrics_title))},
            text={
                Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.story_lyrics_hint),style=MaterialTheme.typography.bodySmall)
                    LazyColumn(Modifier.heightIn(max=320.dp)) {
                        itemsIndexed(lyrics) { index,line ->
                            val checked=index in draft
                            val allowed=checked||draft.size<2
                            Row(Modifier.fillMaxWidth().clickable(enabled=allowed) {
                                draft=if(checked) draft-index else draft+index
                            }.padding(vertical=6.dp),verticalAlignment=Alignment.CenterVertically) {
                                Checkbox(checked=checked,onCheckedChange=null,enabled=allowed)
                                Spacer(Modifier.width(12.dp))
                                Text(line,modifier=Modifier.weight(1f),style=MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                    TextButton(onClick={draft=emptySet()}) {Text(stringResource(R.string.story_no_lyrics))}
                }
            },
            confirmButton={TextButton(onClick={selected=draft;editingLyrics=false}) {Text(stringResource(R.string.story_apply))}},
            dismissButton={TextButton(onClick={editingLyrics=false}) {Text(stringResource(android.R.string.cancel))}},
        )
    }
    BoxWithConstraints(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal=20.dp)) {
        val previewWidth=minOf(maxWidth*.70f,(maxHeight-220.dp).coerceAtLeast(140.dp)*(9f/16f),360.dp)
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom=20.dp),
            verticalArrangement=Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.story_title),style=MaterialTheme.typography.headlineMedium,fontWeight=FontWeight.W800)
            Box(Modifier.width(previewWidth).align(Alignment.CenterHorizontally).aspectRatio(9f/16f)
                .clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment=Alignment.Center) {
                val image=poster
                when {
                    image!=null -> Image(image.asImageBitmap(),target.title,Modifier.fillMaxWidth(),contentScale=ContentScale.Fit)
                    failed -> Text(stringResource(R.string.couldnt_draw_picture),textAlign=TextAlign.Center)
                    else -> CircularProgressIndicator()
                }
            }
            Text(stringResource(R.string.story_background),style=MaterialTheme.typography.titleSmall)
            PillSegmentedControl(options=StoryBackground.entries.map { stringResource(it.label) },
                selectedIndex=background.ordinal,onSelect={background=StoryBackground.entries[it]},enabled=!busy)
            if(target.song!=null) {
                TextButton(onClick={editingLyrics=true},enabled=!busy&&!lyricsLoading&&lyrics.isNotEmpty(),
                    modifier=Modifier.fillMaxWidth()) {
                    Text(when {
                        lyricsLoading -> stringResource(R.string.story_lyrics_loading)
                        lyrics.isEmpty() -> stringResource(R.string.story_lyrics_unavailable)
                        else -> stringResource(R.string.story_lyrics_selection,selected.size)
                    })
                }
            }
            PillSegmentedControl(options=listOf(stringResource(R.string.story_png),stringResource(R.string.story_mp4)),
                selectedIndex=if(videoMode)1 else 0,onSelect={videoMode=it==1},enabled=!busy)
            if(videoMode)Text(stringResource(R.string.story_motion_hint),style=MaterialTheme.typography.bodySmall,
                color=MaterialTheme.colorScheme.onSurfaceVariant)
            if(failed) ShareAction(stringResource(R.string.retry),Icons.Rounded.IosShare,false,!busy,modifier=Modifier.fillMaxWidth()) { retry++ }
            if(busy) {
                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                    CircularProgressIndicator(Modifier.size(20.dp),strokeWidth=2.dp)
                    Text(stringResource(R.string.story_exporting),modifier=Modifier.weight(1f),style=MaterialTheme.typography.bodySmall)
                    TextButton(onClick={job?.cancel()}) {Text(stringResource(android.R.string.cancel))}
                }
            }
            Row(horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                ShareAction(label=stringResource(R.string.save),icon=Icons.Rounded.Download,accent=false,
                    enabled=poster!=null&&!saved&&!busy,saved=saved,savedLabel=stringResource(R.string.saved),modifier=Modifier.weight(1f)) {output(false)}
                ShareAction(label=stringResource(R.string.share),icon=Icons.Rounded.IosShare,accent=true,
                    enabled=poster!=null&&!busy,modifier=Modifier.weight(1f)) {output(true)}
            }
            target.link?.let { link ->
                TextButton(enabled=!busy,onClick={
                    val intent=Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,link)
                    context.startActivity(Intent.createChooser(intent,target.title))
                },modifier=Modifier.fillMaxWidth()) {Text(stringResource(R.string.story_share_link))}
            }
            onShareToFriends?.let { action ->
                ShareAction(stringResource(R.string.story_share_friends),Icons.Rounded.IosShare,false,!busy,modifier=Modifier.fillMaxWidth()) {action()}
            }
        }
    }
}
