package com.magickamy.liquid.navigation

import com.magickamy.liquid.audio.collectNowPlaying
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import com.magickamy.liquid.ui.theme.LocalVisualStyle
import com.magickamy.liquid.ui.theme.VisualStyle
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.magickamy.liquid.audio.AudioPlayerViewModel
import androidx.navigation.NavController
import androidx.navigation.compose.currentBackStackEntryAsState
import com.magickamy.liquid.components.tvFocusBorder
import com.magickamy.liquid.ui.theme.Liqueed
import com.magickamy.liquid.ui.theme.chromeContainerColor
import com.magickamy.liquid.ui.theme.liqueedSurface
import com.magickamy.liquid.ui.theme.glassChrome

/** D-pad edge navigation enters this rail; pressing toward content returns to the last control. */
@Composable
fun SidebarNavigation(
    navController: NavController,
    selectedItemRequester: FocusRequester,
    onEnterContent: () -> Unit
) {
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route
    val selectedSection = AppScreens.sectionForRoute(currentRoute)
    val liquid = LocalVisualStyle.current == VisualStyle.LIQUID_GLASS
    val towardsContent = if (LocalLayoutDirection.current == LayoutDirection.Ltr)
        Key.DirectionRight else Key.DirectionLeft

    NavigationRail(
        modifier = Modifier.fillMaxHeight().width(112.dp)
            .padding(top = 24.dp, bottom = 24.dp)
            .then(if (liquid) Modifier.liqueedSurface(
                RoundedCornerShape(topEnd = 30.dp, bottomEnd = 30.dp), Liqueed.Default)
            else Modifier.glassChrome(RoundedCornerShape(topEnd = 18.dp, bottomEnd = 18.dp))),
        containerColor = if (liquid) Color.Transparent else chromeContainerColor(),
        header = { Spacer(Modifier.height(8.dp)) }
    ) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            AppScreens.sidebarScreens.forEach { screen ->
                val selected = selectedSection == screen
                val scale by animateFloatAsState(if (selected) 1.06f else 1f,
                    animationSpec = if (liquid) spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessLow)
                        else tween(200), label = "tvRailScale")
                val tint by animateColorAsState(
                    if (selected && liquid) Color.White
                    else if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    animationSpec = tween(200), label = "tvRailTint")
                NavigationRailItem(
                    modifier = (if (selected) Modifier.focusRequester(selectedItemRequester) else Modifier)
                        .onPreviewKeyEvent { event ->
                            if (event.type == KeyEventType.KeyDown && event.key == towardsContent) {
                                onEnterContent()
                                true
                            } else false
                        }
                        .tvFocusBorder(RoundedCornerShape(16.dp)),
                    selected = selected,
                    onClick = {
                        if (currentRoute == screen.route) {
                            onEnterContent()
                        } else {
                            navController.navigate(screen.route) {
                                launchSingleTop = true
                                restoreState = true
                                // Home is the TV root; splash was removed from the stack.
                                popUpTo(AppScreens.Home.route) { saveState = true }
                            }
                        }
                    },
                    icon = {
                        // Liquid Glass: the selected item sits in a glowing glass pill.
                        val pill = RoundedCornerShape(22.dp)
                        Column(horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.width(100.dp).scale(scale).then(
                                if (liquid && selected) Modifier
                                    .liqueedSurface(pill, Liqueed.accent(MaterialTheme.colorScheme.primary, 0.55f), shadow = false)
                                    .padding(vertical = 6.dp)
                                else Modifier)) {
                            Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                                if (selected && !liquid) Surface(Modifier.size(44.dp), shape = CircleShape,
                                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.17f)) {}
                                // The selected icon sits on a translucent accent disc;
                                // primary-on-primary loses contrast for dark palette choices.
                                Icon(screen.icon ?: Icons.Default.Movie,
                                    contentDescription = null,
                                    tint = if (selected) MaterialTheme.colorScheme.onSurface else tint,
                                    modifier = Modifier.size(28.dp))
                            }
                            Text(stringResource(screen.resourceId), color = tint,
                                fontSize = 14.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1, textAlign = TextAlign.Center)
                        }
                    },
                    label = null,
                    colors = NavigationRailItemDefaults.colors(
                        selectedIconColor = MaterialTheme.colorScheme.primary,
                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        indicatorColor = Color.Transparent)
                )
            }
        }
        MiniAudioRailCapsule()
    }
}

@Composable
private fun MiniAudioRailCapsule() {
    val player: AudioPlayerViewModel = viewModel()
    val state by player.collectNowPlaying()
    if (state.currentMediaId == null) return
    Row(
        modifier = Modifier.width(96.dp).padding(horizontal = 4.dp)
            .liqueedSurface(RoundedCornerShape(22.dp), Liqueed.Frosted)
            .padding(6.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (state.artworkUri.isNullOrBlank()) {
            Box(Modifier.size(34.dp).clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
                Icon(Icons.Default.MusicNote, contentDescription = null, modifier = Modifier.size(18.dp))
            }
        } else {
            AsyncImage(model = state.artworkUri, contentDescription = null,
                modifier = Modifier.size(34.dp).clip(RoundedCornerShape(10.dp)), contentScale = ContentScale.Crop)
        }
        IconButton(onClick = player::togglePlayPause, modifier = Modifier.size(34.dp)) {
            Icon(if (state.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                contentDescription = null, modifier = Modifier.size(20.dp))
        }
    }
}
