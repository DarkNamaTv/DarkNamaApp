package com.magickamy.liquid.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.magickamy.liquid.R
import com.magickamy.liquid.utils.GoogleAuth
import com.magickamy.liquid.utils.HomeSettings

/** Chooses where the hero slider's banners come from. */
@Composable
fun BannerSourceDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    var selected by remember { mutableStateOf(HomeSettings.bannerSource(context)) }
    val signedIn = remember { GoogleAuth.hasYouTube(context) }
    val shape = RoundedCornerShape(14.dp)
    val rim = Brush.linearGradient(listOf(Color.White.copy(alpha = 0.45f),
        Color.White.copy(alpha = 0.10f), Color.White.copy(alpha = 0.25f)))

    @Composable
    fun Option(source: HomeSettings.BannerSource, label: Int, needsYouTube: Boolean) {
        val enabled = !needsYouTube || signedIn
        val isSelected = selected == source
        Text(
            (if (isSelected) "●  " else "○  ") + stringResource(label),
            color = if (enabled) Color.White else Color.White.copy(alpha = 0.4f),
            fontSize = 16.sp,
            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                .background(if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.25f) else Color.White.copy(alpha = 0.08f))
                .clickable(enabled = enabled) {
                    HomeSettings.setBannerSource(context, source)
                    selected = source
                }.padding(horizontal = 14.dp, vertical = 12.dp)
        )
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
            Column(
                Modifier.width(560.dp).clip(shape).background(Color(0xFF17110D).copy(alpha = 0.94f))
                    .border(1.dp, rim, shape).padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(stringResource(R.string.settings_banner_source_title), color = Color.White,
                    fontSize = 24.sp, fontWeight = FontWeight.SemiBold)
                Option(HomeSettings.BannerSource.LATEST, R.string.banner_source_latest, false)
                Option(HomeSettings.BannerSource.YOUTUBE_SUGGESTED, R.string.banner_source_youtube, true)
                Option(HomeSettings.BannerSource.YOUTUBE_MUSIC, R.string.banner_source_youtube_music, true)
                Option(HomeSettings.BannerSource.YOUTUBE_SUBSCRIPTIONS, R.string.banner_source_subs, true)
                // Google TV's own suggestions cannot be read by other apps (Android keeps them private).
                Text("○  " + stringResource(R.string.banner_source_googletv), color = Color.White.copy(alpha = 0.35f),
                    fontSize = 16.sp, modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp))
                Text(stringResource(R.string.banner_source_note), color = Color.White.copy(alpha = 0.65f), fontSize = 13.sp)
                if (!signedIn) {
                    Text(stringResource(R.string.banner_source_signin), color = Color(0xFFFFB46B), fontSize = 13.sp)
                }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) }
            }
        }
    }
}
