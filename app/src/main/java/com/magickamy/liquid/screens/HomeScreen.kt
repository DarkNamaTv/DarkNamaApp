package com.magickamy.liquid.screens

import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import android.provider.Settings as SystemSettings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import com.magickamy.liquid.utils.SmartTubeChannels
import com.magickamy.liquid.utils.SmartTubeRow
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.statusBars
import com.magickamy.liquid.utils.DeviceUtils
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.navigation.NavController
import com.magickamy.liquid.R
import com.magickamy.liquid.components.CompactPosterCard
import com.magickamy.liquid.components.goldFocus
import coil.compose.AsyncImage
import com.magickamy.liquid.VideoPlayerActivity
import com.magickamy.liquid.data.model.HomeSlide
import com.magickamy.liquid.data.model.PlaybackRecord
import com.magickamy.liquid.ui.theme.Liqueed
import com.magickamy.liquid.ui.theme.LocalAdaptiveBackdrop
import com.magickamy.liquid.ui.theme.liqueedSurface
import com.magickamy.liquid.navigation.AppScreens
import com.magickamy.liquid.navigation.tvFocusItem
import com.magickamy.liquid.ui.home.HomeBannerViewModel
import com.magickamy.liquid.audio.AudioPlayerViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import com.magickamy.liquid.utils.HomeSettings
import com.magickamy.liquid.utils.InstalledApps
import com.magickamy.liquid.utils.LauncherApp
import com.magickamy.liquid.utils.StorageUtils
import com.magickamy.liquid.utils.YouTubeFeed
import com.magickamy.liquid.utils.YouTubeVideo
import com.magickamy.liquid.utils.GoogleAuth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * TV launcher home: clock and quick buttons, the newest releases (hero + poster row) and an
 * app tray. Layout follows Matcher's tvOS-style home; the look is the Liquid Glass theme.
 */
