package com.music.sorae.ui.replay

import kotlinx.coroutines.ensureActive

import com.music.sorae.data.lyrics.EmbeddedLyrics
import com.music.sorae.data.lyrics.LyricLine
import com.music.sorae.data.lyrics.LyricsRepository
import com.music.sorae.data.model.durationMillis
import com.music.sorae.data.settings.AppSettings
import kotlinx.coroutines.withTimeoutOrNull

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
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
import com.music.sorae.data.model.Song
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal const val SONG_POSTER_WIDTH = 1080
internal const val SONG_POSTER_HEIGHT = 1920

/** Exactly one still picture: reuse Replay's actual palette, art, type and mark. */
internal suspend fun renderSongPoster(context: Context, song: Song, excerpt: String = ""): Bitmap {
    val artwork = withContext(Dispatchers.IO) {
        song.thumbnailUrl?.takeIf { it.isNotBlank() }?.let { loadBitmap(context, it) }
    }
    return withContext(Dispatchers.Default) {
        val result = Bitmap.createBitmap(SONG_POSTER_WIDTH, SONG_POSTER_HEIGHT, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(result)
        val fonts = Fonts(context)
        drawBackdrop(canvas, artwork, 0f)
        // Story safe area: brand, sleeve and all text stay away from the
        // account header at the top and reply/share controls at the bottom.
        val brand = fonts.heading(72f, Color.WHITE)
        val brandWidth = brand.measureText("Sorae")
        val logoScale = 1.48f
        val logoWidth = 66f * logoScale
        val groupWidth = brandWidth + 24f + logoWidth
        val brandX = (SONG_POSTER_WIDTH - groupWidth) / 2f
        canvas.drawText("Sorae", brandX, 296f, brand)
        drawLogo(canvas, context, brandX + groupWidth, 297f, scale = logoScale)

        val artTop = if (excerpt.isBlank()) 388f else 344f
        drawArtwork(canvas, artwork, song.title, 180f, artTop, 720f, false)
        val titleBottom = drawPosterText(canvas, song.title, fonts.heading(76f, Color.WHITE), 108f, artTop + 764f, 864, 2)
        val artistBottom = drawPosterText(canvas, song.artist, fonts.body(50f, 0xE6FFFFFF.toInt()), 108f, titleBottom + 10f, 864, 2)
        if (excerpt.isNotBlank()) {
            // Use measured text height, not separate fixed baselines that
            // leave a hole after a one-line title or overlap a long title.
            val lyricTop = artistBottom + 44f
            if (lyricTop < 1550f) {
                canvas.save()
                canvas.clipRect(108f, lyricTop, 972f, 1630f)
                drawPosterText(canvas, excerpt, fonts.body(43f, 0xE6FFFFFF.toInt(), bold = true), 108f, lyricTop, 864, 3)
                canvas.restore()
            }
        }
        result
    }
}

/** StaticLayout keeps Japanese, RTL, emoji and long titles inside the safe area. */
private fun drawPosterText(canvas: Canvas, text: String, paint: Paint, x: Float, y: Float, width: Int, lines: Int): Float {
    val layout = StaticLayout.Builder.obtain(text, 0, text.length, TextPaint(paint), width)
        .setAlignment(Layout.Alignment.ALIGN_CENTER)
        .setIncludePad(false)
        .setMaxLines(lines)
        .setEllipsize(TextUtils.TruncateAt.END)
        .build()
    canvas.save()
    canvas.translate(x, y)
    layout.draw(canvas)
    canvas.restore()
    return y + layout.height
}

/** A short excerpt from the actual track, never sample or guessed words.
 * The playback lyrics job and its current UI state are not mutated. */
private suspend fun songShareExcerpt(context: Context, song: Song): String {
    if (!AppSettings.syncedLyrics.value) return ""
    val sources = AppSettings.lyricsSources.value
    if (sources.isEmpty()) return ""
    val embedded = song.localUri?.let { EmbeddedLyrics.forUri(context, it) }
    if (!embedded.isNullOrEmpty()) return excerptOf(embedded)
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
    return excerptOf(result?.lines.orEmpty())
}

internal fun excerptOf(lines: List<LyricLine>): String =
    lines.asSequence().filter { !it.isGap && it.timingSource == null }
        .map { it.text.trim() }.filter { it.isNotBlank() }.distinct().take(2).joinToString("\n")

@Composable
fun SongShareSheet(song: Song, onDismiss: () -> Unit, onShareToFriends: (() -> Unit)? = null) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var poster by remember(song) { mutableStateOf<Bitmap?>(null) }
    var failed by remember(song) { mutableStateOf(false) }
    var saved by remember(song) { mutableStateOf(false) }
    var busy by remember(song) { mutableStateOf(false) }
    var retry by remember(song) { mutableStateOf(0) }
    LaunchedEffect(song, retry) {
        failed = false
        try {
            val excerpt = try { songShareExcerpt(context, song) }
                catch (cancel: CancellationException) { throw cancel }
                catch (_: Exception) { "" }
            poster = renderSongPoster(context, song, excerpt)
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            failed = true
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp)) {
        val previewWidth = minOf(maxWidth * .62f, (maxHeight - 180.dp).coerceAtLeast(120.dp) * (9f / 16f), 360.dp)
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 20.dp)) {
            Text(stringResource(R.string.share), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.W800)
            Spacer(Modifier.height(16.dp))
            Box(
                Modifier.width(previewWidth).align(Alignment.CenterHorizontally).aspectRatio(9f / 16f)
                    .clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                val image = poster
                when {
                    image != null -> Image(image.asImageBitmap(), song.title, Modifier.fillMaxWidth(), contentScale = ContentScale.Fit)
                    failed -> Text(stringResource(R.string.couldnt_draw_picture), textAlign = TextAlign.Center)
                    else -> CircularProgressIndicator()
                }
            }
            Spacer(Modifier.height(22.dp))
            if (failed) {
                ShareAction(stringResource(R.string.retry), Icons.Rounded.IosShare, false, true, modifier = Modifier.fillMaxWidth()) { retry++ }
            }
            onShareToFriends?.let { action ->
                ShareAction("Soraeの友達に共有", Icons.Rounded.IosShare, false, !busy, modifier = Modifier.fillMaxWidth()) { action() }
                Spacer(Modifier.height(10.dp))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ShareAction(
                    label = stringResource(R.string.save), icon = Icons.Rounded.Download, accent = false,
                    enabled = poster != null && !saved && !busy, saved = saved, savedLabel = stringResource(R.string.saved),
                    modifier = Modifier.weight(1f),
                ) {
                    val image = poster ?: return@ShareAction
                    busy = true
                    scope.launch {
                        try {
                            saved = saveToGallery(context, image, song.videoId.hashCode().toUInt().toString(16), prefix = "sorae-song")
                            if (!saved) Toast.makeText(context, R.string.couldnt_draw_picture, Toast.LENGTH_SHORT).show()
                        } finally { busy = false }
                    }
                }
                ShareAction(
                    label = stringResource(R.string.share), icon = Icons.Rounded.IosShare, accent = true,
                    enabled = poster != null && !busy, modifier = Modifier.weight(1f),
                ) {
                    val image = poster ?: return@ShareAction
                    busy = true
                    scope.launch {
                        try {
                            val uri = cacheForSharing(context, image, fileName = "song-card.png")
                            if (uri == null) Toast.makeText(context, R.string.couldnt_draw_picture, Toast.LENGTH_SHORT).show()
                            else {
                                context.startActivity(Intent.createChooser(sendIntent(uri), song.title))
                                onDismiss()
                            }
                        } catch (cancel: CancellationException) {
                            throw cancel
                        } catch (_: Exception) {
                            Toast.makeText(context, R.string.couldnt_draw_picture, Toast.LENGTH_SHORT).show()
                        } finally { busy = false }
                    }
                }
            }
        }
    }
}
