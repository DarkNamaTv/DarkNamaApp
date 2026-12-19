package com.magickamy.liquid

import android.content.pm.ActivityInfo
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.launch
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Scaffold
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import com.magickamy.liquid.ui.theme.GlassAlertDialog
import com.magickamy.liquid.navigation.LocalSidebarFocusRequester
import com.magickamy.liquid.navigation.LocalTvFocusRegistry
import com.magickamy.liquid.navigation.TvFocusRegistry
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import com.magickamy.liquid.components.UpdateDialog
import com.magickamy.liquid.components.tvFocusBorder
import com.magickamy.liquid.ui.settings.UpdateViewModel
import com.magickamy.liquid.ui.settings.UpdateUiState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.google.accompanist.systemuicontroller.rememberSystemUiController
import com.magickamy.liquid.navigation.AppNavigation
import com.magickamy.liquid.navigation.AppScreens
import com.magickamy.liquid.navigation.BottomNavigationBar
import com.magickamy.liquid.navigation.MiniAudioCapsule
import com.magickamy.liquid.navigation.SidebarNavigation
import com.magickamy.liquid.ui.theme.DarkNamaTheme
import com.magickamy.liquid.ui.theme.LocalVisualStyle
import com.magickamy.liquid.ui.theme.VisualStyle
import com.magickamy.liquid.ui.theme.ThemeManager
import com.magickamy.liquid.ui.theme.ThemeSettings
import com.magickamy.liquid.utils.StorageUtils
import com.magickamy.liquid.data.model.FontSettings
import com.magickamy.liquid.data.repository.ServerSwitchEvents
import com.magickamy.liquid.utils.DeviceUtils
import kotlinx.coroutines.flow.collect

class MainActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(com.magickamy.liquid.utils.LanguageUtils.wrapContext(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Set default orientation to portrait for mobile/tablet
        // For TV, we don't set orientation as it's typically fixed
        if (!DeviceUtils.isTv(this)) {
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        }
        
        // One shared image loader tuned for TV: poster art is cached hard (the server's cache
        // headers would otherwise force re-downloads while scrolling) and decoded as RGB_565.
        com.magickamy.liquid.utils.OfflineCache.init(this)
        coil.Coil.setImageLoader(
            coil.ImageLoader.Builder(this)
                .allowRgb565(true)
                .respectCacheHeaders(false)
                .crossfade(false)
                .memoryCache { coil.memory.MemoryCache.Builder(this).maxSizePercent(0.22).build() }
                .diskCache {
                    coil.disk.DiskCache.Builder()
                        // In files/ (not cache/) so Android never clears the saved posters and thumbnails
                        // to free space; they stay available offline.
                        .directory(java.io.File(filesDir, "image_cache"))
                        .maxSizeBytes(512L * 1024 * 1024).build()
                }
                .build()
        )

        // Only use edge-to-edge on supported versions
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            enableEdgeToEdge()
        }
        
        if (!BuildConfig.IS_PLAY && intent?.getBooleanExtra(EXTRA_OPEN_UPDATE, false) == true) {
            ViewModelProvider(this)[UpdateViewModel::class.java].openUpdate()
        }
        pendingRoute = intent?.getStringExtra(EXTRA_OPEN_ROUTE)
        setContent {
            MainApp()
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        // As the home app, every press of the remote's Home key lands here.
        if (intent.hasCategory(android.content.Intent.CATEGORY_HOME)) homePresses++
        if (!BuildConfig.IS_PLAY && intent.getBooleanExtra(EXTRA_OPEN_UPDATE, false)) {
            ViewModelProvider(this)[UpdateViewModel::class.java].openUpdate()
        }
        pendingRoute = intent.getStringExtra(EXTRA_OPEN_ROUTE)
    }

    companion object {
        const val EXTRA_OPEN_UPDATE = "com.magickamy.liquid.OPEN_UPDATE"
        const val EXTRA_OPEN_ROUTE = "com.magickamy.liquid.OPEN_ROUTE"
        var pendingRoute by androidx.compose.runtime.mutableStateOf<String?>(null)
        /** Counts Home-key presses delivered while the launcher is already running. */
        var homePresses by androidx.compose.runtime.mutableIntStateOf(0)
    }
}