@Composable
fun HomeScreen(navController: NavController, bannerViewModel: HomeBannerViewModel) {
    var showLibrary by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val audioPlayer: AudioPlayerViewModel = viewModel()
    val audioState by audioPlayer.state.collectAsState()
    var bannerHeight by remember { mutableStateOf(190.dp) }
    val density = LocalDensity.current
    val resumes = rememberResumeCount()
    val apps = rememberLauncherApps(resumes)
    val slides = bannerViewModel.slides
    val rowOrder = remember(HomeSettings.changes) { HomeSettings.rowOrder(context) }
    val isTv = remember(context) { DeviceUtils.isTv(context) }
    // On a phone the content starts below the status bar; the TV handles its own safe area.
    val statusTop = if (isTv) 0.dp else WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    // YouTube rows (official API via your Google account; videos play in SmartTube).
    val signedInYouTube = remember(resumes, GoogleAuth.youtubeGrantVersion) { GoogleAuth.hasYouTube(context) }
    val recentVideos by produceState(emptyList<YouTubeVideo>(), resumes, GoogleAuth.youtubeGrantVersion) {
        value = withContext(Dispatchers.IO) { YouTubeFeed.recent(context) }
    }
    val suggestedVideos by produceState(emptyList<YouTubeVideo>(), resumes, signedInYouTube) {
        value = if (signedInYouTube) YouTubeFeed.trending(context) else emptyList()
    }
    val subscriptionVideos by produceState(emptyList<YouTubeVideo>(), resumes, signedInYouTube) {
        value = if (signedInYouTube) YouTubeFeed.subscriptions(context) else emptyList()
    }
    // SmartTube's own suggestions, read from the TV's home-screen channels.
    val smartTubeInstalled by produceState(false, resumes) {
        value = withContext(Dispatchers.IO) { YouTubeFeed.smartTubePackage(context) != null }
    }
    var listingsAllowed by remember(resumes) { mutableStateOf(SmartTubeChannels.hasPermission(context)) }
    val askForListings = rememberListingsPermissionRequest { listingsAllowed = it }
    val smartTubeRows by produceState(emptyList<SmartTubeRow>(), resumes, listingsAllowed) {
        value = withContext(Dispatchers.IO) { SmartTubeChannels.load(context) }
    }
    // Unfinished titles, most recent first; reloaded after returning from the player.
    val history by produceState(emptyList<PlaybackRecord>(), resumes) {
        value = withContext(Dispatchers.IO) {
            StorageUtils.loadPlaybackHistory(context).filterNot { it.isFinished }
                .sortedByDescending { it.updatedAt }.take(12)
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        // Room for the slider on a phone: the screen minus status bar, header and gaps.
        val landscape = maxWidth >= 560.dp
        val headerHeight = if (landscape) 62.dp else 104.dp
        val topReduction = if (!isTv && landscape) 25.dp else 0.dp
        val heroRoom = maxHeight - statusTop + topReduction - headerHeight - 28.dp
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                top = (if (isTv) 16.dp else 6.dp) + statusTop - topReduction,
                bottom = 40.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(if (isTv) 18.dp else 8.dp)
        ) {
            item(key = "home-top") { HomeTopBar(navController) { showLibrary = true } }
            item(key = "home-hero") {
                Box(Modifier.padding(horizontal = if (isTv) 0.dp else 24.dp)) {
                    if ((isTv || landscape) && (if (isTv) audioState.isPlaying else audioState.currentMediaId != null) && !audioState.artworkUri.isNullOrBlank()) {
                        Row(horizontalArrangement = Arrangement.spacedBy(if (isTv) 24.dp else 16.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            AudioArtworkGlowPanel(
                                artworkUri = audioState.artworkUri!!,
                                isPlaying = audioState.isPlaying,
                                onToggle = audioPlayer::togglePlayPause,
                                onOpen = { navController.navigate(AppScreens.AudioPlayer.route) },
                                buttonInsideArtwork = !isTv,
                                modifier = Modifier.width(bannerHeight),
                            )
                            Box(Modifier.weight(1f).onSizeChanged { size ->
                                val measuredHeight = with(density) { size.height.toDp() }
                                if (measuredHeight != bannerHeight) bannerHeight = measuredHeight
                            }) {
                                HomeBanner(navController, bannerViewModel, maxHeight = if (isTv) null else heroRoom)
                            }
                        }
                    } else {
                        HomeBanner(navController, bannerViewModel, maxHeight = if (isTv) null else heroRoom)
                    }
                }
            }
            // SmartTube / YouTube rows, as one movable group.
            val youtubeBlock: LazyListScope.() -> Unit = {
            if (smartTubeRows.isNotEmpty()) {
                items(smartTubeRows, key = { "home-st-${it.channelId}" }) { row ->
                    val first = row.channelId == smartTubeRows.first().channelId
                    VideoRow(
                        title = stringResource(R.string.home_smarttube_row, row.title),
                        rowKey = "st-${row.channelId}",
                        videos = row.videos,
                        leading = if (first) ({ OpenSmartTubeTile(smartTubeInstalled) }) else null,
                        onOpen = { SmartTubeChannels.open(context, it) }
                    )
                }
            } else {
                item(key = "home-yt-recent") {
                    VideoRow(stringResource(R.string.home_yt_recent), "recent", recentVideos,
                        leading = {
                            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                OpenSmartTubeTile(smartTubeInstalled)
                                if (smartTubeInstalled && !listingsAllowed) {
                                    SmartTubeHintTile(stringResource(R.string.home_smarttube_allow), askForListings)
                                } else if (smartTubeInstalled) {
                                    SmartTubeHintTile(stringResource(R.string.home_smarttube_empty)) {
                                        YouTubeFeed.openSmartTube(context)
                                    }
                                }
                            }
                        })
                }
                if (signedInYouTube) {
                    if (suggestedVideos.isNotEmpty()) item(key = "home-yt-suggested") {
                        VideoRow(stringResource(R.string.home_yt_suggested), "suggested", suggestedVideos)
                    }
                    if (subscriptionVideos.isNotEmpty()) item(key = "home-yt-subs") {
                        VideoRow(stringResource(R.string.home_yt_subscriptions), "subs", subscriptionVideos)
                    }
                } else {
                    item(key = "home-yt-connect") { ConnectYouTubeRow() }
                }
            }
            }
            for (row in rowOrder) {
                when (row) {
                    HomeSettings.ROW_CONTINUE ->
                        if (history.isNotEmpty()) item(key = "home-continue") { ContinueWatchingRow(history) }
                    HomeSettings.ROW_NEW ->
                        if (slides.isNotEmpty()) item(key = "home-new") { NewReleasesRow(slides, navController) }
                    HomeSettings.ROW_YOUTUBE -> youtubeBlock()
                    HomeSettings.ROW_APPS -> item(key = "home-apps") { AppTrayRow(apps) { showLibrary = true } }
                }
            }
        }
        if (showLibrary) AppLibraryDialog(apps) { showLibrary = false }
    }
}

