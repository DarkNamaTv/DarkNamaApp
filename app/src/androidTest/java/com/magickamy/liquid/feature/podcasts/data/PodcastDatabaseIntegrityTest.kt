package com.magickamy.liquid.feature.podcasts.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class PodcastDatabaseIntegrityTest {
    private val context: Context get() = ApplicationProvider.getApplicationContext()

    @Test
    fun duplicatePublisherGuidsDoNotCollapseDifferentAudioAndQueuePositionsStayUnique() = runBlocking {
        val name = "podcast-integrity-${UUID.randomUUID()}.db"
        val db = Room.databaseBuilder(context, PodcastDatabase::class.java, name).build()
        try {
            val dao = db.podcastDao()
            dao.putPodcast(
                PodcastEntity("feed", "https://example.com/feed", "Show", null, "", null,
                    null, null, null, null, 2, 1L),
            )
            dao.putEpisodes(
                listOf(
                    episode("episode-a", "same-guid", "https://cdn.example/a.mp3"),
                    episode("episode-b", "same-guid", "https://cdn.example/b.mp3"),
                ),
            )
            assertEquals(2, dao.observeEpisodes("feed").first().size)

            dao.enqueueEpisode("episode-a")
            dao.enqueueEpisode("episode-b")
            dao.enqueueEpisode("episode-a")
            val queue = dao.observeQueue().first()
            assertEquals(listOf("episode-a", "episode-b"), queue.map { it.episodeKey })
            assertEquals(listOf(0, 1), queue.map { it.position })
        } finally {
            db.close()
            context.deleteDatabase(name)
        }
    }

    @Test
    fun subscriptionIsPersistedWhenFeedNetworkIsUnavailable() = runBlocking {
        val name = "podcast-offline-${UUID.randomUUID()}.db"
        val db = Room.databaseBuilder(context, PodcastDatabase::class.java, name).build()
        val server = MockWebServer()
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START))
        server.start()
        try {
            val url = server.url("/offline.xml").toString()
            val key = PodcastRepository(db.podcastDao(), OkHttpClient()).subscribe(url)
            assertNotNull(db.podcastDao().podcast(key))
            assertEquals(true, db.podcastDao().isSubscribed(key))
            assertEquals(server.url("/offline.xml").host, db.podcastDao().podcast(key)?.title)
        } finally {
            server.shutdown()
            db.close()
            context.deleteDatabase(name)
        }
    }

    private fun episode(key: String, guid: String, enclosure: String) = PodcastEpisodeEntity(
        episodeKey = key,
        feedKey = "feed",
        guid = guid,
        title = key,
        description = "",
        enclosureUrl = enclosure,
        mimeType = "audio/mpeg",
        lengthBytes = null,
        durationSec = null,
        publishedMs = null,
        imageUrl = null,
    )
}
