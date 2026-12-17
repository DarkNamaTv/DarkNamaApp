package com.dark.darknama.audio

import android.content.ComponentName
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.dark.darknama.audio.AudioPlaybackService
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AudioPlaybackServiceTest {
    @Test
    fun mediaSessionConnectsAndPlaysLocalMusicUri() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val wav = createTone(context.cacheDir)
        val token = SessionToken(context, ComponentName(context, AudioPlaybackService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        val controller = future.get(12, TimeUnit.SECONDS)

        try {
            controller.setMediaItem(MediaItem.fromUri(Uri.fromFile(wav)))
            controller.prepare()

            val deadline = System.currentTimeMillis() + 10_000L
            while (controller.playbackState != Player.STATE_READY &&
                controller.playbackState != Player.STATE_ENDED &&
                System.currentTimeMillis() < deadline
            ) {
                Thread.sleep(50L)
            }
            assertEquals("Media3 must prepare the local audio source", Player.STATE_READY, controller.playbackState)
            assertEquals(1, controller.mediaItemCount)

            controller.play()
            assertTrue("MediaSession must accept the play command", controller.playWhenReady)
            controller.pause()
            assertTrue("MediaSession must accept the pause command", !controller.playWhenReady)
        } finally {
            controller.stop()
            MediaController.releaseFuture(future)
            wav.delete()
        }
    }

    private fun createTone(directory: File): File {
        val sampleRate = 44_100
        val sampleCount = sampleRate / 2
        val dataSize = sampleCount * 2
        val bytes = ByteBuffer.allocate(44 + dataSize).order(ByteOrder.LITTLE_ENDIAN)
        bytes.put("RIFF".toByteArray())
        bytes.putInt(36 + dataSize)
        bytes.put("WAVE".toByteArray())
        bytes.put("fmt ".toByteArray())
        bytes.putInt(16)
        bytes.putShort(1)
        bytes.putShort(1)
        bytes.putInt(sampleRate)
        bytes.putInt(sampleRate * 2)
        bytes.putShort(2)
        bytes.putShort(16)
        bytes.put("data".toByteArray())
        bytes.putInt(dataSize)
        repeat(sampleCount) { index ->
            val sample = (kotlin.math.sin(2.0 * Math.PI * 440.0 * index / sampleRate) * 5000.0).toInt()
            bytes.putShort(sample.toShort())
        }
        return File(directory, "audio-engine-test.wav").apply { writeBytes(bytes.array()) }
    }
}
