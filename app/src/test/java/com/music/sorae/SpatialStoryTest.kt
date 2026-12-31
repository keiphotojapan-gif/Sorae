package com.music.sorae.ui.replay

import com.music.sorae.data.model.BrowseType
import com.music.sorae.data.model.Song
import com.music.sorae.ui.components.BrowseTarget
import com.music.sorae.ui.components.SpatialMediaFormat
import org.junit.Assert.*
import org.junit.Test

class SpatialStoryTest {
    @Test fun formatsFollowSubject() {
        val song=Song("abcdefghijk","Title","Artist",null)
        assertEquals(SpatialMediaFormat.VINYL,StoryTarget.song(song).format)
        assertEquals(SpatialMediaFormat.DVD,StoryTarget.song(song.copy(isVideo=true)).format)
        for(type in listOf(BrowseType.ALBUM,BrowseType.ARTIST,BrowseType.PLAYLIST)) {
            val subject=StoryTarget.browse(BrowseTarget("id","Title","Artist",type=type))
            assertEquals(when(type) { BrowseType.ALBUM -> SpatialMediaFormat.VINYL; BrowseType.PLAYLIST -> SpatialMediaFormat.CD; else -> SpatialMediaFormat.DVD },subject.format)
        }
    }
    @Test fun motionIsBoundedAndLoops() {
        val first=storyPose(0f); val last=storyPose(1f)
        assertEquals(first.yaw,last.yaw,.001f)
        assertEquals(first.extraction,last.extraction,.001f)
        for(i in 0..100) {
            val p=storyPose(i/100f)
            assertTrue(p.yaw in 16f..32f)
            assertTrue(p.extraction in .43f..1.001f)
        }
    }
    @Test fun onlyRealLinksAndYears() {
        assertNull(storyBrowseLink(BrowseType.PLAYLIST,"local:playlist:1"))
        assertNull(storyBrowseLink(BrowseType.ALBUM,"bad/../../"))
        assertEquals("https://music.youtube.com/playlist?list=PLabc",storyBrowseLink(BrowseType.PLAYLIST,"VLPLabc"))
        assertEquals("https://music.youtube.com/channel/UCabc",storyBrowseLink(BrowseType.ARTIST,"UCabc"))
        assertEquals("2024",storyReleaseYear("2024"))
        assertNull(storyReleaseYear("Album 2024"))
    }
    @Test fun selectedLyricsInOriginalOrder() {
        assertEquals("first\nthird",selectedStoryLyrics(listOf("first","second","third"),setOf(2,0)))
        assertEquals("",selectedStoryLyrics(listOf("first"),emptySet()))
    }
}
