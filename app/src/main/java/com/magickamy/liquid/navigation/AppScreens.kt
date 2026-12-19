package com.magickamy.liquid.navigation

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.FormatColorFill
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Podcasts
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Tv
import androidx.compose.ui.graphics.vector.ImageVector
import com.magickamy.liquid.R
import com.magickamy.liquid.BuildConfig

sealed class AppScreens(
    val route: String,
    @StringRes val resourceId: Int,
    val icon: ImageVector? = null,
    val showBottomBar: Boolean = true
) {
    data object Splash : AppScreens(
        route = "splash",
        resourceId = R.string.app_name
    )

    /** TV launcher home: new releases and the app tray. TV only. */
    data object Home : AppScreens(
        route = "home",
        resourceId = R.string.home,
        icon = Icons.Default.Home
    )

    data object Movies : AppScreens(
        route = "movies",
        resourceId = R.string.movies,
        icon = Icons.Default.Movie
    )

    data object Series : AppScreens(
        route = "series",
        resourceId = R.string.series,
        icon = Icons.Default.Tv
    )

    data object Search : AppScreens(
        route = "search",
        resourceId = R.string.search,
        icon = Icons.Default.Search
    )

    data object LiveTv : AppScreens(
        route = "live_tv",
        resourceId = R.string.live_tv,
        icon = Icons.Default.LiveTv
    )

    data object Podcasts : AppScreens(
        route = "podcasts",
        resourceId = R.string.podcasts_title,
        icon = Icons.Default.Podcasts
    )

    data object AudioPlayer : AppScreens(
        route = "audio_player",
        resourceId = R.string.audio_player_title,
        icon = Icons.Default.MusicNote,
        showBottomBar = false
    )

    // Phone: header gear. TV: header gear or the dedicated sidebar item.
    data object Settings : AppScreens(
        route = "settings",
        resourceId = R.string.settings,
        icon = Icons.Default.Settings,
        showBottomBar = true
    )

    data object SingleMovie : AppScreens(
        route = "single_movie/{movieId}",
        resourceId = R.string.movie_details,
        icon = Icons.Default.Movie,
        showBottomBar = false
    )
    
    data object SingleSeries : AppScreens(
        route = "single_series/{seriesId}",
        resourceId = R.string.series_details,
        icon = Icons.Default.Tv,
        showBottomBar = false
    )

    data object Favorites : AppScreens(
        route = "favorites",
        resourceId = R.string.favorites,
        icon = Icons.Default.Favorite,
        showBottomBar = true
    )

    data object About : AppScreens(
        route = "about",
        resourceId = R.string.about,
        icon = Icons.Default.Info,
        showBottomBar = false
    )

    // ---- Settings sub-pages ----
    // Each settings category is a real page (instead of an inline drop-down)
    // so it can be operated comfortably with an Android TV remote.
    data object ThemeSettings : AppScreens(
        route = "settings/theme",
        resourceId = R.string.theme_settings,
        icon = Icons.Default.FormatColorFill,
        showBottomBar = false
    )

    data object LiqueedSettings : AppScreens(
        route = "settings/liqueed",
        resourceId = R.string.liqueed_title,
        icon = Icons.Default.AutoAwesome,
        showBottomBar = false
    )

    data object PlayerSettings : AppScreens(
        route = "settings/player",
        resourceId = R.string.video_player_settings,
        icon = Icons.Default.Subtitles,
        showBottomBar = false
    )

    data object ServerSettings : AppScreens(
        route = "settings/server",
        resourceId = R.string.server_settings,
        icon = Icons.Default.Dns,
        showBottomBar = false
    )

    data object FontSettings : AppScreens(
        route = "settings/font",
        resourceId = R.string.font_settings,
        icon = Icons.Default.TextFields,
        showBottomBar = false
    )
    
    data object Country : AppScreens(
        route = "country/{countryId}",
        resourceId = R.string.country,
        showBottomBar = false
    )

    companion object {
        // The phone bar stays unchanged; TV can also navigate directly to Settings.
        val screens = if (BuildConfig.IS_PLAY) listOf(Podcasts) else listOf(Movies, Series, LiveTv, Search, Podcasts, Favorites)
        val sidebarScreens = listOf(Home) + screens + Settings

        /** Phone bottom bar: Home first, then the sections. */
        val bottomBarScreens = listOf(Home) + screens

        /** Keep the parent section highlighted while visiting a detail or settings page. */
        fun sectionForRoute(route: String?): AppScreens = when {
            route == Home.route -> Home
            route == Series.route || route?.startsWith("single_series/") == true -> Series
            route == LiveTv.route -> LiveTv
            route == Podcasts.route || route == AudioPlayer.route -> Podcasts
            route == Search.route || route?.startsWith("country/") == true -> Search
            route == Favorites.route -> Favorites
            route == Settings.route || route == About.route || route?.startsWith("settings/") == true -> Settings
            else -> if (BuildConfig.IS_PLAY) Home else Movies
        }
    }
}