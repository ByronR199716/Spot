package com.marco.nuvox.ui

import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.marco.nuvox.R

@Composable
internal fun LauncherIconSelector(accent: Color) {
    val context = LocalContext.current
    var selected by remember { mutableStateOf(LauncherIcon.current(context)) }
    val preview = mapOf(
        LauncherIcon.ORIGINAL to (R.drawable.ic_launcher_foreground to Color(0xFF3DDC84)),
        LauncherIcon.CINTA to (R.drawable.ic_logo_cinta to Color(0xFF087A4B)),
        LauncherIcon.ANILLOS to (R.drawable.ic_logo_anillos to Color(0xFF086447)),
        LauncherIcon.ONDAS to (R.drawable.ic_logo_ondas to Color(0xFF07132F))
    )

    Row(
        Modifier.horizontalScroll(rememberScrollState()).selectableGroup().padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        LauncherIcon.entries.forEach { icon ->
            val (drawable, background) = preview.getValue(icon)
            val isSelected = icon == selected
            val shape = RoundedCornerShape(14.dp)
            Column(
                Modifier
                    .clip(shape)
                    .background(if (isSelected) accent.copy(alpha = 0.13f) else Color.White.copy(alpha = 0.04f))
                    .border(1.dp, if (isSelected) accent else Color.White.copy(alpha = 0.12f), shape)
                    .selectable(selected = isSelected, role = Role.RadioButton) {
                        if (LauncherIcon.select(context, icon)) selected = icon
                        else Toast.makeText(context, "No se pudo cambiar el ícono", Toast.LENGTH_SHORT).show()
                    }
                    .padding(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Image(
                    painter = painterResource(drawable),
                    contentDescription = null,
                    modifier = Modifier.size(58.dp).clip(RoundedCornerShape(13.dp)).background(background)
                )
                Text(icon.label, color = if (isSelected) accent else Color.White, fontWeight = FontWeight.Medium)
            }
        }
    }
}
