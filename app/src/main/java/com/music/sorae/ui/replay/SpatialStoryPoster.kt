package com.music.sorae.ui.replay

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import androidx.core.content.res.ResourcesCompat
import com.music.sorae.R
import com.music.sorae.data.SongInfoRepository
import com.music.sorae.data.model.BrowseType
import com.music.sorae.data.model.Song
import com.music.sorae.data.stats.ArtistFacts
import com.music.sorae.ui.components.BrowseTarget
import com.music.sorae.ui.components.SpatialMediaFormat
import com.music.sorae.ui.components.SpatialStoryArtwork
import com.music.sorae.ui.components.ArtistStoryArtwork
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

internal const val SONG_POSTER_WIDTH = 1080
internal const val SONG_POSTER_HEIGHT = 1920

internal enum class StoryKind(val label: Int) {
    SONG(R.string.story_song), ALBUM(R.string.story_album), ARTIST(R.string.story_artist), PLAYLIST(R.string.story_playlist)
}
internal enum class StoryBackground(val label: Int) {
    DYNAMIC(R.string.story_dynamic), DARK(R.string.story_dark), LIGHT(R.string.story_light), ARTWORK(R.string.story_artwork)
}
internal data class StoryTarget(
    val kind: StoryKind,
    val title: String,
    val subtitle: String,
    val art: String?,
    val song: Song? = null,
    val browse: BrowseTarget? = null,
    val format: SpatialMediaFormat = SpatialMediaFormat.VINYL,
) {
    val id: String get() = song?.videoId ?: browse?.browseId ?: title
    val link: String? get() = browse?.let { storyBrowseLink(it.type,it.browseId) }
    companion object {
        fun song(song: Song) = StoryTarget(StoryKind.SONG,song.title,song.artist,song.thumbnailUrl,
            song=song,format=if(song.isVideo) SpatialMediaFormat.DVD else SpatialMediaFormat.VINYL)
        fun browse(target: BrowseTarget): StoryTarget {
            val kind=when(target.type) {
                BrowseType.ALBUM -> StoryKind.ALBUM
                BrowseType.ARTIST -> StoryKind.ARTIST
                BrowseType.PLAYLIST -> StoryKind.PLAYLIST
                BrowseType.OTHER -> error("Unsupported story type")
            }
            return StoryTarget(kind,target.title,target.subtitle,
                target.thumbnailUrl ?: target.songs.firstOrNull()?.thumbnailUrl,browse=target,
                format=when(target.type) {
                    BrowseType.ARTIST -> SpatialMediaFormat.DVD
                    BrowseType.PLAYLIST -> SpatialMediaFormat.CD
                    else -> SpatialMediaFormat.VINYL
                })
        }
    }
}

/** Local/invalid IDs never become public URLs. Keep the former release links. */
internal fun storyBrowseLink(type: BrowseType, id: String?): String? {
    if(id==null || !id.matches(Regex("[A-Za-z0-9_-]{1,150}")))return null
    return when(type) {
        BrowseType.ALBUM -> id.takeIf { it.startsWith("MPRE") || it.startsWith("OLAK") }?.let { "https://music.youtube.com/browse/$it" }
        BrowseType.ARTIST -> id.takeIf { it.startsWith("UC") }?.let { "https://music.youtube.com/channel/$it" }
        BrowseType.PLAYLIST -> id.removePrefix("VL").takeIf { it.isNotBlank() && (id.startsWith("VL") || it.startsWith("PL") || it.startsWith("OLAK")) }?.let { "https://music.youtube.com/playlist?list=$it" }
        else -> null
    }
}
internal data class StoryPose(val yaw: Float, val extraction: Float)
internal fun storyPose(phase: Float): StoryPose {
    val angle=phase.coerceIn(0f,1f)*2.0*PI
    return StoryPose(24f+8f*sin(angle).toFloat(),.72f+.28f*cos(angle).toFloat())
}
internal fun storyReleaseYear(value: String?): String? =
    value?.trim()?.takeIf { it.matches(Regex("(?:18|19|20)[0-9]{2}")) }

