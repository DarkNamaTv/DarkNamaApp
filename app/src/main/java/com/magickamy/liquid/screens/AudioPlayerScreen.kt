package com.magickamy.liquid.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.common.Player
import coil.compose.AsyncImage
import com.magickamy.liquid.R
import com.magickamy.liquid.audio.AudioPlayerUiState
import com.magickamy.liquid.audio.AudioPlayerViewModel
import com.magickamy.liquid.audio.AudioQueueEntry
import com.magickamy.liquid.feature.podcasts.data.AudioTrackEntity
import com.magickamy.liquid.ui.theme.Liqueed
import com.magickamy.liquid.ui.theme.liqueedSurface
import com.magickamy.liquid.ui.theme.Button as LiqueedButton

@Composable
fun AudioPlayerScreen(
    onBack: () -> Unit,
    viewModel: AudioPlayerViewModel = viewModel(),
) {
    val state by viewModel.state.collectAsState()
    val context = LocalContext.current
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED
        ) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val landscapeLayout = maxWidth > maxHeight
        if (state.currentMediaId == null) {
            Box(
                Modifier.fillMaxSize().padding(16.dp),
                contentAlignment = Alignment.Center,
            ) {
                EmptyPlayerCard(state.connected, state.error, onBack)
            }
        } else if (landscapeLayout) {
            Row(
                modifier = Modifier.fillMaxSize().padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    PlayerInfoPanel(
                        state = state,
                        modifier = Modifier.fillMaxWidth().widthIn(max = 960.dp).aspectRatio(16f / 9f),
                        onAddToQueue = viewModel::addCurrentToQueue,
                        onToggle = viewModel::togglePlayPause,
                        onPrevious = viewModel::skipPrevious,
                        onNext = viewModel::skipNext,
                        onSeek = viewModel::seekTo,
                        onShuffle = viewModel::toggleShuffle,
                        onRepeat = viewModel::cycleRepeat,
                    )
                    val upNext = state.queue.filterNot { it.track.mediaId == state.currentMediaId }
                    if (upNext.isNotEmpty()) {
                        LazyRow(
                            modifier = Modifier.fillMaxWidth().weight(1f),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            contentPadding = PaddingValues(vertical = 2.dp),
                        ) {
                            items(upNext, key = { it.queueId }) { entry ->
                                BoxWithConstraints {
                                    QueueCard(
                                        entry = entry,
                                        modifier = Modifier.size(minOf(104.dp, maxHeight)),
                                        onClick = { viewModel.playQueuedTrack(entry.track.mediaId) },
                                        onRemove = { viewModel.removeQueueItem(entry.queueId) },
                                    )
                                }
                            }
                        }
                    }
                }
                PlayerArtwork(
                    state = state,
                    modifier = Modifier.fillMaxHeight().aspectRatio(1f),
                )
            }
        } else {
            Column(
                modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                PlayerArtwork(
                    state = state,
                    modifier = Modifier.widthIn(max = 420.dp).fillMaxWidth().weight(1f),
                )
                PlayerInfoPanel(
                    state = state,
                    onAddToQueue = viewModel::addCurrentToQueue,
                    onToggle = viewModel::togglePlayPause,
                    onPrevious = viewModel::skipPrevious,
                    onNext = viewModel::skipNext,
                    onSeek = viewModel::seekTo,
                    onShuffle = viewModel::toggleShuffle,
                    onRepeat = viewModel::cycleRepeat,
                )
            }
        }
    }
}

