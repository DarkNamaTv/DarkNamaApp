package com.magickamy.liquid.screens

import com.magickamy.liquid.BuildConfig

import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import com.magickamy.liquid.auth.GoogleAuthorizationActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Podcasts
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tv
import com.magickamy.liquid.ui.theme.Button
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import coil.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import com.magickamy.liquid.utils.DeviceUtils
import com.magickamy.liquid.utils.GeminiLauncher
import com.magickamy.liquid.utils.GoogleAuth
import com.magickamy.liquid.utils.YouTubeFeed
import com.magickamy.liquid.utils.GoogleDeviceCode
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import com.magickamy.liquid.R
import com.magickamy.liquid.components.goldFocus
import com.magickamy.liquid.navigation.AppScreens
import com.magickamy.liquid.navigation.tvFocusItem
import com.magickamy.liquid.core.account.PlatformAccount
import com.magickamy.liquid.ui.theme.Liqueed
import com.magickamy.liquid.ui.theme.LiqueedCapsule
import com.magickamy.liquid.ui.theme.LocalVisualStyle
import com.magickamy.liquid.ui.theme.VisualStyle
import com.magickamy.liquid.ui.theme.liqueedSurface
import com.magickamy.liquid.ui.settings.UpdateViewModel
import com.magickamy.liquid.utils.ProfileStore
import com.magickamy.liquid.utils.WeatherInfo
import com.magickamy.liquid.utils.WeatherRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** Lets rows ask the top bar to open the profile / sign-in dialog. */
object HomeEvents {
    var profileRequests by mutableIntStateOf(0)
        private set
    /** How many requests the top bar has already acted on (so re-entering Home doesn't replay one). */
    var handledProfileRequests = 0
    fun requestProfile() { profileRequests++ }
}

/**
 * Launcher header: profile shortcut, greeting, clock, date and weather on the left; minimal
 * icon shortcuts (browse, search, apps, notifications, settings) on the right.
 */