/** Increments each time the launcher returns to the foreground (apps/history may have changed). */
@Composable
private fun rememberResumeCount(): Int {
    val owner = LocalLifecycleOwner.current
    var count by remember { mutableIntStateOf(0) }
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) count++
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    return count
}

/** Installed apps, reloaded whenever the launcher comes back to the foreground. */
@Composable
private fun rememberLauncherApps(refresh: Int): List<LauncherApp> {
    val context = LocalContext.current
    val apps by produceState(emptyList<LauncherApp>(), refresh) {
        value = withContext(Dispatchers.IO) {
            InstalledApps.ordered(context, InstalledApps.load(context))
        }
    }
    return apps
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(horizontal = 24.dp))
}

@Composable
private fun ContinueWatchingRow(records: List<PlaybackRecord>) {
    val context = LocalContext.current
    Column {
        SectionTitle(stringResource(R.string.home_continue_watching))
        LazyRow(
            contentPadding = PaddingValues(horizontal = 24.dp, vertical = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            items(records, key = { "cw:${it.key}" }) { entry ->
                ContinueCard(entry) { VideoPlayerActivity.startFromHistory(context, entry) }
            }
        }
    }
}

private val cardScrim = Brush.verticalGradient(0.45f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.85f))

/** A resumable title: poster in a glass frame, with where you stopped and a progress bar. */
@Composable
private fun ContinueCard(entry: PlaybackRecord, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val adaptive = LocalAdaptiveBackdrop.current
    DisposableEffect(focused, entry.image) {
        if (focused) adaptive?.focusedUrl = entry.image
        onDispose { adaptive?.let { if (it.focusedUrl == entry.image) it.focusedUrl = null } }
    }
    val frame = RoundedCornerShape(22.dp)
    val poster = RoundedCornerShape(18.dp)
    val subtitle = if (entry.type == "series") {
        listOfNotNull(entry.seasonTitle, entry.episodeTitle).filter { it.isNotBlank() }.joinToString(" · ")
    } else if (entry.durationMs > 0L) {
        stringResource(R.string.home_minutes_left, (entry.remainingMs / 60_000L).toInt().coerceAtLeast(1))
    } else ""
    Box(
        modifier = Modifier.tvFocusItem("home-cw-${entry.key}").width(150.dp)
            .goldFocus(focused, frame, scaleOnFocus = true)
            .liqueedSurface(frame, Liqueed.Card)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(4.dp)
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(poster).background(Color.Black.copy(alpha = 0.25f))) {
            AsyncImage(model = entry.image, contentDescription = entry.title, contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize())
            Box(Modifier.matchParentSize().background(cardScrim))
            Icon(Icons.Default.PlayArrow, contentDescription = null, tint = Color.White,
                modifier = Modifier.align(Alignment.Center).size(36.dp)
                    .clip(CircleShape).background(Color.Black.copy(alpha = 0.40f)).padding(4.dp))
            Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(horizontal = 9.dp, vertical = 8.dp)) {
                Text(entry.title, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (subtitle.isNotBlank()) {
                    Text(subtitle, color = Color.White.copy(alpha = 0.72f), fontSize = 10.sp, maxLines = 1,
                        overflow = TextOverflow.Ellipsis)
                }
                Spacer(Modifier.height(6.dp))
                Box(Modifier.fillMaxWidth().height(3.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.28f))) {
                    Box(Modifier.fillMaxWidth(entry.progress.coerceIn(0.03f, 1f)).height(3.dp)
                        .background(MaterialTheme.colorScheme.primary))
                }
            }
        }
    }
}

