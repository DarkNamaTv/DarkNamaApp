package com.magickamy.liquid.ui.home

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.magickamy.liquid.data.model.HomeSlide
import com.magickamy.liquid.data.repository.HomeBannerRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

class HomeBannerViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = HomeBannerRepository(application)

    var slides by mutableStateOf<List<HomeSlide>>(emptyList())
        private set
    /** What the hero slider shows: the latest releases, or YouTube suggestions (see Settings). */
    var heroSlides by mutableStateOf<List<HomeSlide>>(emptyList())
        private set
    var isLoading by mutableStateOf(true)
        private set
    var hasError by mutableStateOf(false)
        private set

    init { load() }

    fun load() {
        if (isLoading && slides.isNotEmpty()) return
        viewModelScope.launch {
            isLoading = true
            hasError = false
            try {
                slides = repository.latest()
                if (heroSlides.isEmpty()) heroSlides = slides
                refreshHero()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                hasError = true
            } finally {
                isLoading = false
            }
        }
    }

    /** Rebuilds [heroSlides] for the current source; falls back to the latest releases. */
    fun refreshHero() {
        val app = getApplication<Application>()
        viewModelScope.launch {
            val fromYouTube = when (com.magickamy.liquid.utils.HomeSettings.bannerSource(app)) {
                com.magickamy.liquid.utils.HomeSettings.BannerSource.LATEST -> emptyList()
                com.magickamy.liquid.utils.HomeSettings.BannerSource.YOUTUBE_SUGGESTED ->
                    com.magickamy.liquid.utils.YouTubeFeed.trending(app)
                com.magickamy.liquid.utils.HomeSettings.BannerSource.YOUTUBE_MUSIC ->
                    com.magickamy.liquid.utils.YouTubeFeed.music(app)
                com.magickamy.liquid.utils.HomeSettings.BannerSource.YOUTUBE_SUBSCRIPTIONS ->
                    com.magickamy.liquid.utils.YouTubeFeed.subscriptions(app)
            }.take(8).map { HomeSlide.VideoSlide(it) }
            heroSlides = fromYouTube.ifEmpty { slides }
        }
    }
}
