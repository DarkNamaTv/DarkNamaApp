package com.magickamy.liquid.feature.podcasts.data

import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Test

class ITunesPodcastSearchTest {
    @Test
    fun parsesSearchResultsAndBuildsPodcastQuery() = runBlocking {
        val server = MockWebServer()
        server.enqueue(
            MockResponse().setBody(
                """{"resultCount":1,"results":[{"collectionId":42,"collectionName":"پادکست فارسی","artistName":"گوینده","feedUrl":"https://example.com/feed.xml","artworkUrl600":"https://example.com/cover.jpg","trackCount":12}]}""",
            ).addHeader("Content-Type", "application/json"),
        )
        server.start()
        try {
            val result = ITunesPodcastSearch(OkHttpClient(), server.url("/search").toString())
                .search("پادکست فارسی")
            assertEquals(1, result.size)
            assertEquals("پادکست فارسی", result.first().title)
            assertEquals("گوینده", result.first().author)
            assertEquals(12, result.first().episodeCount)
            assertEquals("https://example.com/feed.xml", result.first().feedUrl)
            assertEquals("https://example.com/cover.jpg", result.first().artworkUrl)
            val request = server.takeRequest()
            assertEquals("/search", request.requestUrl?.encodedPath)
            assertEquals("پادکست فارسی", request.requestUrl?.queryParameter("term"))
            assertEquals("podcast", request.requestUrl?.queryParameter("entity"))
            assertEquals("podcast", request.requestUrl?.queryParameter("media"))
        } finally {
            server.shutdown()
        }
    }
}
