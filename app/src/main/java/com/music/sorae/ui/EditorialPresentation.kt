package com.music.sorae.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import com.music.sorae.data.model.TopPick
import com.music.sorae.data.stats.ListeningStats
import com.music.sorae.data.stats.ReplayPeriod
import com.music.sorae.data.stats.ReplaySummary
import com.music.sorae.ui.screens.EditorialPresentation
import com.music.sorae.ui.screens.EditorialTaste
import kotlinx.coroutines.CancellationException

/** A snapshot per tab visit; never re-rank continuously as a song plays. */
@Composable
fun rememberEditorialPresentation(
    tab: Int,
    foreground: Boolean,
    recommendations: List<TopPick>?,
    reducedMotion: Boolean,
    reducedBlur: Boolean,
): EditorialPresentation {
    val history by produceState(EditorialTaste(), tab, foreground) {
        if (!foreground) return@produceState
        try {
            value = editorialTaste(ListeningStats.summary(ReplayPeriod.THIS_MONTH))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // Missing history must not stop any tab from loading.
            value = EditorialTaste()
        }
    }
    // Do not reorder a visible grid when a history read or recommendation
    // request completes mid-scroll. Refresh the ranking on the next visit.
    val visitTaste = remember(tab, foreground) {
        history.copy(moodParams = recommendations.orEmpty().mapNotNull { it.mood?.params }.toSet())
    }
    return remember(visitTaste, reducedMotion, reducedBlur) {
        EditorialPresentation(visitTaste, reducedMotion, reducedBlur)
    }
}

/** Reuse Replay's actual listening-time/play-count ranking. Do not invent affinities. */
private fun editorialTaste(summary: ReplaySummary): EditorialTaste {
    val ids = mutableMapOf<String, Int>()
    val names = mutableMapOf<String, Int>()
    val genres = mutableMapOf<String, Int>()
    fun add(map: MutableMap<String, Int>, key: String?, rank: Int, normalize: Boolean = false) {
        val clean = key?.takeIf { it.isNotBlank() }?.let {
            if (normalize) EditorialTaste.normalize(it) else it
        }?.takeIf { it.isNotBlank() } ?: return
        val score = (1_000 - rank * 5).coerceAtLeast(1)
        map[clean] = maxOf(map[clean] ?: 0, score)
    }
    summary.songs.take(150).forEachIndexed { index, entry ->
        val song = entry.song
        add(ids, song.videoId, index)
        add(ids, song.albumId, index)
        add(ids, song.artistId, index)
        add(ids, song.playbackSourceId, index)
        add(names, song.title, index, true)
        add(names, song.albumName, index, true)
        add(names, song.artist, index, true)
        add(names, song.playbackSource, index, true)
    }
    (summary.albums.take(150) + summary.artists.take(150)).forEachIndexed { index, entry ->
        add(ids, entry.browseId, index)
        add(names, entry.title, index, true)
    }
    summary.genres.take(100).forEachIndexed { index, entry -> add(genres, entry.title, index, true) }
    return EditorialTaste(ids = ids, names = names, genres = genres)
}
