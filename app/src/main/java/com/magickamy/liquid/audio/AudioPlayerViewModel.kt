package com.magickamy.liquid.audio

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import android.provider.MediaStore
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.magickamy.liquid.feature.podcasts.data.AudioQueueEntity
import com.magickamy.liquid.feature.podcasts.data.AudioTrackEntity
import com.magickamy.liquid.feature.podcasts.data.PodcastDatabase
import com.magickamy.liquid.feature.podcasts.data.PodcastEntity
import com.magickamy.liquid.feature.podcasts.data.PodcastEpisodeEntity
import com.magickamy.liquid.feature.podcasts.data.PodcastEpisode
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest

data class AudioQueueEntry(
    val queueId: Long,
    val track: AudioTrackEntity,
)

data class AudioPlayerUiState(
    val connected: Boolean = false,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val currentMediaId: String? = null,
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    val artworkUri: String? = null,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val speed: Float = 1f,
    val volume: Float = 1f,
    val shuffle: Boolean = false,
    val repeatMode: Int = Player.REPEAT_MODE_OFF,
    val library: List<AudioTrackEntity> = emptyList(),
    val folderByMediaId: Map<String, String> = emptyMap(),
    val queue: List<AudioQueueEntry> = emptyList(),
    val error: String? = null,
)

class AudioPlayerViewModel(application: Application) : AndroidViewModel(application) {
    private val dao = PodcastDatabase.get(application).podcastDao()
    private val preferences = application.getSharedPreferences("audio_player", Application.MODE_PRIVATE)
    private var controller: MediaController? = null
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var pendingStart: Pair<String?, Boolean>? = null
    private var repeatFolderOnConnect = false
    private var lastPersistedEpisodeKey: String? = null
    private var lastSavedMediaId: String? = null
    private var lastPositionSavedAtMs = 0L
    private var lastPersistedAtMs: Long = 0L
    private val _state = MutableStateFlow(AudioPlayerUiState())
    val state: StateFlow<AudioPlayerUiState> = _state.asStateFlow()