@Composable
fun HomeTopBar(navController: NavController, onApps: () -> Unit) {
    val context = LocalContext.current
    val isTv = remember(context) { DeviceUtils.isTv(context) }
    var profileTick by remember { mutableIntStateOf(0) }
    val profileChanges = ProfileStore.changes
    val greetingName = remember(profileTick, profileChanges) { ProfileStore.greetingName(context) }
    val picture = remember(profileTick, profileChanges) { ProfileStore.googlePicture(context) }
    var showProfile by remember { mutableStateOf(false) }
    var showNotifications by remember { mutableStateOf(false) }
    LaunchedEffect(HomeEvents.profileRequests) {
        if (HomeEvents.profileRequests > HomeEvents.handledProfileRequests) {
            HomeEvents.handledProfileRequests = HomeEvents.profileRequests
            showProfile = true
        }
    }
    var focusedLabel by remember { mutableStateOf<String?>(null) }
    val updates: UpdateViewModel = viewModel(viewModelStoreOwner = context as ComponentActivity)
    val updateState by updates.state.collectAsState()

    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            value = System.currentTimeMillis()
            delay(15_000)
        }
    }
    val hour = Calendar.getInstance().apply { timeInMillis = now }.get(Calendar.HOUR_OF_DAY)
    val greeting = stringResource(when (hour) {
        in 5..11 -> R.string.greeting_morning
        in 12..16 -> R.string.greeting_afternoon
        in 17..21 -> R.string.greeting_evening
        else -> R.string.greeting_night
    })
    val time = remember(now) { DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(now)) }
    val weekday = remember(now) { SimpleDateFormat("EEEE", Locale.getDefault()).format(Date(now)) }
    val dayMonth = remember(now) { SimpleDateFormat("d MMMM", Locale.getDefault()).format(Date(now)) }

    fun track(label: String): (Boolean) -> Unit = { gained ->
        if (gained) focusedLabel = label else if (focusedLabel == label) focusedLabel = null
    }
    fun go(route: String) { navController.navigate(route) { launchSingleTop = true } }

    if (isTv) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val profileLabel = stringResource(R.string.profile_title)
            ProfileButton(greetingName, picture, profileLabel, track(profileLabel)) { showProfile = true }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text((greeting + if (greetingName.isNotBlank()) ", $greetingName" else "")
                    .uppercase(Locale.getDefault()), color = Color.White.copy(alpha = 0.75f),
                    fontSize = 12.sp, letterSpacing = 1.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                // Clock, date, weather and the shortcuts share one row, so they sit on the same centre line.
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(time, color = Color.White, fontSize = 40.sp, fontWeight = FontWeight.Light, maxLines = 1)
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(weekday, color = Color.White.copy(alpha = 0.9f), fontSize = 14.sp,
                            fontWeight = FontWeight.Medium, maxLines = 1)
                        Text(dayMonth, color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp, maxLines = 1)
                    }
                    Spacer(Modifier.width(16.dp))
                    WeatherChip()
                    Spacer(Modifier.width(12.dp))
                    Spacer(Modifier.weight(1f))
                    Box {
                        ShortcutCapsule(horizontalArrangement = Arrangement.spacedBy(0.dp)) {
                            val movies = stringResource(R.string.movies)
                            val series = stringResource(R.string.series)
                            val live = stringResource(R.string.live_tv)
                            val search = stringResource(R.string.search)
                            val favorites = stringResource(R.string.favorites)
                            val podcasts = stringResource(R.string.podcasts_title)
                            val apps = stringResource(R.string.home_all_apps)
                            val notifications = stringResource(R.string.notifications_title)
                            val settings = stringResource(R.string.settings)
                            val gemini = stringResource(R.string.gemini)
                            MinimalIconButton(Icons.Default.Movie, movies, "home-nav-movies", track(movies)) { go(AppScreens.Movies.route) }
                            MinimalIconButton(Icons.Default.Tv, series, "home-nav-series", track(series)) { go(AppScreens.Series.route) }
                            MinimalIconButton(Icons.Default.LiveTv, live, "home-nav-live", track(live)) { go(AppScreens.LiveTv.route) }
                            MinimalIconButton(Icons.Default.Search, search, "home-nav-search", track(search)) { go(AppScreens.Search.route) }
                            MinimalIconButton(Icons.Default.Favorite, favorites, "home-nav-favorites", track(favorites)) { go(AppScreens.Favorites.route) }
                            MinimalIconButton(Icons.Default.Podcasts, podcasts, "home-nav-podcasts", track(podcasts)) { go(AppScreens.Podcasts.route) }
                            Spacer(Modifier.width(6.dp))
                            MinimalIconButton(Icons.Default.Apps, apps, "home-nav-apps", track(apps), onClick = onApps)
                            MinimalIconButton(Icons.Default.Notifications, notifications, "home-nav-notifications",
                                track(notifications), badge = updateState.release != null) { showNotifications = true }
                            MinimalIconButton(Icons.Default.AutoAwesome, gemini, "home-nav-gemini", track(gemini)) { GeminiLauncher.open(context) }
                            MinimalIconButton(Icons.Default.Settings, settings, "home-nav-settings", track(settings)) { go(AppScreens.Settings.route) }
                        }
                        // The focused shortcut's name hangs under the icons without moving them.
                        Text(focusedLabel ?: "", color = Color.White.copy(alpha = 0.85f), fontSize = 12.sp,
                            maxLines = 1, modifier = Modifier.align(Alignment.BottomEnd).offset(y = 18.dp, x = (-4).dp))
                    }
                }
            }
        }

    } else {
        // Phone: the same header, reflowed to fit. The bottom bar carries Movies, Series, Live TV,
        // Search and Favorites, so only the shortcuts it lacks sit at the top right.
        val landscape = LocalConfiguration.current.screenWidthDp >= 560
        if (landscape) {
            // Landscape: profile, greeting, clock, date and weather share one row.
            Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically) {
                val profileLabel = stringResource(R.string.profile_title)
                ProfileButton(greetingName, picture, profileLabel, track(profileLabel)) { showProfile = true }
                Spacer(Modifier.width(12.dp))
                Column {
                    Text((greeting + if (greetingName.isNotBlank()) ", $greetingName" else "")
                        .uppercase(Locale.getDefault()), color = Color.White.copy(alpha = 0.75f),
                        fontSize = 11.sp, letterSpacing = 1.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(time, color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Light, maxLines = 1)
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(weekday, color = Color.White.copy(alpha = 0.9f), fontSize = 13.sp,
                                fontWeight = FontWeight.Medium, maxLines = 1)
                            Text(dayMonth, color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp, maxLines = 1)
                        }
                        Spacer(Modifier.width(12.dp))
                        WeatherChip(compact = true)
                    }
                }
                Spacer(Modifier.width(12.dp))
                Spacer(Modifier.weight(1f))
                val gemini = stringResource(R.string.gemini)
                val notifications = stringResource(R.string.notifications_title)
                val settings = stringResource(R.string.settings)
                ShortcutCapsule {
                    // The bottom bar is gone in landscape: its destinations join the capsule.
                    val movies = stringResource(R.string.movies)
                    val series = stringResource(R.string.series)
                    val live = stringResource(R.string.live_tv)
                    val search = stringResource(R.string.search)
                    val favorites = stringResource(R.string.favorites)
                    val podcasts = stringResource(R.string.podcasts_title)
                    val apps = stringResource(R.string.home_all_apps)
                    MinimalIconButton(Icons.Default.Movie, movies, "home-nav-movies", track(movies)) { go(AppScreens.Movies.route) }
                    MinimalIconButton(Icons.Default.Tv, series, "home-nav-series", track(series)) { go(AppScreens.Series.route) }
                    MinimalIconButton(Icons.Default.LiveTv, live, "home-nav-live", track(live)) { go(AppScreens.LiveTv.route) }
                    MinimalIconButton(Icons.Default.Search, search, "home-nav-search", track(search)) { go(AppScreens.Search.route) }
                    MinimalIconButton(Icons.Default.Favorite, favorites, "home-nav-favorites", track(favorites)) { go(AppScreens.Favorites.route) }
                    MinimalIconButton(Icons.Default.Podcasts, podcasts, "home-nav-podcasts", track(podcasts)) { go(AppScreens.Podcasts.route) }
                    Spacer(Modifier.width(6.dp))
                    MinimalIconButton(Icons.Default.Apps, apps, "home-nav-apps", track(apps), onClick = onApps)
                    MinimalIconButton(Icons.Default.AutoAwesome, gemini, "home-nav-gemini", track(gemini)) { GeminiLauncher.open(context) }
                    MinimalIconButton(Icons.Default.Notifications, notifications, "home-nav-notifications",
                        track(notifications), badge = updateState.release != null) { showNotifications = true }
                    MinimalIconButton(Icons.Default.Settings, settings, "home-nav-settings", track(settings)) { go(AppScreens.Settings.route) }
                }
            }
        } else
        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val profileLabel = stringResource(R.string.profile_title)
                ProfileButton(greetingName, picture, profileLabel, track(profileLabel)) { showProfile = true }
                Spacer(Modifier.width(12.dp))
                Text((greeting + if (greetingName.isNotBlank()) ", $greetingName" else "")
                    .uppercase(Locale.getDefault()), color = Color.White.copy(alpha = 0.75f),
                    fontSize = 12.sp, letterSpacing = 1.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f))
                val gemini = stringResource(R.string.gemini)
                val notifications = stringResource(R.string.notifications_title)
                val settings = stringResource(R.string.settings)
                ShortcutCapsule {
                    MinimalIconButton(Icons.Default.AutoAwesome, gemini, "home-nav-gemini", track(gemini)) { GeminiLauncher.open(context) }
                    MinimalIconButton(Icons.Default.Notifications, notifications, "home-nav-notifications",
                        track(notifications), badge = updateState.release != null) { showNotifications = true }
                    MinimalIconButton(Icons.Default.Settings, settings, "home-nav-settings", track(settings)) { go(AppScreens.Settings.route) }
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(time, color = Color.White, fontSize = 32.sp, fontWeight = FontWeight.Light, maxLines = 1)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f, fill = false)) {
                    Text(weekday, color = Color.White.copy(alpha = 0.9f), fontSize = 13.sp,
                        fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(dayMonth, color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp, maxLines = 1,
                        overflow = TextOverflow.Ellipsis)
                }
                Spacer(Modifier.width(10.dp))
                WeatherChip(compact = true)
            }
        }
    }

    if (showProfile) {
        ProfileDialog(onChanged = { profileTick++ }, onDismiss = { showProfile = false })
    }
    if (showNotifications) {
        NotificationsDialog(
            updateVersion = updateState.release?.version,
            onOpenUpdate = { showNotifications = false; updates.openUpdate() },
            onDismiss = { showNotifications = false })
    }
}

