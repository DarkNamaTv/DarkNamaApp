package com.magickamy.liquid.screens

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import com.magickamy.liquid.ui.theme.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.magickamy.liquid.R
import com.magickamy.liquid.utils.HomeAppControl

/** Makes DarkNama the TV's home screen, and shows whether it currently is. */
@Composable
fun HomeAppDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    var tick by remember { mutableIntStateOf(0) }
    // Re-check after returning from the TV's settings.
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) tick++
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    val isDefault = remember(tick) { HomeAppControl.isDefaultHome(context) }
    val buttonOn = remember(tick) { HomeAppControl.isHomeButtonEnabled(context) }

    fun openHomeSettings() {
        if (!HomeAppControl.openHomeSettings(context)) {
            Toast.makeText(context, R.string.home_app_not_offered, Toast.LENGTH_LONG).show()
        }
    }
    val roleLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        tick++
        if (!HomeAppControl.isDefaultHome(context)) openHomeSettings()
    }

    val shape = RoundedCornerShape(14.dp)
    val rim = Brush.linearGradient(listOf(Color.White.copy(alpha = 0.45f),
        Color.White.copy(alpha = 0.10f), Color.White.copy(alpha = 0.25f)))
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
            Column(
                Modifier.width(560.dp).clip(shape).background(Color(0xFF17110D).copy(alpha = 0.94f))
                    .border(1.dp, rim, shape).verticalScroll(rememberScrollState()).padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(stringResource(R.string.home_app_title), color = Color.White,
                    fontSize = 24.sp, fontWeight = FontWeight.SemiBold)
                Text(stringResource(when {
                    isDefault -> R.string.home_app_status_default
                    buttonOn -> R.string.home_app_status_button
                    else -> R.string.home_app_status_off
                }), color = if (isDefault || buttonOn) Color(0xFFB9F6CA) else Color(0xFFFFB46B), fontSize = 15.sp)

                Button(onClick = {
                    val request = HomeAppControl.roleRequest(context)
                    if (request != null) roleLauncher.launch(request) else openHomeSettings()
                }) { Text(stringResource(R.string.home_app_set_default)) }

                Button(onClick = {
                    Toast.makeText(context, R.string.home_app_button_hint, Toast.LENGTH_LONG).show()
                    HomeAppControl.openAccessibilitySettings(context)
                }) { Text(stringResource(R.string.home_app_button_override)) }

                Text(stringResource(R.string.home_app_note), color = Color.White.copy(alpha = 0.65f), fontSize = 13.sp)
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) }
            }
        }
    }
}
