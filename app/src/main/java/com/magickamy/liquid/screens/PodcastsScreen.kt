package com.magickamy.liquid.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.magickamy.liquid.feature.podcasts.data.AudioTrackEntity

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Podcasts
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Sort
import androidx.compose.foundation.clickable
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.IconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.runtime.collectAsState
import coil.compose.AsyncImage
import com.magickamy.liquid.R
import com.magickamy.liquid.feature.podcasts.data.PodcastEntity
import com.magickamy.liquid.feature.podcasts.data.PodcastSearchResult
import com.magickamy.liquid.feature.podcasts.data.PodcastEpisodeEntity
import com.magickamy.liquid.navigation.AppScreens
import androidx.navigation.NavHostController
import com.magickamy.liquid.audio.AudioPlayerViewModel
import com.magickamy.liquid.navigation.tvFocusItem
import com.magickamy.liquid.ui.podcasts.PodcastViewModel
import com.magickamy.liquid.ui.theme.Liqueed
import com.magickamy.liquid.ui.theme.liqueedSurface
import com.magickamy.liquid.ui.theme.Button as LiqueedButton

private enum class AudioSection { MUSIC, PODCAST }

@Composable
fun PodcastsScreen(
    navController: NavHostController,
    viewModel: PodcastViewModel = viewModel(),
    audioPlayer: AudioPlayerViewModel = viewModel(),
) {
    val context = LocalContext.current
    val state by viewModel.state.collectAsState()
    val audioState by audioPlayer.state.collectAsState()
    val selectedShow = state.selectedShow
    var section by remember { mutableStateOf(AudioSection.PODCAST) }
    var currentFolderPath by remember { mutableStateOf("") }

    val permission = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO
        else Manifest.permission.READ_EXTERNAL_STORAGE
    LaunchedEffect(Unit) {
        if (ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED) {
            audioPlayer.scanDeviceMusic()
        }
        if (state.results.isEmpty()) viewModel.loadRecommendations()
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(Icons.Default.Podcasts, contentDescription = null, tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(30.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.audio_title), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
                Text(stringResource(R.string.audio_subtitle), style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (selectedShow == null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                LiqueedButton(
                    onClick = { section = AudioSection.MUSIC },
                    modifier = Modifier.weight(1f),
                ) { Text(stringResource(R.string.audio_music), color = Color.White) }
                LiqueedButton(
                    onClick = { section = AudioSection.PODCAST },
                    modifier = Modifier.weight(1f),
                ) { Text(stringResource(R.string.audio_podcast), color = Color.White) }
            }
        }

        if (selectedShow != null) {
            PodcastEpisodesPanel(
                show = selectedShow,
                episodes = state.episodes,
                episodeStates = state.episodeStates,
                isSubscribed = state.subscriptions.any { it.feedKey == selectedShow.feedKey },
                loading = state.busyFeedUrl == selectedShow.feedUrl,
                onBack = viewModel::closeShow,
                onPlay = { episode, ordered -> viewModel.recordInteraction(selectedShow, "PLAY"); audioPlayer.playPodcastEpisode(episode, selectedShow, ordered) },
                onFollow = { viewModel.follow(selectedShow) },
                onRemove = { viewModel.unsubscribe(selectedShow.feedKey) },
                onRefresh = { viewModel.refresh(selectedShow) },
            )
        } else if (section == AudioSection.MUSIC) {
            val music = audioState.library.filter { it.sourceType == "MUSIC" }
            val folderPaths = music.map { (audioState.folderByMediaId[it.mediaId] ?: "Music").trim('/') }
                .distinct()
            val prefix = if (currentFolderPath.isBlank()) "" else "$currentFolderPath/"
            val childFolders = folderPaths.mapNotNull { path ->
                if (!path.startsWith(prefix) || path == currentFolderPath) null
                else path.removePrefix(prefix).substringBefore('/').takeIf(String::isNotBlank)
            }.distinct().sortedWith(String.CASE_INSENSITIVE_ORDER)
            val folderTracks = music.filter {
                (audioState.folderByMediaId[it.mediaId] ?: "Music").trim('/') == currentFolderPath
            }.sortedBy { it.title.lowercase() }
            Column(Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth().liqueedSurface(RoundedCornerShape(16.dp), Liqueed.Control)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (currentFolderPath.isNotBlank()) {
                        LiqueedButton(onClick = {
                            currentFolderPath = currentFolderPath.substringBeforeLast('/', "")
                        }) {
                            Icon(Icons.Default.ArrowBack, contentDescription = "Back", tint = Color.White)
                        }
                    }
                    Text(
                        text = if (currentFolderPath.isBlank()) "Music" else currentFolderPath,
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.height(8.dp))
                LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (folderPaths.isEmpty()) {
                        item {
                            EmptyPodcastState(
                                title = stringResource(R.string.audio_no_music),
                                subtitle = stringResource(R.string.audio_folder_access_hint),
                            )
                        }
                    }
                    items(childFolders, key = { "music-folder-$prefix${it}" }) { folderName ->
                        Row(
                            modifier = Modifier.fillMaxWidth()
                                .liqueedSurface(RoundedCornerShape(16.dp), Liqueed.Control)
                                .clickable {
                                    currentFolderPath = if (currentFolderPath.isBlank()) folderName
                                        else "$currentFolderPath/$folderName"
                                }.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(Icons.Default.ChevronRight, contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary)
                            Text(folderName, modifier = Modifier.weight(1f),
                                style = MaterialTheme.typography.titleSmall, maxLines = 1,
                                overflow = TextOverflow.Ellipsis)
                        }
                    }
                    items(folderTracks, key = { "track-${it.mediaId}" }) { track ->
                        MusicFolderTrackRow(track) {
                            audioPlayer.playLibraryFolderTrack(track, folderTracks)
                        }
                    }
                    audioState.error?.let { message -> item { Text(message, color = MaterialTheme.colorScheme.error) } }
                }
            }
        } else {
            if (selectedShow == null) Row(verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = state.query,
                    onValueChange = viewModel::setQuery,
                    modifier = Modifier.weight(1f).tvFocusItem("podcast-search", initial = true),
                    singleLine = true,
                    label = { Text(stringResource(R.string.podcasts_search_label)) },
                    placeholder = { Text(stringResource(R.string.podcasts_search_hint)) },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { viewModel.search() }),
                )
                LiqueedButton(
                    onClick = viewModel::search,
                    enabled = state.query.isNotBlank() && !state.isSearching,
                    modifier = Modifier.tvFocusItem("podcast-search-action"),
                ) {
                    if (state.isSearching) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    else {
                        Icon(Icons.Default.Search, contentDescription = null, tint = Color.White)
                        Text(stringResource(R.string.podcasts_search), color = Color.White)
                    }
                }
            }
            state.error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            state.message?.let { Text(it, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall) }
            LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item { SectionHeading("Your Library", state.subscriptions.size) }
                if (state.subscriptions.isEmpty()) {
                    item {
                        EmptyPodcastState(
                            title = stringResource(R.string.podcasts_library_empty_title),
                            subtitle = stringResource(R.string.podcasts_library_empty_hint),
                        )
                    }
                } else {
                    item {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(state.subscriptions, key = { "subscription-${it.feedKey}" }) { show ->
                                PodcastLibrarySquareCard(
                                    show = show,
                                    onOpen = { viewModel.openShow(show) },
                                )
                            }
                        }
                    }
                }
                if (state.history.isNotEmpty()) {
                    item { SectionHeading("History", state.history.size) }
                    item {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(state.history, key = { "history-${it.episode.episodeKey}" }) { item ->
                                PodcastHistoryCard(item) {
                                    audioPlayer.playPodcastEpisode(
                                        item.episode,
                                        item.show,
                                        listOf(item.episode),
                                        if (item.state.completed) 0L else item.state.positionMs,
                                    )
                                }
                            }
                        }
                    }
                }
                item { SectionHeading(stringResource(R.string.podcasts_recommended), state.results.size) }
                if (state.results.isEmpty()) {
                    item {
                        EmptyPodcastState(
                            title = stringResource(R.string.podcasts_discover),
                            subtitle = stringResource(R.string.podcasts_discover_hint),
                        )
                    }
                } else {
                    item {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(state.results, key = { "search-${it.collectionId}" }) { result ->
                                val feedUrl = result.feedUrl
                                PodcastSearchSquareCard(
                                    result = result,
                                    loading = feedUrl != null && state.busyFeedUrl == feedUrl,
                                    onOpen = { viewModel.openSearchResult(result) },
                                    onDismiss = { viewModel.dismissRecommendation(result) },
                                )
                            }
                        }
                    }
                }
                item { SectionHeading("Audiobooks", state.audiobooks.size) }
                if (state.audiobooks.isNotEmpty()) {
                    item {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(state.audiobooks, key = { "audiobook-${it.id}" }) { book ->
                                AudiobookRecommendationCard(
                                    book = book,
                                    loading = state.busyFeedUrl == book.rssUrl,
                                    onOpen = { viewModel.openAudiobook(book) },
                                    onDismiss = { viewModel.dismissAudiobook(book) },
                                )
                            }
                        }
                    }
                }
                item { SectionHeading(stringResource(R.string.podcasts_categories), 8) }
                item {
                    val categories = listOf(
                        stringResource(R.string.podcast_category_technology) to "Technology",
                        stringResource(R.string.podcast_category_comedy) to "Comedy",
                        stringResource(R.string.podcast_category_news) to "News",
                        stringResource(R.string.podcast_category_education) to "Education",
                        stringResource(R.string.podcast_category_society) to "Society & Culture",
                        stringResource(R.string.podcast_category_true_crime) to "True Crime",
                        stringResource(R.string.podcast_category_health) to "Health",
                        stringResource(R.string.podcast_category_business) to "Business",
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(categories) { (label, query) ->
                            PodcastCategorySquareCard(label) {
                                viewModel.recordTopicInterest(query)
                                viewModel.setQuery(query)
                                viewModel.search()
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AudiobookRecommendationCard(
    book: com.magickamy.liquid.feature.podcasts.data.AudiobookSearchResult,
    loading: Boolean,
    onOpen: () -> Unit,
    onDismiss: () -> Unit,
) {
    Column(
        modifier = Modifier.width(156.dp).aspectRatio(1f)
            .liqueedSurface(RoundedCornerShape(20.dp), Liqueed.Control)
            .clickable(enabled = !loading, onClick = onOpen).padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
            AsyncImage(
                model = book.artworkUrl,
                contentDescription = book.title,
                modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(13.dp)),
                contentScale = ContentScale.Crop,
            )
            IconButton(onClick = onDismiss, modifier = Modifier.align(Alignment.TopEnd).size(34.dp)) {
                Icon(Icons.Default.Close, contentDescription = "Not interested",
                    tint = Color.White, modifier = Modifier.size(18.dp))
            }
            if (loading) {
                CircularProgressIndicator(
                    modifier = Modifier.align(Alignment.Center).size(24.dp),
                    strokeWidth = 2.dp,
                )
            }
        }
        Text(book.title, style = MaterialTheme.typography.labelLarge, maxLines = 1,
            overflow = TextOverflow.Ellipsis)
        Text(book.author ?: "LibriVox", style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
            overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun PodcastHistoryCard(item: com.magickamy.liquid.feature.podcasts.data.PodcastHistoryItem, onClick: () -> Unit) {
    Column(
        modifier = Modifier.width(156.dp).aspectRatio(1f)
            .liqueedSurface(RoundedCornerShape(20.dp), Liqueed.Control)
            .clickable(onClick = onClick).padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        AsyncImage(model = item.episode.imageUrl ?: item.show.imageUrl, contentDescription = null,
            modifier = Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(13.dp)), contentScale = ContentScale.Crop)
        Text(item.episode.title, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(item.show.title, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        val total = item.episode.durationSec?.times(1000L) ?: 0L
        if (total > 0L) {
            androidx.compose.material3.LinearProgressIndicator(
                progress = (item.state.positionMs.toFloat() / total).coerceIn(0f, 1f),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun PodcastLibrarySquareCard(
    show: PodcastEntity,
    onOpen: () -> Unit,
) {
    Column(
        modifier = Modifier.width(156.dp).aspectRatio(1f)
            .liqueedSurface(RoundedCornerShape(20.dp), Liqueed.Control)
            .clickable(onClick = onOpen).padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        AsyncImage(model = show.imageUrl, contentDescription = null,
            modifier = Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(13.dp)),
            contentScale = ContentScale.Crop)
        Text(show.title, style = MaterialTheme.typography.labelLarge, maxLines = 1,
            overflow = TextOverflow.Ellipsis)
        Text(stringResource(R.string.podcasts_episode_count, show.episodeCount),
            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun PodcastSearchSquareCard(
    result: PodcastSearchResult,
    loading: Boolean,
    onOpen: () -> Unit,
    onDismiss: () -> Unit,
) {
    Column(
        modifier = Modifier.width(156.dp).aspectRatio(1f)
            .liqueedSurface(RoundedCornerShape(20.dp), Liqueed.Control)
            .clickable(enabled = result.feedUrl != null && !loading, onClick = onOpen)
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        AsyncImage(model = result.artworkUrl, contentDescription = null,
            modifier = Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(13.dp)),
            contentScale = ContentScale.Crop)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(result.title, modifier = Modifier.weight(1f), style = MaterialTheme.typography.labelLarge,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            IconButton(onClick = onDismiss, modifier = Modifier.size(26.dp)) {
                Icon(Icons.Default.Close, contentDescription = "Not interested",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(15.dp))
            }
        }
        Text(result.author.orEmpty(), style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (loading) CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
    }
}

@Composable
private fun PodcastCategorySquareCard(label: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier.width(132.dp).aspectRatio(1f)
            .liqueedSurface(RoundedCornerShape(20.dp), Liqueed.Control)
            .clickable(onClick = onClick).padding(12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}

@Composable
private fun MusicFolderTrackRow(track: AudioTrackEntity, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().liqueedSurface(RoundedCornerShape(18.dp), Liqueed.Control)
            .clickable(onClick = onClick).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        AsyncImage(model = track.artworkUri, contentDescription = null,
            modifier = Modifier.size(54.dp).clip(RoundedCornerShape(12.dp)), contentScale = ContentScale.Crop)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(track.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(track.artist.orEmpty(), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Icon(Icons.Default.PlayArrow, contentDescription = stringResource(R.string.audio_play),
            tint = MaterialTheme.colorScheme.primary)
    }
}

@Composable
private fun ColumnScope.PodcastEpisodesPanel(
    show: PodcastEntity,
    episodes: List<PodcastEpisodeEntity>,
    episodeStates: Map<String, com.magickamy.liquid.feature.podcasts.data.PodcastEpisodeStateEntity>,
    isSubscribed: Boolean,
    loading: Boolean,
    onBack: () -> Unit,
    onPlay: (PodcastEpisodeEntity, List<PodcastEpisodeEntity>) -> Unit,
    onFollow: () -> Unit,
    onRemove: () -> Unit,
    onRefresh: () -> Unit,
) {
    var reverseOrder by remember(show.feedKey) { mutableStateOf(false) }
    var showOptions by remember { mutableStateOf(false) }
    val orderedEpisodes = if (reverseOrder) episodes.reversed() else episodes
    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            LiqueedButton(onClick = onBack) {
                Icon(Icons.Default.ArrowBack, contentDescription = "Back", tint = Color.White)
            }
            Spacer(Modifier.width(8.dp))
            Text(show.title, modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Row(
            modifier = Modifier.fillMaxWidth().liqueedSurface(RoundedCornerShape(22.dp), Liqueed.Frosted)
                .padding(12.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AsyncImage(model = show.imageUrl, contentDescription = null,
                modifier = Modifier.size(82.dp).clip(RoundedCornerShape(18.dp)),
                contentScale = ContentScale.Crop)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(show.author ?: show.title, style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(show.description.ifBlank { "No description available." },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 5, overflow = TextOverflow.Ellipsis)
            }
            Box {
                IconButton(onClick = { showOptions = true }, enabled = !loading) {
                    Icon(Icons.Default.MoreVert, contentDescription = "More options")
                }
                DropdownMenu(expanded = showOptions, onDismissRequest = { showOptions = false }) {
                    DropdownMenuItem(
                        text = { Text(if (isSubscribed) "Unfollow / Remove" else "Follow") },
                        onClick = {
                            showOptions = false
                            if (isSubscribed) onRemove() else onFollow()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Refresh channel") },
                        onClick = { showOptions = false; onRefresh() },
                    )
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column {
                Text(stringResource(R.string.podcasts_episode_count, episodes.size),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(if (reverseOrder) "Oldest first" else "Newest first",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { reverseOrder = !reverseOrder }) {
                    Icon(Icons.Default.Sort, contentDescription = "Reverse episode order")
                }
                LiqueedButton(
                    onClick = { orderedEpisodes.firstOrNull()?.let { onPlay(it, orderedEpisodes) } },
                    enabled = orderedEpisodes.isNotEmpty(),
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null, tint = Color.White)
                    Spacer(Modifier.width(4.dp))
                    Text(stringResource(R.string.audio_play_all), color = Color.White)
                }
            }
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(orderedEpisodes, key = { it.episodeKey }) { episode ->
                Row(
                    modifier = Modifier.fillMaxWidth()
                        .liqueedSurface(RoundedCornerShape(18.dp), Liqueed.Control)
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(episode.title, style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(
                            listOfNotNull(
                                episode.publishedMs?.let { java.text.DateFormat.getDateInstance().format(java.util.Date(it)) },
                                episode.durationSec?.let { formatAudioDuration(it * 1000L) },
                            ).joinToString(" • "),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    LiqueedButton(onClick = { onPlay(episode, orderedEpisodes) }) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            if (episodeStates[episode.episodeKey]?.let { it.positionMs > 0L || it.completed } != true) {
                                Box(Modifier.size(7.dp).clip(RoundedCornerShape(50)).background(Color(0xFFFF9800)))
                            }
                            Icon(Icons.Default.PlayArrow, contentDescription = stringResource(R.string.audio_play))
                        }
                    }
                }
            }
        }
    }
}

private fun formatAudioDuration(durationMs: Long): String {
    val total = (durationMs / 1000L).coerceAtLeast(0L)
    return "%d:%02d".format(total / 60L, total % 60L)
}

@Composable
private fun SectionHeading(title: String, count: Int) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        Text(count.toString(), style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun EmptyPodcastState(title: String, subtitle: String) {
    Column(
        modifier = Modifier.fillMaxWidth()
            .liqueedSurface(RoundedCornerShape(24.dp), Liqueed.Control)
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(Icons.Default.Podcasts, contentDescription = null,
            modifier = Modifier.size(34.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium)
        Text(subtitle, style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun SearchResultCard(
    result: PodcastSearchResult,
    subscribed: Boolean,
    loading: Boolean,
    onSubscribe: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth()
            .liqueedSurface(RoundedCornerShape(22.dp), Liqueed.Control)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        AsyncImage(
            model = result.artworkUrl,
            contentDescription = null,
            modifier = Modifier.size(76.dp).clip(RoundedCornerShape(16.dp)),
            contentScale = ContentScale.Crop,
        )
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(result.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            result.author?.let {
                Text(it, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
                    overflow = TextOverflow.Ellipsis)
            }
            result.episodeCount?.let {
                Text(stringResource(R.string.podcasts_episode_count, it),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        LiqueedButton(
            onClick = onSubscribe,
            enabled = !subscribed && !loading && result.feedUrl != null,
        ) {
            if (loading) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            else Text(stringResource(if (subscribed) R.string.podcasts_added else R.string.podcasts_add), color = Color.White)
        }
    }
}

@Composable
private fun SubscriptionCard(
    show: PodcastEntity,
    loading: Boolean,
    onOpen: () -> Unit,
    onRefresh: () -> Unit,
    onRemove: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth()
            .liqueedSurface(RoundedCornerShape(22.dp), Liqueed.Control)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        AsyncImage(
            model = show.imageUrl,
            contentDescription = null,
            modifier = Modifier.size(68.dp).clip(RoundedCornerShape(15.dp)),
            contentScale = ContentScale.Crop,
        )
        Column(modifier = Modifier.weight(1f).clickable(onClick = onOpen),
            verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(show.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            show.author?.let {
                Text(it, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
                    overflow = TextOverflow.Ellipsis)
            }
            Text(stringResource(R.string.podcasts_episode_count, show.episodeCount),
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            LiqueedButton(onClick = onRefresh, enabled = !loading) {
                if (loading) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                else Text(stringResource(R.string.podcasts_refresh), color = Color.White)
            }
            LiqueedButton(onClick = onRemove, enabled = !loading) {
                Text(stringResource(R.string.podcasts_remove), color = Color.White)
            }
        }
    }
}
