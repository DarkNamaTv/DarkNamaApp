package com.dark.darknama.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Podcasts
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.foundation.clickable
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import com.dark.darknama.R
import com.dark.darknama.feature.podcasts.data.FeedKey
import com.dark.darknama.feature.podcasts.data.PodcastEntity
import com.dark.darknama.feature.podcasts.data.PodcastSearchResult
import com.dark.darknama.feature.podcasts.data.PodcastEpisodeEntity
import com.dark.darknama.navigation.AppScreens
import androidx.navigation.NavHostController
import com.dark.darknama.audio.AudioPlayerViewModel
import com.dark.darknama.navigation.tvFocusItem
import com.dark.darknama.ui.podcasts.PodcastViewModel
import com.dark.darknama.ui.theme.Liqueed
import com.dark.darknama.ui.theme.liqueedSurface
import com.dark.darknama.ui.theme.Button as LiqueedButton

@Composable
fun PodcastsScreen(
    navController: NavHostController,
    viewModel: PodcastViewModel = viewModel(),
    audioPlayer: AudioPlayerViewModel = viewModel(),
) {
    val state by viewModel.state.collectAsState()
    val subscribedUrls = state.subscriptions.map { FeedKey.normalizeUrl(it.feedUrl) }.toSet()
    val selectedShow = state.selectedShow

    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(Icons.Default.Podcasts, contentDescription = null, tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(30.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.podcasts_title), style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.SemiBold)
                Text(stringResource(R.string.podcasts_subtitle), style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            LiqueedButton(onClick = { navController.navigate(AppScreens.AudioPlayer.route) }) {
                Icon(Icons.Default.PlayArrow, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.audio_player_title))
            }
        }

        if (selectedShow == null) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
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
                if (state.isSearching) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                } else {
                    Icon(Icons.Default.Search, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.podcasts_search))
                }
            }
        }

        state.error?.let {
            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
        state.message?.let {
            Text(it, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall)
        }

        if (state.selectedShow != null) {
            PodcastEpisodesPanel(
                show = state.selectedShow,
                episodes = state.episodes,
                onBack = viewModel::closeShow,
                onPlay = { episode ->
                    audioPlayer.playPodcastEpisode(episode, selectedShow, state.episodes)
                    navController.navigate(AppScreens.AudioPlayer.route)
                },
            )
        } else LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                SectionHeading(
                    title = stringResource(R.string.podcasts_library),
                    count = state.subscriptions.size,
                )
            }
            if (state.subscriptions.isEmpty()) {
                item {
                    EmptyPodcastState(
                        title = stringResource(R.string.podcasts_library_empty_title),
                        subtitle = stringResource(R.string.podcasts_library_empty_hint),
                    )
                }
            } else {
                items(state.subscriptions, key = { "subscription-${it.feedKey}" }) { show ->
                    SubscriptionCard(
                        show,
                        loading = state.busyFeedUrl == show.feedUrl,
                        onOpen = { viewModel.openShow(show) },
                        onRefresh = { viewModel.refresh(show) },
                        onRemove = { viewModel.unsubscribe(show.feedKey) },
                    )
                }
            }

            if (state.results.isNotEmpty()) {
                item {
                    SectionHeading(
                        title = stringResource(R.string.podcasts_results),
                        count = state.results.size,
                    )
                }
                items(state.results, key = { "search-${it.collectionId}" }) { result ->
                    val feedUrl = result.feedUrl
                    val isSubscribed = feedUrl != null && FeedKey.normalizeUrl(feedUrl) in subscribedUrls
                    SearchResultCard(
                        result = result,
                        subscribed = isSubscribed,
                        loading = feedUrl != null && state.busyFeedUrl == feedUrl,
                        onSubscribe = { viewModel.subscribe(result) },
                    )
                }
            }
        }
    }
}

@Composable
private fun ColumnScope.PodcastEpisodesPanel(
    show: PodcastEntity,
    episodes: List<PodcastEpisodeEntity>,
    onBack: () -> Unit,
    onPlay: (PodcastEpisodeEntity) -> Unit,
) {
    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            LiqueedButton(onClick = onBack) {
                Icon(Icons.Default.ArrowBack, contentDescription = null)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(show.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(stringResource(R.string.podcasts_episode_count, episodes.size),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            LiqueedButton(onClick = { episodes.firstOrNull()?.let(onPlay) }, enabled = episodes.isNotEmpty()) {
                Icon(Icons.Default.PlayArrow, contentDescription = null)
                Spacer(Modifier.width(4.dp))
                Text(stringResource(R.string.audio_play_all))
            }
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(episodes, key = { it.episodeKey }) { episode ->
                Row(
                    modifier = Modifier.fillMaxWidth()
                        .liqueedSurface(RoundedCornerShape(18.dp), Liqueed.Control)
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(episode.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium,
                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(
                            listOfNotNull(
                                episode.publishedMs?.let { java.text.DateFormat.getDateInstance().format(java.util.Date(it)) },
                                episode.durationSec?.let { formatAudioDuration(it * 1000L) },
                            ).joinToString(" • "),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    LiqueedButton(onClick = { onPlay(episode) }) {
                        Icon(Icons.Default.PlayArrow, contentDescription = stringResource(R.string.audio_play))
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
            else Text(stringResource(if (subscribed) R.string.podcasts_added else R.string.podcasts_add))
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
                else Text(stringResource(R.string.podcasts_refresh))
            }
            LiqueedButton(onClick = onRemove, enabled = !loading) {
                Text(stringResource(R.string.podcasts_remove))
            }
        }
    }
}