@Composable
fun MainApp() {
    val themeManager = ThemeManager(androidx.compose.ui.platform.LocalContext.current)
    var themeSettings by remember { mutableStateOf(themeManager.loadThemeSettings()) }
    val remoteThemeChanges = ThemeManager.remoteChanges
    val context = androidx.compose.ui.platform.LocalContext.current
    var fontSettings by remember { mutableStateOf(StorageUtils.loadFontSettings(context)) }

    LaunchedEffect(context) {
        com.magickamy.liquid.core.sync.SyncScheduler.schedulePeriodic(context)
        com.magickamy.liquid.core.sync.SyncScheduler.enqueue(context)
        ServerSwitchEvents.switches.collect { number ->
            Toast.makeText(
                context, context.getString(R.string.switched_to_server, number), Toast.LENGTH_SHORT
            ).show()
        }
    }

    LaunchedEffect(remoteThemeChanges) {
        themeSettings = themeManager.loadThemeSettings()
    }

    // Persist theme settings locally and enqueue the account-scoped sync snapshot.
    LaunchedEffect(themeSettings) {
        themeManager.saveThemeSettings(themeSettings)
    }
    // Online wallpapers follow the timer chosen in Settings (checked every minute while open).
    LaunchedEffect(themeSettings.wallpaperSource, com.magickamy.liquid.utils.OnlineWallpaper.changes) {
        while (true) {
            val source = themeSettings.wallpaperSource
            if (com.magickamy.liquid.utils.OnlineWallpaper.isDue(context, source) &&
                com.magickamy.liquid.utils.OnlineWallpaper.fetch(context, source)) {
                themeSettings = themeSettings.copy(wallpaperVersion = System.currentTimeMillis())
            }
            kotlinx.coroutines.delay(60_000L)
        }
    }
    
    DarkNamaTheme(themeSettings, fontSettings) {
        MainScreen(
            onThemeSettingsChanged = {
                themeSettings = it
                themeManager.recordThemeSettings(it)
            },
            onFontSettingsChanged = { fontSettings = it }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    onThemeSettingsChanged: (ThemeSettings) -> Unit = {},
    onFontSettingsChanged: (FontSettings) -> Unit = {}
) {
    val navController = rememberNavController()
    val pendingRoute = MainActivity.pendingRoute
    LaunchedEffect(pendingRoute) {
        pendingRoute?.let { route ->
            navController.navigate(route)
            MainActivity.pendingRoute = null
        }
    }
    val themeManager = ThemeManager(androidx.compose.ui.platform.LocalContext.current)
    val themeSettings = themeManager.loadThemeSettings()
    val context = androidx.compose.ui.platform.LocalContext.current
    val fontSettings = StorageUtils.loadFontSettings(context)
    val configuration = LocalConfiguration.current
    val isTv = remember(context, configuration) { DeviceUtils.isTv(context) }
    val tvFocusRegistry = remember { TvFocusRegistry() }
    val sidebarFocus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val direction = LocalLayoutDirection.current
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current
    var showExitDialog by remember { mutableStateOf(false) }
    var exitDialogOpened by remember { mutableStateOf(false) }

    val currentBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = currentBackStackEntry?.destination?.route
    val entryId = currentBackStackEntry?.id
    val updates: UpdateViewModel? = if (BuildConfig.IS_PLAY) null else
        viewModel(viewModelStoreOwner = context as ComponentActivity)
    val updateState = updates?.state?.collectAsState()?.value ?: UpdateUiState()
    val automaticChecks = updates?.automaticChecks?.collectAsState()?.value ?: false

    LaunchedEffect(currentRoute, automaticChecks) {
        if ((currentRoute == AppScreens.Movies.route || currentRoute == AppScreens.Home.route) &&
            automaticChecks) updates?.checkAutomatically()
    }
    // Home key while running as the launcher: return to the Home screen (TV only).
    val homePresses = MainActivity.homePresses
    LaunchedEffect(homePresses) {
        if (homePresses > 0 && isTv && currentRoute != null && currentRoute != AppScreens.Splash.route) {
            navController.navigate(AppScreens.Home.route) {
                popUpTo(AppScreens.Home.route) { inclusive = false }
                launchSingleTop = true
            }
        }
    }
    LaunchedEffect(updateState.upToDateNotice) {
        if (updateState.upToDateNotice) {
            Toast.makeText(context, context.getString(R.string.app_up_to_date), Toast.LENGTH_SHORT).show()
            updates?.consumeUpToDateNotice()
        }
    }

    // Wait for the destination's real controls to attach before restoring its last focused item.
    // This also restores the underlying control after the shared update dialog closes.
    LaunchedEffect(entryId, isTv, updateState.showDialog) {
        if (isTv && !updateState.showDialog) repeat(4) {
            withFrameNanos { }
            if (tvFocusRegistry.restore(entryId)) return@LaunchedEffect
        }
    }
    DisposableEffect(lifecycleOwner, entryId, isTv) {
        val observer = LifecycleEventObserver { _, event ->
            if (isTv && event == Lifecycle.Event.ON_RESUME) scope.launch {
                withFrameNanos { }
                tvFocusRegistry.restore(entryId) // Returning from the separate player activity.
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    BackHandler(enabled = isTv && !showExitDialog && !updateState.showDialog &&
        entryId != null && currentRoute != AppScreens.Splash.route &&
        navController.previousBackStackEntry == null) {
        // A home screen has nothing to go back to, so Back does nothing there.
        if (!com.magickamy.liquid.utils.HomeAppControl.actsAsHome(context)) showExitDialog = true
    }
    BackHandler(enabled = isTv && showExitDialog) { showExitDialog = false }
    LaunchedEffect(showExitDialog) {
        if (showExitDialog) exitDialogOpened = true
        else if (exitDialogOpened && isTv) {
            exitDialogOpened = false
            withFrameNanos { }
            tvFocusRegistry.restore(entryId)
        }
    }

    // Find the current screen, including the SingleMovie and SingleSeries screens
    val currentScreen = when {
        currentRoute?.startsWith("single_movie") == true -> AppScreens.SingleMovie
        currentRoute?.startsWith("single_series") == true -> AppScreens.SingleSeries
        currentRoute?.startsWith("country") == true -> AppScreens.Country
        currentRoute == "favorites" -> AppScreens.Favorites
        currentRoute == AppScreens.ThemeSettings.route -> AppScreens.ThemeSettings
        currentRoute == AppScreens.LiqueedSettings.route -> AppScreens.LiqueedSettings
        currentRoute == AppScreens.PlayerSettings.route -> AppScreens.PlayerSettings
        currentRoute == AppScreens.ServerSettings.route -> AppScreens.ServerSettings
        currentRoute == AppScreens.FontSettings.route -> AppScreens.FontSettings
        currentRoute == "settings" -> AppScreens.Settings
        currentRoute == "about" -> AppScreens.About
        currentRoute == AppScreens.Home.route -> AppScreens.Home
        else -> AppScreens.screens.find { it.route == currentRoute } ?: AppScreens.Movies
    }
    
    // System UI controller for edge-to-edge support
    val systemUiController = rememberSystemUiController()
    val useDarkIcons = themeSettings.style != VisualStyle.LIQUID_GLASS &&
        themeSettings.themeMode != com.magickamy.liquid.ui.theme.ThemeMode.DARK
    
    LaunchedEffect(themeSettings) {
        systemUiController.setStatusBarColor(
            color = androidx.compose.ui.graphics.Color.Transparent,
            darkIcons = useDarkIcons
        )
        systemUiController.setNavigationBarColor(
            color = androidx.compose.ui.graphics.Color.Transparent,
            darkIcons = useDarkIcons
        )
    }
    
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = if (LocalVisualStyle.current == VisualStyle.DEFAULT)
            MaterialTheme.colorScheme.background else Color.Transparent,
        bottomBar = {
            // Only show bottom bar if the current screen requires it and we're not on splash
            // and we're not on TV (TV uses sidebar instead)
            // In phone landscape the same shortcuts live in the Home top-right capsule instead.
            if (!isTv && configuration.screenWidthDp < 560 && currentScreen.showBottomBar &&
                currentRoute != AppScreens.Splash.route) {
                BottomNavigationBar(navController)
            }
        }
    ) { innerPadding ->
        if (isTv) {
            // TV layout with sidebar navigation
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                // The launcher has no side panel: navigation lives in the Home screen's top bar.
                Box(
                    modifier = Modifier.weight(1f)
                        .padding(start = 24.dp, end = 24.dp)
                        // Scrolling TV sections own their vertical safe area; detail and
                        // settings screens retain the original inset.
                        .padding(vertical = if (currentRoute in listOf(
                            AppScreens.Home.route, AppScreens.Movies.route, AppScreens.Series.route,
                            AppScreens.Search.route, AppScreens.LiveTv.route,
                            AppScreens.Favorites.route, AppScreens.Country.route
                        )) 0.dp else 24.dp)
                ) {
                    CompositionLocalProvider(
                        LocalTvFocusRegistry provides tvFocusRegistry,
                        LocalSidebarFocusRequester provides null
                    ) {
                        AppNavigation(navController, onThemeSettingsChanged, onFontSettingsChanged)
                    }
                }
            }
        } else {
            // Mobile/tablet layout with bottom navigation
            Box(modifier = Modifier.padding(innerPadding)) {
                // Pass theme settings and font settings callback to navigation
                AppNavigation(navController, onThemeSettingsChanged, onFontSettingsChanged)
                if (configuration.screenWidthDp >= 560) {
                    Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp)) {
                        MiniAudioCapsule(navController)
                    }
                }
            }
        }
    }
    updates?.let { UpdateDialog(it) }
    if (isTv && showExitDialog) {
        val cancelFocus = remember { FocusRequester() }
        LaunchedEffect(showExitDialog) {
            withFrameNanos { }
            try { cancelFocus.requestFocus() } catch (_: IllegalStateException) { }
        }
        GlassAlertDialog(
            onDismissRequest = { showExitDialog = false },
            title = { Text(stringResource(R.string.tv_exit_title)) },
            text = { Text(stringResource(R.string.tv_exit_message)) },
            confirmButton = {
                TextButton(onClick = { (context as? ComponentActivity)?.finish() },
                    modifier = Modifier.tvFocusBorder(CircleShape)) {
                    Text(stringResource(R.string.tv_exit_action))
                }
            },
            dismissButton = {
                TextButton(onClick = { showExitDialog = false },
                    modifier = Modifier.focusRequester(cancelFocus).tvFocusBorder(CircleShape)) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }
}

@Preview(showBackground = true)
@Composable
fun MainScreenPreview() {
    val themeManager = ThemeManager(androidx.compose.ui.platform.LocalContext.current)
    val themeSettings = themeManager.loadThemeSettings()
    
    DarkNamaTheme(themeSettings) {
        MainScreen()
    }
}