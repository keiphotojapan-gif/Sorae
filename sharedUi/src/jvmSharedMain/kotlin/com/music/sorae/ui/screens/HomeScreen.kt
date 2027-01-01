package com.music.sorae.ui.screens

import com.music.sorae.ui.components.SORAE_WORDMARK
import com.music.sorae.ui.components.soraeWordmarkStyle
import com.music.sorae.ui.components.SpatialRecordArtwork
import com.music.sorae.ui.components.SpatialMediaFormat
import com.music.sorae.ui.components.recordSurface

import androidx.compose.foundation.lazy.LazyListScope

import com.music.sorae.ui.components.GlassArtworkFrame
import com.music.sorae.ui.components.artworkOverlayGlass
import com.music.sorae.ui.components.contentGlassRim
import com.music.sorae.ui.components.contentGlassPanel

import androidx.compose.ui.text.style.TextAlign

import androidx.compose.foundation.lazy.rememberLazyListState

import com.music.sorae.ui.theme.rememberArtworkPalette
import androidx.compose.runtime.SideEffect

import com.music.sorae.ui.components.trackArtSize
import com.music.sorae.ui.components.contextClick
import com.music.sorae.ui.AppUi
import com.music.sorae.sharedui.resources.*
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.DrawableResource
import androidx.compose.foundation.Image
import org.jetbrains.compose.resources.stringResource
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import com.music.sorae.ui.components.longPressMenuClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.animation.animateColorAsState
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import com.music.sorae.ui.haptics.HapticsSettings
import com.music.sorae.ui.components.ShelfRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import kotlin.random.Random
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.TextStyle
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cached
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Storage
import com.music.sorae.ui.icons.SoraeIcons
import coil3.compose.AsyncImage
import com.music.sorae.data.model.CARD_ART_PX
import com.music.sorae.data.model.HomeChip
import com.music.sorae.data.model.HomeLayout
import com.music.sorae.data.model.HomeSectionPref
import com.music.sorae.data.model.HomeShelf
import com.music.sorae.data.model.arrange
import com.music.sorae.data.model.ROW_ART_PX
import com.music.sorae.data.model.ShelfItem
import com.music.sorae.data.model.ShelfLayout
import com.music.sorae.data.model.Song
import com.music.sorae.data.model.TopPick
import com.music.sorae.data.model.TopPickMood
import com.music.sorae.data.model.UiState
import java.util.Locale
import com.music.sorae.data.model.artworkAt
import com.music.sorae.ui.components.MessageState
import com.music.sorae.ui.components.PAGE_GUTTER
import com.music.sorae.ui.components.RowMoreButton
import com.music.sorae.ui.components.PullToRefresh
import com.music.sorae.ui.components.SHELF_CARD_WIDTH
import com.music.sorae.ui.components.VideoThumbnails
import com.music.sorae.ui.components.SearchPlayingBars
import com.music.sorae.ui.components.SignInBanner
import com.music.sorae.ui.components.feedMoreSkeleton
import com.music.sorae.ui.components.feedSkeleton
import com.music.sorae.ui.components.recentlyPlayedSkeleton
import com.music.sorae.ui.components.thumbnailBorder
import com.music.sorae.ui.components.trackColumnWidth
import com.music.sorae.ui.player.MeshGradientBackground
import com.music.sorae.ui.player.MeshPalette
import com.music.sorae.ui.components.SantaCap
import com.music.sorae.ui.components.Snowfall
import com.music.sorae.ui.components.isHolidaySeason
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.launch

private const val RECENTS_TITLE = "Recents"
private const val RECENT_TRACKS_PER_COLUMN = 4