@Composable
private fun VideoRow(
    title: String,
    rowKey: String,
    videos: List<YouTubeVideo>,
    leading: (@Composable () -> Unit)? = null,
    onOpen: ((YouTubeVideo) -> Unit)? = null
) {
    val context = LocalContext.current
    Column {
        SectionTitle(title)
        LazyRow(
            contentPadding = PaddingValues(horizontal = 24.dp, vertical = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            if (leading != null) item(key = "lead") { leading() }
            items(videos, key = { it.id }) { video ->
                VideoCard(video, "home-yt-$rowKey-${video.id}") {
                    if (onOpen != null) onOpen(video) else YouTubeFeed.open(context, video)
                }
            }
        }
    }
}

/** 16:9 video thumbnail in a glass frame, like the poster cards but landscape. */
@Composable
private fun VideoCard(video: YouTubeVideo, focusKey: String, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val adaptive = LocalAdaptiveBackdrop.current
    DisposableEffect(focused, video.thumbnail) {
        if (focused) adaptive?.focusedUrl = video.thumbnail
        onDispose { adaptive?.let { if (it.focusedUrl == video.thumbnail) it.focusedUrl = null } }
    }
    val frame = RoundedCornerShape(20.dp)
    val inner = RoundedCornerShape(16.dp)
    Box(
        modifier = Modifier.tvFocusItem(focusKey).width(240.dp)
            .goldFocus(focused, frame, scaleOnFocus = true)
            .liqueedSurface(frame, Liqueed.Card)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(4.dp)
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(inner).background(Color.Black.copy(alpha = 0.25f))) {
            AsyncImage(model = video.thumbnail, contentDescription = video.title,
                contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize())
            Box(Modifier.matchParentSize().background(cardScrim))
            Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp)) {
                Text(video.title, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                    maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 15.sp)
                if (video.channel.isNotBlank()) {
                    Text(video.channel, color = Color.White.copy(alpha = 0.72f), fontSize = 10.sp, maxLines = 1,
                        overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/** First tile of the YouTube row: jump straight into SmartTube. */
@Composable
private fun OpenSmartTubeTile(installed: Boolean) {
    val context = LocalContext.current
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val frame = RoundedCornerShape(20.dp)
    Column(
        modifier = Modifier.tvFocusItem("home-yt-open").width(240.dp).aspectRatio(16f / 9f)
            .goldFocus(focused, frame, scaleOnFocus = true)
            .liqueedSurface(frame, Liqueed.Card)
            .clickable(interactionSource = interaction, indication = null) { YouTubeFeed.openSmartTube(context) },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(Icons.Default.PlayArrow, contentDescription = null, tint = Color.White,
            modifier = Modifier.size(40.dp).clip(CircleShape).background(Color(0xFFFF3D3D)).padding(6.dp))
        Spacer(Modifier.height(8.dp))
        Text(stringResource(if (installed) R.string.home_open_smarttube else R.string.smarttube_missing),
            color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium)
    }
}

/** A text tile next to "Open SmartTube": explains or unlocks SmartTube's suggestions. */
@Composable
private fun SmartTubeHintTile(text: String, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val frame = RoundedCornerShape(20.dp)
    Box(
        modifier = Modifier.tvFocusItem("home-st-hint").width(240.dp).aspectRatio(16f / 9f)
            .goldFocus(focused, frame, scaleOnFocus = true)
            .liqueedSurface(frame, Liqueed.Card)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(16.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text, color = Color.White, fontSize = 13.sp, textAlign = TextAlign.Center)
    }
}

/**
 * Asks for the permission to read TV channels. When Android refuses without showing a dialog
 * (denied before), opens this app's settings page so it can be allowed there.
 */
@Composable
private fun rememberListingsPermissionRequest(onResult: (Boolean) -> Unit): () -> Unit {
    val context = LocalContext.current
    var askedAt by remember { mutableStateOf(0L) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        onResult(granted)
        if (!granted && SystemClock.elapsedRealtime() - askedAt < 400L) {
            Toast.makeText(context, R.string.home_smarttube_allow_manually, Toast.LENGTH_LONG).show()
            try {
                context.startActivity(Intent(SystemSettings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", context.packageName, null)))
            } catch (_: Exception) {
            }
        }
    }
    return {
        askedAt = SystemClock.elapsedRealtime()
        launcher.launch(SmartTubeChannels.PERMISSION)
    }
}

/** Shown while no Google account with YouTube access is connected. */
@Composable
private fun ConnectYouTubeRow() {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val frame = RoundedCornerShape(16.dp)
    Column {
        SectionTitle(stringResource(R.string.home_yt_suggested))
        Box(Modifier.padding(horizontal = 24.dp, vertical = 16.dp)) {
            Text(
                stringResource(R.string.home_yt_connect),
                color = Color.White, fontSize = 14.sp,
                modifier = Modifier.tvFocusItem("home-yt-connect").width(420.dp)
                    .goldFocus(focused, frame)
                    .liqueedSurface(frame, Liqueed.Card)
                    .clickable(interactionSource = interaction, indication = null) { HomeEvents.requestProfile() }
                    .padding(16.dp)
            )
        }
    }
}

@Composable
private fun NewReleasesRow(slides: List<HomeSlide>, navController: NavController) {
    val context = LocalContext.current
    Column {
        SectionTitle(stringResource(R.string.home_new_releases))
        LazyRow(
            contentPadding = PaddingValues(horizontal = 24.dp, vertical = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            items(slides, key = { it.key }) { slide ->
                CompactPosterCard(
                    title = slide.title, image = slide.poster, imdb = slide.imdb, year = slide.year,
                    typeLabel = stringResource(
                        if (slide is HomeSlide.SeriesSlide) R.string.card_series else R.string.card_movie),
                    onClick = {
                        when (slide) {
                            is HomeSlide.MovieSlide -> {
                                StorageUtils.saveMovieToFile(context, slide.movie)
                                navController.navigate("single_movie/${slide.movie.id}")
                            }
                            is HomeSlide.SeriesSlide -> {
                                StorageUtils.saveSeriesToFile(context, slide.series)
                                navController.navigate("single_series/${slide.series.id}")
                            }
                            is HomeSlide.VideoSlide -> YouTubeFeed.open(context, slide.video)
                        }
                    },
                    modifier = Modifier.width(150.dp),
                    focusKey = "home-${slide.key}"
                )
            }
        }
    }
}

@Composable
private fun AppTrayRow(apps: List<LauncherApp>, onAll: () -> Unit) {
    val context = LocalContext.current
    var focusedLabel by remember { mutableStateOf<String?>(null) }
    // Reorder mode: OK picks an app up, left/right moves it, OK puts it down.
    var editing by remember { mutableStateOf(false) }
    var grabbed by remember { mutableStateOf<String?>(null) }
    var order by remember(apps) { mutableStateOf(apps) }
    val panel = RoundedCornerShape(24.dp)

    fun move(pkg: String, delta: Int) {
        val list = order.toMutableList()
        val from = list.indexOfFirst { it.packageName == pkg }
        val to = (from + delta).coerceIn(0, list.lastIndex)
        if (from < 0 || from == to) return
        list.add(to, list.removeAt(from))
        order = list
        InstalledApps.saveOrder(context, list.map { it.packageName })
    }

    Column {
        // Like Matcher's dock: the focused app's name is shown large above the row.
        Text(focusedLabel ?: stringResource(R.string.home_apps), color = Color.White,
            fontSize = 28.sp, fontWeight = FontWeight.Light, maxLines = 1,
            overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 24.dp))
        if (editing) {
            Text(stringResource(R.string.tray_reorder_hint), color = Color(0xFFFFB46B), fontSize = 13.sp,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 2.dp))
            // Touch screens have no D-pad: the same moves as buttons.
            val picked = grabbed
            if (picked != null) {
                Row(Modifier.padding(horizontal = 24.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    listOf("◀" to -1, "▶" to 1).forEach { (label, delta) ->
                        Text(label, color = Color.White, fontSize = 18.sp, textAlign = TextAlign.Center,
                            modifier = Modifier.size(width = 56.dp, height = 40.dp).clip(RoundedCornerShape(10.dp))
                                .background(Color.White.copy(alpha = 0.16f))
                                .clickable { move(picked, delta) }.padding(top = 8.dp))
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp)
            .liqueedSurface(panel, Liqueed.Clear, shadow = false)) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                items(if (editing) order else order.take(24), key = { it.packageName }) { app ->
                    AppTile(app, "home-app-${app.packageName}",
                        grabbed = grabbed == app.packageName,
                        onMove = { delta -> move(app.packageName, delta) },
                        onFocus = { gained ->
                            if (gained) focusedLabel = app.label
                            else if (focusedLabel == app.label) focusedLabel = null
                        }) {
                        if (editing) grabbed = if (grabbed == app.packageName) null else app.packageName
                        else InstalledApps.launch(context, app)
                    }
                }
                item(key = "all-apps") { AllAppsTile(onAll) }
                item(key = "reorder-apps") {
                    ReorderTile(editing) {
                        editing = !editing
                        grabbed = null
                    }
                }
            }
        }
    }
}

/** Last tile of the tray: switches reorder mode on and off. */
@Composable
private fun ReorderTile(editing: Boolean, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier = Modifier.tvFocusItem("home-reorder-apps").size(width = 188.dp, height = 106.dp)
            .goldFocus(focused, shape, scaleOnFocus = true)
            .liqueedSurface(shape, if (editing) Liqueed.accent(MaterialTheme.colorScheme.primary, 0.50f)
                else Liqueed.Card, shadow = false)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(if (editing) "✓" else "⇄", color = Color.White, fontSize = 30.sp)
        Spacer(Modifier.height(6.dp))
        Text(stringResource(if (editing) R.string.tray_reorder_done else R.string.tray_reorder),
            color = Color.White, fontSize = 14.sp)
    }
}

@Composable
private fun AppTile(
    app: LauncherApp,
    focusKey: String,
    grabbed: Boolean = false,
    onMove: (Int) -> Unit = {},
    onFocus: (Boolean) -> Unit,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    LaunchedEffect(focused) { onFocus(focused) }
    val hasBanner = app.banner != null
    val artKey = "${app.packageName}:tile"
    val image by produceState<ImageBitmap?>(InstalledApps.artCache.get(artKey), artKey) {
        if (value == null) {
            value = withContext(Dispatchers.Default) {
                try {
                    val drawable = app.banner ?: app.icon
                    (if (hasBanner) drawable?.toBitmap(320, 180) else drawable?.toBitmap(160, 160))
                        ?.asImageBitmap()?.also { InstalledApps.artCache.put(artKey, it) }
                } catch (_: Throwable) { null }
            }
        }
    }
    val shape = RoundedCornerShape(16.dp)
    Box(
        modifier = Modifier.tvFocusItem(focusKey).size(width = 188.dp, height = 106.dp)
            .goldFocus(focused, shape, scaleOnFocus = true)
            .liqueedSurface(shape, Liqueed.Card, shadow = false, overContent = hasBanner)
            .then(if (grabbed) Modifier.border(3.dp, Color(0xFFFFB46B), shape) else Modifier)
            .onPreviewKeyEvent { event ->
                if (grabbed && event.type == KeyEventType.KeyDown) {
                    when (event.key) {
                        Key.DirectionLeft -> { onMove(-1); true }
                        Key.DirectionRight -> { onMove(1); true }
                        else -> false
                    }
                } else false
            }
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        val bitmap = image
        if (bitmap != null) {
            if (hasBanner) {
                Image(bitmap, contentDescription = app.label, contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize())
            } else {
                Image(bitmap, contentDescription = app.label, modifier = Modifier.size(54.dp)
                    .padding(bottom = 0.dp))
                Text(app.label, color = Color.White, fontSize = 12.sp, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
                    modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp))
            }
        }
    }
}

@Composable
private fun AllAppsTile(onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier = Modifier.tvFocusItem("home-all-apps").size(width = 188.dp, height = 106.dp)
            .goldFocus(focused, shape, scaleOnFocus = true)
            .liqueedSurface(shape, Liqueed.Card, shadow = false)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(Icons.Default.Apps, contentDescription = null, tint = Color.White, modifier = Modifier.size(34.dp))
        Spacer(Modifier.height(6.dp))
        Text(stringResource(R.string.home_all_apps), color = Color.White, fontSize = 14.sp)
    }
}

@Composable
private fun AppLibraryDialog(apps: List<LauncherApp>, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val firstTile = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        try { firstTile.requestFocus() } catch (_: IllegalStateException) { }
    }
    val shape = RoundedCornerShape(12.dp)
    val rim = Brush.linearGradient(listOf(Color.White.copy(alpha = 0.45f),
        Color.White.copy(alpha = 0.10f), Color.White.copy(alpha = 0.25f)))
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f))
            .padding(horizontal = if (DeviceUtils.isTv(context)) 56.dp else 12.dp,
                vertical = if (DeviceUtils.isTv(context)) 32.dp else 24.dp)) {
            Column(Modifier.fillMaxSize().clip(shape).background(Color(0xFF17110D).copy(alpha = 0.86f))
                .border(1.dp, rim, shape).padding(24.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.home_app_library), color = Color.White, fontSize = 28.sp,
                        fontWeight = FontWeight.Light, modifier = Modifier.weight(1f))
                    Text(stringResource(R.string.home_apps_count, apps.size),
                        color = Color.White.copy(alpha = 0.7f), fontSize = 16.sp)
                }
                Spacer(Modifier.height(14.dp))
                LazyVerticalGrid(
                    columns = GridCells.Fixed(if (DeviceUtils.isTv(context)) 6 else 3),
                    contentPadding = PaddingValues(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    itemsIndexed(apps, key = { _, app -> app.packageName }) { index, app ->
                        LibraryTile(app, if (index == 0) Modifier.focusRequester(firstTile) else Modifier) {
                            InstalledApps.launch(context, app)
                            onDismiss()
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LibraryTile(app: LauncherApp, modifier: Modifier, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val artKey = "${app.packageName}:icon"
    val icon by produceState<ImageBitmap?>(InstalledApps.artCache.get(artKey), artKey) {
        if (value == null) {
            value = withContext(Dispatchers.Default) {
                try {
                    (app.icon ?: app.banner)?.toBitmap(128, 128)?.asImageBitmap()
                        ?.also { InstalledApps.artCache.put(artKey, it) }
                } catch (_: Throwable) { null }
            }
        }
    }
    val shape = RoundedCornerShape(8.dp)
    Column(
        modifier = modifier.fillMaxWidth().aspectRatio(1.15f)
            .goldFocus(focused, shape, scaleOnFocus = true)
            .clip(shape)
            .background(Color.White.copy(alpha = 0.10f))
            .border(1.dp, Color.White.copy(alpha = 0.24f), shape)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        icon?.let { Image(it, contentDescription = app.label, modifier = Modifier.size(56.dp)) }
        Spacer(Modifier.height(8.dp))
        Text(app.label, color = Color.White, fontSize = 13.sp, maxLines = 2,
            overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, lineHeight = 16.sp)
    }
}


@Composable
private fun AudioArtworkPlayButton(
    isPlaying: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    IconButton(
        onClick = onToggle,
        modifier = modifier.size(42.dp).clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.48f))
            .tvFocusItem("home-audio-play-pause"),
    ) {
        Icon(
            imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
            contentDescription = stringResource(if (isPlaying) R.string.audio_pause else R.string.audio_play),
            tint = Color.White,
            modifier = Modifier.size(24.dp),
        )
    }
}

@Composable
private fun AudioArtworkGlowPanel(
    artworkUri: String,
    isPlaying: Boolean,
    onToggle: () -> Unit,
    onOpen: () -> Unit,
    buttonInsideArtwork: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val transition = rememberInfiniteTransition(label = "audio-art-glow")
    val pulse by transition.animateFloat(
        initialValue = 0.18f,
        targetValue = 0.62f,
        animationSpec = infiniteRepeatable(animation = tween(2600), repeatMode = RepeatMode.Reverse),
        label = "audio-art-glow-pulse",
    )
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(if (buttonInsideArtwork) 0.dp else 8.dp),
    ) {
        Box(
            modifier = Modifier.fillMaxWidth().aspectRatio(1f)
                .clip(RoundedCornerShape(30.dp))
                .tvFocusItem("home-audio-artwork")
                .clickable(onClick = onOpen),
        ) {
            AsyncImage(model = artworkUri, contentDescription = null,
                modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            Box(Modifier.fillMaxSize().background(
                Brush.horizontalGradient(listOf(Color.Black.copy(alpha = 0.72f), Color.Transparent, Color.Black.copy(alpha = 0.72f)))
            ))
            Box(Modifier.fillMaxSize().background(
                Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.62f), Color.Transparent, Color.Black.copy(alpha = 0.62f)))
            ))
            Canvas(Modifier.fillMaxSize()) {
                val radius = size.minDimension * 0.34f
                val glow = 0.12f + pulse * 0.24f
                drawCircle(Color.White.copy(alpha = glow), radius, Offset(0f, 0f))
                drawCircle(Color.White.copy(alpha = glow), radius, Offset(size.width, 0f))
                drawCircle(Color.White.copy(alpha = glow), radius, Offset(0f, size.height))
                drawCircle(Color.White.copy(alpha = glow), radius, Offset(size.width, size.height))
            }
            if (buttonInsideArtwork) {
                AudioArtworkPlayButton(isPlaying, onToggle, Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp))
            }
        }
        if (!buttonInsideArtwork) AudioArtworkPlayButton(isPlaying, onToggle)
    }
}
