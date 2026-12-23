package com.magickamy.liquid.audio

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * The part of the player state that screens outside the full player draw. It leaves out the
 * playback position, which changes twice a second and would otherwise recompose those screens.
 */
data class NowPlaying(
    val currentMediaId: String?,
    val isPlaying: Boolean,
    val artworkUri: String?,
    val title: String,
    val artist: String,
    val album: String,
)

fun AudioPlayerUiState.nowPlaying() =
    NowPlaying(currentMediaId, isPlaying, artworkUri, title, artist, album)

/** [NowPlaying] as Compose state; it changes only when one of its own fields changes. */
@Composable
fun AudioPlayerViewModel.collectNowPlaying(): State<NowPlaying> {
    val flow = remember(this) { state.map { it.nowPlaying() }.distinctUntilChanged() }
    return flow.collectAsState(initial = state.value.nowPlaying())
}
