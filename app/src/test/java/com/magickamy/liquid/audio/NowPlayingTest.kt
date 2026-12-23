package com.magickamy.liquid.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class NowPlayingTest {
    private val playing = AudioPlayerUiState(isPlaying = true, currentMediaId = "a", title = "Song")

    @Test
    fun `progress alone does not change what is drawn outside the player`() {
        assertEquals(playing.nowPlaying(),
            playing.copy(positionMs = 5_000L, durationMs = 9_000L, isBuffering = true).nowPlaying())
    }

    @Test
    fun `pausing or changing track does`() {
        assertNotEquals(playing.nowPlaying(), playing.copy(isPlaying = false).nowPlaying())
        assertNotEquals(playing.nowPlaying(), playing.copy(currentMediaId = "b").nowPlaying())
    }
}
