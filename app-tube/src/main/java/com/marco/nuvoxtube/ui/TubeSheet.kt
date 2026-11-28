package com.marco.nuvoxtube

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp

internal val panelColor = Color(0xFF202020)
internal val dialogShape = RoundedCornerShape(24.dp)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TubeSheet(title: String, dismiss: () -> Unit, content: @Composable () -> Unit) {
    ModalBottomSheet(onDismissRequest = dismiss, containerColor = panelColor, contentColor = Color.White,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 12.dp)) {
            Text(title, Modifier.padding(horizontal = 20.dp, vertical = 8.dp), style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

@Composable
internal fun TubeRow(title: String, icon: ImageVector, subtitle: String = "", enabled: Boolean = true,
                     trailing: @Composable (() -> Unit)? = null, action: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(enabled = enabled, onClick = action)
        .heightIn(min = 52.dp).padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Icon(icon, null)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (subtitle.isNotEmpty()) Text(subtitle, color = Color.LightGray, style = MaterialTheme.typography.bodySmall)
        }
        trailing?.invoke()
    }
}

@Composable
internal fun <T> TubeChoiceSheet(title: String, icon: ImageVector, choices: List<T>, current: T,
                                 label: (T) -> String, dismiss: () -> Unit, select: (T) -> Unit) {
    TubeSheet(title, dismiss) {
        choices.forEach { choice ->
            TubeRow(label(choice), icon, trailing = {
                if (choice == current) Icon(Icons.Rounded.Check, "Seleccionado")
            }) {
                select(choice)
                dismiss()
            }
        }
    }
}
