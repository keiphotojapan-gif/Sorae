package com.music.sorae.data.intelligence

import com.music.sorae.data.model.Song
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDateTime

class IntelligenceEngineTest {
    private val now = LocalDateTime.of(2026, 12, 28, 8, 0)
    private val a = song("a", "A", "Artist A")
    private val b = song("b", "B", "Artist A")
    private val c = song("c", "C", "Artist C")
    private fun song(id: String, title: String, artist: String) =
        Song("content://local/" + id, title, artist, null, localUri = "content://local/" + id)

    private fun picks(
        catalog: List<Song> = listOf(a, b, c),
        taste: IntelligenceEngine.Taste = IntelligenceEngine.Taste(),
        mode: IntelligenceEngine.Mode = IntelligenceEngine.Mode.PERSONAL,
        query: String = "",
        history: List<IntelligenceEngine.Listen> = emptyList(),
        liked: Set<String> = emptySet(),
    ) = IntelligenceEngine.recommend(catalog, history, history, liked, taste, mode, query, now)

    @Test fun filtersProviderRowsAndDuplicateIds() {
        val remote = Song("remote", "Remote", "Remote", null)
        val downloaded = a.copy(videoId = "provider-id")
        assertEquals(listOf(a.videoId), picks(listOf(a, a, remote, downloaded)).map { it.song.videoId })
    }
    @Test fun exclusionsWinOverPreferenceAndHistory() {
        val taste = IntelligenceEngine.Taste(preferredArtists = setOf("artist a"),
            excludedTracks = setOf(a.videoId), excludedArtists = setOf("artist c"))
        val history = listOf(IntelligenceEngine.Listen(a.videoId, 100, 1000000))
        assertEquals(listOf(b), picks(taste = taste, history = history).map { it.song })
    }
    @Test fun learnsFromEligibleLocalListeningAndFavorites() {
        val history = listOf(IntelligenceEngine.Listen(c.videoId, 10, 300000))
        assertEquals(c, picks(history = history).first().song)
        assertEquals(c, picks(liked = setOf(c.localUri!!)).first().song)
    }
    @Test fun queryMatchesRealMetadataAndNeverInventsTracks() {
        assertEquals(listOf(c), picks(query = "artist c").map { it.song })
        assertTrue(picks(query = "not in the catalog").isEmpty())
    }
    @Test fun unplayedAndLearningOptOut() {
        val history = listOf(IntelligenceEngine.Listen(a.videoId, 1, 1000))
        val mode = IntelligenceEngine.Mode.UNPLAYED
        assertFalse(picks(mode = mode, history = history).any { it.song == a })
        assertTrue(picks(mode = mode, taste = IntelligenceEngine.Taste(learn = false)).isEmpty())
        assertEquals(picks(taste = IntelligenceEngine.Taste(learn = false)),
            picks(taste = IntelligenceEngine.Taste(learn = false), history = history))
    }
    @Test fun timeMixStableAndVaried() {
        val mode = IntelligenceEngine.Mode.TIME_MIX
        assertEquals(picks(mode = mode), picks(mode = mode))
        val result = picks(mode = mode)
        assertEquals(3, result.map { it.song.videoId }.toSet().size)
    }
    @Test fun suggestionsDoNotDuplicateCurrentQueue() {
        val queue = listOf(a)
        assertEquals(setOf(b, c), IntelligenceEngine.suggestedInsertions(queue, picks()).toSet())
        assertEquals(listOf(a), queue)
    }
    @Test fun tasteSharesAndDiscoveryUseOnlyConsentedLocalHistory() {
        val history = listOf(IntelligenceEngine.Listen(a.videoId, 10, 120000),
            IntelligenceEngine.Listen(c.videoId, 1, 60000), IntelligenceEngine.Listen("remote", 99, 999999))
        assertEquals(listOf("Artist A", "Artist C"), IntelligenceEngine.artistShares(listOf(a,b,c), history, IntelligenceEngine.Taste()).map { it.name })
        assertTrue(IntelligenceEngine.artistShares(listOf(a,b,c), history, IntelligenceEngine.Taste(learn = false)).isEmpty())
        assertEquals(b, picks(taste = IntelligenceEngine.Taste(discovery = 100), history = history).first().song)
    }
    @Test fun recentAdditionIsNotReleaseDate() {
        val newer = a.copy(localDateAddedSeconds = 300)
        val older = c.copy(localDateAddedSeconds = 100)
        assertEquals(newer, picks(listOf(older, newer), mode = IntelligenceEngine.Mode.RECENTLY_ADDED).first().song)
    }
}
