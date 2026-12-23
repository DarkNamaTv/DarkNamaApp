package com.magickamy.liquid.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Icon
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
import com.magickamy.liquid.utils.HomeSettings

/** Move the Home rows up or down. The top bar and the hero slider stay where they are. */
@Composable
fun HomeLayoutDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    var order by remember { mutableStateOf(HomeSettings.rowOrder(context)) }
    val shape = RoundedCornerShape(14.dp)
    val rim = Brush.linearGradient(listOf(Color.White.copy(alpha = 0.45f),
        Color.White.copy(alpha = 0.10f), Color.White.copy(alpha = 0.25f)))

    fun move(index: Int, delta: Int) {
        val target = index + delta
        if (target !in order.indices) return
        val list = order.toMutableList()
        list.add(target, list.removeAt(index))
        order = list
        HomeSettings.setRowOrder(context, list)
    }

    @Composable
    fun Arrow(up: Boolean, enabled: Boolean, onClick: () -> Unit) {
        Box(
            Modifier.size(44.dp).clip(RoundedCornerShape(10.dp))
                .background(Color.White.copy(alpha = if (enabled) 0.14f else 0.05f))
                .clickable(enabled = enabled, onClick = onClick),
            contentAlignment = Alignment.Center
        ) {
            Icon(if (up) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                contentDescription = null, tint = Color.White.copy(alpha = if (enabled) 1f else 0.3f))
        }
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
            Column(
                Modifier.width(520.dp).clip(shape).background(Color(0xFF17110D).copy(alpha = 0.95f))
                    .border(1.dp, rim, shape).padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(stringResource(R.string.layout_title), color = Color.White, fontSize = 24.sp,
                    fontWeight = FontWeight.SemiBold)
                Text(stringResource(R.string.layout_hint), color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp)
                order.forEachIndexed { index, row ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                            .background(Color.White.copy(alpha = 0.08f)).padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(stringResource(when (row) {
                            HomeSettings.ROW_CONTINUE -> R.string.home_continue_watching
                            HomeSettings.ROW_NEW -> R.string.home_new_releases
                            HomeSettings.ROW_YOUTUBE -> R.string.layout_row_youtube
                            else -> R.string.home_apps
                        }), color = Color.White, fontSize = 17.sp, modifier = Modifier.weight(1f))
                        Arrow(up = true, enabled = index > 0) { move(index, -1) }
                        Arrow(up = false, enabled = index < order.lastIndex) { move(index, 1) }
                    }
                }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) }
            }
        }
    }
}