/** The upper-right shortcuts share one Liqueed glass capsule (other styles: a plain row). */
@Composable
private fun ShortcutCapsule(
    horizontalArrangement: Arrangement.Horizontal = Arrangement.spacedBy(0.dp),
    content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit
) {
    if (LocalVisualStyle.current == VisualStyle.LIQUID_GLASS) {
        LiqueedCapsule(padding = androidx.compose.foundation.layout.PaddingValues(horizontal = 4.dp, vertical = 3.dp)) {
            content()
        }
    } else {
        Row(horizontalArrangement = horizontalArrangement, verticalAlignment = Alignment.CenterVertically,
            content = content)
    }
}

@Composable
private fun MinimalIconButton(
    icon: ImageVector,
    label: String,
    focusKey: String,
    onFocus: (Boolean) -> Unit,
    badge: Boolean = false,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    LaunchedEffect(focused) { onFocus(focused) }
    Box(
        modifier = Modifier.tvFocusItem(focusKey).requiredSize(40.dp)
            .goldFocus(focused, CircleShape)
            .clip(CircleShape)
            .then(if (focused && LocalVisualStyle.current == VisualStyle.LIQUID_GLASS)
                // Focused shortcut: a tinted glass pill inside the capsule.
                Modifier.liqueedSurface(CircleShape, Liqueed.accent(MaterialTheme.colorScheme.primary, 0.42f), shadow = false)
            else Modifier.background(if (focused) Color.White.copy(alpha = 0.14f) else Color.Transparent))
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = label,
                tint = Color.White.copy(alpha = if (focused) 1f else 0.85f),
                modifier = Modifier.size(20.dp))
        }
        if (badge) {
            Box(Modifier.align(Alignment.TopEnd).padding(top = 7.dp, end = 7.dp).size(9.dp)
                .clip(CircleShape).background(Color(0xFFFF5A36)))
        }
    }
}

