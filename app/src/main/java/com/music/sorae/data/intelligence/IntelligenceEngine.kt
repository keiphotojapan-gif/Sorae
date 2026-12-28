package com.music.sorae.data.intelligence

import com.music.sorae.data.model.Song
import java.time.LocalDateTime
import java.util.Locale
import kotlin.math.ln

/** An offline, deterministic recommendation core, not a trained generative model.
 * Only user-owned/imported local files participate; provider rows and provider
 * downloads are intentionally not analyzed or sent to any external service.
 */
object IntelligenceEngine {
    enum class Mode { PERSONAL, TIME_MIX, UNPLAYED, RECENTLY_ADDED }

    data class Listen(val id: String, val plays: Int, val milliseconds: Long)
    data class Taste(
        val learn: Boolean = true,
        val preferredArtists: Set<String> = emptySet(),
        val excludedArtists: Set<String> = emptySet(),
        val excludedTracks: Set<String> = emptySet(),
    )
    data class Pick(val song: Song, val score: Double)

    fun artistKey(artist: String): String = artist.trim().lowercase(Locale.ROOT)

    fun eligible(song: Song): Boolean =
        !song.isVideo && !song.isPodcast && !song.localUri.isNullOrBlank() &&
            song.videoId == song.localUri

    fun recommend(
        catalog: List<Song>,
        recent: List<Listen>,
        allTime: List<Listen>,
        liked: Set<String>,
        taste: Taste,
        mode: Mode,
        query: String,
        now: LocalDateTime,
        limit: Int = 30,
    ): List<Pick> {
        if (limit <= 0 || (!taste.learn && mode == Mode.UNPLAYED)) return emptyList()
        val allowed = catalog.asSequence().filter(::eligible)
            .distinctBy { it.videoId }
            .filterNot { it.videoId in taste.excludedTracks || artistKey(it.artist) in taste.excludedArtists }
            .toList()
        val allowedById = allowed.associateBy { it.videoId }
        val affinity = mutableMapOf<String, Double>()
        val listened = if (taste.learn) allTime.filter { it.plays > 0 || it.milliseconds > 0 }
            .mapTo(hashSetOf()) { it.id } else emptySet()
        val recentScore = mutableMapOf<String, Double>()
        if (taste.learn) {
            for (entry in recent) {
                val song = allowedById[entry.id] ?: continue
                val strength = ln(1.0 + entry.plays.coerceAtLeast(0)) +
                    ln(1.0 + entry.milliseconds.coerceAtLeast(0) / 60000.0)
                recentScore[song.videoId] = (recentScore[song.videoId] ?: 0.0) + strength
                val artist = artistKey(song.artist)
                affinity[artist] = (affinity[artist] ?: 0.0) + strength
            }
        }
        val terms = query.trim().lowercase(Locale.ROOT).split(Regex("\\s+"))
            .filter { it.isNotBlank() }.take(12)
        val slot = now.toLocalDate().toEpochDay() * 4L + now.hour / 6
        fun rotation(id: String): Double {
            val value = (id + ":" + slot).hashCode().toLong() and 0xffffffffL
            return value / 4294967296.0
        }
        val ranked = allowed.asSequence().filter { song ->
            val haystack = listOf(song.title, song.artist, song.albumName.orEmpty())
                .joinToString(" ").lowercase(Locale.ROOT)
            terms.all { it in haystack }
        }.filter { mode != Mode.UNPLAYED || it.videoId !in listened }
            .map { song ->
                val artist = artistKey(song.artist)
                val preference = if (artist in taste.preferredArtists) 8.0 else 0.0
                val favorite = if (song.localUri in liked) 3.0 else 0.0
                val history = (recentScore[song.videoId] ?: 0.0) +
                    ln(1.0 + (affinity[artist] ?: 0.0))
                val base = preference + favorite + history
                val score = when (mode) {
                    Mode.PERSONAL -> base
                    Mode.TIME_MIX -> base * 0.4 + rotation(song.videoId) * 10.0
                    Mode.UNPLAYED -> base
                    Mode.RECENTLY_ADDED -> (song.localDateAddedSeconds ?: 0).toDouble()
                }
                Pick(song, score)
            }.sortedWith(compareByDescending<Pick> { it.score }.thenBy { it.song.videoId })
            .toList()
        // Diversify the personal/discovery mix without silently dropping tracks.
        if (mode == Mode.RECENTLY_ADDED) return ranked.take(limit)
        val output = mutableListOf<Pick>()
        val remaining = ranked.toMutableList()
        while (remaining.isNotEmpty() && output.size < limit) {
            val previous = output.lastOrNull()?.song?.artist?.let(::artistKey)
            val next = remaining.indexOfFirst { artistKey(it.song.artist) != previous }
                .let { if (it < 0) 0 else it }
            output.add(remaining.removeAt(next))
        }
        return output
    }

    /** Explicit insertion only; never mutates or removes the existing queue. */
    fun suggestedInsertions(queue: List<Song>, picks: List<Pick>, limit: Int = 5): List<Song> {
        val known = queue.mapTo(hashSetOf()) { it.videoId }
        return picks.asSequence().map { it.song }.filter(::eligible)
            .filter { known.add(it.videoId) }.take(limit.coerceAtLeast(0)).toList()
    }
}