internal data class StoryAssets(val artwork: Bitmap?,val metadata: List<String>)

private suspend fun <T> optionalStory(block: suspend () -> T): T? = try { block() }
    catch (e: CancellationException) { throw e } catch (_: Exception) { null }

internal suspend fun storyAssets(context: Context,target: StoryTarget): StoryAssets = withContext(Dispatchers.IO) {
    val art=target.art?.takeIf(String::isNotBlank)?.let { withTimeoutOrNull(6500) { loadBitmap(context,it) } }
    val details=mutableListOf<String>()
    val song=target.song
    val browse=target.browse
    if(song!=null) {
        val local=song.localUri?.takeIf { it==song.videoId && (it.startsWith("content://")||it.startsWith("file://")) }
        if(local!=null) {
            val tags=optionalStory {
                val retriever=MediaMetadataRetriever()
                try {
                    retriever.setDataSource(context,Uri.parse(local))
                    listOf(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_YEAR),
                        retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_GENRE))
                } finally {retriever.release()}
            }
            storyReleaseYear(tags?.getOrNull(0))?.let { details.add(it) }
            tags?.getOrNull(1)?.trim()?.takeIf(String::isNotBlank)?.let { details.add(it.take(80)) }
        } else {
            val info=withTimeoutOrNull(5500) { optionalStory { SongInfoRepository.load(song) } }
            storyReleaseYear(info?.releaseYear ?: info?.releaseDate?.take(4))?.let { details.add(it) }
            (info?.album ?: song.albumName)?.trim()?.takeIf(String::isNotBlank)?.takeIf { it!=target.title }?.let { details.add(it) }
            artistGenre(context,song.artist,song.artistId)?.let { details.add(it) }
        }
    } else if(browse!=null) {
        if(browse.type==BrowseType.ARTIST) {
            artistGenre(context,browse.title,browse.browseId)?.let { details.add(it) }
        } else if(browse.type==BrowseType.ALBUM) {
            // The page already exposes its source year/artist in its subtitle.
            // Only a standalone year token is a year, never digits in a name.
            val first=browse.songs.firstOrNull()
            if(first!=null && browse.songs.all { it.artist==first.artist }) {
                artistGenre(context,first.artist,first.artistId)?.let { details.add(it) }
            }
        }
    }
    StoryAssets(art,details.distinct().filterNot { it in target.subtitle.split('•','·').map(String::trim) })
}
private fun artistGenre(context: Context,name: String,id: String?): String? {
    if(name.isBlank())return null
    val known=ArtistFacts.browseIdFor(name)
    if(id!=null && known!=id)return null
    val genre=ArtistFacts.genresFor(name).firstOrNull() ?: return null
    return context.getString(R.string.story_artist_genre,genre)
}

