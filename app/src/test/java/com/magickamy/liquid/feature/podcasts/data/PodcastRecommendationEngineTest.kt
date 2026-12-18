package com.magickamy.liquid.feature.podcasts.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PodcastRecommendationEngineTest {
    @Test
    fun followedAndPlayedTopicsBuildWeightedProfile() {
        val events = listOf(
            PodcastRecommendationEventEntity(feedKey = "a", action = "FOLLOW", topics = "Technology|Science", createdAtMs = 1),
            PodcastRecommendationEventEntity(feedKey = "b", action = "PLAY", topics = "Technology", createdAtMs = 2),
            PodcastRecommendationEventEntity(feedKey = "c", action = "DISMISS", topics = "Comedy", createdAtMs = 3),
        )
        val profile = PodcastRecommendationEngine.buildProfile(events)
        assertEquals(listOf("Technology", "Science"), profile.topTopics())
        assertTrue("Comedy must not survive a negative-only signal", "Comedy" !in profile.weights)
    }

    @Test
    fun rankPrefersCandidatesFromStrongInterestTopicsAndDeduplicates() {
        val profile = PodcastRecommendationEngine.Profile(mapOf("Psychology" to 5.0, "Technology" to 2.0))
        val technology = PodcastSearchResult(1, "Tech Today", null, null, null, 50, setOf("Technology"))
        val psychology = PodcastSearchResult(2, "The Mind", null, null, null, 2, setOf("Psychology"))
        val duplicate = technology.copy(title = "Duplicate")
        val ranked = PodcastRecommendationEngine.rank(listOf(technology, psychology, duplicate), profile)
        assertEquals(listOf(2L, 1L), ranked.map { it.collectionId })
    }

    @Test
    fun audiobookRankingUsesTheSameTopicProfileAndDeduplicates() {
        val profile = PodcastRecommendationEngine.Profile(mapOf("Psychology" to 5.0, "Technology" to 2.0))
        val technology = AudiobookSearchResult(
            id = 1, title = "A Technology Guide", author = null, description = "",
            rssUrl = "https://example.com/1", artworkUrl = null, durationSeconds = null,
            genres = emptySet(), discoveryTopics = setOf("Technology"),
        )
        val psychology = AudiobookSearchResult(
            id = 2, title = "The Psychology of Habit", author = null, description = "",
            rssUrl = "https://example.com/2", artworkUrl = null, durationSeconds = null,
            genres = emptySet(), discoveryTopics = setOf("Psychology"),
        )
        val ranked = PodcastRecommendationEngine.rankAudiobooks(
            listOf(technology, psychology, technology.copy(title = "Duplicate")), profile,
        )
        assertEquals(listOf(2L, 1L), ranked.map { it.id })
    }

    @Test
    fun topicDetectionAvoidsSubstringFalsePositives() {
        assertTrue("Artist" !in PodcastRecommendationEngine.topicsFor("The artist speaks"))
        assertTrue("Arts" in PodcastRecommendationEngine.topicsFor("Design and photography"))
        assertTrue("Psychology" in PodcastRecommendationEngine.topicsFor("روانشناسی ذهن"))
    }
}