@Composable
private fun PlayerArtwork(
    state: AudioPlayerUiState,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier.clip(RoundedCornerShape(34.dp)),
        contentAlignment = Alignment.Center,
    ) {
        if (state.artworkUri.isNullOrBlank()) {
            Box(
                Modifier.fillMaxSize().background(
                    Brush.linearGradient(listOf(Color(0xFF30343B), Color(0xFF101216), Color(0xFF4A3025)))
                ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Default.MusicNote, contentDescription = null,
                    modifier = Modifier.size(84.dp), tint = Color.White.copy(alpha = 0.65f))
            }
        } else {
            AsyncImage(model = state.artworkUri, contentDescription = null,
                modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
    }
}

@Composable
private fun PlayerInfoPanel(
    state: AudioPlayerUiState,
    modifier: Modifier = Modifier,
    onAddToQueue: () -> Unit,
    onToggle: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onSeek: (Long) -> Unit,
    onShuffle: () -> Unit,
    onRepeat: () -> Unit,
) {
    val accent = MaterialTheme.colorScheme.primary
    Column(
        modifier = modifier.widthIn(max = 960.dp).fillMaxWidth()
            .liqueedSurface(RoundedCornerShape(34.dp), Liqueed.Frosted)
            .padding(horizontal = 18.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Spacer(Modifier.size(42.dp))
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(state.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val subtitle = listOf(state.artist, state.album).filter(String::isNotBlank).distinct().joinToString(" · ")
                Text(subtitle, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            IconButton(onClick = onAddToQueue, modifier = Modifier.size(42.dp)) {
                Icon(Icons.Default.Add, contentDescription = "Add to queue")
            }
        }
        Slider(
            value = if (state.durationMs > 0L)
                (state.positionMs.toFloat() / state.durationMs.toFloat()).coerceIn(0f, 1f) else 0f,
            onValueChange = { fraction ->
                if (state.durationMs > 0L) onSeek((state.durationMs * fraction).toLong())
            },
            colors = SliderDefaults.colors(
                thumbColor = accent, activeTrackColor = accent,
                inactiveTrackColor = Color.White.copy(alpha = 0.16f),
                activeTickColor = Color.Transparent, inactiveTickColor = Color.Transparent,
            ),
        )
        Row(Modifier.fillMaxWidth().padding(horizontal = 2.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(formatTime(state.positionMs), style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(formatTime(state.durationMs), style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically) {
            PlayerIconButton(onClick = onShuffle, selected = state.shuffle, description = "Shuffle") { tint ->
                Icon(Icons.Default.Shuffle, contentDescription = null, tint = tint)
            }
            PlayerIconButton(onClick = onPrevious, description = "Previous") { tint ->
                Icon(Icons.Default.SkipPrevious, contentDescription = null, tint = tint)
            }
            Box(
                Modifier.width(76.dp).height(50.dp).clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.14f)).clickable(onClick = onToggle),
                contentAlignment = Alignment.Center,
            ) {
                if (state.isBuffering) CircularProgressIndicator(Modifier.size(24.dp), color = Color.White, strokeWidth = 2.dp)
                else Icon(if (state.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                    contentDescription = stringResource(if (state.isPlaying) R.string.audio_pause else R.string.audio_play),
                    tint = Color.White, modifier = Modifier.size(30.dp))
            }
            PlayerIconButton(onClick = onNext, description = "Next") { tint ->
                Icon(Icons.Default.SkipNext, contentDescription = null, tint = tint)
            }
            PlayerIconButton(onClick = onRepeat, selected = state.repeatMode != Player.REPEAT_MODE_OFF,
                description = "Repeat") { tint ->
                Icon(if (state.repeatMode == Player.REPEAT_MODE_ONE) Icons.Default.RepeatOne else Icons.Default.Repeat,
                    contentDescription = null, tint = tint)
            }
        }
    }
}

@Composable
private fun PlayerIconButton(
    onClick: () -> Unit,
    selected: Boolean = false,
    description: String,
    icon: @Composable (Color) -> Unit,
) {
    IconButton(
        onClick = onClick,
        modifier = Modifier.size(44.dp).clip(CircleShape)
            .background(if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.20f) else Color.White.copy(alpha = 0.055f)),
    ) { icon(if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface) }
}

@Composable
private fun LyricsPanel(state: AudioPlayerUiState) {
    var expanded by remember { mutableStateOf(false) }
    Column(
        modifier = Modifier.widthIn(max = 420.dp).fillMaxWidth()
            .liqueedSurface(RoundedCornerShape(30.dp), Liqueed.Frosted)
            .clickable { expanded = !expanded }
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Lyrics", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium)
            Spacer(Modifier.weight(1f))
            Icon(if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                contentDescription = if (expanded) "Collapse lyrics" else "Expand lyrics",
                tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (expanded) {
            Text("Lyrics are not available for this track yet.", style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(listOf(state.title, state.artist, state.album).filter(String::isNotBlank).joinToString(" · "),
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun EmptyPlayerCard(connected: Boolean, error: String?, onBack: () -> Unit) {
    Column(
        modifier = Modifier.widthIn(max = 420.dp).fillMaxWidth()
            .liqueedSurface(RoundedCornerShape(30.dp), Liqueed.Frosted).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, contentDescription = "Back") }
        }
        Icon(Icons.Default.MusicNote, contentDescription = null, modifier = Modifier.size(54.dp),
            tint = MaterialTheme.colorScheme.primary)
        Text(stringResource(R.string.audio_nothing_playing), style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold)
        Text(error ?: stringResource(if (connected) R.string.audio_choose_track else R.string.audio_connecting),
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center)
    }
}

@Composable
private fun QueueCard(entry: AudioQueueEntry, modifier: Modifier = Modifier, onClick: () -> Unit, onRemove: () -> Unit) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0xFF202329))
            .clickable(onClick = onClick),
    ) {
        AsyncImage(
            model = entry.track.artworkUri,
            contentDescription = entry.track.title,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop,
        )
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    0f to Color.Transparent,
                    1f to Color.Black.copy(alpha = 0.78f),
                )
            )
        )
        Text(
            entry.track.title,
            modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(8.dp),
            style = MaterialTheme.typography.labelSmall,
            color = Color.White,
            fontWeight = FontWeight.Medium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        IconButton(
            onClick = onRemove,
            modifier = Modifier.align(Alignment.TopEnd).size(30.dp)
                .background(Color.Black.copy(alpha = 0.48f), CircleShape),
        ) {
            Icon(Icons.Default.Delete, contentDescription = "Remove from queue",
                modifier = Modifier.size(15.dp), tint = Color.White)
        }
    }
}

@Composable
private fun MusicTrackRow(track: AudioTrackEntity, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Row(
        modifier = modifier.liqueedSurface(RoundedCornerShape(18.dp), Liqueed.Control)
            .clickable(onClick = onClick).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        AsyncImage(model = track.artworkUri, contentDescription = null,
            modifier = Modifier.size(54.dp).clip(RoundedCornerShape(12.dp)), contentScale = ContentScale.Crop)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(track.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(track.artist.orEmpty(), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(formatTime(track.durationMs ?: 0L), style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Icon(Icons.Default.PlayArrow, contentDescription = stringResource(R.string.audio_play),
            tint = MaterialTheme.colorScheme.primary)
    }
}

private fun formatTime(durationMs: Long): String {
    val seconds = (durationMs / 1000L).coerceAtLeast(0L)
    return "%d:%02d".format(seconds / 60L, seconds % 60L)
}