@Composable
private fun ProfileButton(name: String, picture: String, label: String, onFocus: (Boolean) -> Unit, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    LaunchedEffect(focused) { onFocus(focused) }
    val accent = MaterialTheme.colorScheme.primary
    Box(
        modifier = Modifier.tvFocusItem("home-profile").size(60.dp)
            .goldFocus(focused, CircleShape)
            .clip(CircleShape)
            .background(Brush.linearGradient(listOf(accent, accent.copy(alpha = 0.55f))))
            .border(1.dp, Color.White.copy(alpha = 0.45f), CircleShape)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        if (picture.isNotBlank()) {
            AsyncImage(model = picture, contentDescription = label, contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize())
        } else if (name.isNotBlank()) {
            Text(name.first().uppercase(), color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        } else {
            Icon(Icons.Default.Person, contentDescription = label, tint = Color.White, modifier = Modifier.size(32.dp))
        }
    }
}

@Composable
private fun WeatherChip(compact: Boolean = false) {
    val context = LocalContext.current
    val weather by produceState<WeatherInfo?>(WeatherRepository.cached(context), WeatherRepository.changes) {
        while (true) {
            val fresh = withContext(Dispatchers.IO) { WeatherRepository.refresh(context) }
            if (fresh != null) value = fresh
            delay(30 * 60 * 1000L)
        }
    }
    val info = weather ?: return
    Row(
        modifier = (if (LocalVisualStyle.current == VisualStyle.LIQUID_GLASS)
            // Liqueed card: glass fill, sheen and a bright rim.
            Modifier.liqueedSurface(RoundedCornerShape(if (compact) 18.dp else 22.dp), Liqueed.Control)
        else Modifier.clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = 0.10f)))
            .padding(horizontal = if (compact) 10.dp else 14.dp, vertical = if (compact) 5.dp else 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(info.emoji, fontSize = if (compact) 18.sp else 24.sp)
        Spacer(Modifier.width(if (compact) 5.dp else 8.dp))
        Column {
            Text("${info.temperature}°", color = Color.White, fontSize = if (compact) 16.sp else 20.sp,
                fontWeight = FontWeight.SemiBold, maxLines = 1)
            if (!compact) {
                info.city?.let {
                    Text(it, color = Color.White.copy(alpha = 0.7f), fontSize = 11.sp, maxLines = 1,
                        overflow = TextOverflow.Ellipsis, modifier = Modifier.width(72.dp))
                }
            }
        }
    }
}

@Composable
private fun GlassDialog(onDismiss: () -> Unit, content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    val rim = Brush.linearGradient(listOf(Color.White.copy(alpha = 0.45f),
        Color.White.copy(alpha = 0.10f), Color.White.copy(alpha = 0.25f)))
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
            Column(
                Modifier.width(520.dp).clip(shape).background(Color(0xFF17110D).copy(alpha = 0.92f))
                    .border(1.dp, rim, shape).padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) { content() }
        }
    }
}

