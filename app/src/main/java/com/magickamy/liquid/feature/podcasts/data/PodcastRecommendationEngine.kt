package com.magickamy.liquid.feature.podcasts.data

/** On-device, explainable recommendation model. No listening history leaves the device. */
object PodcastRecommendationEngine {
    data class Profile(val weights: Map<String, Double>) {
        fun topTopics(limit: Int = 3): List<String> =
            weights.entries.filter { it.value > 0.0 }.sortedByDescending { it.value }.take(limit).map { it.key }
    }

    private val topics = linkedMapOf(
        "Technology" to listOf("technology", "tech", "software", "programming", "ai", "artificial intelligence", "startup", "computer", "گجت", "فناوری", "هوش مصنوعی", "برنامه نویسی"),
        "Science" to listOf("science", "physics", "biology", "space", "astronomy", "research", "علم", "فیزیک", "نجوم"),
        "Psychology" to listOf("psychology", "mind", "behavior", "mental", "philosophy", "psych", "روانشناسی", "فلسفه", "ذهن"),
        "Business" to listOf("business", "entrepreneur", "marketing", "finance", "economy", "کارآفرینی", "اقتصاد", "کسب و کار"),
        "News" to listOf("news", "politics", "current affairs", "daily briefing", "خبر", "سیاست"),
        "Education" to listOf("education", "learning", "history", "language", "course", "آموزش", "تاریخ", "زبان"),
        "Comedy" to listOf("comedy", "funny", "humor", "stand-up", "کمدی", "طنز"),
        "Society & Culture" to listOf("culture", "society", "people", "interview", "سفر", "فرهنگ", "جامعه"),
        "True Crime" to listOf("true crime", "crime", "murder", "investigation", "جنایی", "جنایت"),
        "Health" to listOf("health", "fitness", "nutrition", "medicine", "سلامت", "پزشکی", "تغذیه"),
        "Arts" to listOf("art", "design", "film", "music", "photography", "هنر", "طراحی", "عکاسی", "موسیقی")
    )

    fun topicsFor(text: String): Set<String> {
        val normalized = text.lowercase().replace(Regex("[^\\p{L}\\p{N} ]"), " ")
        val tokens = normalized.split(Regex("\\s+")).toSet()
        val padded = " $normalized "
        return topics.filterValues { words ->
            words.any { keyword ->
                if (keyword.contains(" ")) padded.contains(" $keyword ")
                else keyword in tokens
            }
        }.keys
    }

    fun buildProfile(events: List<PodcastRecommendationEventEntity>): Profile {
        val weights = mutableMapOf<String, Double>()
        events.forEach { event ->
            val weight = when (event.action) {
                "FOLLOW" -> 5.0
                "COMPLETE" -> 4.0
                "PLAY" -> 3.0
                "OPEN" -> 1.0
                "EXPLORE" -> 2.0
                "DISMISS" -> -6.0
                else -> 0.0
            }
            event.topics.split("|").filter(String::isNotBlank).forEach { topic ->
                weights[topic] = (weights[topic] ?: 0.0) + weight
            }
        }
        return Profile(weights.filterValues { it > 0.0 })
    }

    fun rankAudiobooks(results: List<AudiobookSearchResult>, profile: Profile): List<AudiobookSearchResult> =
        results.distinctBy { it.id }.sortedByDescending { book ->
            val matched = topicsFor(listOfNotNull(book.title, book.author, book.description).joinToString(" ")) +
                book.genres.flatMap(::topicsFor) + book.discoveryTopics
            val affinity = matched.sumOf { profile.weights[it] ?: 0.0 }
            affinity
        }

    fun rank(results: List<PodcastSearchResult>, profile: Profile): List<PodcastSearchResult> {
        if (profile.weights.isEmpty()) return results.distinctBy { it.collectionId }
        return results.distinctBy { it.collectionId }.sortedByDescending { result ->
            val text = listOfNotNull(result.title, result.author).joinToString(" ")
            val matched = topicsFor(text) + result.discoveryTopics
            val affinity = matched.sumOf { profile.weights[it] ?: 0.0 }
            val popularity = (result.episodeCount ?: 0).coerceAtMost(1000) / 1000.0
            affinity + popularity * 0.15
        }
    }
}
