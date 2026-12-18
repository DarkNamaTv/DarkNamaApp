package com.magickamy.liquid.ui.podcasts

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.magickamy.liquid.feature.podcasts.data.ITunesPodcastSearch
import com.magickamy.liquid.feature.podcasts.data.PodcastDatabase
import com.magickamy.liquid.feature.podcasts.data.PodcastEntity
import com.magickamy.liquid.feature.podcasts.data.PodcastEpisodeEntity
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
    val subscriptions: List<PodcastEntity> = emptyList(),
    val selectedShow: PodcastEntity? = null,
    val selectedSearchResult: PodcastSearchResult? = null,
    val episodes: List<PodcastEpisodeEntity> = emptyList(),
    val isSearching: Boolean = false,
    val busyFeedUrl: String? = null,
    val message: String? = null,
    val error: String? = null,
)

class PodcastViewModel(application: Application) : AndroidViewModel(application) {
    private val dao = PodcastDatabase.get(application).podcastDao()
    private val repository = PodcastRepository(dao, searchProvider = ITunesPodcastSearch())

    private var episodesJob: Job? = null
    private val _state = MutableStateFlow(PodcastUiState())
    val state: StateFlow<PodcastUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            dao.observeSubscriptions().collect { shows ->
                _state.update { it.copy(subscriptions = shows) }
            }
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
                openShow(show)
                _state.update { it.copy(selectedSearchResult = result) }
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
        _state.update { it.copy(selectedShow = show, selectedSearchResult = null, episodes = emptyList(), error = null, message = null) }
        episodesJob = viewModelScope.launch {
            dao.observeEpisodes(show.feedKey).collect { episodes ->
                _state.update { it.copy(episodes = episodes) }
            }
        }
    }

    fun closeShow() {
        episodesJob?.cancel()
        episodesJob = null
        _state.update { it.copy(selectedShow = null, selectedSearchResult = null, episodes = emptyList()) }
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
