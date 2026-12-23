package com.magickamy.liquid.navigation

import com.magickamy.liquid.audio.collectNowPlaying
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import com.magickamy.liquid.R
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.Image
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.magickamy.liquid.audio.AudioPlayerViewModel
import androidx.navigation.NavController
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.currentBackStackEntryAsState
import com.magickamy.liquid.components.settingsFocusBorder
import com.magickamy.liquid.ui.theme.Liqueed
import com.magickamy.liquid.ui.theme.LocalVisualStyle
import com.magickamy.liquid.ui.theme.liqueedSurface
import com.magickamy.liquid.ui.theme.VisualStyle
import com.magickamy.liquid.ui.theme.chromeContainerColor
import com.magickamy.liquid.ui.theme.contrastingOver
import com.magickamy.liquid.ui.theme.glassChrome

/**
 * A small floating capsule: icons only, the Liquid droplet as the Home button. Roughly a quarter
 * of the old bar's width, so it takes almost no room on a landscape phone.
 */
@Composable
fun BottomNavigationBar(navController: NavController) {
    val entry by navController.currentBackStackEntryAsState()
    val currentRoute = entry?.destination?.route
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(50)

    Column(
        modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(top = 2.dp, bottom = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        MiniAudioCapsule(navController)
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val liquid = LocalVisualStyle.current == VisualStyle.LIQUID_GLASS
        Surface(
            modifier = if (liquid) Modifier.fillMaxWidth().liqueedSurface(shape, Liqueed.Default.copy(elevation = 14.dp))
                else Modifier.fillMaxWidth().glassChrome(shape),
            shape = shape, color = if (liquid) Color.Transparent else chromeContainerColor()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                AppScreens.bottomBarScreens.filter { it.showBottomBar }.forEach { screen ->
                    val selected = currentRoute == screen.route
                    val interaction = remember(screen.route) { MutableInteractionSource() }
                    val focused by interaction.collectIsFocusedAsState()
                    val pill by animateColorAsState(
                        if (selected && !liquid) Color.White.copy(alpha = 0.20f) else Color.Transparent,
                        animationSpec = tween(180), label = "nav-pill")
                    val tint by animateColorAsState(
                        if (selected) colors.primary else colors.onSurfaceVariant,
                        animationSpec = tween(180), label = "nav-tint")
                    Box(
                        Modifier.size(38.dp).settingsFocusBorder(focused, CircleShape).clip(CircleShape)
                            .background(pill, CircleShape)
                            // Liqueed: the current page is a tinted glass pill inside the capsule.
                            .then(if (selected && liquid)
                                Modifier.liqueedSurface(CircleShape, Liqueed.accent(colors.primary, 0.45f), shadow = false)
                            else Modifier)
                            .selectable(selected = selected, interactionSource = interaction,
                                indication = null, role = Role.Tab) {
                                if (!selected) navController.navigate(screen.route) {
                                    launchSingleTop = true
                                    restoreState = true
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = true
                                    }
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        if (screen == AppScreens.Home) {
                            Image(painter = painterResource(R.drawable.splash_logo),
                                contentDescription = stringResource(screen.resourceId),
                                modifier = Modifier.size(if (selected) 24.dp else 21.dp))
                        } else {
                            Icon(screen.icon ?: Icons.Default.Movie, contentDescription = stringResource(screen.resourceId),
                                tint = tint, modifier = Modifier.size(21.dp))
                        }
                    }
                }
            }
        }
        }
    }
}


@Composable
fun MiniAudioCapsule(navController: NavController) {
    val entry by navController.currentBackStackEntryAsState()
    val player: AudioPlayerViewModel = viewModel()
    val state by player.collectNowPlaying()
    if (state.currentMediaId == null || entry?.destination?.route == AppScreens.AudioPlayer.route) return

    Row(
        modifier = Modifier.fillMaxWidth()
            .liqueedSurface(RoundedCornerShape(24.dp), Liqueed.Frosted)
            .clickable { navController.navigate(AppScreens.AudioPlayer.route) }
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (state.artworkUri.isNullOrBlank()) {
            Box(Modifier.size(42.dp).clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
                Icon(Icons.Default.MusicNote, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            AsyncImage(model = state.artworkUri, contentDescription = null,
                modifier = Modifier.size(42.dp).clip(RoundedCornerShape(12.dp)),
                contentScale = ContentScale.Crop)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(state.title.ifBlank { stringResource(R.string.audio_now_playing) },
                style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(state.artist.ifBlank { state.album }, style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        IconButton(onClick = player::togglePlayPause, modifier = Modifier.size(42.dp)) {
            Icon(if (state.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                contentDescription = stringResource(if (state.isPlaying) R.string.audio_pause else R.string.audio_play),
                tint = MaterialTheme.colorScheme.onSurface)
        }
    }
}