internal fun List<ShelfItem>.playingItemMatcher(song: Song?): (ShelfItem) -> Boolean {
    song ?: return { false }
    // The card that was played, when the shelf holds it, and only that one —
    // see [com.music.sorae.data.model.playingRowMatcher], which rows use.
    if (any { it.videoId == song.videoId }) return { it.videoId == song.videoId }
    val byName = firstOrNull { it.videoId != null && it.title == song.title && it.subtitle == song.artist }
        ?: return { false }
    return { it == byName }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    state: UiState<List<HomeShelf>>,
    listState: LazyListState,
    /** The tapped item and the recommendation shelf it came from. */
    onItemClick: (ShelfItem, String) -> Unit,
    onRetry: () -> Unit,
    refreshing: Boolean,
    onRefresh: () -> Unit,
    pullState: PullToRefreshState,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues,
    /** The page's heading, or null for none — the desktop's pages carry no heading. */
    title: String?,
    signedIn: Boolean = true,
    onSignIn: (() -> Unit)? = null,
    /**
     * Holding a card rather than tapping it. Every card on the feed answers,
     * whichever kind it is: the caller reads the item the same way it does for
     * a tap, so a track card opens the track menu and a card that points at a
     * collection opens the album / playlist one.
     */
    onItemLongPress: ((ShelfItem) -> Unit)? = null,
    // Explore doesn't page — only Home has a continuation worth following.
    onLoadMore: (() -> Unit)? = null,
    loadingMore: Boolean = false,
    recentlyPlayedLoading: Boolean = false,
    currentSong: Song? = null,
    isPlaying: Boolean = false,
    /**
     * The "Top Picks for You" row above Recents. Null while it has not been
     * built yet, empty when there is nothing to pick from. The row is only
     * drawn by a caller that can act on it, i.e. passes [onTopPickClick].
     */
    topPicks: List<TopPick>? = null,
    topPicksLoading: Boolean = false,
    /** The signed-in account's name, for the personal station's "Name's Station". */
    listenerName: String? = null,
    onTopPickClick: ((TopPick, String) -> Unit)? = null,
    onTopPickLongPress: ((TopPick) -> Unit)? = null,
    /** A Find Your Mood tile, and its name. The shelf is only drawn when this is set. */
    onMoodClick: ((TopPickMood, String) -> Unit)? = null,
    /** Find Your Mood's Show all: every mood and activity. */
    onMoodsShowAll: () -> Unit = {},
    /** Whether the Top Picks and mood artwork may animate — see [LocalArtworkMotion]. */
    artworkMotion: Boolean = true,
    /** The Replay year story's button beside the wordmark, or null for none. See [ReplayYearButton]. */
    replayYear: ReplayYearBadge? = null,
    /**
     * YouTube Music's chips across the top of Home (Energize, Workout,
     * Relax…). The row is only drawn when [onChipSelect] is set. While one is
     * [selectedChip], [state] is that chip's feed and the page's own shelves
     * (Top Picks, Find Your Mood, Recents) step aside, as on the official app.
     */
    chips: List<HomeChip> = emptyList(),
    selectedChip: HomeChip? = null,
    /** A chip, or null for "All": the whole feed. */
    onChipSelect: ((HomeChip?) -> Unit)? = null,
    /**
     * The listener's own order and visibility for the rows. An empty layout is
     * the default: the feed's order, every row shown. Not applied to a chip's
     * feed, which is YouTube's category page rather than the listener's Home.
     */
    homeLayout: HomeLayout = HomeLayout.Default,
    /**
     * Over the holidays the wordmark wears a Santa cap, and tapping it calls
     * this (the caller plays something festive) while snow falls over Home.
     * Null for no cap, whatever the date.
     */
    onSantaCapTap: (() -> Unit)? = null,
    intelligenceEntry: (@Composable () -> Unit)? = null,
    editorial: EditorialPresentation? = null,
    onPageColorChanged: (Color?) -> Unit = {},
    topPicksRowState: LazyListState = rememberLazyListState(),
) {
    // Read once: the season does not turn over while Home is on screen.
    val holiday = remember { isHolidaySeason() }
    // Each tap of the cap starts a fresh flurry.
    var snowBurst by remember { mutableIntStateOf(0) }
    val capTap: (() -> Unit)? = onSantaCapTap?.takeIf { holiday }?.let { tap ->
        {
            snowBurst++
            tap()
        }
    }
    // YouTube's Listen again drawn as Speed dial, a grid at the head of Home
    // (see [SpeedDialShelf]); off leaves the shelf as the feed's other rows are.
    val speedDialOn by SpeedDialSetting.enabled.collectAsState()
    val chipFeed = selectedChip != null
    // Find Your Mood's order: shuffled anew on each launch and each pull to
    // refresh, held still while the page is scrolled or left and come back to.
    var moodSeed by rememberSaveable { mutableIntStateOf(Random.nextInt()) }
    LaunchedEffect(refreshing) { if (refreshing) moodSeed = Random.nextInt() }
    // Top Picks' pictures and motion wait for the feed — see LocalArtworkImages.
    val feedReady = state !is UiState.Loading
    var ambientArtwork by remember(topPicks) { mutableStateOf(topPicks?.firstOrNull()?.images?.firstOrNull()) }
    val leadFeature = editorial != null && !chipFeed && onTopPickClick != null &&
        homeLayout.isVisible(HomeLayout.TOP_PICKS) && (!topPicks.isNullOrEmpty() || topPicksLoading)
    val tintProgress by remember(listState) { derivedStateOf {
        featureTintProgress(listState, EditorialLayout.chapterKey("top-picks"))
    } }
    val onFeatureArtwork: (String?) -> Unit = { ambientArtwork = it }
    val focused = LocalFocusedEditorialArtwork.current.takeIf { editorial != null && feedReady }
    val fallback = topPicks?.getOrNull(topPicksRowState.firstVisibleItemIndex)?.let(::topPickEditorialArtwork)
        ?: ambientArtwork?.let { EditorialArtwork(url = it) }
    val artwork = focused?.artwork ?: fallback.takeIf { leadFeature && feedReady }
    val activeArt = artwork?.url
    val rawPalette = rememberArtworkPalette(activeArt, keyColors = artwork?.keyColors)
    val tint = focused?.strength ?: if (artwork != null) tintProgress else 0f
    val pagePalette = rememberClearEditorialPalette(rawPalette, tint, editorial?.reducedMotion == true)
    SideEffect { onPageColorChanged(pagePalette.wash.takeIf { editorial != null }) }
    EditorialArtworkTheme(pagePalette, editorial != null) {
    CompositionLocalProvider(
        LocalArtworkMotion provides (artworkMotion && feedReady),
        LocalArtworkImages provides feedReady,
        LocalTopPicksRowState provides topPicksRowState,
    ) {
    // The loops also hold still while the feed is being scrolled — see
    // LocalArtworkScrolling for why that is asked rather than provided.
    PausedWhileScrolling(listState) {

    BoxWithConstraints(modifier.fillMaxSize().then(if (editorial != null) Modifier.background(pagePalette.wash) else Modifier)) {
    val featureHeight = if (editorial != null) EditorialLayout.featureHeight(
        maxHeight, contentPadding.calculateTopPadding(), contentPadding.calculateBottomPadding() + (if (leadFeature && title != null) 52.dp else 0.dp) +
            (if (leadFeature && intelligenceEntry != null) 32.dp else 0.dp),
    ) else 0.dp
    CompositionLocalProvider(LocalEditorialFeatureHeight provides featureHeight) {
    if (editorial != null) EditorialAmbientArtwork(
        artwork = activeArt,
        visible = activeArt != null,
        presentation = editorial,
        immersive = true,
        strength = tint,
    )
    PullToRefresh(
        refreshing = refreshing,
        onRefresh = onRefresh,
        state = pullState,
        modifier = Modifier.fillMaxSize(),
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            // Keep the existing safe chrome inset and normal scroll between features.
            contentPadding = contentPadding,
            flingBehavior = editorialFlingBehavior(listState, editorial),
        ) {
            // Top Picks is the first editorial chapter. The listener can still
            // hide it; chip feeds and legacy layouts keep the original order.
            if (title != null) {
                item(key = "home-title") { HomeTitle(title, replayYear, onSantaCapTap = capTap, compact = leadFeature) }
            }
            if (leadFeature) {
                when {
                    !topPicks.isNullOrEmpty() && onTopPickClick != null -> item(key = EditorialLayout.chapterKey("top-picks")) {
                        TopPicksShelf(
                            picks = topPicks, listenerName = listenerName, onClick = onTopPickClick,
                            onLongPress = onTopPickLongPress, editorial = editorial,
                            onArtworkChanged = onFeatureArtwork, leadingFeature = true,
                        )
                    }
                    topPicksLoading -> topPicksSkeleton(editorial, leadingFeature = true)
                }
            }
            if (!signedIn && onSignIn != null) {
                item {
                    // Read in this item, so a scroll starting or ending
                    // recomposes the banner alone.
                    SignInBanner(
                        onSignIn = onSignIn,
                        modifier = Modifier.padding(bottom = 8.dp),
                        motion = LocalArtworkMotion.current && !listState.isScrollInProgress,
                    )
                }
            }
            if (onChipSelect != null && chips.isNotEmpty()) {
                item(key = "home-chips") {
                    HomeChipRow(chips, selectedChip, onChipSelect)
                }
            }
            if (!chipFeed && intelligenceEntry != null) {
                item(key = "sorae-intelligence") { intelligenceEntry() }
            }
            // Speed dial leads Home once the feed lands (see
            // [withSpeedDialLeading]), so its grid holds that place meanwhile.
            if (state is UiState.Loading && speedDialOn && !chipFeed) {
                speedDialSkeleton(centered = editorial != null)
            }
            // Top Picks can paint before the feed lands. Once it has, every
            // row — Top Picks, moods and shelves alike — is drawn in the
            // listener's own order by [homeRows].
            if (!leadFeature && state !is UiState.Success && onTopPickClick != null && !chipFeed &&
                homeLayout.isVisible(HomeLayout.TOP_PICKS)
            ) {
                when {
                    !topPicks.isNullOrEmpty() -> item(key = if (editorial != null) EditorialLayout.chapterKey("top-picks") else "top-picks") {
                        TopPicksShelf(
                            picks = topPicks,
                            listenerName = listenerName,
                            onClick = onTopPickClick,
                            onLongPress = onTopPickLongPress,
                            editorial = editorial,
                            onArtworkChanged = onFeatureArtwork,
                        )
                    }
                    topPicks == null && topPicksLoading -> topPicksSkeleton(editorial)
                }
            }
            when (state) {
                is UiState.Loading -> {
                    if (recentlyPlayedLoading && !chipFeed) {
                        recentlyPlayedSkeleton()
                    }
                    feedSkeleton(centered = editorial != null)
                }
                is UiState.Error -> item {
                    MessageState(state.message, actionLabel = stringResource(Res.string.retry), onAction = onRetry)
                }
                is UiState.Success -> {
                    if (recentlyPlayedLoading && !chipFeed) {
                        recentlyPlayedSkeleton()
                    }
                    if (chipFeed && state.data.isEmpty()) {
                        item { MessageState(stringResource(Res.string.home_chip_empty)) }
                    }
                    // A chip's feed is YouTube's category page: the page's own
                    // rows step aside, and the listener's Home order is not
                    // imposed on shelves it was never arranged for.
                    homeRows(
                        shelves = state.data,
                        layout = if (chipFeed) HomeLayout.Default else homeLayout,
                        topPicks = topPicks,
                        topPicksLoading = topPicksLoading,
                        listenerName = listenerName,
                        onTopPickClick = onTopPickClick.takeUnless { chipFeed || leadFeature },
                        onTopPickLongPress = onTopPickLongPress,
                        onMoodClick = onMoodClick.takeUnless { chipFeed },
                        onMoodsShowAll = onMoodsShowAll,
                        moodSeed = moodSeed,
                        onItemClick = onItemClick,
                        onItemLongPress = onItemLongPress,
                        currentSong = currentSong,
                        isPlaying = isPlaying,
                        // A chip's feed is YouTube's page, not the listener's Home.
                        speedDialGrid = speedDialOn && !chipFeed,
                        editorial = editorial,
                        onFeatureArtwork = onFeatureArtwork,
                    )
                    if (loadingMore) feedMoreSkeleton(centered = editorial != null)
                }
            }
        }
    }
    // Over the feed; draws only, so taps and scrolls pass through it.
    Snowfall(snowBurst)
    }
    }

    }
    }
    }

    if (onLoadMore != null && state is UiState.Success) {
        val loadMore by rememberUpdatedState(onLoadMore)
        // Re-checked on every layout change, rather than on the rising edge of
        // "the tail is in view". A page that appends only a shelf or two leaves
        // the list still near its end, so an edge-triggered effect would never
        // fire a second time: the feed dead-ended at the bottom with no
        // skeleton and no request in flight to explain it. Restarting on
        // [loadingMore] re-checks the moment a page settles, so the next one is
        // asked for while the tail is still on screen to show it loading.
        LaunchedEffect(listState, loadingMore) {
            snapshotFlow {
                val layout = listState.layoutInfo
                (layout.visibleItemsInfo.lastOrNull()?.index ?: -1) to layout.totalItemsCount
            }.collect { (lastVisible, total) ->
                if (!loadingMore && total > 0 && lastVisible >= total - 3) loadMore()
            }
        }
    }
}

