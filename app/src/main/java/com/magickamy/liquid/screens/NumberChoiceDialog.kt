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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import com.magickamy.liquid.ui.theme.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.magickamy.liquid.R

/**
 * Pick a number from presets or type your own. Used for the slider speed (seconds) and the
 * wallpaper timer (minutes). A preset value of 0 usually means "off / manual".
 */
@Composable
fun NumberChoiceDialog(
    title: String,
    presets: List<Pair<String, Int>>,
    current: Int,
    customHint: String,
    customMin: Int,
    customMax: Int,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    var selected by remember { mutableStateOf(current) }
    var custom by remember { mutableStateOf(if (presets.none { it.second == current }) current.toString() else "") }
    val shape = RoundedCornerShape(14.dp)
    val rim = Brush.linearGradient(listOf(Color.White.copy(alpha = 0.45f),
        Color.White.copy(alpha = 0.10f), Color.White.copy(alpha = 0.25f)))

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
            Column(
                Modifier.width(560.dp).clip(shape).background(Color(0xFF17110D).copy(alpha = 0.95f))
                    .border(1.dp, rim, shape).padding(24.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(title, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.SemiBold)
                presets.forEach { (label, value) ->
                    val isSelected = selected == value
                    Text(
                        (if (isSelected) "●  " else "○  ") + label,
                        color = Color.White, fontSize = 16.sp,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                            .background(if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)
                                else Color.White.copy(alpha = 0.08f))
                            .clickable { selected = value; onSelect(value) }
                            .padding(horizontal = 14.dp, vertical = 11.dp)
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = custom, onValueChange = { custom = it.filter(Char::isDigit).take(5) },
                        singleLine = true,
                        label = { Text(customHint) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = Color.White, unfocusedTextColor = Color.White,
                            focusedBorderColor = MaterialTheme.colorScheme.primary,
                            unfocusedBorderColor = Color.White.copy(alpha = 0.4f),
                            focusedLabelColor = Color.White, unfocusedLabelColor = Color.White.copy(alpha = 0.7f),
                            cursorColor = Color.White),
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        enabled = custom.toIntOrNull() != null,
                        onClick = {
                            val typed = custom.toIntOrNull()
                            if (typed != null) {
                                val value = typed.coerceIn(customMin, customMax)
                                selected = value
                                onSelect(value)
                                onDismiss()
                            }
                        }
                    ) { Text(stringResource(R.string.save)) }
                }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) }
            }
        }
    }
}
