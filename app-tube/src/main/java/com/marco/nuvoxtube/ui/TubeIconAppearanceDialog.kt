package com.marco.nuvoxtube

import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

@Composable
internal fun TubeIconAppearanceDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    var selected by remember { mutableStateOf(LauncherIcon.current(context)) }
    val preview = mapOf(
        LauncherIcon.ORIGINAL to (R.drawable.ic_launcher_foreground to Color(0xFF3DDC84)),
        LauncherIcon.CINTA to (R.drawable.ic_logo_cinta to Color(0xFFC90E35)),
        LauncherIcon.ANILLOS to (R.drawable.ic_logo_anillos to Color(0xFF550A70)),
        LauncherIcon.ONDAS to (R.drawable.ic_logo_ondas to Color(0xFF07132F))
    )
    AlertDialog(
        shape = dialogShape, containerColor = panelColor, titleContentColor = Color.White, textContentColor = Color.LightGray,
        onDismissRequest = onDismiss,
        title = { Text("Apariencia") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Ícono de la app")
                Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    LauncherIcon.entries.toList().chunked(2).forEach { options ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            options.forEach { icon ->
                                val (drawable, background) = preview.getValue(icon)
                                val isSelected = selected == icon
                                val shape = RoundedCornerShape(12.dp)
                                Column(
                                    Modifier.weight(1f).clip(shape)
                                        .background(if (isSelected) Color(0x33FF0033) else Color(0xFF242424))
                                        .border(1.dp, if (isSelected) Color(0xFFFF0033) else Color.DarkGray, shape)
                                        .selectable(selected = isSelected, role = Role.RadioButton) {
                                            if (LauncherIcon.select(context, icon)) selected = icon
                                            else Toast.makeText(context, "No se pudo cambiar el ícono", Toast.LENGTH_SHORT).show()
                                        }
                                        .padding(8.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Image(
                                        painter = painterResource(drawable),
                                        contentDescription = null,
                                        modifier = Modifier.size(56.dp).clip(RoundedCornerShape(12.dp)).background(background)
                                    )
                                    Text(icon.label, color = if (isSelected) Color(0xFFFF4266) else Color.White)
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Listo") } }
    )
}
