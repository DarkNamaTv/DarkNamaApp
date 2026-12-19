package com.magickamy.liquid.navigation

import androidx.compose.runtime.Composable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.magickamy.liquid.BuildConfig
import com.magickamy.liquid.data.model.FontSettings
import com.magickamy.liquid.screens.AboutScreen
import com.magickamy.liquid.screens.CountryScreen
import com.magickamy.liquid.screens.FavoritesScreen
import com.magickamy.liquid.screens.HomeScreen
import com.magickamy.liquid.screens.PlayHomeScreen
import com.magickamy.liquid.screens.PlaySettingsScreen
import com.magickamy.liquid.ui.home.HomeBannerViewModel
import com.magickamy.liquid.screens.LiveTvScreen
import com.magickamy.liquid.screens.MoviesScreen
import com.magickamy.liquid.screens.PodcastsScreen
import com.magickamy.liquid.screens.AudioPlayerScreen
import com.magickamy.liquid.audio.AudioPlayerViewModel
import com.magickamy.liquid.screens.SearchScreen
import com.magickamy.liquid.screens.SeriesScreen
import com.magickamy.liquid.screens.SettingsScreen
import com.magickamy.liquid.screens.SingleMovieScreen
import com.magickamy.liquid.screens.SingleSeriesScreen
import com.magickamy.liquid.screens.SplashScreen
import com.magickamy.liquid.screens.settings.FontSettingsScreen
import com.magickamy.liquid.screens.settings.PlayerSettingsScreen
import com.magickamy.liquid.screens.settings.ServerSettingsScreen
import com.magickamy.liquid.screens.settings.LiqueedSettingsScreen
import com.magickamy.liquid.screens.settings.ThemeSettingsScreen
import com.magickamy.liquid.ui.country.CountryViewModel
import com.magickamy.liquid.ui.movies.MoviesViewModel
import com.magickamy.liquid.ui.search.SearchViewModel
import com.magickamy.liquid.ui.series.SeriesViewModel
import com.magickamy.liquid.ui.theme.ThemeSettings
import com.magickamy.liquid.ui.tv.LiveTvViewModel
import com.magickamy.liquid.utils.DeviceUtils

/** A back-stack entry is a stable focus key even when two details have the same route pattern. */
@Composable
private fun TvDestination(entry: NavBackStackEntry, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalTvFocusEntry provides entry.id, content = content)
}

