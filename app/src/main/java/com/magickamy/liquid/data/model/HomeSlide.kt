package com.magickamy.liquid.data.model

/** Page-zero catalogue items are sorted by creation time *within* each feed. */
sealed interface HomeSlide {
    val key: String
    val title: String
    val backdrop: String
    val imdb: Double
    /** Portrait poster (used for the subject cut-out and adaptive colors). */
    val poster: String
    val year: Int
    val genres: List<String>
    val summary: String

    data class MovieSlide(val movie: Movie) : HomeSlide {
        override val key = "movie:${movie.id}"
        override val title = movie.title
        override val backdrop = movie.cover.ifBlank { movie.image }
        override val imdb = movie.imdb
        override val poster = movie.image
        override val year = movie.year
        override val genres = movie.genres.map { it.title }
        override val summary = movie.description
    }

    /** A YouTube suggestion shown as a banner (played in SmartTube). */
    data class VideoSlide(val video: com.magickamy.liquid.utils.YouTubeVideo) : HomeSlide {
        override val key = "yt:${video.id}"
        override val title = video.title
        override val backdrop = video.thumbnail
        override val imdb = 0.0
        override val poster = video.thumbnail
        override val year = 0
        override val genres = listOf(video.channel).filter { it.isNotBlank() }
        override val summary = video.description.take(180)
    }

    data class SeriesSlide(val series: Series) : HomeSlide {
        override val key = "series:${series.id}"
        override val title = series.title
        override val backdrop = series.cover.ifBlank { series.image }
        override val imdb = series.imdb
        override val poster = series.image
        override val year = series.year
        override val genres = series.genres.map { it.title }
        override val summary = series.description
    }
}

object HomeSlideOrder {
    /** Both feeds have no shared timestamp; preserve each one's newest-first order. */
    fun interleave(movies: List<Movie>, series: List<Series>, perType: Int = 5): List<HomeSlide> =
        buildList {
            repeat(perType) { index ->
                movies.getOrNull(index)?.let { add(HomeSlide.MovieSlide(it)) }
                series.getOrNull(index)?.let { add(HomeSlide.SeriesSlide(it)) }
            }
        }.distinctBy { it.key }
}
