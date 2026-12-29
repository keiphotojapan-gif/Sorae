package com.music.sorae.ui.replay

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
internal suspend fun renderSongPoster(context: Context, song: Song): Bitmap {
    val artwork = withContext(Dispatchers.IO) {
        song.thumbnailUrl?.takeIf { it.isNotBlank() }?.let { loadBitmap(context, it) }
    }
    return withContext(Dispatchers.Default) {
        val result = Bitmap.createBitmap(SONG_POSTER_WIDTH, SONG_POSTER_HEIGHT, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(result)
        val fonts = Fonts(context)
        drawBackdrop(canvas, artwork, 0f)
        drawArtwork(canvas, artwork, song.title, 108f, 224f, 864f, false)
        drawPosterText(canvas, song.title, fonts.heading(96f, Color.WHITE), 108f, 1180f, 864, 3)
        drawPosterText(canvas, song.artist, fonts.body(54f, 0xD9FFFFFF.toInt()), 108f, 1550f, 864, 2)
        canvas.drawText("Sorae", 108f, 1804f, fonts.heading(50f, Color.WHITE))
        drawLogo(canvas, context, 972f, 1804f)
        result
    }
}

/** StaticLayout keeps Japanese, RTL, emoji and long titles inside the safe area. */
private fun drawPosterText(canvas: Canvas, text: String, paint: Paint, x: Float, y: Float, width: Int, lines: Int) {
    val layout = StaticLayout.Builder.obtain(text, 0, text.length, TextPaint(paint), width)
        .setAlignment(Layout.Alignment.ALIGN_NORMAL)
        .setIncludePad(false)
        .setMaxLines(lines)
        .setEllipsize(TextUtils.TruncateAt.END)
        .build()
    canvas.save()
    canvas.translate(x, y)
    layout.draw(canvas)
    canvas.restore()
}

@Composable
fun SongShareSheet(song: Song, onDismiss: () -> Unit) {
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
            poster = renderSongPoster(context, song)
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
