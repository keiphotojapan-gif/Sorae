package com.music.sorae.ui.screens

import com.music.sorae.ui.components.LocalRecordPose
import com.music.sorae.ui.components.LocalRecordSelected
import com.music.sorae.ui.components.LocalRecordDistance
import com.music.sorae.ui.components.LocalSpatialQuality
import com.music.sorae.ui.components.SpatialQuality

import androidx.compose.foundation.layout.heightIn

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf

import androidx.compose.ui.platform.LocalLayoutDirection

import androidx.compose.animation.animateColorAsState
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.unit.sp

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.lazy.LazyListLayoutInfo
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.zIndex
import com.music.sorae.ui.theme.ArtworkPalette
import androidx.compose.ui.unit.LayoutDirection

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.coroutines.launch
import androidx.compose.animation.core.animateTo
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import coil3.compose.AsyncImage
import com.music.sorae.data.model.artworkAt
import com.music.sorae.data.model.HEADER_ART_PX
import com.music.sorae.ui.components.longPressMenuClickable
import com.music.sorae.ui.components.contextClick
import com.music.sorae.ui.components.thumbnailBorder
import com.music.sorae.ui.components.SHELF_CARD_WIDTH
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.gestures.ScrollableDefaults
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.music.sorae.data.model.MoodGenre
import com.music.sorae.data.model.ShelfItem
import com.music.sorae.ui.components.PAGE_GUTTER
import com.music.sorae.ui.components.ShelfRow
import java.util.Locale
import kotlin.math.abs

/**
 * Read-only preferences for layout, not a new recommendation service.
 * Unknown items keep their original order. Pin order always wins over taste.
 * No listening history or recommendation data is sent anywhere by this code.
 */
data class EditorialTaste(
    val ids: Map<String, Int> = emptyMap(),
    val names: Map<String, Int> = emptyMap(),
    val genres: Map<String, Int> = emptyMap(),
    val moodParams: Set<String> = emptySet(),
) {
    fun score(item: ShelfItem): Int = maxOf(
        item.browseId?.let { ids[it] } ?: 0,
        item.videoId?.let { ids[it] } ?: 0,
        names[normalize(item.title)] ?: 0,
    )

    fun score(item: MoodGenre): Int {
        val genre = genres[normalize(item.title)] ?: 0
        return maxOf(genre, if (item.params?.let { it in moodParams } == true) 2_000 else 0)
    }

    fun rankGenres(items: List<MoodGenre>): List<MoodGenre> =
        items.sortedByDescending { score(it) }

    fun rankShelf(items: List<ShelfItem>, pinned: List<String> = emptyList()): List<ShelfItem> {
        val pinOrder = pinned.withIndex().associate { (index, id) -> id to index }
        return items.sortedWith(compareBy<ShelfItem> {
            it.browseId?.let { id -> pinOrder[id] } ?: Int.MAX_VALUE
        }.thenByDescending { score(it) })
    }

    companion object {
        private val punctuation = Regex("[^\\p{L}\\p{N}]+")
        fun normalize(value: String): String =
            value.lowercase(Locale.ROOT).replace(punctuation, "")
    }
}

/** Passing null keeps secondary / desktop surfaces on their original layouts. */
data class EditorialPresentation(
    val taste: EditorialTaste = EditorialTaste(),
    val reducedMotion: Boolean = false,
    val reducedBlur: Boolean = false,
)

// Screen-measured geometry, supplied outside the LazyColumn (whose items
// have unbounded height). Legacy callers can continue using compact covers.
internal val LocalEditorialFeatureHeight = staticCompositionLocalOf { 0.dp }
internal val LocalTopPicksRowState = staticCompositionLocalOf<LazyListState?> { null }
val LocalCenteredArtworkFlow = staticCompositionLocalOf { false }
/** All media rows use a single caption below the stack, never a caption on
 * every overlapping item. The gate also keeps side-card taps as selection. */