@Composable
private fun NotificationsDialog(updateVersion: String?, onOpenUpdate: () -> Unit, onDismiss: () -> Unit) {
    GlassDialog(onDismiss) {
        Text(stringResource(R.string.notifications_title), color = Color.White, fontSize = 24.sp,
            fontWeight = FontWeight.SemiBold)
        if (updateVersion != null) {
            Text(stringResource(R.string.notifications_update, updateVersion), color = Color.White.copy(alpha = 0.9f),
                fontSize = 16.sp)
            Button(onClick = onOpenUpdate) { Text(stringResource(R.string.notifications_view)) }
        } else {
            Text(stringResource(R.string.notifications_none), color = Color.White.copy(alpha = 0.75f), fontSize = 16.sp)
        }
        TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) }
    }
}

@Composable
fun ProfileDialog(onChanged: () -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    val signedIn = remember(tick) { ProfileStore.isGoogleSignedIn(context) }
    val googleName = remember(tick) { ProfileStore.googleName(context) }
    val googleEmail = remember(tick) { ProfileStore.googleEmail(context) }
    val googlePicture = remember(tick) { ProfileStore.googlePicture(context) }
    val platformSignedIn = remember(tick) { PlatformAccount.isSignedIn(context) }
    val youtubeAuthorized = remember(tick) { GoogleAuth.hasYouTube(context) }
    var syncStatus by remember { mutableStateOf<com.magickamy.liquid.core.sync.SyncStatus?>(null) }
    var accountDevices by remember { mutableStateOf<List<com.magickamy.liquid.core.account.PlatformDevice>>(emptyList()) }
    var syncBusy by remember { mutableStateOf(false) }
    var connecting by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf(ProfileStore.localName(context)) }
    var code by remember { mutableStateOf<GoogleDeviceCode?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var showDeleteConfirmation by remember { mutableStateOf(false) }
    var showHomeDisclosure by remember { mutableStateOf(false) }
    val isTv = remember(context) { DeviceUtils.isTv(context) }
    var job by remember { mutableStateOf<Job?>(null) }
    val scope = rememberCoroutineScope()
    var mobileAuthPurpose by remember { mutableStateOf<String?>(null) }
    val mobileAuthLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val purpose = mobileAuthPurpose
        mobileAuthPurpose = null
        val data = result.data
        val token = data?.getStringExtra(GoogleAuthorizationActivity.EXTRA_ACCESS_TOKEN)
        if (result.resultCode != android.app.Activity.RESULT_OK || token.isNullOrBlank()) {
            message = data?.getStringExtra(GoogleAuthorizationActivity.EXTRA_ERROR)
                ?: "Google authorization was cancelled."
            connecting = false
        } else {
            val granted = data.getStringArrayExtra(GoogleAuthorizationActivity.EXTRA_GRANTED_SCOPES)?.toSet().orEmpty()
            job = scope.launch {
                try {
                    when (purpose) {
                        "base" -> {
                            val profile = GoogleAuth.mobileProfile(token)
                                ?: error("Google did not return your profile.")
                            PlatformAccount.signIn(context, token)
                            ProfileStore.saveGoogle(context, profile)
                            com.magickamy.liquid.core.sync.SyncScheduler.enqueue(context)
                            syncStatus = com.magickamy.liquid.core.sync.SyncEngine.status(context)
                            accountDevices = PlatformAccount.devices(context)
                            message = context.getString(R.string.profile_account_connected)
                        }
                        "youtube" -> {
                            if (!granted.contains("https://www.googleapis.com/auth/youtube.readonly")) {
                                error("YouTube read permission was not granted.")
                            }
                            val profile = GoogleAuth.mobileProfile(token)
                                ?: error("Google did not return your profile.")
                            ProfileStore.saveGoogle(context, profile)
                            GoogleAuth.acceptMobileYouTubeAuthorization(context, token)
                            message = context.getString(R.string.profile_youtube_connected)
                        }
                    }
                    tick++
                    onChanged()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    message = e.message ?: context.getString(R.string.profile_google_failed)
                } finally {
                    connecting = false
                }
            }
        }
    }

    LaunchedEffect(platformSignedIn, tick) {
        if (platformSignedIn) {
            try {
                syncStatus = com.magickamy.liquid.core.sync.SyncEngine.status(context)
                accountDevices = PlatformAccount.devices(context)
            } catch (e: Exception) {
                message = e.message ?: context.getString(R.string.profile_google_failed)
            }
        } else {
            syncStatus = null
            accountDevices = emptyList()
        }
    }

    fun startSignIn() {
        if (connecting) return
        if (!isTv) {
            connecting = true
            message = null
            mobileAuthPurpose = "base"
            mobileAuthLauncher.launch(GoogleAuthorizationActivity.createIntent(
                context, listOf("openid", "email", "profile")
            ))
            return
        }
        job = scope.launch {
            connecting = true
            message = null
            try {
                // A Google profile is already authenticated at this point. Reuse its
                // refresh-backed access token to create the platform account session;
                // do not silently start a second device-code flow.
                val existingGoogleToken = if (signedIn) {
                    withContext(Dispatchers.IO) { GoogleAuth.accessToken(context) }
                } else null

                if (existingGoogleToken != null) {
                    PlatformAccount.signIn(context, existingGoogleToken)
                    com.magickamy.liquid.core.sync.SyncScheduler.enqueue(context)
                    syncStatus = com.magickamy.liquid.core.sync.SyncEngine.status(context)
                    accountDevices = PlatformAccount.devices(context)
                    message = context.getString(R.string.profile_account_connected)
                    tick++
                    onChanged()
                } else {
                    val deviceCode = GoogleAuth.requestCode()
                    code = deviceCode
                    val authorization = GoogleAuth.awaitAuthorization(context, deviceCode)
                    if (authorization != null) {
                        PlatformAccount.signIn(context, authorization.accessToken)
                        ProfileStore.saveGoogle(context, authorization.profile)
                        onChanged()
                        tick++
                        com.magickamy.liquid.core.sync.SyncScheduler.enqueue(context)
                        syncStatus = com.magickamy.liquid.core.sync.SyncEngine.status(context)
                        accountDevices = PlatformAccount.devices(context)
                        message = context.getString(R.string.profile_account_connected)
                        tick++
                    } else {
                        message = context.getString(R.string.profile_google_failed)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                message = e.message ?: context.getString(R.string.profile_google_failed)
            } finally {
                connecting = false
                code = null
            }
        }
    }

    fun startYouTubeAuthorization() {
        if (connecting) return
        if (!isTv) {
            connecting = true
            message = null
            mobileAuthPurpose = "youtube"
            mobileAuthLauncher.launch(GoogleAuthorizationActivity.createIntent(
                context, listOf("openid", "email", "profile", "https://www.googleapis.com/auth/youtube.readonly")
            ))
            return
        }
        job = scope.launch {
            connecting = true
            message = null
            try {
                val deviceCode = GoogleAuth.requestYouTubeCode()
                code = deviceCode
                if (GoogleAuth.awaitYouTubeAuthorization(context, deviceCode)) {
                    message = context.getString(R.string.profile_youtube_connected)
                    tick++
                    onChanged()
                } else {
                    message = context.getString(R.string.profile_youtube_failed)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                message = e.message ?: context.getString(R.string.profile_youtube_failed)
            } finally {
                connecting = false
                code = null
            }
        }
    }

    GlassDialog(onDismiss) {
        Text(stringResource(R.string.profile_title), color = Color.White, fontSize = 24.sp,
            fontWeight = FontWeight.SemiBold)
        val pending = code
        if (signedIn) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(56.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.15f))) {
                    if (googlePicture.isNotBlank()) {
                        AsyncImage(model = googlePicture, contentDescription = googleName,
                            contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize())
                    }
                }
                Spacer(Modifier.width(14.dp))
                Column {
                    Text(googleName, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                    Text(googleEmail, color = Color.White.copy(alpha = 0.7f), fontSize = 14.sp)
                }
            }
            if (pending != null) {
                Text(stringResource(R.string.profile_google_code_hint, pending.verificationUrl),
                    color = Color.White.copy(alpha = 0.85f), fontSize = 15.sp)
                Text(pending.userCode, color = MaterialTheme.colorScheme.primary, fontSize = 34.sp,
                    fontWeight = FontWeight.Bold, letterSpacing = 4.sp, textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth())
                Text(stringResource(R.string.profile_google_waiting), color = Color.White.copy(alpha = 0.7f), fontSize = 14.sp)
                TextButton(onClick = { job?.cancel(); code = null }) { Text(stringResource(R.string.cancel)) }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(if (youtubeAuthorized) R.string.profile_youtube_status_on else R.string.profile_youtube_status_off),
                        color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp, modifier = Modifier.weight(1f))
                    if (!youtubeAuthorized) {
                        TextButton(onClick = { startYouTubeAuthorization() }, enabled = !connecting && (!isTv || GoogleAuth.isConfigured)) {
                            Text(stringResource(if (connecting) R.string.profile_youtube_connecting else R.string.profile_youtube_connect))
                        }
                    }
                }
            }
            if (isTv && !BuildConfig.IS_PLAY) {
                TextButton(onClick = { showHomeDisclosure = true }) {
                    Text(stringResource(R.string.home_button_setup))
                }
            }
            Text(
                stringResource(if (platformSignedIn) R.string.profile_account_connected else R.string.profile_account_not_connected),
                color = Color.White.copy(alpha = 0.7f),
                fontSize = 13.sp
            )
            if (platformSignedIn) {
                val status = syncStatus
                Text(
                    if (status == null) stringResource(R.string.sync_status_loading)
                    else stringResource(
                        R.string.sync_status_summary,
                        status.pendingChanges,
                        status.lastSuccessfulSync?.let { DateFormat.getDateTimeInstance().format(Date(it)) }
                            ?: stringResource(R.string.sync_never)
                    ),
                    color = Color.White.copy(alpha = 0.8f),
                    fontSize = 13.sp
                )
                Text(
                    stringResource(R.string.sync_local_data_notice),
                    color = Color.White.copy(alpha = 0.65f),
                    fontSize = 12.sp
                )
                status?.error?.let { Text(stringResource(R.string.sync_error, it), color = Color(0xFFFF8A80), fontSize = 12.sp) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        if (!syncBusy) {
                            job = scope.launch {
                                syncBusy = true
                                try {
                                    com.magickamy.liquid.core.sync.SyncEngine.synchronize(context)
                                    syncStatus = com.magickamy.liquid.core.sync.SyncEngine.status(context)
                                    message = null
                                } catch (e: Exception) {
                                    message = e.message ?: context.getString(R.string.profile_google_failed)
                                    try {
                                        syncStatus = com.magickamy.liquid.core.sync.SyncEngine.status(context)
                                    } catch (statusError: Exception) {
                                        message = statusError.message ?: message
                                    }
                                } finally {
                                    syncBusy = false
                                }
                            }
                        }
                    }) {
                        Text(stringResource(if (syncBusy) R.string.sync_running else R.string.sync_now))
                    }
                }
                accountDevices.forEach { device ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            device.name ?: device.platform ?: stringResource(R.string.sync_unknown_device),
                            color = Color.White.copy(alpha = 0.85f),
                            fontSize = 12.sp,
                            modifier = Modifier.weight(1f)
                        )
                        if (device.id == com.magickamy.liquid.core.account.DeviceIdentity.get(context)) {
                            Text(stringResource(R.string.sync_this_device), color = Color.White.copy(alpha = 0.55f), fontSize = 11.sp)
                        } else {
                            TextButton(onClick = {
                                job = scope.launch {
                                    try {
                                        PlatformAccount.removeDevice(context, device.id)
                                        accountDevices = accountDevices.filterNot { it.id == device.id }
                                    } catch (e: Exception) {
                                        message = e.message ?: context.getString(R.string.profile_google_failed)
                                    }
                                }
                            }) { Text(stringResource(R.string.sync_remove_device)) }
                        }
                    }
                }
            }
            message?.let {
                Text(it, color = if (platformSignedIn) Color(0xFFB9F6CA) else Color(0xFFFF8A80), fontSize = 13.sp)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (!platformSignedIn && (!isTv || GoogleAuth.isConfigured)) {
                    Button(onClick = { startSignIn() }, enabled = !connecting) {
                        Text(stringResource(if (connecting) R.string.sync_status_loading else R.string.profile_account_connect))
                    }
                }
                Button(onClick = {
                    job = scope.launch {
                        message = null
                        try {
                            if (GoogleAuth.hasYouTube(context)) {
                                if (!GoogleAuth.disconnectYouTube(context)) {
                                    message = "Could not revoke YouTube access. Revoke Liquid from Google Account security settings, then try again."
                                    return@launch
                                }
                                YouTubeFeed.clearLocalData(context)
                            }
                            if (platformSignedIn) PlatformAccount.signOut(context)
                            ProfileStore.signOutGoogle(context)
                            onChanged()
                            tick++
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            message = e.message ?: context.getString(R.string.profile_google_failed)
                        }
                    }
                }) { Text(stringResource(R.string.profile_google_signout)) }
                if (platformSignedIn) {
                    TextButton(onClick = { showDeleteConfirmation = true }, enabled = !connecting && !syncBusy) {
                        Text(stringResource(R.string.profile_delete_account), color = Color(0xFFFF8A80))
                    }
                }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) }
            }
        } else if (pending != null) {
            Text(stringResource(R.string.profile_google_code_hint, pending.verificationUrl),
                color = Color.White.copy(alpha = 0.85f), fontSize = 15.sp)
            Text(pending.userCode, color = MaterialTheme.colorScheme.primary, fontSize = 34.sp,
                fontWeight = FontWeight.Bold, letterSpacing = 4.sp, textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth())
            Text(stringResource(R.string.profile_google_waiting), color = Color.White.copy(alpha = 0.7f), fontSize = 14.sp)
            TextButton(onClick = { job?.cancel(); code = null }) { Text(stringResource(R.string.cancel)) }
        } else {
            Text(stringResource(R.string.profile_hint), color = Color.White.copy(alpha = 0.7f), fontSize = 14.sp)
            if (!isTv || GoogleAuth.isConfigured) {
                Button(onClick = { startSignIn() }) { Text(stringResource(R.string.profile_google_signin)) }
            } else {
                Text(stringResource(R.string.profile_google_not_configured), color = Color(0xFFFFB46B), fontSize = 13.sp)
            }
            message?.let { Text(it, color = Color(0xFFFF8A80), fontSize = 13.sp) }
            if (platformSignedIn) {
                TextButton(onClick = { showDeleteConfirmation = true }, enabled = !connecting) {
                    Text(stringResource(R.string.profile_delete_account), color = Color(0xFFFF8A80))
                }
            }
            if (isTv && !BuildConfig.IS_PLAY) {
                TextButton(onClick = { showHomeDisclosure = true }) {
                    Text(stringResource(R.string.home_button_setup))
                }
            }
            OutlinedTextField(
                value = name, onValueChange = { name = it.take(24) }, singleLine = true,
                label = { Text(stringResource(R.string.profile_name_label)) },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = Color.White, unfocusedTextColor = Color.White,
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                    unfocusedBorderColor = Color.White.copy(alpha = 0.4f),
                    focusedLabelColor = Color.White, unfocusedLabelColor = Color.White.copy(alpha = 0.7f),
                    cursorColor = Color.White),
                modifier = Modifier.fillMaxWidth()
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = {
                    ProfileStore.saveLocalName(context, name)
                    onChanged()
                    onDismiss()
                }) { Text(stringResource(R.string.save)) }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
            }
        }
    }

    if (showDeleteConfirmation) {
        AlertDialog(
            onDismissRequest = { if (!connecting) showDeleteConfirmation = false },
            title = { Text(stringResource(R.string.profile_delete_account_title)) },
            text = { Text(stringResource(R.string.profile_delete_account_message)) },
            confirmButton = {
                TextButton(
                    enabled = !connecting,
                    onClick = {
                        job = scope.launch {
                            connecting = true
                            message = null
                            try {
                                if (GoogleAuth.hasYouTube(context)) {
                                    if (!GoogleAuth.disconnectYouTube(context)) {
                                        message = "Could not revoke YouTube access. Revoke Liquid from Google Account security settings, then try again."
                                        return@launch
                                    }
                                    YouTubeFeed.clearLocalData(context)
                                }
                                PlatformAccount.deleteAccount(context)
                                ProfileStore.signOutGoogle(context)
                                onChanged()
                                tick++
                                message = context.getString(R.string.profile_account_deleted)
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                message = e.message ?: context.getString(R.string.profile_delete_account_failed)
                            } finally {
                                connecting = false
                                showDeleteConfirmation = false
                            }
                        }
                    }
                ) { Text(stringResource(R.string.profile_delete_account), color = Color(0xFFFF8A80)) }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirmation = false }, enabled = !connecting) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }

    if (showHomeDisclosure) {
        AlertDialog(
            onDismissRequest = { showHomeDisclosure = false },
            title = { Text(stringResource(R.string.home_button_disclosure_title)) },
            text = { Text(stringResource(R.string.home_button_disclosure_message)) },
            confirmButton = {
                TextButton(onClick = {
                    showHomeDisclosure = false
                    runCatching {
                        context.startActivity(android.content.Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)
                            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                }) { Text(stringResource(R.string.home_button_open_settings)) }
            },
            dismissButton = {
                TextButton(onClick = { showHomeDisclosure = false }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }
}
