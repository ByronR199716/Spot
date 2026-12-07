package com.marco.nuvox.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LibraryBottomSheet(
    onDismissRequest: () -> Unit,
    containerColor: Color,
    sheetState: SheetState = rememberModalBottomSheetState(),
    dragHandle: @Composable (() -> Unit)? = { BottomSheetDefaults.DragHandle() },
    scrollContent: Boolean = true,
    content: @Composable () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = sheetState,
        containerColor = containerColor,
        dragHandle = dragHandle,
        contentWindowInsets = { WindowInsets.safeDrawing }
    ) {
        val safeDrawing = WindowInsets.safeDrawing
        // Limitar el contenido dentro de la hoja conserva el alto real de la ventana para sus anclajes.
        val boundedContent = Modifier.fillMaxWidth().layout { measurable, constraints ->
            val topClearance = safeDrawing.getTop(this) + 64.dp.roundToPx()
            val reservedHeight = topClearance.coerceAtMost(constraints.maxHeight / 2)
            val placeable = measurable.measure(
                constraints.copy(maxHeight = (constraints.maxHeight - reservedHeight).coerceAtLeast(constraints.minHeight))
            )
            layout(placeable.width, placeable.height) { placeable.placeRelative(0, 0) }
        }
        Box(
            modifier = if (scrollContent) boundedContent.verticalScroll(rememberScrollState()) else boundedContent
        ) {
            content()
        }
    }
}

internal val libraryDialogProperties = DialogProperties(
    usePlatformDefaultWidth = false,
    decorFitsSystemWindows = false
)

@Composable
internal fun libraryDialogModifier(): Modifier = Modifier
    .windowInsetsPadding(WindowInsets.safeDrawing)
    .padding(horizontal = 24.dp, vertical = 16.dp)

@Composable
internal fun LibraryAlertDialog(
    onDismissRequest: () -> Unit,
    title: @Composable () -> Unit,
    text: @Composable () -> Unit,
    confirmButton: @Composable () -> Unit,
    dismissButton: @Composable (() -> Unit)? = null,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    shape: Shape = MaterialTheme.shapes.extraLarge,
    scrollText: Boolean = true
) {
    AlertDialog(
        onDismissRequest = onDismissRequest,
        modifier = libraryDialogModifier(),
        properties = libraryDialogProperties,
        title = title,
        text = {
            Box(if (scrollText) Modifier.verticalScroll(rememberScrollState()) else Modifier) { text() }
        },
        confirmButton = confirmButton,
        dismissButton = dismissButton,
        containerColor = containerColor,
        shape = shape
    )
}
