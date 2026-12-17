package com.dark.darknama.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
        ) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        item {
            if (state.currentMediaId != null) {
                PlayerArtwork(state, onBack, viewModel::setSpeed, viewModel::setVolume)
            } else {
                EmptyPlayerCard(state.connected, state.error, onBack)
            }
        }

        if (state.currentMediaId != null) {
            item {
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
            item { LyricsPanel(state) }
        }

        item {
            Row(
                modifier = Modifier.widthIn(max = 420.dp).fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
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
                Text(stringResource(R.string.audio_queue_empty),
                    modifier = Modifier.widthIn(max = 420.dp).fillMaxWidth(),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            item {
                LazyRow(
                    modifier = Modifier.widthIn(max = 420.dp).fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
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
            Row(
                modifier = Modifier.widthIn(max = 420.dp).fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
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
                Text(stringResource(R.string.audio_library_empty),
                    modifier = Modifier.widthIn(max = 420.dp).fillMaxWidth(),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            items(music, key = { it.mediaId }) { track ->
                MusicTrackRow(
                    track = track,
                    modifier = Modifier.widthIn(max = 420.dp).fillMaxWidth(),
                    onClick = { viewModel.playLibraryTrack(track) },
                )
            }
        }

        state.error?.let { message ->
            item {
                Text(message, modifier = Modifier.widthIn(max = 420.dp).fillMaxWidth(),
                    color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun PlayerArtwork(
    state: AudioPlayerUiState,
    onBack: () -> Unit,
    onSpeed: (Float) -> Unit,
    onVolume: (Float) -> Unit,
) {
    var optionsExpanded by remember { mutableStateOf(false) }
    Box(
        modifier = Modifier.widthIn(max = 420.dp).fillMaxWidth()
            .aspectRatio(0.69f).clip(RoundedCornerShape(34.dp)),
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
        Box(
            Modifier.fillMaxWidth().height(116.dp).align(Alignment.TopCenter)
                .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.38f), Color.Transparent))),
        )
        Row(
            modifier = Modifier.fillMaxWidth().align(Alignment.TopCenter).padding(14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.size(42.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.24f)),
            ) { Icon(Icons.Default.ArrowBack, contentDescription = "Back", tint = Color.White) }
            Box {
                IconButton(
                    onClick = { optionsExpanded = true },
                    modifier = Modifier.size(42.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.24f)),
                ) { Icon(Icons.Default.MoreVert, contentDescription = "Playback options", tint = Color.White) }
                DropdownMenu(expanded = optionsExpanded, onDismissRequest = { optionsExpanded = false }) {
                    Column(Modifier.width(232.dp).padding(horizontal = 16.dp, vertical = 10.dp)) {
                        Text("Playback speed", style = MaterialTheme.typography.labelLarge)
                        Slider(value = state.speed.coerceIn(0.75f, 3f), onValueChange = onSpeed,
                            valueRange = 0.75f..3f, steps = 8)
                        Text(state.speed.toString() + "×", style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(10.dp))
                        Text("Volume", style = MaterialTheme.typography.labelLarge)
                        Slider(value = state.volume, onValueChange = onVolume)
                        Text((state.volume * 100).toInt().toString() + "%",
                            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun PlayerInfoPanel(
    state: AudioPlayerUiState,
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
        modifier = Modifier.widthIn(max = 420.dp).fillMaxWidth()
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
private fun QueueCard(entry: AudioQueueEntry, selected: Boolean, onClick: () -> Unit, onRemove: () -> Unit) {
    Column(
        modifier = Modifier.width(150.dp)
            .liqueedSurface(RoundedCornerShape(20.dp), if (selected) Liqueed.Frosted else Liqueed.Card)
            .clickable(onClick = onClick).padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AsyncImage(model = entry.track.artworkUri, contentDescription = null,
                modifier = Modifier.size(42.dp).clip(RoundedCornerShape(10.dp)), contentScale = ContentScale.Crop)
            Spacer(Modifier.weight(1f))
            IconButton(onClick = onRemove, modifier = Modifier.size(30.dp)) {
                Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
            }
        }
        Text(entry.track.title, style = MaterialTheme.typography.labelLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(entry.track.artist.orEmpty(), style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
