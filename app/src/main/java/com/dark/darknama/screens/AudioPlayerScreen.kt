package com.dark.darknama.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.VolumeDown
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.dark.darknama.R
import com.dark.darknama.audio.AudioPlayerUiState
import com.dark.darknama.audio.AudioPlayerViewModel
import com.dark.darknama.audio.AudioQueueEntry
import com.dark.darknama.feature.podcasts.data.AudioTrackEntity
import com.dark.darknama.ui.theme.Liqueed
import com.dark.darknama.ui.theme.liqueedSurface
import com.dark.darknama.ui.theme.Button as LiqueedButton

@Composable
fun AudioPlayerScreen(
    onBack: () -> Unit,
    viewModel: AudioPlayerViewModel = viewModel(),
) {
    val state by viewModel.state.collectAsState()
    val context = LocalContext.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) {
        viewModel.importLocalFiles(it)
    }
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    val wide = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp >= 700
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, contentDescription = null) }
                Column(modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.audio_player_title),
                        style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
                    Text(stringResource(R.string.audio_player_subtitle),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                LiqueedButton(onClick = { picker.launch(arrayOf("audio/*")) }) {
                    Icon(Icons.Default.Add, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.audio_add_files))
                }
            }
        }

        item {
            if (state.currentMediaId != null) {
                PlayerHero(
                    state = state,
                    wide = wide,
                    onToggle = viewModel::togglePlayPause,
                    onPrevious = viewModel::skipPrevious,
                    onNext = viewModel::skipNext,
                    onSeek = viewModel::seekTo,
                    onShuffle = viewModel::toggleShuffle,
                    onRepeat = viewModel::cycleRepeat,
                    onSpeed = { current ->
                        val speeds = listOf(0.75f, 1f, 1.25f, 1.5f, 2f, 3f)
                        val index = speeds.indexOfFirst { kotlin.math.abs(it - current) < 0.02f }
                        viewModel.setSpeed(speeds[(index + 1).mod(speeds.size)])
                    },
                    onVolume = viewModel::setVolume,
                )
            } else {
                EmptyPlayerCard(connected = state.connected, error = state.error)
            }
        }

        item {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.QueueMusic, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text(stringResource(R.string.audio_up_next), style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Text(stringResource(R.string.audio_track_count, state.queue.size),
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (state.queue.isNotEmpty()) {
                    LiqueedButton(onClick = viewModel::clearQueue) {
                        Icon(Icons.Default.Delete, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.audio_clear_queue))
                    }
                }
            }
        }
        if (state.queue.isEmpty()) {
            item {
                Text(stringResource(R.string.audio_queue_empty), style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(state.queue, key = { it.queueId }) { entry ->
                        QueueCard(
                            entry = entry,
                            selected = entry.track.mediaId == state.currentMediaId,
                            onClick = { viewModel.playQueuedTrack(entry.track.mediaId) },
                            onRemove = { viewModel.removeQueueItem(entry.queueId) },
                        )
                    }
                }
            }
        }

        item {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.MusicNote, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text(stringResource(R.string.audio_music_library), style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Text(stringResource(R.string.audio_track_count, state.library.count { it.sourceType == "MUSIC" }),
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                LiqueedButton(onClick = { picker.launch(arrayOf("audio/*")) }) {
                    Icon(Icons.Default.Add, contentDescription = null)
                    Spacer(Modifier.width(4.dp))
                    Text(stringResource(R.string.audio_import))
                }
                LiqueedButton(
                    onClick = viewModel::playAllMusic,
                    enabled = state.library.any { it.sourceType == "MUSIC" },
                ) { Text(stringResource(R.string.audio_play_all)) }
            }
        }
        val music = state.library.filter { it.sourceType == "MUSIC" }
        if (music.isEmpty()) {
            item {
                Text(stringResource(R.string.audio_library_empty), style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            items(music, key = { it.mediaId }) { track ->
                MusicTrackRow(track = track, onClick = { viewModel.playLibraryTrack(track) })
            }
        }
        state.error?.let { message ->
            item { Text(message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
        }
    }
}

@Composable
private fun PlayerHero(
    state: AudioPlayerUiState,
    wide: Boolean,
    onToggle: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onSeek: (Long) -> Unit,
    onShuffle: () -> Unit,
    onRepeat: () -> Unit,
    onSpeed: (Float) -> Unit,
    onVolume: (Float) -> Unit,
) {
    val artwork: @Composable (Modifier) -> Unit = { modifier ->
        Box(
            modifier = modifier.clip(RoundedCornerShape(26.dp)).background(Color(0xFF171A1F)),
            contentAlignment = Alignment.Center,
        ) {
            if (state.artworkUri.isNullOrBlank()) {
                Icon(Icons.Default.MusicNote, contentDescription = null,
                    modifier = Modifier.size(72.dp), tint = Color.White.copy(alpha = 0.55f))
            } else {
                AsyncImage(
                    model = state.artworkUri,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                )
            }
        }
    }

    val controls: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.audio_now_playing).uppercase(),
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(state.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(listOf(state.artist, state.album).filter(String::isNotBlank).distinct().joinToString(" • "),
                style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Waveform(
                progress = if (state.durationMs > 0) state.positionMs.toFloat() / state.durationMs else 0f,
                onSeekFraction = { fraction -> if (state.durationMs > 0) onSeek((state.durationMs * fraction).toLong()) },
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(formatTime(state.positionMs), style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("-${formatTime((state.durationMs - state.positionMs).coerceAtLeast(0L))}",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Row(
                modifier = Modifier.fillMaxWidth()
                    .liqueedSurface(Liqueed.CapsuleShape, Liqueed.Control)
                    .padding(horizontal = 8.dp, vertical = 5.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onShuffle) {
                    Icon(Icons.Default.Shuffle, contentDescription = null,
                        tint = if (state.shuffle) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                }
                IconButton(onClick = onPrevious) { Icon(Icons.Default.SkipPrevious, contentDescription = null) }
                Box(
                    modifier = Modifier.size(62.dp).clip(CircleShape)
                        .background(Color.White).clickable(onClick = onToggle),
                    contentAlignment = Alignment.Center,
                ) {
                    if (state.isBuffering) CircularProgressIndicator(Modifier.size(26.dp), color = Color.Black)
                    else Icon(
                        if (state.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription = stringResource(if (state.isPlaying) R.string.audio_pause else R.string.audio_play),
                        tint = Color.Black,
                        modifier = Modifier.size(34.dp),
                    )
                }
                IconButton(onClick = onNext) { Icon(Icons.Default.SkipNext, contentDescription = null) }
                IconButton(onClick = onRepeat) {
                    Icon(
                        if (state.repeatMode == androidx.media3.common.Player.REPEAT_MODE_ONE) Icons.Default.RepeatOne
                        else Icons.Default.Repeat,
                        contentDescription = null,
                        tint = if (state.repeatMode != androidx.media3.common.Player.REPEAT_MODE_OFF)
                            MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.VolumeDown, contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Slider(value = state.volume, onValueChange = onVolume, modifier = Modifier.weight(1f))
                Icon(Icons.Default.VolumeUp, contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant)
                LiqueedButton(onClick = { onSpeed(state.speed) }) {
                    Text("${state.speed}×")
                }
            }
        }
    }

    if (wide) {
        Row(
            modifier = Modifier.fillMaxWidth()
                .liqueedSurface(RoundedCornerShape(34.dp), Liqueed.Frosted)
                .padding(22.dp),
            horizontalArrangement = Arrangement.spacedBy(24.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            artwork(Modifier.weight(0.9f).aspectRatio(1f))
            Box(Modifier.weight(1.1f)) { controls() }
        }
    } else {
        Column(
            modifier = Modifier.fillMaxWidth()
                .liqueedSurface(RoundedCornerShape(30.dp), Liqueed.Frosted)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            artwork(Modifier.fillMaxWidth().height(230.dp))
            controls()
        }
    }
}

@Composable
private fun Waveform(progress: Float, onSeekFraction: (Float) -> Unit) {
    Canvas(
        Modifier.fillMaxWidth().height(54.dp).pointerInput(Unit) {
            detectTapGestures { point ->
                onSeekFraction((point.x / size.width).coerceIn(0f, 1f))
            }
        },
    ) {
        val bars = 56
        val gap = 3.dp.toPx()
        val barWidth = (size.width - gap * (bars - 1)) / bars
        val progressX = size.width * progress.coerceIn(0f, 1f)
        for (index in 0 until bars) {
            val wave = (0.18f + (kotlin.math.abs(kotlin.math.sin(index * 12.9898f)) * 0.82f))
            val barHeight = size.height * wave * 0.78f
            val x = index * (barWidth + gap)
            val color = if (x + barWidth <= progressX) Color.White
                else Color.White.copy(alpha = 0.30f)
            drawRoundRect(
                color = color,
                topLeft = Offset(x, (size.height - barHeight) / 2f),
                size = Size(barWidth.coerceAtLeast(1f), barHeight),
                cornerRadius = CornerRadius(barWidth / 2f),
            )
        }
    }
}

@Composable
private fun EmptyPlayerCard(connected: Boolean, error: String?) {
    Column(
        modifier = Modifier.fillMaxWidth()
            .liqueedSurface(RoundedCornerShape(30.dp), Liqueed.Frosted)
            .padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(Icons.Default.MusicNote, contentDescription = null, modifier = Modifier.size(54.dp),
            tint = MaterialTheme.colorScheme.primary)
        Text(stringResource(R.string.audio_nothing_playing), style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold)
        Text(
            error ?: stringResource(if (connected) R.string.audio_choose_track else R.string.audio_connecting),
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun QueueCard(
    entry: AudioQueueEntry,
    selected: Boolean,
    onClick: () -> Unit,
    onRemove: () -> Unit,
) {
    Column(
        modifier = Modifier.width(150.dp)
            .liqueedSurface(RoundedCornerShape(20.dp), if (selected) Liqueed.Frosted else Liqueed.Card)
            .clickable(onClick = onClick)
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AsyncImage(
                model = entry.track.artworkUri,
                contentDescription = null,
                modifier = Modifier.size(42.dp).clip(RoundedCornerShape(10.dp)),
                contentScale = ContentScale.Crop,
            )
            Spacer(Modifier.weight(1f))
            IconButton(onClick = onRemove, modifier = Modifier.size(30.dp)) {
                Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
            }
        }
        Text(entry.track.title, style = MaterialTheme.typography.labelLarge, maxLines = 2,
            overflow = TextOverflow.Ellipsis)
        Text(entry.track.artist.orEmpty(), style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun MusicTrackRow(track: AudioTrackEntity, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth()
            .liqueedSurface(RoundedCornerShape(18.dp), Liqueed.Control)
            .clickable(onClick = onClick)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        AsyncImage(
            model = track.artworkUri,
            contentDescription = null,
            modifier = Modifier.size(54.dp).clip(RoundedCornerShape(12.dp)),
            contentScale = ContentScale.Crop,
        )
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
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