/** Fixed safe-area design; PNG and MP4 share the same composition. */
internal class SpatialStoryScene(context: Context, target: StoryTarget, assets: StoryAssets, background: StoryBackground, lyrics: String) {
    private val backdrop=Bitmap.createBitmap(SONG_POSTER_WIDTH,SONG_POSTER_HEIGHT,Bitmap.Config.ARGB_8888)
    private val artwork=if(target.kind!=StoryKind.ARTIST)SpatialStoryArtwork(assets.artwork,target.format,0xFF626975.toInt())else null
    private val artistArtwork=if(target.kind==StoryKind.ARTIST)ArtistStoryArtwork(assets.artwork,target.title,target.subtitle)else null
    private val area=RectF(94f,362f,986f,1150f)
    init {
        val canvas=Canvas(backdrop)
        val light=background==StoryBackground.LIGHT
        val ink=if(light) 0xFF16171A.toInt() else Color.WHITE
        val sub=if(light) 0xCC16171A.toInt() else 0xE6FFFFFF.toInt()
        val paint=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        when(background) {
            StoryBackground.DYNAMIC -> drawBackdrop(canvas,assets.artwork,0f)
            StoryBackground.DARK -> canvas.drawColor(0xFF101114.toInt())
            StoryBackground.LIGHT -> canvas.drawColor(0xFFF1F0ED.toInt())
            StoryBackground.ARTWORK -> {
                canvas.drawColor(0xFF101114.toInt())
                assets.artwork?.let { image ->
                    val scale=maxOf(1080f/image.width,1920f/image.height)
                    paint.shader=BitmapShader(image,Shader.TileMode.CLAMP,Shader.TileMode.CLAMP).apply {
                        setLocalMatrix(Matrix().apply {setScale(scale,scale);postTranslate((1080-image.width*scale)/2f,(1920-image.height*scale)/2f)})
                    }
                    canvas.drawRect(0f,0f,1080f,1920f,paint);paint.shader=null
                }
                paint.shader=LinearGradient(0f,0f,0f,1920f,intArrayOf(0xAA000000.toInt(),0x65000000,0xE8000000.toInt()),null,Shader.TileMode.CLAMP)
                canvas.drawRect(0f,0f,1080f,1920f,paint);paint.shader=null
            }
        }
        val fonts=Fonts(context)
        // Center the real Sorae wordmark and existing vector mark as a unit.
        val brand=fonts.brand(92f,ink)
        val bw=brand.measureText("sorae")
        val markW=112f;val markH=markW*44f/66f
        val x=(1080f-bw-26f-markW)/2f
        canvas.drawText("sorae",x,302f,brand)
        ResourcesCompat.getDrawable(context.resources,R.drawable.ic_logo,null)?.mutate()?.apply {
            setTint(ink);setBounds((x+bw+26f).toInt(),(303-markH).toInt(),(x+bw+26f+markW).toInt(),303);draw(canvas)
        }
        var y=1172f
        y=storyText(canvas,context.getString(target.kind.label),fonts.body(32f,sub,bold=true),y,1)+12f
        y=storyText(canvas,target.title,fonts.heading(65f,ink),y,2)+10f
        if(target.subtitle.isNotBlank())y=storyText(canvas,target.subtitle,fonts.body(40f,sub),y,2)+12f
        val meta=assets.metadata.joinToString("  ·  ")
        if(meta.isNotBlank())y=storyText(canvas,meta,fonts.body(32f,sub),y,1)+15f
        if(lyrics.isNotBlank()&&y<1620f) {
            canvas.save()
            canvas.clipRect(96f,y,984f,1690f)
            storyText(canvas,lyrics,fonts.body(38f,ink,bold=true),y,2)
            canvas.restore()
        }
    }
    @Synchronized fun render(target: Bitmap, phase: Float=0f) {
        val c=Canvas(target)
        c.drawColor(Color.BLACK)
        c.scale(target.width/1080f,target.height/1920f)
        c.drawBitmap(backdrop,0f,0f,null)
        val pose=storyPose(phase)
        artwork?.draw(c,area,pose.yaw,pose.extraction)
        artistArtwork?.draw(c,area,pose.yaw,pose.extraction)
    }
    fun still(): Bitmap = Bitmap.createBitmap(SONG_POSTER_WIDTH,SONG_POSTER_HEIGHT,Bitmap.Config.ARGB_8888).also { render(it) }
}
private fun storyText(canvas: Canvas,text: String,paint: Paint,y: Float,lines: Int): Float {
    val layout=StaticLayout.Builder.obtain(text,0,text.length,TextPaint(paint),888)
        .setAlignment(Layout.Alignment.ALIGN_CENTER).setIncludePad(false)
        .setMaxLines(lines).setEllipsize(TextUtils.TruncateAt.END).build()
    canvas.save()
    canvas.translate(96f,y)
    layout.draw(canvas)
    canvas.restore()
    return y+layout.height
}