    private val playerListener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) = updatePlaybackState()
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) = updatePlaybackState()
        override fun onIsPlayingChanged(isPlaying: Boolean) = updatePlaybackState(forceProgressSave = !isPlaying)
        override fun onPlaybackStateChanged(playbackState: Int) = updatePlaybackState()
    }

    init {
        viewModelScope.launch {
            dao.observeAudioLibrary().collect { tracks ->
                _state.update { it.copy(library = tracks) }
            }
        }
        viewModelScope.launch {
            dao.observeAudioQueue().collect { rows ->
                val entries = rows.mapNotNull { row ->
                    dao.audioTrack(row.mediaId)?.let { AudioQueueEntry(row.queueId, it) }
                }
                _state.update { it.copy(queue = entries) }
            }
        }
        connect()
        viewModelScope.launch {
            while (isActive) {
                updatePlaybackState()
                delay(500)
            }
        }
    }

    private fun connect() {
        val app = getApplication<Application>()
        val token = SessionToken(app, ComponentName(app, AudioPlaybackService::class.java))
        val future = MediaController.Builder(app, token).buildAsync()
        controllerFuture = future
        future.addListener({
            try {
                val connected = future.get()
                controller = connected
                connected.addListener(playerListener)
                if (repeatFolderOnConnect) connected.repeatMode = Player.REPEAT_MODE_ALL
                _state.update { it.copy(connected = true, error = null) }
                viewModelScope.launch {
                    val pending = pendingStart
                    if (pending != null) {
                        pendingStart = null
                        playQueue(pending.first, pending.second)
                    } else {
                        restoreQueue()
                    }
                    updatePlaybackState()
                }
            } catch (error: Exception) {
                _state.update { it.copy(error = error.message ?: "Audio service unavailable") }
            }
        }, ContextCompat.getMainExecutor(app))
    }

    private suspend fun restoreQueue() {
        val rows = dao.audioQueue()
        if (rows.isEmpty()) return
        val tracks = rows.mapNotNull { dao.audioTrack(it.mediaId) }
        if (tracks.isEmpty()) return
        val savedId = preferences.getString("current_media_id", null)
        val index = tracks.indexOfFirst { it.mediaId == savedId }.coerceAtLeast(0)
        val position = preferences.getLong("position_ms", 0L).coerceAtLeast(0L)
        val player = controller ?: return
        player.setMediaItems(tracks.map(::mediaItem), index, position)
        player.prepare()
    }

    fun playPodcastEpisode(
        episode: PodcastEpisodeEntity,
        show: PodcastEntity,
        followingEpisodes: List<PodcastEpisodeEntity> = listOf(episode),
        startPositionMs: Long = 0L,
    ) {
        viewModelScope.launch {
            val tracks = followingEpisodes.map { item ->
                AudioTrackEntity(
                    mediaId = "podcast:${item.episodeKey}",
                    uri = item.enclosureUrl,
                    title = item.title,
                    artist = show.author ?: show.title,
                    album = show.title,
                    artworkUri = item.imageUrl ?: show.imageUrl,
                    durationMs = item.durationSec?.times(1000L),
                    sourceType = "PODCAST",
                    feedKey = show.feedKey,
                    episodeKey = item.episodeKey,
                    addedAtMs = System.currentTimeMillis(),
                )
            }
            dao.putAudioTracks(tracks)
            dao.replaceAudioQueue(tracks.map { it.mediaId })
            playQueue(tracks.firstOrNull { it.episodeKey == episode.episodeKey }?.mediaId, true, startPositionMs)
        }
    }

    fun playLibraryTrack(track: AudioTrackEntity) {
        playLibraryFolderTrack(track, _state.value.library.filter { it.sourceType == "MUSIC" })
    }

    /** Play only the selected directory; Repeat All therefore loops within this folder. */
    fun playLibraryFolderTrack(track: AudioTrackEntity, folderTracks: List<AudioTrackEntity>) {
        viewModelScope.launch {
            val ordered = (listOf(track) + folderTracks.filter { it.mediaId != track.mediaId }).distinctBy { it.mediaId }
            if (ordered.isEmpty()) return@launch
            dao.putAudioTracks(ordered)
            dao.replaceAudioQueue(ordered.map { it.mediaId })
            repeatFolderOnConnect = true
            playQueue(track.mediaId, true)
            controller?.repeatMode = Player.REPEAT_MODE_ALL
        }
    }

    fun playAllMusic() {
        viewModelScope.launch {
            val music = _state.value.library.filter { it.sourceType == "MUSIC" }
            if (music.isEmpty()) return@launch
            dao.replaceAudioQueue(music.map { it.mediaId })
            playQueue(music.first().mediaId, true)
        }
    }

    /** Index device audio through MediaStore and retain each file's real relative folder path. */
    fun scanDeviceMusic() {
        viewModelScope.launch {
            val app = getApplication<Application>()
            try {
                val projection = buildList {
                    add(MediaStore.Audio.Media._ID)
                    add(MediaStore.Audio.Media.TITLE)
                    add(MediaStore.Audio.Media.ARTIST)
                    add(MediaStore.Audio.Media.ALBUM)
                    add(MediaStore.Audio.Media.DURATION)
                    add(MediaStore.Audio.Media.ALBUM_ID)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) add(MediaStore.Audio.Media.RELATIVE_PATH)
                }.toTypedArray()
                val tracks = mutableListOf<AudioTrackEntity>()
                val folders = linkedMapOf<String, String>()
                val sortOrder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
                    "${MediaStore.Audio.Media.RELATIVE_PATH} COLLATE NOCASE, ${MediaStore.Audio.Media.TITLE} COLLATE NOCASE"
                else "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE"
                withContext(Dispatchers.IO) {
                    app.contentResolver.query(
                        MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                        projection,
                        "${MediaStore.Audio.Media.IS_MUSIC} != 0",
                        null,
                        sortOrder
                    )?.use { cursor ->
                        val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                        val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                        val artistCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                        val albumCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
                        val durationCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
                        val albumIdCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
                        val pathCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
                            cursor.getColumnIndex(MediaStore.Audio.Media.RELATIVE_PATH) else -1
                        while (cursor.moveToNext()) {
                            val id = cursor.getLong(idCol)
                            val uri = Uri.withAppendedPath(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id.toString())
                            val mediaId = "music:$id"
                            val folder = if (pathCol >= 0) cursor.getString(pathCol).orEmpty()
                                .trimEnd('/').ifBlank { "Music" } else "On device"
                            folders[mediaId] = folder
                            val albumId = cursor.getLong(albumIdCol)
                            tracks += AudioTrackEntity(
                                mediaId = mediaId,
                                uri = uri.toString(),
                                title = cursor.getString(titleCol).orEmpty().ifBlank { "Unknown track" },
                                artist = cursor.getString(artistCol)?.takeUnless { it == "<unknown>" },
                                album = cursor.getString(albumCol)?.takeUnless { it == "<unknown>" },
                                artworkUri = if (albumId > 0) Uri.parse("content://media/external/audio/albumart/$albumId").toString() else null,
                                durationMs = cursor.getLong(durationCol).takeIf { it > 0L },
                                sourceType = "MUSIC",
                                feedKey = null,
                                episodeKey = null,
                                addedAtMs = System.currentTimeMillis(),
                            )
                        }
                    }
                }
                if (tracks.isNotEmpty()) dao.putAudioTracks(tracks)
                _state.update { it.copy(folderByMediaId = folders, error = null) }
            } catch (error: SecurityException) {
                _state.update { it.copy(error = "Allow audio access to browse music folders.") }
            } catch (error: Exception) {
                _state.update { it.copy(error = error.message ?: "Could not scan device music.") }
            }
        }
    }

    fun importLocalFiles(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _state.update { it.copy(error = null) }
            try {
                val imported = withContext(Dispatchers.IO) { uris.mapNotNull(::readLocalTrack) }
                if (imported.isEmpty()) {
                    _state.update { it.copy(error = "No readable audio files were selected") }
                    return@launch
                }
                dao.putAudioTracks(imported)
                imported.forEach { dao.enqueueAudioTrack(it.mediaId) }
                playQueue(imported.first().mediaId, true)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                _state.update { it.copy(error = error.message ?: "Could not import audio files") }
            }
        }
    }

    private fun readLocalTrack(uri: Uri): AudioTrackEntity? {
        val app = getApplication<Application>()
        try {
            app.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        } catch (_: SecurityException) {
            // Some document providers grant a transient URI only; still allow this session to play it.
        } catch (_: IllegalArgumentException) {
        }

        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(app, uri)
            val name = queryDisplayName(uri) ?: uri.lastPathSegment ?: "Audio track"
            val title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
                ?.takeIf(String::isNotBlank) ?: name.substringBeforeLast('.', name)
            val artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                ?.takeIf(String::isNotBlank)
                ?: retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST)
                    ?.takeIf(String::isNotBlank)
            val album = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)
            val duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
            val artwork = retriever.embeddedPicture?.let { bytes ->
                val directory = File(app.filesDir, "audio_art").apply { mkdirs() }
                val file = File(directory, "${sha256(uri.toString())}.jpg")
                if (!file.exists()) file.writeBytes(bytes)
                Uri.fromFile(file).toString()
            }
            AudioTrackEntity(
                mediaId = "music:${sha256(uri.toString())}",
                uri = uri.toString(),
                title = title,
                artist = artist,
                album = album,
                artworkUri = artwork,
                durationMs = duration,
                sourceType = "MUSIC",
                feedKey = null,
                episodeKey = null,
                addedAtMs = System.currentTimeMillis(),
            )
        } catch (_: Exception) {
            null
        } finally {
            retriever.release()
        }
    }

    private fun queryDisplayName(uri: Uri): String? =
        getApplication<Application>().contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }

    private suspend fun playQueue(mediaId: String?, autoplay: Boolean, startPositionMs: Long = 0L) {
        val player = controller ?: run {
            pendingStart = mediaId to autoplay
            return
        }
        val rows = dao.audioQueue()
        val tracks = rows.mapNotNull { dao.audioTrack(it.mediaId) }
        if (tracks.isEmpty()) return
        val index = tracks.indexOfFirst { it.mediaId == mediaId }.coerceAtLeast(0)
        player.setMediaItems(tracks.map(::mediaItem), index, startPositionMs.coerceAtLeast(0L))
        player.prepare()
        if (autoplay) player.play()
        updatePlaybackState()
    }

    private fun mediaItem(track: AudioTrackEntity): MediaItem {
        val metadata = MediaMetadata.Builder()
            .setTitle(track.title)
            .setArtist(track.artist)
            .setAlbumTitle(track.album)
            .setArtworkUri(track.artworkUri?.let(Uri::parse))
            .build()
        return MediaItem.Builder()
            .setMediaId(track.mediaId)
            .setUri(track.uri)
            .setMediaMetadata(metadata)
            .build()
    }

    /** Append the current item to the shared queue if it is not already queued. */
    fun addCurrentToQueue() {
        val mediaId = _state.value.currentMediaId ?: return
        viewModelScope.launch { dao.enqueueAudioTrack(mediaId) }
    }

    fun playQueuedTrack(mediaId: String) {
        viewModelScope.launch { playQueue(mediaId, true) }
    }

    fun togglePlayPause() {
        controller?.let { if (it.isPlaying) it.pause() else it.play() }
    }

    fun skipNext() { controller?.seekToNextMediaItem() }
    fun skipPrevious() {
        controller?.let {
            if (it.currentPosition > 3_000L) it.seekTo(0L) else it.seekToPreviousMediaItem()
        }
    }
    fun seekTo(positionMs: Long) { controller?.seekTo(positionMs.coerceAtLeast(0L)) }
    fun setSpeed(speed: Float) {
        controller?.setPlaybackParameters(PlaybackParameters(speed.coerceIn(0.5f, 3f)))
    }
    fun toggleShuffle() {
        controller?.let { it.shuffleModeEnabled = !it.shuffleModeEnabled }
    }
    fun cycleRepeat() {
        controller?.let {
            it.repeatMode = when (it.repeatMode) {
                Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                else -> Player.REPEAT_MODE_OFF
            }
        }
    }
    fun setVolume(value: Float) { controller?.volume = value.coerceIn(0f, 1f) }

    fun removeQueueItem(queueId: Long) {
        viewModelScope.launch {
            val currentId = controller?.currentMediaItem?.mediaId
            dao.removeAudioQueueItem(queueId)
            playQueue(currentId, false)
        }
    }

    fun clearQueue() {
        viewModelScope.launch {
            dao.clearAudioQueue()
            controller?.clearMediaItems()
            updatePlaybackState()
        }
    }

    private fun updatePlaybackState(forceProgressSave: Boolean = false) {
        val player = controller
        if (player == null) {
            _state.update { it.copy(connected = false) }
            return
        }
        val item = player.currentMediaItem
        val metadata = item?.mediaMetadata
        val position = player.currentPosition.coerceAtLeast(0L)
        val duration = player.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: 0L
        _state.update {
            it.copy(
                connected = true,
                isPlaying = player.isPlaying,
                isBuffering = player.playbackState == Player.STATE_BUFFERING,
                currentMediaId = item?.mediaId,
                title = metadata?.title?.toString().orEmpty(),
                artist = metadata?.artist?.toString().orEmpty(),
                album = metadata?.albumTitle?.toString().orEmpty(),
                artworkUri = metadata?.artworkUri?.toString(),
                positionMs = position,
                durationMs = duration,
                speed = player.playbackParameters.speed,
                volume = player.volume,
                shuffle = player.shuffleModeEnabled,
                repeatMode = player.repeatMode,
            )
        }
        if (item != null) {
            val now = System.currentTimeMillis()
            // While playing, the position changes on every poll. Write it on a track change,
            // on pause, or every 2 s, instead of rewriting the preferences file twice a second.
            if (forceProgressSave || !player.isPlaying || item.mediaId != lastSavedMediaId ||
                now - lastPositionSavedAtMs >= 2_000L) {
                lastSavedMediaId = item.mediaId
                lastPositionSavedAtMs = now
                preferences.edit()
                    .putString("current_media_id", item.mediaId)
                    .putLong("position_ms", position)
                    .apply()
            }
            if (item.mediaId != lastPersistedEpisodeKey || forceProgressSave || now - lastPersistedAtMs >= 5_000L) {
                lastPersistedEpisodeKey = item.mediaId
                lastPersistedAtMs = now
                viewModelScope.launch {
                    val track = dao.audioTrack(item.mediaId)
                    val episodeKey = track?.takeIf { it.sourceType == "PODCAST" }?.episodeKey
                    if (episodeKey != null) {
                        val completed = duration > 0L && position >= (duration - 30_000L).coerceAtLeast(0L)
                        dao.putEpisodeState(
                            com.magickamy.liquid.feature.podcasts.data.PodcastEpisodeStateEntity(
                                episodeKey = episodeKey,
                                positionMs = if (position == 0L) 1L else position,
                                completed = completed,
                                updatedAtMs = now,
                            ),
                        )
                    }
                }
            }
        }
    }

    private fun sha256(value: String): String =
        MessageDigest.getInstance("SHA-256").digest(value.toByteArray())
            .joinToString("") { "%02x".format(it) }

    override fun onCleared() {
        controller?.removeListener(playerListener)
        controllerFuture?.let(MediaController::releaseFuture)
        controller = null
        super.onCleared()
    }
}
