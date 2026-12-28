package com.music.sorae.data.intelligence

import com.music.sorae.data.model.Song
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDateTime

class IntelligenceCommandTest {
    @Test fun japaneseArtistAndFullWidthCount() {
        val request = IntelligenceCommand.parse("宇多田ヒカルの曲を１０曲選んで")!!
        assertEquals("宇多田ヒカル", request.query)
        assertEquals(IntelligenceCommand.Field.ARTIST, request.field)
        assertEquals(10, request.count)
    }
    @Test fun englishArtist() {
        val request = IntelligenceCommand.parse("Play 5 songs by Artist A")!!
        assertEquals("Artist A", request.query)
        assertEquals(5, request.count)
        assertEquals(IntelligenceCommand.Field.ARTIST, request.field)
    }
    @Test fun modesAndCounts() {
        assertEquals(IntelligenceEngine.Mode.RECENTLY_ADDED, IntelligenceCommand.parse("最近追加した曲を5曲")!!.mode)
        assertEquals(IntelligenceEngine.Mode.UNPLAYED, IntelligenceCommand.parse("まだ聴いたことのない曲を10曲")!!.mode)
        assertTrue(IntelligenceCommand.parse("お気に入りの曲を3曲")!!.favoritesOnly)
        assertEquals(21, IntelligenceCommand.parse("夜に聴く曲を8曲")!!.hourOverride)
        assertEquals(15, IntelligenceCommand.parse("おすすめを15曲")!!.count)
        assertEquals(10, IntelligenceCommand.parse("10 unplayed songs")!!.count)
    }
    @Test fun rejectsUnsupportedAndInvalidCounts() {
        assertNull(IntelligenceCommand.parse("新曲を5曲"))
        assertNull(IntelligenceCommand.parse("悲しい曲を5曲"))
        assertNull(IntelligenceCommand.parse("おすすめを0曲"))
        assertNull(IntelligenceCommand.parse("おすすめを51曲"))
        assertNull(IntelligenceCommand.parse("おすすめを5曲10曲"))
        assertNull(IntelligenceCommand.parse(""))
    }
    @Test fun quotedFieldsAreExplicit() {
        assertEquals(IntelligenceCommand.Field.ALBUM, IntelligenceCommand.parse("アルバム「Blue」から")!!.field)
        assertEquals("Blue", IntelligenceCommand.parse("曲名「Blue」")!!.query)
    }
    @Test fun requestedFieldAndFavoritesFilterRealLocalMusic() {
        fun song(id: String, title: String, artist: String) =
            Song("content://local/" + id, title, artist, null, localUri = "content://local/" + id)
        val a = song("a", "Blue", "Artist A")
        val b = song("b", "Artist A", "Artist B")
        val c = song("c", "Red", "Artist A")
        val p = IntelligenceCommand.parse("Play 5 songs by Artist A")!!
        val picks = IntelligenceEngine.recommend(listOf(a,b,c), emptyList(), emptyList(), setOf(c.videoId),
            IntelligenceEngine.Taste(), p.mode, p.query, LocalDateTime.of(2026,12,28,8,0),
            p.count, p.field, favoritesOnly = true)
        assertEquals(listOf(c), picks.map { it.song })
    }
    @Test fun duplicateUriAlreadyInQueueIsNotInserted() {
        val uri = "content://local/a"
        val candidate = Song(uri, "A", "Artist", null, localUri = uri)
        val existing = candidate.copy(videoId = "old-id")
        assertTrue(IntelligenceEngine.suggestedInsertions(listOf(existing),
            listOf(IntelligenceEngine.Pick(candidate, 1.0))).isEmpty())
    }
}