/**
 * Home's chips: separate pills, matching Library's filter chips, in a
 * faint fill that scroll sideways, the selected one solid. There is no "All":
 * tapping the selected chip again clears it, back to the whole feed.
 */
/**
 * The original online mood feed and Find Your Mood stations, now owned by
 * Intelligence. Reuse their real data, callbacks and pagination; the local
 * intelligence engine is not asked to invent mood classifications.
 */
fun LazyListScope.intelligenceMoodItems(
    chips: List<HomeChip>, selected: HomeChip?, onSelect: (HomeChip?) -> Unit,
    feed: UiState<List<HomeShelf>>, loadingMore: Boolean, onLoadMore: () -> Unit,
    onOpen: (ShelfItem, String) -> Unit, onLongPress: ((ShelfItem) -> Unit)?,
    currentSong: Song?, isPlaying: Boolean,
    onMood: ((TopPickMood, String) -> Unit)?, onShowMoods: () -> Unit,
    editorial: EditorialPresentation?,
) {
    if (chips.isNotEmpty() || onMood != null) {
        item(key = "intelligence:mood-heading") {
            SectionHeader(stringResource(Res.string.find_your_mood),
                onShowAll = onShowMoods.takeIf { onMood != null && selected == null },
                large = true, pageTitle = true)
            if (chips.isNotEmpty()) HomeChipRow(chips, selected, onSelect)
        }
    }
    if (selected == null) {
        if (onMood != null) item(key = "intelligence:mood-stations") {
            FindYourMoodShelf(onMood, onShowMoods, editorial = editorial, showHeading = false)
        }
        return
    }
    when (feed) {
        is UiState.Loading -> feedSkeleton(centered = editorial != null)
        is UiState.Error -> item(key = "intelligence:mood-error") {
            MessageState(feed.message, actionLabel = stringResource(Res.string.retry), onAction = { onSelect(selected) })
        }
        is UiState.Success -> {
            if (feed.data.isEmpty()) item(key = "intelligence:mood-empty") {
                MessageState(stringResource(Res.string.home_chip_empty))
            }
            homeRows(
                shelves = feed.data, layout = HomeLayout.Default, topPicks = null,
                topPicksLoading = false, listenerName = null, onTopPickClick = null,
                onTopPickLongPress = null, onMoodClick = null, onMoodsShowAll = {},
                moodSeed = 0, onItemClick = onOpen, onItemLongPress = onLongPress,
                currentSong = currentSong, isPlaying = isPlaying, speedDialGrid = false,
                editorial = editorial, onFeatureArtwork = {},
            )
            if (loadingMore) feedMoreSkeleton(centered = editorial != null)
            if (feed.data.isNotEmpty()) item(key = "intelligence:mood-tail") {
                val loadMore by rememberUpdatedState(onLoadMore)
                LaunchedEffect(selected, feed.data.size, loadingMore) {
                    if (!loadingMore) loadMore()
                }
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

@Composable
private fun HomeChipRow(
    chips: List<HomeChip>,
    selected: HomeChip?,
    onSelect: (HomeChip?) -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    LazyRow(
        modifier = Modifier.fillMaxWidth().padding(bottom = PrimaryTabLayout.controlGap),
        contentPadding = PaddingValues(horizontal = PAGE_GUTTER),
        horizontalArrangement = Arrangement.spacedBy(CHIP_SPACING),
    ) {
        items(chips) { chip ->
            HomeChipItem(
                title = chip.title,
                selected = chip == selected,
                onClick = {
                    if (HapticsSettings.enabled) {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                    onSelect(if (chip == selected) null else chip)
                },
            )
        }
    }
}

@Composable
private fun HomeChipItem(title: String, selected: Boolean, onClick: () -> Unit) {
    val ink = MaterialTheme.colorScheme.onSurface
    val fill by animateColorAsState(if (selected) ink else ink.copy(alpha = CHIP_FILL_ALPHA), label = "chipFill")
    val label by animateColorAsState(if (selected) MaterialTheme.colorScheme.surface else ink, label = "chipLabel")
    Box(
        modifier = Modifier
            .heightIn(min = PrimaryTabLayout.minimumTouchHeight)
            .contentGlassPanel(CircleShape, fill)
            .then(if (selected) Modifier.background(fill.copy(alpha = .84f), CircleShape) else Modifier)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = label,
            maxLines = 1,
        )
    }
}

private val CHIP_SPACING = PrimaryTabLayout.controlGap
/** The unselected chip's fill: the page's ink, faint enough to sit on the backdrop. */
private const val CHIP_FILL_ALPHA = 0.1f

/**
 * Home's rows in the listener's order.
 *
 * [shelves] is the feed as it arrived; the layout is an arrangement of keys,
 * so this builds the feed's own order first (Top Picks, the lead shelf, Find
 * Your Mood, the rest) and lets [HomeLayout.arrange] reorder and hide it. A
 * row the layout has never seen stays at the end, in feed order, which is how
 * a shelf YouTube has just added, or a built-in added in a later version,
 * appears without the listener having to opt in.
 */
private fun androidx.compose.foundation.lazy.LazyListScope.homeRows(
    shelves: List<HomeShelf>,
    layout: HomeLayout,
    topPicks: List<TopPick>?,
    topPicksLoading: Boolean,
    listenerName: String?,
    onTopPickClick: ((TopPick, String) -> Unit)?,
    onTopPickLongPress: ((TopPick) -> Unit)?,
    onMoodClick: ((TopPickMood, String) -> Unit)?,
    onMoodsShowAll: () -> Unit,
    moodSeed: Int,
    onItemClick: (ShelfItem, String) -> Unit,
    onItemLongPress: ((ShelfItem) -> Unit)?,
    currentSong: Song?,
    isPlaying: Boolean,
    speedDialGrid: Boolean,
    editorial: EditorialPresentation?,
    onFeatureArtwork: (String?) -> Unit,
) {
    val speedDialKey = if (speedDialGrid) {
        shelves.firstOrNull { isSpeedDialSource(it.title) && it.items.isNotEmpty() }
            ?.let { HomeLayout.keyForShelf(it.title, RECENTS_TITLE) }
    } else {
        null
    }
    val natural = buildList {
        if (onTopPickClick != null) {
            add(HomeSectionPref(HomeLayout.TOP_PICKS, "Top Picks"))
        }
        shelves.forEachIndexed { index, shelf ->
            add(HomeSectionPref(HomeLayout.keyForShelf(shelf.title, RECENTS_TITLE), shelf.title))
            // Find Your Mood follows the lead shelf, as on Apple Music's Home.
            if (index == 0 && onMoodClick != null) {
                add(HomeSectionPref(HomeLayout.FIND_YOUR_MOOD, "Find Your Mood"))
            }
        }
        if (shelves.isEmpty() && onMoodClick != null) {
            add(HomeSectionPref(HomeLayout.FIND_YOUR_MOOD, "Find Your Mood"))
        }
    }.distinctBy { it.key }
    // The feed already avoids repeat titles, but a duplicate key must never
    // reach the lazy list: two items with one key would crash on scroll.
    val shelfByKey = shelves.distinctBy { HomeLayout.keyForShelf(it.title, RECENTS_TITLE) }
        .associateBy { HomeLayout.keyForShelf(it.title, RECENTS_TITLE) }
    layout.arrange(natural).withSpeedDialLeading(speedDialKey, layout).forEach { section ->
        when (section.key) {
            HomeLayout.TOP_PICKS -> when {
                !topPicks.isNullOrEmpty() -> item(key = if (editorial != null) EditorialLayout.chapterKey("top-picks") else "top-picks") {
                    TopPicksShelf(
                        picks = topPicks,
                        listenerName = listenerName,
                        onClick = onTopPickClick!!,
                        onLongPress = onTopPickLongPress,
                        editorial = editorial,
                        onArtworkChanged = onFeatureArtwork,
                    )
                }
                topPicks == null && topPicksLoading -> topPicksSkeleton(editorial)
            }
            HomeLayout.FIND_YOUR_MOOD -> item(key = "find-your-mood") {
                FindYourMoodShelf(onMoodClick!!, onMoodsShowAll, moodSeed, editorial)
            }
            else -> shelfByKey[section.key]?.let { shelf ->
                val magazine = editorial != null && section.key != speedDialKey &&
                    shelf.layout == ShelfLayout.CARDS && !shelf.title.equals(RECENTS_TITLE, ignoreCase = true)
                val key = if (magazine) EditorialLayout.chapterKey(section.key) else section.key
                item(key = key) {
                    val openItem: (ShelfItem) -> Unit = { item -> onItemClick(item, shelf.title) }
                    if (section.key == speedDialKey) {
                        val title = stringResource(Res.string.speed_dial)
                        SpeedDialShelf(
                            editorial = editorial,
                            shelf = shelf,
                            title = title,
                            onItemClick = { item -> onItemClick(item, title) },
                            onItemLongPress = onItemLongPress,
                            currentSong = currentSong,
                            isPlaying = isPlaying,
                        )
                    // Listen again and Quick picks are lists on the web player,
                    // as Recents is here: one pager for all three.
                    } else if (shelf.layout == ShelfLayout.LIST ||
                        shelf.title.equals(RECENTS_TITLE, ignoreCase = true)
                    ) {
                        RecentShelf(
                            shelf = shelf,
                            onItemClick = openItem,
                            onItemLongPress = onItemLongPress,
                            currentSong = currentSong,
                            isPlaying = isPlaying,
                        )
                    } else {
                        Shelf(
                            shelf = shelf,
                            onItemClick = openItem,
                            onItemLongPress = onItemLongPress,
                            currentSong = currentSong,
                            isPlaying = isPlaying,
                            largeHeader = true,
                            editorial = editorial,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Speed dial at the head of Home, unless the listener has placed its shelf.
 *
 * Switched on, it is the row meant to be at hand, so it leads. A listener who
 * has moved that shelf in the Home editor has said where they want it, and
 * that place stands.
 */
private fun List<HomeSectionPref>.withSpeedDialLeading(key: String?, layout: HomeLayout): List<HomeSectionPref> {
    if (key == null || layout.sections.any { it.key == key }) return this
    val at = indexOfFirst { it.key == key }
    if (at <= 0) return this
    return toMutableList().also { it.add(0, it.removeAt(at)) }
}

/** The same four-rows-per-page treatment used by an artist's Top songs. */
@Composable
private fun RecentShelf(
    shelf: HomeShelf,
    onItemClick: (ShelfItem) -> Unit,
    onItemLongPress: ((ShelfItem) -> Unit)?,
    currentSong: Song?,
    isPlaying: Boolean,
) {
    Column(Modifier.padding(bottom = PrimaryTabLayout.sectionBottom)) {
        RecentSectionHeader(title = localizeShelfTitle(shelf.title), subtitle = localizeShelfSubtitle(shelf.subtitle))
        val isCurrentItem = shelf.items.playingItemMatcher(currentSong)
        BoxWithConstraints {
            val columnWidth = trackColumnWidth(maxWidth)
            ShelfRow(
                contentPadding = PaddingValues(horizontal = PAGE_GUTTER),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(shelf.items.chunked(RECENT_TRACKS_PER_COLUMN)) { column ->
                    Column(Modifier.width(columnWidth)) {
                        column.forEach { item ->
                            RecentTrackRow(
                                item = item,
                                onClick = { onItemClick(item) },
                                onLongPress = onItemLongPress?.let { { it(item) } },
                                isCurrent = isCurrentItem(item),
                                isPlaying = isCurrentItem(item) && isPlaying,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RecentSectionHeader(title: String, subtitle: String) {
    Column(
        modifier = Modifier
            .padding(horizontal = PAGE_GUTTER, vertical = 10.dp)
            .fillMaxWidth(),
    ) {
        Text(
            text = title,
            style = largeSectionTitleStyle(),
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (SHOW_HOME_SECTION_SUBTITLES && subtitle.isNotBlank()) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun RecentTrackRow(
    item: ShelfItem,
    onClick: () -> Unit,
    onLongPress: (() -> Unit)?,
    isCurrent: Boolean,
    isPlaying: Boolean,
) {
    CompactTrackRow(
        title = item.title,
        subtitle = item.subtitle,
        thumbnailUrl = item.thumbnailUrl,
        onClick = onClick,
        onLongPress = onLongPress,
        isCurrent = isCurrent,
        isPlaying = isPlaying,
        isVideo = item.isVideo,
    )
}

/**
 * One row of Recents' four-to-a-column pager. Public so the desktop artist page
 * can list its top songs the same way.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CompactTrackRow(
    title: String,
    subtitle: String,
    thumbnailUrl: String?,
    onClick: () -> Unit,
    onLongPress: (() -> Unit)?,
    isCurrent: Boolean = false,
    isPlaying: Boolean = false,
    /** A music video: its thumbnail at 16:9 rather than squared off. */
    isVideo: Boolean = false,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .longPressMenuClickable(onClick = onClick, onLongClick = onLongPress)
            .contextClick(onLongPress)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.trackArtSize(48.dp, isVideo)) {
            AsyncImage(
                model = thumbnailUrl.artworkAt(ROW_ART_PX),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .matchParentSize()
                    .clip(RoundedCornerShape(7.dp))
                    .thumbnailBorder(RoundedCornerShape(7.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            )
            if (isCurrent && isPlaying) SearchPlayingBars(Modifier.align(Alignment.Center))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (onLongPress != null) {
            RowMoreButton(onClick = onLongPress)
        }
    }
}

/**
 * Listen now's large heading, with the wordmark stacked above it.
 *
 * Only the home tab carries it — the top bar no longer shows the logo, so this
 * is where the app's mark lives. Its height is taken from the heading's own
 * font size rather than a fixed dp, so the two keep their proportion under the
 * system font scale.
 */
@Composable
private fun HomeTitle(
    title: String,
    replayYear: ReplayYearBadge? = null,
    onSantaCapTap: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = modifier.fillMaxWidth()
            .padding(start = PAGE_GUTTER, end = PAGE_GUTTER,
                top = if (compact) 4.dp else PrimaryTabLayout.titleTop,
                bottom = if (compact) 8.dp else PrimaryTabLayout.titleBottom),
        verticalArrangement = Arrangement.spacedBy(PrimaryTabLayout.titleGap),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(PrimaryTabLayout.controlGap),
        ) {
            Box(Modifier.weight(1f)) {
                Box(Modifier.wrapContentSize(Alignment.CenterStart)) {
                    com.music.sorae.ui.components.SoraeBrandLogoInSlot(
                        modifier = Modifier.padding(end = if (onSantaCapTap != null) 16.dp else 0.dp, top = if (onSantaCapTap != null) 5.dp else 0.dp)
                            .semantics { heading() },
                    ) {
                        Text(
                            text = SORAE_WORDMARK, style = soraeWordmarkStyle(primaryTabTitleStyle()),
                            color = scheme.onBackground,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (onSantaCapTap != null) {
                        val scope = rememberCoroutineScope()
                        val haptics = LocalHapticFeedback.current
                        val wobble = remember { Animatable(0f) }
                        val label = stringResource(Res.string.santa_cap_play)
                        SantaCap(
                            Modifier.align(Alignment.TopEnd).offset(x = 1.dp, y = (-10).dp)
                                .size(36.dp)
                                .graphicsLayer {
                                    transformOrigin = TransformOrigin(.46f, .88f)
                                    rotationZ = 16f + wobble.value
                                }
                                .clickable(interactionSource = remember { MutableInteractionSource() },
                                    indication = null, onClickLabel = label) {
                                    if (HapticsSettings.enabled) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onSantaCapTap()
                                    scope.launch {
                                        wobble.snapTo(0f)
                                        wobble.animateTo(0f, spring(dampingRatio = 0.28f, stiffness = 260f), initialVelocity = 420f)
                                    }
                                },
                        )
                    }
                }
            }
            if (replayYear != null) ReplayYearButton(replayYear, height = 26.dp)
        }
        if (!compact) Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = scheme.onSurfaceVariant,
        )
    }
}

/** Home's section headings, big and bold as on Apple Music's Home. */
@Composable
private fun largeSectionTitleStyle(): TextStyle =
    MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp, lineHeight = 26.sp)

/**
 * Whether Home's section headings show the feed's subtitle line under them.
 * Off for now; flip it back to bring the subtitles back.
 */
private const val SHOW_HOME_SECTION_SUBTITLES = false

/**
 * Shared by the home feed, Explore and Library so headings line up across tabs.
 *
 * [onShowAll] is only ever set on Library, whose rows stop at five cards
 * rather than running the shelf's whole length — see [LibraryGridShelf].
 * Home and Explore never pass it, so their heading is unchanged.
 *
 * [large] is Home's bigger heading. There, [onShowAll] is a chevron right
 * after the title rather than a "Show all" link, and the whole title opens it,
 * as on Apple Music.
 */
/**
 * The heading's chevron: its stroke about the title's cap height. The glyph
 * sits ~11dp into its box, so it is pulled back to leave ~9dp of air after the
 * title, a touch more than Apple Music's.
 */
private val HEADER_CHEVRON_SIZE = 28.dp
private val HEADER_CHEVRON_PULL = (-2).dp

/** Shared feed entry for a feature page, using the same title, gutter and chevron as other Home sections. */
@Composable
fun HomeFeatureEntry(
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(horizontal = PAGE_GUTTER, vertical = 4.dp)
        .contentGlassPanel(RoundedCornerShape(20.dp), MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .5f))
        .padding(vertical = 4.dp)) {
        SectionHeader(title = title, onShowAll = onClick, large = true)
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)
                .padding(start = PAGE_GUTTER, end = PAGE_GUTTER, bottom = 10.dp),
        )
    }
}

/** Compact, fully clickable secondary action under an artist's transport. */
@Composable
fun CompactArtistDiscoveryEntry(
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth()
            .padding(horizontal = PAGE_GUTTER, vertical = 4.dp)
            .contentGlassPanel(RoundedCornerShape(16.dp), MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .45f))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Icon(SoraeIcons.ChevronRight, contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
    }
}

@Composable
internal fun SectionHeader(
    title: String,
    subtitle: String = "",
    onShowAll: (() -> Unit)? = null,
    large: Boolean = false,
    consistentSize: Boolean = false,
    pageTitle: Boolean = false,
) {
    val displayTitle = localizeShelfTitle(title)
    val displaySubtitle = localizeShelfSubtitle(subtitle)
    Row(
        modifier = Modifier
            .padding(horizontal = PAGE_GUTTER, vertical = 10.dp)
            .fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            val chevron = large && onShowAll != null
            Row(
                modifier = if (chevron) Modifier.clickable(onClick = onShowAll!!) else Modifier,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = displayTitle,
                    style = if (pageTitle) primaryTabTitleStyle() else if (large || consistentSize) largeSectionTitleStyle() else MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (chevron) {
                    Icon(
                        imageVector = SoraeIcons.ChevronRight,
                        contentDescription = stringResource(Res.string.show_all),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .offset(x = HEADER_CHEVRON_PULL)
                            .size(HEADER_CHEVRON_SIZE),
                    )
                }
            }
            if (displaySubtitle.isNotBlank() && (SHOW_HOME_SECTION_SUBTITLES || !large)) {
                Text(
                    text = displaySubtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (onShowAll != null && !large) {
            Text(
                text = stringResource(Res.string.show_all),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .clickable(onClick = onShowAll)
                    .padding(start = 12.dp, top = 4.dp, bottom = 4.dp),
            )
        }
    }
}
@Composable
internal fun localizeShelfTitle(title: String): String {
    val trimmed = title.trim()
    return when {
        trimmed.equals("Recents", ignoreCase = true) ||
            trimmed.equals("Recently played", ignoreCase = true) ||
            trimmed.equals("Gần đây", ignoreCase = true) ||
            trimmed.equals("最近", ignoreCase = true) ->
            stringResource(Res.string.shelf_recents)
        trimmed.equals("Playlists", ignoreCase = true) ||
            trimmed.equals("Danh sách phát", ignoreCase = true) ||
            trimmed.equals("再生リスト", ignoreCase = true) ->
            stringResource(Res.string.playlists)
        trimmed.equals("Albums", ignoreCase = true) ||
            trimmed.equals("Album", ignoreCase = true) ||
            trimmed.equals("アルバム", ignoreCase = true) ->
            stringResource(Res.string.albums)
        trimmed.equals("Artists", ignoreCase = true) ||
            trimmed.equals("Nghệ sĩ", ignoreCase = true) ||
            trimmed.equals("アーティスト", ignoreCase = true) ->
            stringResource(Res.string.artists)
        trimmed.equals("Subscriptions", ignoreCase = true) ||
            trimmed.equals("Đã đăng ký", ignoreCase = true) ||
            trimmed.equals("登録チャンネル", ignoreCase = true) ->
            stringResource(Res.string.subscriptions)
        trimmed.equals("Trending community playlists", ignoreCase = true) ||
            trimmed.equals("Danh sách phát cộng đồng thịnh hành", ignoreCase = true) ||
            trimmed.equals("Danh sách phát thịnh hành trong cộng đồng người dùng", ignoreCase = true) ||
            trimmed.equals("急上昇のコミュニティ再生リスト", ignoreCase = true) ->
            stringResource(Res.string.shelf_trending_community_playlists)
        trimmed.equals("Featured playlists for you", ignoreCase = true) ||
            trimmed.equals("Danh sách phát đề xuất cho bạn", ignoreCase = true) ||
            trimmed.equals("Danh sách phát nổi bật dành cho bạn", ignoreCase = true) ||
            trimmed.equals("おすすめの再生リスト", ignoreCase = true) ->
            stringResource(Res.string.shelf_featured_playlists_for_you)
        trimmed.equals("Quick picks", ignoreCase = true) ||
            trimmed.equals("Lựa chọn nhanh", ignoreCase = true) ||
            trimmed.equals("Chọn nhanh đài phát", ignoreCase = true) ||
            trimmed.equals("クイック ミックス", ignoreCase = true) ->
            stringResource(Res.string.shelf_quick_picks)
        trimmed.equals("Listen again", ignoreCase = true) ||
            trimmed.equals("Nghe lại", ignoreCase = true) ||
            trimmed.equals("もう一度聴く", ignoreCase = true) ->
            stringResource(Res.string.shelf_listen_again)
        trimmed.equals("Mixed for you", ignoreCase = true) ||
            trimmed.equals("Dành riêng cho bạn", ignoreCase = true) ||
            trimmed.equals("ミックス", ignoreCase = true) ->
            stringResource(Res.string.shelf_mixed_for_you)
        trimmed.startsWith("Similar to", ignoreCase = true) -> {
            val rest = trimmed.substring(10).trim()
            stringResource(Res.string.shelf_similar_to, rest)
        }
        trimmed.startsWith("Tương tự như", ignoreCase = true) -> {
            val rest = trimmed.substring(12).trim()
            stringResource(Res.string.shelf_similar_to, rest)
        }
        trimmed.equals("Forgotten favorites", ignoreCase = true) ||
            trimmed.equals("Giai điệu quen thuộc", ignoreCase = true) ||
            trimmed.equals("よく聴いたお気に入りの曲", ignoreCase = true) ->
            stringResource(Res.string.shelf_forgotten_favorites)
        trimmed.equals("Recommended music videos", ignoreCase = true) ||
            trimmed.equals("Video âm nhạc đề xuất", ignoreCase = true) ||
            trimmed.equals("おすすめのミュージック ビデオ", ignoreCase = true) ->
            stringResource(Res.string.shelf_recommended_music_videos)
        trimmed.equals("From your library", ignoreCase = true) ||
            trimmed.equals("Từ thư viện của bạn", ignoreCase = true) ||
            trimmed.equals("ライブラリから", ignoreCase = true) ->
            stringResource(Res.string.shelf_from_your_library)
        trimmed.equals("Charts", ignoreCase = true) ||
            trimmed.equals("Bảng xếp hạng", ignoreCase = true) ||
            trimmed.equals("チャート", ignoreCase = true) ->
            stringResource(Res.string.shelf_charts)
        trimmed.equals("New releases", ignoreCase = true) ||
            trimmed.equals("Bản phát hành mới", ignoreCase = true) ||
            trimmed.equals("最新リリース", ignoreCase = true) ->
            stringResource(Res.string.shelf_new_releases)
        trimmed.equals("Top music videos", ignoreCase = true) ||
            trimmed.equals("Video âm nhạc hàng đầu", ignoreCase = true) ||
            trimmed.equals("人気のミュージック ビデオ", ignoreCase = true) ->
            stringResource(Res.string.shelf_top_music_videos)
        trimmed.equals("For you", ignoreCase = true) ||
            trimmed.equals("Dành cho bạn", ignoreCase = true) ||
            trimmed.equals("あなたへのおすすめ", ignoreCase = true) ->
            stringResource(Res.string.shelf_for_you)
        trimmed.equals("Hits today", ignoreCase = true) ||
            trimmed.equals("Today's Hits", ignoreCase = true) ||
            trimmed.equals("Bản hit hôm nay", ignoreCase = true) ||
            trimmed.equals("今日のヒット曲", ignoreCase = true) ->
            stringResource(Res.string.shelf_hits_today)
        trimmed.equals("Artists on the rise", ignoreCase = true) ||
            trimmed.equals("Nghệ sĩ đang lên", ignoreCase = true) ->
            stringResource(Res.string.shelf_artists_on_the_rise)
        trimmed.equals("Concerts", ignoreCase = true) ||
            trimmed.equals("Buổi hòa nhạc", ignoreCase = true) ||
            trimmed.equals("コンサート", ignoreCase = true) ->
            stringResource(Res.string.shelf_concerts)
        trimmed.startsWith("Shorts", ignoreCase = true) ||
            trimmed.equals("Shorts nổi bật", ignoreCase = true) ||
            trimmed.equals("ショート", ignoreCase = true) ->
            stringResource(Res.string.shelf_shorts)
        trimmed.equals("Trending", ignoreCase = true) ||
            trimmed.equals("Thịnh hành", ignoreCase = true) ||
            trimmed.equals("急上昇", ignoreCase = true) ->
            stringResource(Res.string.shelf_trending)
        else -> title
    }
}
@Composable
internal fun localizeShelfSubtitle(subtitle: String): String {
    val trimmed = subtitle.trim()
    return when {
        trimmed.equals("TOP TUNES RIGHT NOW", ignoreCase = true) ||
            trimmed.equals("Top tunes right now", ignoreCase = true) ||
            trimmed.equals("Giai điệu hàng đầu hiện nay", ignoreCase = true) ||
            trimmed.equals("注目の曲", ignoreCase = true) ->
            stringResource(Res.string.shelf_top_tunes_right_now)
        trimmed.equals("From the community", ignoreCase = true) ||
            trimmed.equals("Từ cộng đồng", ignoreCase = true) ||
            trimmed.equals("コミュニティより", ignoreCase = true) ->
            stringResource(Res.string.shelf_from_the_community)
        trimmed.equals("YouTube Charts", ignoreCase = true) ||
            trimmed.equals("Bảng xếp hạng YouTube", ignoreCase = true) ||
            trimmed.equals("YouTube チャート", ignoreCase = true) ->
            stringResource(Res.string.shelf_youtube_charts)
        else -> subtitle
    }
}

@Composable
internal fun localizeCardSubtitle(subtitle: String): String {
    if (subtitle.isBlank()) return subtitle
    val delimiter = " • "
    val parts = subtitle.split(delimiter)
    val songLabel = stringResource(Res.string.shelf_song_item)
    val singleLabel = stringResource(Res.string.shelf_single)
    val chartLabel = stringResource(Res.string.shelf_chart)
    val playlistLabel = stringResource(Res.string.playlist)
    val localizedParts = parts.map { part ->
        val trimmed = part.trim()
        val lower = trimmed.lowercase(Locale.ROOT)
        when {
            trimmed.equals("Song", ignoreCase = true) || trimmed.equals("Titre", ignoreCase = true) ||
                trimmed.equals("Bài hát", ignoreCase = true) || trimmed.equals("曲", ignoreCase = true) -> songLabel
            trimmed.equals("Single", ignoreCase = true) || trimmed.equals("Đĩa đơn", ignoreCase = true) ||
                trimmed.equals("シングル", ignoreCase = true) -> singleLabel
            trimmed.equals("Chart", ignoreCase = true) || trimmed.equals("Bảng xếp hạng", ignoreCase = true) ||
                trimmed.equals("チャート", ignoreCase = true) -> chartLabel
            trimmed.equals("Playlist", ignoreCase = true) || trimmed.equals("Danh sách phát", ignoreCase = true) ||
                trimmed.equals("再生リスト", ignoreCase = true) -> playlistLabel
            lower.endsWith(" views") || lower.endsWith(" view") || lower.endsWith(" lượt xem") ||
                lower.endsWith(" 回視聴") || lower.endsWith("回視聴") -> {
                val count = trimmed.substringBeforeLast(' ', "").trim()
                if (count.any { it.isDigit() }) stringResource(Res.string.card_views_format, count) else part
            }
            lower.endsWith(" plays") || lower.endsWith(" play") || lower.endsWith(" lượt phát") ||
                lower.endsWith(" 回再生") || lower.endsWith("回再生") -> {
                val count = trimmed.substringBeforeLast(' ', "").trim()
                if (count.any { it.isDigit() }) stringResource(Res.string.card_plays_format, count) else part
            }
            lower.endsWith(" songs") || lower.endsWith(" song") || lower.endsWith(" bài hát") ||
                lower.endsWith(" 曲") || lower.endsWith("曲") -> {
                val count = trimmed.substringBeforeLast(' ', "").trim()
                if (count.any { it.isDigit() }) stringResource(Res.string.card_songs_format, count) else part
            }
            else -> part
        }
    }
    return localizedParts.joinToString(delimiter)
}

/**
 * [leadingCard] rides at the head of the row, ahead of the content — the
 * Library tab's "New playlist" tile, which belongs among the playlists rather
 * than in a bar somewhere above them. [onItemLongPress] opens the album /
 * playlist menu, and is null only where a card points at something with no
 * track list behind it to act on.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun Shelf(
    shelf: HomeShelf,
    onItemClick: (ShelfItem) -> Unit,
    onItemLongPress: ((ShelfItem) -> Unit)? = null,
    leadingCard: (@Composable () -> Unit)? = null,
    currentSong: Song? = null,
    isPlaying: Boolean = false,
    /** Home's bigger heading; Explore and Mixes keep the smaller one. */
    largeHeader: Boolean = false,
    consistentLayout: Boolean = false,
    editorial: EditorialPresentation? = null,
) {
    val primaryLayout = largeHeader || consistentLayout
    Column(Modifier.padding(bottom = if (editorial != null) EditorialLayout.sectionGap
        else if (primaryLayout) PrimaryTabLayout.sectionBottom else 26.dp)) {
        SectionHeader(shelf.title, shelf.subtitle, large = largeHeader, consistentSize = consistentLayout)
        val isCurrentItem = shelf.items.playingItemMatcher(currentSong)
        if (editorial != null && leadingCard == null && shelf.layout == ShelfLayout.VIDEO) {
            CenteredArtworkRow(shelf.items, remember(shelf.items) { shelfCardKeys(shelf.items) }, editorial.reducedMotion, wide = true) { item, modifier ->
                VideoShelfCard(item, { onItemClick(item) }, onItemLongPress?.let { { it(item) } },
                    modifier = modifier, isCurrent = isCurrentItem(item), isPlaying = isCurrentItem(item) && isPlaying)
            }
        } else if (editorial != null && leadingCard == null && shelf.layout == ShelfLayout.CARDS) {
            EditorialCardRow(shelf.items, editorial) { item, modifier ->
                ShelfCard(
                    item = item,
                    onClick = { onItemClick(item) },
                    onLongPress = onItemLongPress?.let { { it(item) } },
                    modifier = modifier,
                    isCurrent = isCurrentItem(item),
                    isPlaying = isCurrentItem(item) && isPlaying,
                )
            }
        } else ShelfRow(
            contentPadding = PaddingValues(horizontal = PAGE_GUTTER),
            horizontalArrangement = Arrangement.spacedBy(if (primaryLayout) PrimaryTabLayout.shelfGap else 14.dp),
        ) {
            leadingCard?.let { card -> item(key = "leading") { card() } }
            items(shelf.items) { item ->
                if (shelf.layout == ShelfLayout.VIDEO) {
                    VideoShelfCard(
                        item = item,
                        onClick = { onItemClick(item) },
                        onLongPress = onItemLongPress?.let { { it(item) } },
                        isCurrent = isCurrentItem(item),
                        isPlaying = isCurrentItem(item) && isPlaying,
                    )
                } else {
                    ShelfCard(
                        item = item,
                        onClick = { onItemClick(item) },
                        onLongPress = onItemLongPress?.let { { it(item) } },
                        isCurrent = isCurrentItem(item),
                        isPlaying = isCurrentItem(item) && isPlaying,
                    )
                }
            }
        }
    }
}

/**
 * A music video, as the web player lays one out: the thumbnail at its own
 * 16:9 rather than cropped into a square, the title and credit under it. About
 * as tall as the square cards, so a video shelf sits in the feed's rhythm.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun VideoShelfCard(
    item: ShelfItem,
    onClick: () -> Unit,
    onLongPress: (() -> Unit)? = null,
    modifier: Modifier = Modifier.width(VIDEO_CARD_WIDTH),
    isCurrent: Boolean = false,
    isPlaying: Boolean = false,
    titleColor: Color = MaterialTheme.colorScheme.onBackground,
    subtitleColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    placeholderColor: Color = MaterialTheme.colorScheme.surfaceVariant,
) {
    val flow = LocalCenteredArtworkFlow.current
    val click = flowCardClick(onClick)
    Column(
        modifier = modifier
            .longPressMenuClickable(onClick = click, onLongClick = onLongPress)
            .contextClick(onLongPress),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(if (flow) 1f else VIDEO_ASPECT)
                .then(if (flow) Modifier else Modifier.clip(RoundedCornerShape(12.dp))
                    .thumbnailBorder(RoundedCornerShape(12.dp)).contentGlassRim(RoundedCornerShape(12.dp))
                    .background(placeholderColor)),
        ) {
            SpatialRecordArtwork(
                // Use the actual video thumbnail as the sleeve artwork.
                model = item.thumbnailUrl,
                contentDescription = null, title = item.title, artist = item.subtitle, enabled = true,
                format = SpatialMediaFormat.DVD, playing = isCurrent && isPlaying,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        if (!flow) {
        Spacer(Modifier.height(10.dp))
        Text(
            text = item.title,
            style = MaterialTheme.typography.titleMedium,
            color = titleColor,
            maxLines = if (flow) 2 else 1,
            minLines = if (flow) 2 else 1,
            textAlign = if (flow) TextAlign.Center else TextAlign.Start,
            modifier = if (flow) Modifier.fillMaxWidth() else Modifier,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = localizeCardSubtitle(item.subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = subtitleColor,
            maxLines = if (flow) 2 else 1,
            minLines = if (flow) 2 else 1,
            textAlign = if (flow) TextAlign.Center else TextAlign.Start,
            modifier = if (flow) Modifier.fillMaxWidth() else Modifier,
            overflow = TextOverflow.Ellipsis,
        )
        }
    }
}

/** A music video's frame, or a square one when the listener asked for that — see [VideoThumbnails]. */
val VIDEO_ASPECT: Float get() = if (VideoThumbnails.square) 1f else 16f / 9f

/** Wide enough that a 16:9 card stands about as tall as a square [SHELF_CARD_WIDTH] one. */
val VIDEO_CARD_WIDTH: Dp get() = if (VideoThumbnails.square) SHELF_CARD_WIDTH else 248.dp

/**
 * A card that isn't a thing yet — the dashed "New playlist" tile at the head
 * of the Library's playlist row, sized to sit in line with the covers beside
 * it rather than as a button bolted above them.
 */
@Composable
internal fun NewShelfCard(
    icon: ImageVector,
    label: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier.width(SHELF_CARD_WIDTH),
    /** A full-colour mark drawn in place of [icon], for a card that stands for a brand. */
    logo: DrawableResource? = null,
) {
    val flow = LocalCenteredArtworkFlow.current
    val click = flowCardClick(onClick)
    Column(
        modifier = modifier.clickable(onClick = click),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .recordSurface(extract = false, format = SpatialMediaFormat.CD),
            contentAlignment = Alignment.Center,
        ) {
            if (logo != null) {
                // The mark is a disc with the bars cut out, so tinting it
                // leaves the bars clear: white on dark, black on light.
                Icon(
                    painter = painterResource(logo),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.size(44.dp),
                )
            } else {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(34.dp),
                )
            }
        }
        if (!flow) {
        Spacer(Modifier.height(10.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = if (flow) 2 else 1,
            minLines = if (flow) 2 else 1,
            textAlign = if (flow) TextAlign.Center else TextAlign.Start,
            modifier = if (flow) Modifier.fillMaxWidth() else Modifier,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = if (flow) 2 else 1,
            minLines = if (flow) 2 else 1,
            textAlign = if (flow) TextAlign.Center else TextAlign.Start,
            modifier = if (flow) Modifier.fillMaxWidth() else Modifier,
            overflow = TextOverflow.Ellipsis,
        )
        }
    }
}

/**
 * A device-folder card: mesh gradient in the folder's colours with its glyph
 * on top. One composable for local music, WebDAV and SMB rather than three
 * copies of the same box.
 */
@Composable
private fun ServiceCard(colors: List<Color>, trackKey: String, icon: ImageVector) {
    val palette = remember { MeshPalette(colors) }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .then(if (LocalCenteredArtworkFlow.current) Modifier.recordSurface(edge = colors.first())
                else Modifier.clip(RoundedCornerShape(12.dp))),
        contentAlignment = Alignment.Center,
    ) {
        MeshGradientBackground(
            palette = palette,
            trackKey = trackKey,
            continuous = true,
            blurRadius = 24.dp,
        )
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(40.dp),
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ShelfCard(
    item: ShelfItem,
    onClick: () -> Unit,
    onLongPress: (() -> Unit)? = null,
    modifier: Modifier = Modifier.width(SHELF_CARD_WIDTH),
    /** Set on a Library playlist card that's in [AppSettings.pinnedPlaylists][com.music.sorae.data.settings.AppSettings.pinnedPlaylists]. */
    isPinned: Boolean = false,
    isCurrent: Boolean = false,
    isPlaying: Boolean = false,
    featured: Boolean = false,
) {
    val flow = LocalCenteredArtworkFlow.current
    val click = flowCardClick(onClick)
    Column(
        modifier = modifier
            .longPressMenuClickable(onClick = click, onLongClick = onLongPress)
            .contextClick(onLongPress),
    ) {
        when (item.browseId) {
            "local:downloads" -> {
                val palette = remember { MeshPalette(listOf(Color(0xFF1E3C72), Color(0xFF2A5298))) }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f)
                        .then(if (flow) Modifier.recordSurface(edge = Color(0xFF1E3C72))
                            else Modifier.clip(RoundedCornerShape(12.dp)).contentGlassRim(RoundedCornerShape(12.dp))),
                    contentAlignment = Alignment.Center,
                ) {
                    MeshGradientBackground(
                        palette = palette,
                        trackKey = "local:downloads",
                        continuous = true,
                        blurRadius = 24.dp,
                    )
                    Icon(
                        imageVector = SoraeIcons.Download,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(40.dp),
                    )
                }
            }
            "local:all" -> ServiceCard(
                colors = listOf(Color(0xFF134E5E), Color(0xFF71B280)),
                trackKey = "local:all",
                icon = Icons.Rounded.LibraryMusic,
            )
            "local:cache" -> ServiceCard(
                colors = listOf(Color(0xFF42275A), Color(0xFF734B6D)),
                trackKey = "local:cache",
                icon = Icons.Rounded.Cached,
            )
            "local:webdav" -> ServiceCard(
                colors = listOf(Color(0xFF3A1C71), Color(0xFFD76D77)),
                trackKey = "local:webdav",
                icon = Icons.Rounded.Folder,
            )
            "local:smb" -> ServiceCard(
                colors = listOf(Color(0xFF0F2027), Color(0xFF2C5364)),
                trackKey = "local:smb",
                icon = Icons.Rounded.Storage,
            )
            else -> {
                GlassArtworkFrame(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f)
                        .then(if (flow || featured) Modifier else Modifier.clip(RoundedCornerShape(12.dp))
                            .thumbnailBorder(RoundedCornerShape(12.dp))
                            .contentGlassRim(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant)),
                    live = isCurrent && isPlaying,
                    artwork = {
                    SpatialRecordArtwork(
                        model = item.thumbnailUrl.artworkAt(if (featured) com.music.sorae.data.model.HEADER_ART_PX else CARD_ART_PX),
                        contentDescription = null, title = item.title, artist = item.subtitle,
                        enabled = true, playing = isCurrent && isPlaying,
                        artistCard = item.browseId?.startsWith("UC") == true,
                        format = when {
                            item.isVideo -> SpatialMediaFormat.DVD
                            item.browseId?.startsWith("UC") == true -> SpatialMediaFormat.DVD
                            item.browseId?.startsWith("VL") == true || item.browseId?.startsWith("PL") == true || item.browseId?.startsWith("local:playlist:") == true -> SpatialMediaFormat.CD
                            else -> SpatialMediaFormat.VINYL
                        },
                        contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                    },
                    overlay = {
                        if (flow && isPinned) Icon(SoraeIcons.Pin, contentDescription = stringResource(Res.string.pinned),
                            modifier = Modifier.align(Alignment.TopStart).padding(12.dp).size(18.dp), tint = Color.White)
                    },
                )
            }
        }
        if (!flow) {
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = if (flow) Arrangement.Center else Arrangement.Start,
        ) {
            if (isPinned) {
                Icon(
                    imageVector = SoraeIcons.Pin,
                    contentDescription = stringResource(Res.string.pinned),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(14.dp),
                )
                Spacer(Modifier.width(4.dp))
            }
            Text(
                text = item.title,
                style = if (featured) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = if (featured || flow) 2 else 1,
                minLines = if (flow) 2 else 1,
                textAlign = if (flow) TextAlign.Center else TextAlign.Start,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
        }
        val displaySubtitle = localizeCardSubtitle(item.subtitle)
        Text(
            text = displaySubtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = if (featured || flow) 2 else 1,
            minLines = if (flow) 2 else 1,
            textAlign = if (flow) TextAlign.Center else TextAlign.Start,
            modifier = if (flow) Modifier.fillMaxWidth() else Modifier,
            overflow = TextOverflow.Ellipsis,
        )
        }
    }
}