@Composable
fun AppNavigation(
    navController: NavHostController,
    onThemeSettingsChanged: (ThemeSettings) -> Unit = {},
    onFontSettingsChanged: (FontSettings) -> Unit = {}
) {
    val context = LocalContext.current
    // ViewModels are shared across destinations so filtering and server failover survive Back.
    val moviesViewModel = if (BuildConfig.IS_PLAY) null else viewModel<MoviesViewModel>()
    val seriesViewModel = if (BuildConfig.IS_PLAY) null else viewModel<SeriesViewModel>()
    val searchViewModel = if (BuildConfig.IS_PLAY) null else viewModel<SearchViewModel>()
    val countryViewModel = if (BuildConfig.IS_PLAY) null else viewModel<CountryViewModel>()
    val liveTvViewModel = if (BuildConfig.IS_PLAY) null else viewModel<LiveTvViewModel>()
    val bannerViewModel = if (BuildConfig.IS_PLAY) null else viewModel<HomeBannerViewModel>()
    val audioPlayerViewModel = viewModel<AudioPlayerViewModel>()

    NavHost(
        navController = navController,
        startDestination = AppScreens.Splash.route,
        enterTransition = { fadeIn(tween(140)) },
        exitTransition = { fadeOut(tween(90)) },
        popEnterTransition = { fadeIn(tween(140)) },
        popExitTransition = { fadeOut(tween(90)) }
    ) {
        composable(AppScreens.Splash.route) { entry -> TvDestination(entry) {
            SplashScreen(onTimeout = {
                // Home is the first page on every device; Back must never return to the splash.
                navController.navigate(AppScreens.Home.route) {
                    popUpTo(AppScreens.Splash.route) { inclusive = true }
                    launchSingleTop = true
                }
            }, backgroundColor = MaterialTheme.colorScheme.background)
        } }
        composable(AppScreens.Home.route) { entry -> TvDestination(entry) {
            if (BuildConfig.IS_PLAY) PlayHomeScreen(navController) else HomeScreen(navController = navController, bannerViewModel = requireNotNull(bannerViewModel))
        } }
        if (!BuildConfig.IS_PLAY) {
        composable(AppScreens.Movies.route) { entry -> TvDestination(entry) {
            MoviesScreen(viewModel = requireNotNull(moviesViewModel), navController = navController)
        } }
        composable(AppScreens.Series.route) { entry -> TvDestination(entry) {
            SeriesScreen(viewModel = requireNotNull(seriesViewModel), navController = navController)
        } }
        composable(AppScreens.Search.route) { entry -> TvDestination(entry) {
            SearchScreen(viewModel = requireNotNull(searchViewModel), navController = navController)
        } }
        composable(AppScreens.LiveTv.route) { entry -> TvDestination(entry) {
            LiveTvScreen(viewModel = requireNotNull(liveTvViewModel), navController = navController)
        } }
        }
        composable(AppScreens.Podcasts.route) { entry -> TvDestination(entry) {
            PodcastsScreen(navController = navController, audioPlayer = audioPlayerViewModel)
        } }
        composable(AppScreens.AudioPlayer.route) { entry -> TvDestination(entry) {
            AudioPlayerScreen(onBack = { navController.popBackStack() }, viewModel = audioPlayerViewModel)
        } }
        composable(AppScreens.Settings.route) { entry -> TvDestination(entry) {
            if (BuildConfig.IS_PLAY) PlaySettingsScreen(navController) else SettingsScreen(onThemeSettingsChanged, onFontSettingsChanged, navController)
        } }
        if (!BuildConfig.IS_PLAY) {
        composable(AppScreens.Favorites.route) { entry -> TvDestination(entry) {
            FavoritesScreen(navController)
        } }
        }
        composable(AppScreens.About.route) { entry -> TvDestination(entry) {
            AboutScreen(navController)
        } }
        composable(AppScreens.ThemeSettings.route) { entry -> TvDestination(entry) {
            ThemeSettingsScreen(navController, onThemeSettingsChanged)
        } }
        composable(AppScreens.LiqueedSettings.route) { entry -> TvDestination(entry) {
            LiqueedSettingsScreen(navController)
        } }
        if (!BuildConfig.IS_PLAY) {
        composable(AppScreens.PlayerSettings.route) { entry -> TvDestination(entry) {
            PlayerSettingsScreen(navController)
        } }
        composable(AppScreens.ServerSettings.route) { entry -> TvDestination(entry) {
            ServerSettingsScreen(navController)
        } }
        }
        composable(AppScreens.FontSettings.route) { entry -> TvDestination(entry) {
            FontSettingsScreen(navController, onFontSettingsChanged)
        } }
        if (!BuildConfig.IS_PLAY) {
        composable(AppScreens.SingleMovie.route,
            arguments = listOf(navArgument("movieId") { defaultValue = "0" })) { entry ->
            TvDestination(entry) {
                SingleMovieScreen(entry.arguments?.getString("movieId")?.toIntOrNull() ?: 0, navController)
            }
        }
        composable(AppScreens.SingleSeries.route,
            arguments = listOf(navArgument("seriesId") { defaultValue = "0" })) { entry ->
            TvDestination(entry) {
                SingleSeriesScreen(entry.arguments?.getString("seriesId")?.toIntOrNull() ?: 0, navController)
            }
        }
        composable(AppScreens.Country.route,
            arguments = listOf(navArgument("countryId") { defaultValue = "0" })) { entry ->
            TvDestination(entry) {
                CountryScreen(entry.arguments?.getString("countryId")?.toIntOrNull() ?: 0,
                    viewModel = requireNotNull(countryViewModel), navController = navController)
            }
        }
        }
    }
}