private val LocalFlowSelection = staticCompositionLocalOf<((() -> Unit) -> Unit)?> { null }

@Composable
fun flowCardClick(action: () -> Unit): () -> Unit {
    val gate = LocalFlowSelection.current
    val current by rememberUpdatedState(action)
    return { if (gate == null) current() else gate { current() } }
}

internal object SpatialStackLayout {
    const val OVERLAP = .42f
    const val CAMERA_DISTANCE = 2.65f
    const val NEIGHBOR_DISTANCE = 1.05f
    fun depth(progress: Float): Float = NEIGHBOR_DISTANCE * EditorialLayout.flowEase(progress)
    fun scale(progress: Float): Float = CAMERA_DISTANCE / (CAMERA_DISTANCE + depth(progress))
    fun brightness(progress: Float): Float = 1f - .23f * EditorialLayout.flowEase(progress)
    fun vertical(progress: Float): Float = -.075f * EditorialLayout.flowEase(progress)
    fun opacity(progress: Float): Float = ((1.55f - kotlin.math.abs(progress)) / .28f).coerceIn(0f,1f)
}


/** Stable across recommendation reordering; duplicates remain distinct. */
fun flowStableKeys(ids: List<String>): List<String> {
    val occurrences = mutableMapOf<String, Int>()
    return ids.map { id ->
        val n = occurrences.getOrElse(id) { 0 }
        occurrences[id] = n + 1
        id.length.toString() + ":" + id + ":" + n
    }
}

internal object EditorialLayout {
    val gap = 12.dp
    val sectionGap = 20.dp
    val maxPageWidth = 560.dp
    val maxCoverWidth = 264.dp
    val maxFeatureWidth = 136.dp
    val maxMixWidth = 184.dp

    // Cover size and background extent are independent: a large background
    // never asks the foreground card to become a full-screen portrait.
    fun coverWidth(available: Dp): Dp =
        ((available - PAGE_GUTTER * 2) * .74f).coerceIn(1.dp, maxCoverWidth)

    /** One usable viewport, with the section heading left above the cover. */
    fun featureHeight(viewport: Dp, top: Dp, bottom: Dp): Dp =
        if (viewport <= 0.dp || !viewport.value.isFinite()) 0.dp
        else (viewport - top - bottom - 48.dp).coerceAtLeast(220.dp)

    // Symmetric inset centers the first and last items too. Card size is
    // independent of the outer viewport and leaves neighboring sleeves visible.
    fun flowCoverSize(width: Dp, height: Dp, count: Int): Dp =
        minOf(width * .88f, height * .72f, 420.dp).coerceAtLeast(1.dp)

    fun shelfFlowWidth(width: Dp, count: Int, wide: Boolean): Dp =
        minOf(width * .84f, if (wide) 420.dp else 360.dp).coerceAtLeast(1.dp)

    fun flowInset(width: Dp, cover: Dp): Dp = ((width - cover) / 2).coerceAtLeast(0.dp)

    // A single geometry for tracks, playlists and albums in promoted results.
    fun searchCoverWidth(available: Dp): Dp = (available * .72f).coerceIn(1.dp, 280.dp)
    fun searchResultInset(controls: Dp, fullBleedArtist: Boolean): Dp = if (fullBleedArtist) 0.dp else controls
    fun searchHeroHeight(photo: Dp, controls: Dp, fullBleedArtist: Boolean): Dp =
        if (fullBleedArtist) photo + controls else photo

