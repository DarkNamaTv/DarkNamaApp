package com.magickamy.liquid.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Podcasts
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import coil.compose.AsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.magickamy.liquid.auth.GoogleAuthorizationActivity
import com.magickamy.liquid.navigation.AppScreens
import com.magickamy.liquid.utils.DeviceUtils
import com.magickamy.liquid.utils.GoogleAuth
import com.magickamy.liquid.utils.HomeSettings
import com.magickamy.liquid.utils.ProfileStore
import com.magickamy.liquid.utils.GoogleDeviceCode
import com.magickamy.liquid.utils.YouTubeFeed
import com.magickamy.liquid.utils.YouTubeVideo
import kotlinx.coroutines.launch

@Composable
fun PlayHomeScreen(navController: NavController) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isTv = remember(context) { DeviceUtils.isTv(context) }
    var connected by remember { mutableStateOf(GoogleAuth.hasYouTube(context)) }
    var deviceCode by remember { mutableStateOf<GoogleDeviceCode?>(null) }
    var connecting by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var popular by remember { mutableStateOf<List<YouTubeVideo>>(emptyList()) }
    var subscriptions by remember { mutableStateOf<List<YouTubeVideo>>(emptyList()) }
    var bannerSource by remember { mutableStateOf(HomeSettings.bannerSource(context)) }
    var showProfile by remember { mutableStateOf(false) }
    val mobileYouTubeLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val token = result.data?.getStringExtra(GoogleAuthorizationActivity.EXTRA_ACCESS_TOKEN)
        val granted = result.data?.getStringArrayExtra(GoogleAuthorizationActivity.EXTRA_GRANTED_SCOPES)?.toSet().orEmpty()
        if (result.resultCode == android.app.Activity.RESULT_OK && !token.isNullOrBlank() &&
            granted.contains("https://www.googleapis.com/auth/youtube.readonly")) {
            scope.launch {
                try {
                    val profile = GoogleAuth.mobileProfile(token)
                        ?: error("Google did not return your profile.")
                    ProfileStore.saveGoogle(context, profile)
                    GoogleAuth.acceptMobileYouTubeAuthorization(context, token)
                    connected = true
                    status = null
                } catch (e: Exception) {
                    status = e.message ?: "YouTube authorization was not completed."
                } finally {
                    connecting = false
                }
            }
        } else {
            connected = GoogleAuth.hasYouTube(context)
            status = result.data?.getStringExtra(GoogleAuthorizationActivity.EXTRA_ERROR)
                ?: "YouTube authorization was not completed."
            connecting = false
        }
    }
    val featuredVideos = if (bannerSource == HomeSettings.BannerSource.YOUTUBE_SUBSCRIPTIONS)
        subscriptions else popular

    LaunchedEffect(GoogleAuth.youtubeGrantVersion, connected) {
        connected = GoogleAuth.hasYouTube(context)
        if (connected) {
            popular = YouTubeFeed.trending(context)
            subscriptions = YouTubeFeed.subscriptions(context)
        } else {
            popular = emptyList()
            subscriptions = emptyList()
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        item {
            Column {
                Text("Liquid", style = MaterialTheme.typography.displaySmall)
                Text("Your personal audio library", style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(onClick = { navController.navigate(AppScreens.Podcasts.route) }) {
                        androidx.compose.material3.Icon(Icons.Default.Podcasts, contentDescription = null)
                        Text(" Podcasts and music")
                    }
                    OutlinedButton(onClick = { navController.navigate(AppScreens.Settings.route) }) {
                        androidx.compose.material3.Icon(Icons.Default.Settings, contentDescription = null)
                        Text(" Settings")
                    }
                }
                OutlinedButton(onClick = { showProfile = true }, modifier = Modifier.fillMaxWidth()) {
                    Text("Account & Sync")
                }
            }
        }

        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("YouTube", style = MaterialTheme.typography.titleLarge)
                    Text(
                        if (connected) "Your YouTube account is connected. Videos open in the official YouTube app."
                        else "Connect your YouTube account to browse popular videos and the latest uploads from your subscriptions.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (!connected) {
                        Button(
                            enabled = (!isTv || GoogleAuth.isConfigured) && !connecting,
                            onClick = {
                                status = null
                                if (isTv) {
                                    scope.launch {
                                        connecting = true
                                        try {
                                            deviceCode = GoogleAuth.requestYouTubeCode()
                                        } catch (e: Exception) {
                                            status = e.message ?: "Could not start YouTube authorization."
                                        } finally {
                                            connecting = false
                                        }
                                    }
                                } else {
                                    connecting = true
                                    mobileYouTubeLauncher.launch(
                                        GoogleAuthorizationActivity.createIntent(
                                            context, listOf("openid", "email", "profile", "https://www.googleapis.com/auth/youtube.readonly")
                                        )
                                    )
                                }
                            }
                        ) { Text(if (connecting) "Connecting…" else "Connect YouTube account") }
                        if (isTv && !GoogleAuth.isConfigured) {
                            Text("Google OAuth is not configured in this build.",
                                color = MaterialTheme.colorScheme.error)
                        }
                    } else {
                        Text(
                            "Disconnecting revokes Liquid's Google authorization grants, not only YouTube. You may need to authorize Google features again.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall
                        )
                        OutlinedButton(
                            enabled = !connecting,
                            onClick = {
                                scope.launch {
                                    connecting = true
                                    status = null
                                    val revoked = GoogleAuth.disconnectYouTube(context)
                                    if (revoked) {
                                        YouTubeFeed.clearLocalData(context)
                                        connected = false
                                        popular = emptyList()
                                        subscriptions = emptyList()
                                    } else {
                                        status = "Could not revoke YouTube access. Check your connection and try again, or revoke Liquid in your Google Account security settings."
                                    }
                                    connecting = false
                                }
                            }
                        ) { Text(if (connecting) "Disconnecting…" else "Disconnect YouTube") }
                    }
                    status?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            }
        }

        if (connected) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("YouTube banner source", style = MaterialTheme.typography.titleMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = {
                            bannerSource = HomeSettings.BannerSource.YOUTUBE_SUGGESTED
                            HomeSettings.setBannerSource(context, HomeSettings.BannerSource.YOUTUBE_SUGGESTED)
                        }) { Text(if (bannerSource == HomeSettings.BannerSource.YOUTUBE_SUGGESTED) "• Popular" else "Popular") }
                        TextButton(onClick = {
                            bannerSource = HomeSettings.BannerSource.YOUTUBE_SUBSCRIPTIONS
                            HomeSettings.setBannerSource(context, HomeSettings.BannerSource.YOUTUBE_SUBSCRIPTIONS)
                        }) { Text(if (bannerSource == HomeSettings.BannerSource.YOUTUBE_SUBSCRIPTIONS) "• Subscriptions" else "Subscriptions") }
                    }
                }
            }
        }
        if (connected && featuredVideos.isNotEmpty()) {
            item {
                val featured = featuredVideos.first()
                Card(Modifier.fillMaxWidth().clickable { YouTubeFeed.open(context, featured) }) {
                    Column {
                        AsyncImage(model = uncachedYouTubeThumbnail(featured.thumbnail), contentDescription = null,
                            modifier = Modifier.fillMaxWidth().height(190.dp), contentScale = ContentScale.Crop)
                        Column(Modifier.padding(16.dp)) {
                            Text("Popular on YouTube", style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary)
                            Text(featured.title, style = MaterialTheme.typography.titleLarge,
                                maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(featured.channel, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            item { YouTubeVideoRow("Popular videos", popular) { YouTubeFeed.open(context, it) } }
        }
        if (connected && subscriptions.isNotEmpty()) {
            item { YouTubeVideoRow("Latest from your subscriptions", subscriptions) { YouTubeFeed.open(context, it) } }
        }
        if (connected && popular.isEmpty() && subscriptions.isEmpty()) {
            item { Text("No YouTube videos are available right now. Check your connection or refresh later.") }
        }
    }

    if (showProfile) {
        ProfileDialog(
            onChanged = {
                connected = GoogleAuth.hasYouTube(context)
                if (connected) {
                    scope.launch {
                        popular = YouTubeFeed.trending(context)
                        subscriptions = YouTubeFeed.subscriptions(context)
                    }
                } else {
                    popular = emptyList()
                    subscriptions = emptyList()
                }
            },
            onDismiss = { showProfile = false }
        )
    }

    deviceCode?.let { code ->
        AlertDialog(
            onDismissRequest = { deviceCode = null },
            title = { Text("Connect YouTube") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Open the Google device authorization page and enter this code:")
                    Text(code.userCode, style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.primary)
                    Text(code.verificationUrl)
                    Text("Keep Liquid open while authorization completes.")
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(code.verificationUrl))
                    context.startActivity(intent)
                    scope.launch {
                        connecting = true
                        val authorized = try { GoogleAuth.awaitYouTubeAuthorization(context, code) }
                            catch (_: Exception) { false }
                        connecting = false
                        deviceCode = null
                        connected = authorized
                        status = if (authorized) null else "YouTube authorization was not completed."
                    }
                }) { Text("Open Google and continue") }
            },
            dismissButton = { TextButton(onClick = { deviceCode = null }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun uncachedYouTubeThumbnail(url: String): ImageRequest {
    val context = LocalContext.current
    return remember(url) {
        ImageRequest.Builder(context)
            .data(url)
            .diskCachePolicy(CachePolicy.DISABLED)
            .memoryCachePolicy(CachePolicy.DISABLED)
            .build()
    }
}

@Composable
private fun YouTubeVideoRow(
    title: String,
    videos: List<YouTubeVideo>,
    onOpen: (YouTubeVideo) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(title, style = MaterialTheme.typography.titleLarge)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(videos, key = { it.id }) { video ->
                Card(
                    modifier = Modifier.size(width = 220.dp, height = 190.dp)
                        .clickable { onOpen(video) }
                ) {
                    Column {
                        AsyncImage(model = uncachedYouTubeThumbnail(video.thumbnail), contentDescription = null,
                            modifier = Modifier.fillMaxWidth().height(124.dp), contentScale = ContentScale.Crop)
                        Column(Modifier.padding(10.dp)) {
                            Text(video.title, maxLines = 2, overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.titleSmall)
                            Text(video.channel, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PlaySettingsScreen(navController: NavController) {
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Settings", style = MaterialTheme.typography.headlineMedium)
        Button(onClick = { navController.navigate(AppScreens.ThemeSettings.route) },
            modifier = Modifier.fillMaxWidth()) { Text("Appearance") }
        Button(onClick = { navController.navigate(AppScreens.LiqueedSettings.route) },
            modifier = Modifier.fillMaxWidth()) { Text("Liqueed") }
        Button(onClick = { navController.navigate(AppScreens.FontSettings.route) },
            modifier = Modifier.fillMaxWidth()) { Text("Fonts") }
        Button(onClick = { navController.navigate(AppScreens.About.route) },
            modifier = Modifier.fillMaxWidth()) { Text("About Liquid") }
    }
}
