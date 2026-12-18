package com.magickamy.liquid.ui.podcasts

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.magickamy.liquid.feature.podcasts.data.ITunesPodcastSearch
import com.magickamy.liquid.feature.podcasts.data.PodcastDatabase
import com.magickamy.liquid.feature.podcasts.data.PodcastEntity
import com.magickamy.liquid.feature.podcasts.data.PodcastEpisodeEntity
import com.magickamy.liquid.feature.podcasts.data.PodcastEpisodeStateEntity
import com.magickamy.liquid.feature.podcasts.data.PodcastHistoryItem
import com.magickamy.liquid.feature.podcasts.data.PodcastRepository
import com.magickamy.liquid.feature.podcasts.data.PodcastSearchResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job

data class PodcastUiState(
    val query: String = "",
    val results: List<PodcastSearchResult> = emptyList(),
    val audiobooks: List<com.magickamy.liquid.feature.podcasts.data.AudiobookSearchResult> = emptyList(),
    val subscriptions: List<PodcastEntity> = emptyList(),
    val selectedShow: PodcastEntity? = null,
    val episodes: List<PodcastEpisodeEntity> = emptyList(),
    val episodeStates: Map<String, PodcastEpisodeStateEntity> = emptyMap(),
    val history: List<PodcastHistoryItem> = emptyList(),
    val audiobookHistory: List<PodcastHistoryItem> = emptyList(),
    val isSearching: Boolean = false,
    val busyFeedUrl: String? = null,
    val message: String? = null,
    val error: String? = null,
    val recommendationTopics: List<String> = emptyList(),
)

class PodcastViewModel(application: Application) : AndroidViewModel(application) {
    private val dao = PodcastDatabase.get(application).podcastDao()
    private val repository = PodcastRepository(dao, searchProvider = ITunesPodcastSearch())
    private val audiobookSearch = com.magickamy.liquid.feature.podcasts.data.LibriVoxAudiobookSearch()