    /** Ease continuously from the frontal sleeve. No sign-dependent pivot
     * jump when a sleeve crosses the center. */
    fun flowEase(distance: Float): Float {
        val t = abs(distance).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    fun flowRotation(progress: Float): Float =
        if (progress < 0f) 56f * flowEase(progress) else -56f * flowEase(progress)

    fun flowProgress(center: Float, viewportCenter: Float, stride: Float): Float =
        ((center - viewportCenter) / stride.coerceAtLeast(1f)).coerceIn(-1f, 1f)

    /** Keep the album a little above the available stage's midpoint. */
    fun flowLeadSpace(height: Dp, cover: Dp): Dp =
        (height * .42f - cover / 2 - 36.dp).coerceIn(0.dp, 24.dp)

    fun tintProgress(offset: Int, extent: Int): Float =
        (1f - offset.coerceAtLeast(0).toFloat() / extent.coerceAtLeast(1)).coerceIn(0f, 1f)

    fun isSnapFeature(key: Any): Boolean {
        val value = key as? String ?: return false
        return value == chapterKey("top-picks") || value == chapterKey("radio:personal") ||
            value.startsWith("editorial:chapter:discover:")
    }

    fun tileWidth(available: Dp, preferred: Dp = SHELF_CARD_WIDTH): Dp =
        ((available - PAGE_GUTTER * 2 - gap) / 2).coerceIn(1.dp, preferred)

    fun featureWidth(available: Dp): Dp =
        (available * .34f).coerceIn(1.dp, maxFeatureWidth)

    fun isAlbumShelf(title: String): Boolean = title.trim().equals("Albums", ignoreCase = true)

    fun isFeatureAlbum(shelfTitle: String, score: Int): Boolean =
        isAlbumShelf(shelfTitle) && score > 0

    /** Preserve the preview's exact item count and order; no duplicate feature. */
    fun albumPreview(title: String, items: List<ShelfItem>, taste: EditorialTaste?): Pair<ShelfItem?, List<ShelfItem>> {
        val first = items.firstOrNull()
        return if (first != null && taste != null && isFeatureAlbum(title, taste.score(first)))
            first to items.drop(1)
        else null to items
    }

    /** A fast fling already expresses an intention to move freely. */
    fun shouldSnap(velocity: Float, slowLimit: Float): Boolean =
        abs(velocity) <= slowLimit

    fun chapterKey(id: String) = "editorial:chapter:$id"

    /**
     * A near-boundary snap, not a full-screen pager. Never jump over a dense
     * track list, trap the user in a tall feature, or force a distant chapter.
     * Offsets refer to the first content pixel after the existing top inset.
     */
    fun snapDistance(offsets: List<Int>, maximum: Int): Int? =
        offsets.minByOrNull { abs(it.toLong()) }
            ?.takeIf { abs(it.toLong()) <= maximum.toLong() && it != 0 }
}

/**
 * Snap vertically only at marked feature boundaries after an ordinary fling.
 * The existing scroll connection still owns glass collapse. No chrome color,
 * glass shader, navigation action or content inset is modified here.
 */
@Composable
internal fun editorialFlingBehavior(
    state: LazyListState,
    editorial: EditorialPresentation?,
): FlingBehavior {
    val normal = ScrollableDefaults.flingBehavior()
    val tolerance = with(LocalDensity.current) { 24.dp.roundToPx() }
    val slowLimit = with(LocalDensity.current) { 420.dp.toPx() }
    return remember(state, editorial != null, editorial?.reducedMotion, tolerance, slowLimit, normal) {
        if (editorial == null || editorial.reducedMotion) normal
        else object : FlingBehavior {
            override suspend fun ScrollScope.performFling(initialVelocity: Float): Float {
                val scope = this
                val remaining = with(normal) { scope.performFling(initialVelocity) }
                if (!EditorialLayout.shouldSnap(initialVelocity, slowLimit) ||
                    abs(remaining) > 1f || !state.canScrollBackward || !state.canScrollForward) return remaining
                val info = state.layoutInfo
                val boundary = info.viewportStartOffset + info.beforeContentPadding
                val offsets = info.visibleItemsInfo
                    .filter { EditorialLayout.isSnapFeature(it.key) }
                    .map { it.offset - boundary }
                val delta = EditorialLayout.snapDistance(offsets, tolerance) ?: return remaining
                var consumed = 0f
                AnimationState(0f).animateTo(delta.toFloat(), tween(durationMillis = 210)) {
                    consumed += scope.scrollBy(value - consumed)
                }
                return remaining
            }
        }
    }
}

/**
 * Uniform card geometry throughout the whole shelf. A lazy row with taller
 * first pages used to remeasure its enclosing LazyColumn during a swipe.
 * Every tile now has the same width and caption policy, including the tail.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun EditorialCardRow(
    entries: List<ShelfItem>,
    editorial: EditorialPresentation,
    modifier: Modifier = Modifier,
    preferredWidth: Dp = SHELF_CARD_WIDTH,
    card: @Composable (ShelfItem, Modifier) -> Unit,
) {
    CenteredArtworkRow(
        entries = entries, itemKeys = remember(entries) { shelfCardKeys(entries) },
        reducedMotion = editorial.reducedMotion, modifier = modifier, card = card,
    )
}

/** One centered perspective flow for collection previews, preserving each card's
 * own artwork aspect, text, pin/play indicator and actions. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun <T> CenteredArtworkRow(
    entries: List<T>,
    itemKeys: List<String>,
    reducedMotion: Boolean = false,
    wide: Boolean = false,
    modifier: Modifier = Modifier,
    state: LazyListState = rememberLazyListState(),
    artwork: (T) -> EditorialArtwork? = { artworkFor(it) },
    stageHeight: Dp = 0.dp,
    caption: @Composable (T) -> Unit = { entry ->
        when (entry) {
            is ShelfItem -> EditorialFlowCaption(entry.title, localizeCardSubtitle(entry.subtitle))
            is MoodGenre -> EditorialFlowCaption(entry.title, "")
        }
    },
    card: @Composable (T, Modifier) -> Unit,
) {
    if (entries.isEmpty()) return
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val scope = rememberCoroutineScope()
    val centered by remember(state) { derivedStateOf { centeredFlowIndex(state.layoutInfo) ?: 0 } }
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val width = if (stageHeight > 0.dp) EditorialLayout.flowCoverSize(maxWidth, stageHeight, entries.size)
                else EditorialLayout.shelfFlowWidth(maxWidth, entries.size, wide)
            val inset = EditorialLayout.flowInset(maxWidth, width)
            ShelfRow(
                state = state,
                modifier = Modifier.reportEditorialArtwork(state, entries, artwork),
                contentPadding = PaddingValues(horizontal = inset),
                horizontalArrangement = Arrangement.spacedBy(-(width * SpatialStackLayout.OVERLAP)),
                flingBehavior = rememberSnapFlingBehavior(state, snapPosition = SnapPosition.Center),
            ) {
                itemsIndexed(entries, key = { index, _ -> itemKeys[index] }) { index, item ->
                    CompositionLocalProvider(
                        LocalCenteredArtworkFlow provides true,
                        LocalRecordPose provides { if (reducedMotion) 0f else recordFlowPose(state,index,rtl) },
                        LocalRecordSelected provides { !reducedMotion && !state.isScrollInProgress && centeredFlowIndex(state.layoutInfo) == index },
                        LocalRecordDistance provides { recordFlowPose(state,index,rtl) },
                        LocalFlowSelection provides { action ->
                            if (centeredFlowIndex(state.layoutInfo) == index) action()
                            else scope.launch { state.animateScrollToItem(index) }.let { Unit }
                        },
                    ) {
                        card(item, Modifier.width(width).coverFlowTransform(state,index,reducedMotion,rtl,stack=true))
                    }
                }
            }
        }
        // Compose only the selected item's metadata. It is measured outside the
        // overlapping row, so long titles can never spill over adjacent cards.
        val index = centered.coerceIn(0,entries.lastIndex)
        SingleFlowCaption(itemKeys[index], reducedMotion) { caption(entries[index]) }
    }
}

/** A single live caption, not a Crossfade that draws old and new text together. */
@Composable
internal fun SingleFlowCaption(identity: Any, reducedMotion: Boolean, content: @Composable () -> Unit) {
    key(identity) {
        val alpha = remember { Animatable(if (reducedMotion) 1f else 0f) }
        LaunchedEffect(reducedMotion) {
            if (reducedMotion) alpha.snapTo(1f) else alpha.animateTo(1f, tween(150))
        }
        Box(Modifier.fillMaxWidth().graphicsLayer { this.alpha = alpha.value }) { content() }
    }
}

/** Center is measured against the actual LazyRow viewport including content padding. */
internal fun centeredFlowIndex(layout: LazyListLayoutInfo): Int? {
    val center = (layout.viewportStartOffset + layout.viewportEndOffset) / 2f
    return layout.visibleItemsInfo.minByOrNull { abs(it.offset + it.size / 2f - center) }?.index
}

/** Continuous pose uses the same viewport and stride as the card transform. */
internal fun recordFlowPose(state: LazyListState, index: Int, rtl: Boolean): Float {
    val layout = state.layoutInfo
    val item = layout.visibleItemsInfo.firstOrNull { it.index == index } ?: return 0f
    val center = (layout.viewportStartOffset + layout.viewportEndOffset) / 2f
    val stride = (item.size + layout.mainAxisItemSpacing).toFloat().coerceAtLeast(1f)
    val signed = EditorialLayout.flowProgress(item.offset + item.size / 2f, center, stride)
    return if (rtl) -signed else signed
}

/** Draw-only transforms maintain one stable row measurement throughout a swipe.
 * The closest sleeve draws above its neighbors; fixed center pivot prevents
 * an abrupt flip at zero, and perspective closes the gaps between sleeves. */
@Composable
internal fun Modifier.coverFlowTransform(state: LazyListState, index: Int, reducedMotion: Boolean, rtl: Boolean, stack: Boolean = false): Modifier {
    if (reducedMotion && !stack) return this
    val spatialMotion = LocalSpatialQuality.current != SpatialQuality.LIGHT
    val depth by remember(state, index) { derivedStateOf {
        val center = centeredFlowIndex(state.layoutInfo) ?: 0
        1f / (1f + abs(index - center))
    } }
    return zIndex(depth).graphicsLayer {
        val layout = state.layoutInfo
        val item = layout.visibleItemsInfo.firstOrNull { it.index == index }
        if (item != null) {
            val center = (layout.viewportStartOffset + layout.viewportEndOffset) / 2f
            val stride = (item.size + layout.mainAxisItemSpacing).toFloat().coerceAtLeast(1f)
            val raw = (item.offset + item.size / 2f - center) / stride
            val signed = raw.coerceIn(-1f, 1f)
            if (stack) {
                val eased = EditorialLayout.flowEase(signed)
                // The shared record surface owns perspective. Compose only positions the
                // stacked slots; do not rotate the projected texture a second time.
                rotationX = 0f
                rotationY = 0f
                scaleX = SpatialStackLayout.scale(signed)
                scaleY = scaleX
                translationY = SpatialStackLayout.vertical(signed) * item.size
                translationX = -(if (rtl) -signed else signed) * item.size * .045f
                alpha = SpatialStackLayout.opacity(raw)
                return@graphicsLayer
            }
            val direction = if (rtl) -signed else signed
            val eased = EditorialLayout.flowEase(direction)
            rotationY = EditorialLayout.flowRotation(direction)
            rotationX = if (spatialMotion) eased * 2.5f else 0f
            translationY = if (spatialMotion) eased * item.size * .018f else 0f
            scaleX = 1f - eased * .13f
            scaleY = 1f - eased * .12f
            translationX = -direction * item.size * .13f
            cameraDistance = 20f * density
            transformOrigin = TransformOrigin.Center
            alpha = 1f - eased * .17f
        } else {
            rotationY = 0f; rotationX = 0f; translationY = 0f; scaleX = 1f; scaleY = 1f; translationX = 0f; alpha = 1f
        }
    }
}

/** Shared, centered caption with stable line reservations for every sleeve. */
@Composable
internal fun EditorialFlowCaption(
    title: String,
    subtitle: String,
    eyebrow: String = "",
    modifier: Modifier = Modifier,
) {
    // Reserve the whole caption, rather than inserting empty lines between
    // the title and artist/year. Single-line content stays tightly grouped.
    val reserve = (if (eyebrow.isEmpty()) 84.dp else 104.dp) * LocalDensity.current.fontScale
    Column(
        modifier.fillMaxWidth().padding(horizontal = PAGE_GUTTER, vertical = 12.dp).heightIn(min = reserve),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        if (eyebrow.isNotEmpty()) Text(
            eyebrow, style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
        )
        Text(
            title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onBackground, maxLines = 2,
            overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
        )
        if (subtitle.isNotBlank()) Text(
            subtitle, style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2,
            overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
        )
    }
}

/** Use measured hero displacement, not the index of an unrelated shelf. */
internal fun featureTintProgress(state: LazyListState, key: String): Float {
    val layout = state.layoutInfo
    val hero = layout.visibleItemsInfo.firstOrNull { it.key == key }
    if (hero == null) return if (state.firstVisibleItemIndex == 0) 1f else 0f
    val top = layout.viewportStartOffset + layout.beforeContentPadding
    return EditorialLayout.tintProgress(top - hero.offset, hero.size)
}

/** Keep clean native surfaces and neutral, contrast-checked foregrounds.
 * The artwork is a tint, not a grey film over the entire UI. */
internal fun editorialContrast(foreground: Color, background: Color): Float {
    val fg = foreground.compositeOver(background).luminance()
    val bg = background.luminance()
    return (maxOf(fg, bg) + .05f) / (minOf(fg, bg) + .05f)
}

internal fun readableEditorialColor(candidate: Color, background: Color, fallback: Color): Color =
    if (editorialContrast(candidate, background) >= 4.5f) candidate
    else if (editorialContrast(fallback, background) >= 4.5f) fallback
    else if (editorialContrast(Color.Black, background) >= editorialContrast(Color.White, background)) Color.Black else Color.White

@Composable
internal fun rememberClearEditorialPalette(artwork: ArtworkPalette, fraction: Float, reducedMotion: Boolean): ArtworkPalette {
    val scheme = MaterialTheme.colorScheme
    val mix = fraction.coerceIn(0f, 1f)
    val spec = if (reducedMotion) snap<Color>() else tween<Color>(180)
    val dark = scheme.background.luminance() < .5f
    // A subtle chromatic wash, not a grey veil. In dark mode the vibrant
    // seed needs a little more lift to remain perceptible on OLED black.
    val chromatic = lerp(artwork.wash, artwork.accent, if (dark) .10f else .035f)
    val wash by animateColorAsState(lerp(scheme.background, chromatic, mix * if (dark) .58f else .40f), spec, label = "editorial-clean-wash")
    val elevated by animateColorAsState(lerp(scheme.surfaceVariant, artwork.elevated, mix * .24f), spec, label = "editorial-clean-controls")
    val primary = readableEditorialColor(scheme.onBackground, wash, artwork.onBackground)
    val secondary = readableEditorialColor(lerp(scheme.onSurfaceVariant, artwork.onBackgroundVariant, mix * .22f), wash, primary)
    return artwork.copy(
        background = wash, wash = wash, elevated = elevated,
        onBackground = primary, onBackgroundVariant = secondary,
        divider = lerp(scheme.outline, artwork.divider, mix * .3f),
    )
}

/** The very same artist-page palette is applied to existing row components. */
@Composable
internal fun EditorialArtworkTheme(palette: ArtworkPalette, enabled: Boolean, content: @Composable () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    // Keep the provider mounted when a station has no artwork or tint
    // reaches zero. Switching composition branches discards LazyRow state.
    if (!enabled) { content(); return }
    MaterialTheme(
        colorScheme = scheme.copy(
            background = palette.wash, onBackground = palette.onBackground,
            surface = palette.wash, onSurface = palette.onBackground,
            surfaceVariant = palette.elevated, onSurfaceVariant = palette.onBackgroundVariant,
            outline = palette.divider,
        ),
        content = content,
    )
}

/**
 * Artwork bleeds behind the viewport, not into a bigger measured card.
 * Only the existing artwork and existing theme background participate.
 * The overlay is draw-only, with no gestures or semantics. Fade the image
 * on readiness and the backdrop on visibility; dimensions never animate.
 */
@Composable
internal fun EditorialAmbientArtwork(
    artwork: String?,
    visible: Boolean,
    presentation: EditorialPresentation,
    modifier: Modifier = Modifier,
    immersive: Boolean = false,
    strength: Float = 1f,
) {
    val background = MaterialTheme.colorScheme.background
    val opacity by animateFloatAsState(
        targetValue = if (visible && artwork != null) strength.coerceIn(0f, 1f) else 0f,
        animationSpec = if (presentation.reducedMotion) snap() else tween(280),
        label = "editorial-ambient-visibility",
    )
    Box(
        modifier.fillMaxSize().clipToBounds().graphicsLayer { alpha = opacity },
    ) {
        Crossfade(
            targetState = artwork.takeIf { visible },
            modifier = Modifier.fillMaxSize(),
            animationSpec = if (presentation.reducedMotion) snap() else tween(320),
            label = "editorial-ambient-artwork",
        ) { url ->
            if (url != null) {
                var ready by remember(url) { androidx.compose.runtime.mutableStateOf(false) }
                val loaded by animateFloatAsState(
                    targetValue = if (ready) 1f else 0f,
                    animationSpec = if (presentation.reducedMotion) snap() else tween(260),
                    label = "editorial-artwork-ready",
                )
                Box(Modifier.fillMaxSize().graphicsLayer { alpha = loaded }) {
                    AsyncImage(
                        model = url.artworkAt(com.music.sorae.data.model.CARD_ART_PX),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        onSuccess = { ready = true },
                        onError = { ready = false },
                        modifier = Modifier.fillMaxSize().then(
                            if (presentation.reducedBlur) Modifier else Modifier.blur(24.dp),
                        ),
                    )
                    // Keep the existing onBackground/onSurface text readable
                    // in both themes, even if blur is unavailable.
                    Box(
                        Modifier.fillMaxSize().background(
                            Brush.verticalGradient(
                                0f to background.copy(alpha = .88f),
                                .35f to background.copy(alpha = if (immersive) .80f else .86f),
                                .64f to background.copy(alpha = .90f),
                                .85f to background.copy(alpha = .98f),
                                1f to background,
                            ),
                        ),
                    )
                }
            } else Box(Modifier.fillMaxSize())
        }
    }
}

/** Only a saved album with positive listening evidence earns a spotlight. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun EditorialAlbumSpotlight(
    item: ShelfItem,
    onClick: () -> Unit,
    onLongPress: () -> Unit,
) {
    BoxWithConstraints(
        Modifier.fillMaxWidth().padding(horizontal = PAGE_GUTTER)
            .padding(bottom = EditorialLayout.gap),
    ) {
        val artWidth = EditorialLayout.featureWidth(maxWidth)
        val shape = RoundedCornerShape(12.dp)
        Row(
            Modifier.fillMaxWidth()
                .longPressMenuClickable(onClick = onClick, onLongClick = onLongPress)
                .contextClick(onLongPress),
            horizontalArrangement = Arrangement.spacedBy(EditorialLayout.gap),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AsyncImage(
                model = item.thumbnailUrl.artworkAt(HEADER_ART_PX),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(artWidth).clip(shape).thumbnailBorder(shape)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            )
            Column(Modifier.weight(1f)) {
                Text(item.title, style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 3, overflow = TextOverflow.Ellipsis)
                Text(localizeCardSubtitle(item.subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