    private var episodesJob: Job? = null
    private val _state = MutableStateFlow(PodcastUiState())
    val state: StateFlow<PodcastUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            dao.observeSubscriptions().collect { shows ->
                _state.update { it.copy(subscriptions = shows) }
            }
        }
        viewModelScope.launch {
            dao.observeEpisodeStates().collect { rows ->
                val byKey = rows.associateBy { it.episodeKey }
                val recentItems = buildList {
                    for (progress in rows.asSequence().filter { it.positionMs > 0L }
                        .sortedByDescending { it.updatedAtMs }) {
                        val episode = dao.episode(progress.episodeKey) ?: continue
                        val show = dao.podcast(episode.feedKey) ?: continue
                        add(PodcastHistoryItem(episode, show, progress))
                    }
                }
                val history = recentItems.filter { it.show.contentType == "PODCAST" }.take(10)
                val audiobookHistory = recentItems.filter { it.show.contentType == "AUDIOBOOK" }.take(10)
                _state.update {
                    it.copy(
                        episodeStates = byKey,
                        history = history,
                        audiobookHistory = audiobookHistory,
                    )
                }
            }
        }
    }


    fun loadRecommendations() {
        viewModelScope.launch {
            _state.update { it.copy(isSearching = true, error = null, message = null) }
            try {
                val profile = com.magickamy.liquid.feature.podcasts.data.PodcastRecommendationEngine.buildProfile(dao.recommendationEvents())
                val topics = profile.topTopics(3)
                val candidates = if (topics.isEmpty()) repository.search("top podcasts", 25) else {
                    topics.flatMap { topic -> repository.search(topic, 12).map { it.copy(discoveryTopics = setOf(topic)) } }
                }
                val ranked = com.magickamy.liquid.feature.podcasts.data.PodcastRecommendationEngine.rank(candidates, profile).take(30)
                val books = try {
                    audiobookSearch.recommendations(topics)
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    emptyList()
                }
                val rankedBooks = com.magickamy.liquid.feature.podcasts.data.PodcastRecommendationEngine
                    .rankAudiobooks(books, profile).take(20)
                _state.update {
                    it.copy(results = ranked, audiobooks = rankedBooks, recommendationTopics = topics, isSearching = false)
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                _state.update { it.copy(isSearching = false, error = error.message ?: "Could not load recommendations") }
            }
        }
    }

    fun recordInteraction(show: PodcastEntity, action: String) {
        viewModelScope.launch {
            val topics = com.magickamy.liquid.feature.podcasts.data.PodcastRecommendationEngine.topicsFor(
                "${show.title} ${show.author.orEmpty()} ${show.description}",
            )
            if (topics.isNotEmpty()) {
                dao.putRecommendationEvent(
                    com.magickamy.liquid.feature.podcasts.data.PodcastRecommendationEventEntity(
                        feedKey = show.feedKey,
                        action = action,
                        topics = topics.joinToString("|"),
                        createdAtMs = System.currentTimeMillis(),
                    ),
                )
                dao.pruneRecommendationEvents(System.currentTimeMillis() - 180L * 24 * 60 * 60 * 1000)
                if (action == "PLAY" || action == "FOLLOW") loadRecommendations()
            }
        }
    }


    fun dismissRecommendation(result: PodcastSearchResult) {
        viewModelScope.launch {
            val topics = com.magickamy.liquid.feature.podcasts.data.PodcastRecommendationEngine.topicsFor(
                "${result.title} ${result.author.orEmpty()}",
            ) + result.discoveryTopics
            if (topics.isNotEmpty()) {
                dao.putRecommendationEvent(
                    com.magickamy.liquid.feature.podcasts.data.PodcastRecommendationEventEntity(
                        feedKey = result.feedUrl?.let(com.magickamy.liquid.feature.podcasts.data.FeedKey::of)
                            ?: "itunes:${result.collectionId}",
                        action = "DISMISS",
                        topics = topics.joinToString("|"),
                        createdAtMs = System.currentTimeMillis(),
                    ),
                )
            }
            _state.update { it.copy(results = it.results.filterNot { item -> item.collectionId == result.collectionId }) }
            loadRecommendations()
        }
    }

    fun openAudiobook(book: com.magickamy.liquid.feature.podcasts.data.AudiobookSearchResult) {
        viewModelScope.launch {
            _state.update { it.copy(busyFeedUrl = book.rssUrl, error = null, message = null) }
            try {
                val key = repository.refreshFeed(book.rssUrl, contentType = "AUDIOBOOK")
                val show = dao.podcast(key) ?: error("Audiobook feed could not be loaded")
                val topics = (com.magickamy.liquid.feature.podcasts.data.PodcastRecommendationEngine.topicsFor(
                    "${book.title} ${book.author.orEmpty()} ${book.description} ${book.genres.joinToString(" ")}",
                ) + book.discoveryTopics)
                if (topics.isNotEmpty()) {
                    dao.putRecommendationEvent(
                        com.magickamy.liquid.feature.podcasts.data.PodcastRecommendationEventEntity(
                            feedKey = "audiobook:${book.id}",
                            action = "OPEN",
                            topics = topics.joinToString("|"),
                            createdAtMs = System.currentTimeMillis(),
                        ),
                    )
                }
                _state.update { it.copy(busyFeedUrl = null) }
                openShow(show)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                _state.update { it.copy(busyFeedUrl = null, error = error.message ?: "Could not open audiobook") }
            }
        }
    }

    fun dismissAudiobook(book: com.magickamy.liquid.feature.podcasts.data.AudiobookSearchResult) {
        viewModelScope.launch {
            val topics = (com.magickamy.liquid.feature.podcasts.data.PodcastRecommendationEngine.topicsFor(
                "${book.title} ${book.author.orEmpty()} ${book.description} ${book.genres.joinToString(" ")}",
            ) + book.discoveryTopics)
            if (topics.isNotEmpty()) {
                dao.putRecommendationEvent(
                    com.magickamy.liquid.feature.podcasts.data.PodcastRecommendationEventEntity(
                        feedKey = "audiobook:${book.id}",
                        action = "DISMISS",
                        topics = topics.joinToString("|"),
                        createdAtMs = System.currentTimeMillis(),
                    ),
                )
            }
            _state.update { it.copy(audiobooks = it.audiobooks.filterNot { item -> item.id == book.id }) }
            loadRecommendations()
        }
    }

    fun recordTopicInterest(topic: String) {
        viewModelScope.launch {
            dao.putRecommendationEvent(
                com.magickamy.liquid.feature.podcasts.data.PodcastRecommendationEventEntity(
                    feedKey = "topic:$topic",
                    action = "EXPLORE",
                    topics = topic,
                    createdAtMs = System.currentTimeMillis(),
                ),
            )
        }
    }

    fun openSearchResult(result: PodcastSearchResult) {
        val url = result.feedUrl ?: return
        viewModelScope.launch {
            _state.update { it.copy(busyFeedUrl = url, error = null, message = null) }
            try {
                val key = repository.refreshFeed(url)
                val show = dao.podcast(key) ?: error("Podcast feed could not be loaded")
                _state.update { it.copy(busyFeedUrl = null) }
                recordInteraction(show, "OPEN")
                openShow(show)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                _state.update { it.copy(busyFeedUrl = null, error = error.message ?: "Could not open podcast") }
            }
        }
    }

    fun follow(show: PodcastEntity) {
        viewModelScope.launch {
            _state.update { it.copy(busyFeedUrl = show.feedUrl, error = null, message = null) }
            try {
                repository.subscribe(show.feedUrl)
                recordInteraction(show, "FOLLOW")
                _state.update { it.copy(busyFeedUrl = null, message = "Podcast added to your library.") }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                _state.update { it.copy(busyFeedUrl = null, error = error.message ?: "Could not subscribe") }
            }
        }
    }

    fun openShow(show: PodcastEntity) {
        episodesJob?.cancel()
        _state.update { it.copy(selectedShow = show, episodes = emptyList(), error = null, message = null) }
        episodesJob = viewModelScope.launch {
            dao.observeEpisodes(show.feedKey).collect { episodes ->
                _state.update { it.copy(episodes = episodes) }
            }
        }
    }

    fun closeShow() {
        episodesJob?.cancel()
        episodesJob = null
        _state.update { it.copy(selectedShow = null, episodes = emptyList()) }
    }

    fun setQuery(value: String) {
        _state.update { it.copy(query = value, error = null, message = null) }
    }

    fun search(query: String = _state.value.query) {
        val term = query.trim()
        if (term.isEmpty()) return
        viewModelScope.launch {
            _state.update { it.copy(isSearching = true, error = null, message = null) }
            try {
                val results = repository.search(term)
                _state.update { it.copy(results = results, isSearching = false) }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                _state.update { it.copy(isSearching = false, error = error.message ?: "Search failed") }
            }
        }
    }

    fun subscribe(result: PodcastSearchResult) {
        val url = result.feedUrl ?: return
        viewModelScope.launch {
            _state.update { it.copy(busyFeedUrl = url, error = null, message = null) }
            try {
                val key = repository.subscribe(url)
                val show = dao.podcast(key)
                if (show != null) recordInteraction(show, "FOLLOW")
                val savedOffline = show?.refreshedAtMs == 0L
                _state.update {
                    it.copy(
                        busyFeedUrl = null,
                        message = if (savedOffline) "Subscription saved. Feed will refresh when online."
                            else "Podcast added to your library.",
                    )
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                _state.update { it.copy(busyFeedUrl = null, error = error.message ?: "Could not subscribe") }
            }
        }
    }

    fun refresh(show: PodcastEntity) {
        viewModelScope.launch {
            _state.update { it.copy(busyFeedUrl = show.feedUrl, error = null, message = null) }
            try {
                val wasSubscribed = dao.isSubscribed(show.feedKey)
                val resolvedKey = repository.refreshFeed(show.feedUrl)
                if (wasSubscribed) {
                    dao.moveSubscription(
                        show.feedKey,
                        com.magickamy.liquid.feature.podcasts.data.PodcastSubscriptionEntity(
                            resolvedKey,
                            System.currentTimeMillis(),
                        ),
                    )
                }
                _state.update { it.copy(busyFeedUrl = null, message = "Podcast feed refreshed.") }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                _state.update { it.copy(busyFeedUrl = null, error = error.message ?: "Could not refresh feed") }
            }
        }
    }

    fun unsubscribe(feedKey: String) {
        viewModelScope.launch {
            try {
                repository.unsubscribe(feedKey)
                _state.update { it.copy(message = "Podcast removed from your library.") }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                _state.update { it.copy(error = error.message ?: "Could not unsubscribe") }
            }
        }
    }

    fun clearNotice() {
        _state.update { it.copy(message = null, error = null) }
    }
}
