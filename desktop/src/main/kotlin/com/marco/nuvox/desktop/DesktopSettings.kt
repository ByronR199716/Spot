package com.marco.nuvox.desktop

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.res.loadImageBitmap
import androidx.compose.ui.res.useResource
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.marco.nuvox.data.LibraryBackup
import com.marco.nuvox.data.LibraryImportResult
import kotlinx.coroutines.*
import java.awt.FileDialog
import java.awt.Frame
import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

internal fun readDesktopPalette(file: File): DesktopPalette {
    val id = runCatching { file.readText().trim() }.getOrNull()
    return desktopPalettes.firstOrNull { it.id == id } ?: desktopPalettes.first()
}

internal fun saveDesktopPalette(file: File, palette: DesktopPalette): Boolean = runCatching {
    val temporary = Files.createTempFile(file.absoluteFile.parentFile.toPath(), "nuvox-theme-", ".tmp")
    try {
        temporary.toFile().writeText(palette.id)
        try {
            Files.move(temporary, file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(temporary, file.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    } finally {
        runCatching { Files.deleteIfExists(temporary) }
    }
}.isSuccess

@Composable
internal fun DesktopSettings(
    dir: File,
    presets: List<String>,
    preset: String?,
    selectedPalette: DesktopPalette,
    paletteError: Boolean,
    onPalette: (DesktopPalette) -> Unit,
    selectedLogo: DesktopLogo,
    logoError: Boolean,
    onLogo: (DesktopLogo) -> Unit,
    onPreset: (String?) -> Unit
) {
    val scope = rememberCoroutineScope()
    var menu by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var overwrite by remember { mutableStateOf<File?>(null) }
    fun transfer(file: File, export: Boolean) {
        busy = true
        scope.launch {
            try {
                message = withContext(Dispatchers.IO) {
                    if (export) {
                        val tmp = File.createTempFile("nuvox-", ".tmp", file.absoluteFile.parentFile)
                        try {
                            tmp.writeText(LibraryBackup.exportLibrary(dir))
                            Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
                        } finally { tmp.delete() }
                        "Copia guardada en ${file.name}."
                    } else {
                        val downloadsDir = File(dir.parentFile, "downloads")
                        when (val result = LibraryBackup.importLibrary(dir, file.readText(), downloadsDir)) {
                            is LibraryImportResult.Success -> result.summary()
                            is LibraryImportResult.Error -> result.message
                        }
                    }
                }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { message = "No se pudo procesar la copia: ${e.localizedMessage.orEmpty()}" }
            finally { busy = false }
        }
    }
    fun choose(export: Boolean) {
        val dialog = FileDialog(null as Frame?, if (export) "Guardar biblioteca" else "Importar biblioteca",
            if (export) FileDialog.SAVE else FileDialog.LOAD)
        val file = try {
            dialog.file = if (export) "Nuvox-biblioteca.json" else "*.json"
            dialog.isVisible = true
            dialog.files.firstOrNull()
        } finally { dialog.dispose() } ?: return
        if (export && file.exists()) overwrite = file else transfer(file, export)
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Ajustes", style = MaterialTheme.typography.headlineMedium)
        Text("Apariencia", style = MaterialTheme.typography.titleMedium)
        BoxWithConstraints(Modifier.fillMaxWidth().selectableGroup()) {
            if (maxWidth >= 430.dp) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    desktopPalettes.forEach { palette ->
                        PaletteOption(palette, palette == selectedPalette, Modifier.weight(1f)) { onPalette(palette) }
                    }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    desktopPalettes.forEach { palette ->
                        PaletteOption(palette, palette == selectedPalette, Modifier.fillMaxWidth()) { onPalette(palette) }
                    }
                }
            }
        }
        if (paletteError) {
            Text("No se pudo guardar el estilo en esta PC.", color = MaterialTheme.colorScheme.error)
        }
        Text("Ícono de la ventana", style = MaterialTheme.typography.titleMedium)
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            DesktopLogo.entries.forEach { logo ->
                val selected = logo == selectedLogo
                val shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp)
                Column(
                    Modifier.clip(shape).background(MaterialTheme.colorScheme.surfaceVariant)
                        .border(1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline, shape)
                        .selectable(selected = selected, role = Role.RadioButton) { onLogo(logo) }
                        .padding(10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Image(BitmapPainter(useResource(logo.resource, ::loadImageBitmap)), null, Modifier.size(52.dp))
                    Text(logo.label)
                }
            }
        }
        if (logoError) Text("No se pudo guardar el ícono en esta PC.", color = MaterialTheme.colorScheme.error)
        HorizontalDivider()
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Omitir segmentos con SponsorBlock", modifier = Modifier.weight(1f))
            Switch(DesktopSponsorBlock.enabled, { enabled ->
                try {
                    DesktopSponsorBlock.updateEnabled(enabled)
                } catch (_: java.io.IOException) {
                    message = "No se pudo guardar el ajuste de SponsorBlock."
                }
            })
        }
        Text("Ecualizador de música", style = MaterialTheme.typography.titleMedium)
        Box {
            OutlinedButton(onClick = { menu = true }, enabled = presets.isNotEmpty()) {
                Text(if (presets.isEmpty()) "VLC no disponible" else preset ?: "Desactivado")
            }
            DropdownMenu(menu, { menu = false }) {
                (listOf<String?>(null) + presets).forEach { name ->
                    DropdownMenuItem({ Text(name ?: "Desactivado") }, { menu = false; onPreset(name) })
                }
            }
        }
        HorizontalDivider()
        Text("Biblioteca musical", style = MaterialTheme.typography.titleMedium)
        Text("Compartí favoritos, artistas, playlists e historial con Nuvox App mediante una copia JSON. Las descargas se vinculan si el archivo ya existe en esta PC.")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { choose(true) }, enabled = !busy) { Text("Exportar copia") }
            OutlinedButton(onClick = { choose(false) }, enabled = !busy) { Text("Importar copia") }
        }
        if (busy) LinearProgressIndicator()
        if (message.isNotBlank()) Text(message)
    }
    overwrite?.let { file ->
        AlertDialog(onDismissRequest = { overwrite = null }, title = { Text("Reemplazar copia") },
            text = { Text("Ya existe ${file.name}. ¿Querés reemplazarlo?") },
            confirmButton = { TextButton({ overwrite = null; transfer(file, true) }) { Text("Reemplazar") } },
            dismissButton = { TextButton({ overwrite = null }) { Text("Cancelar") } })
    }
}

@Composable
private fun PaletteOption(palette: DesktopPalette, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val shape = palette.panelShape
    Column(
        modifier.clip(shape).background(palette.card)
            .border(1.dp, if (selected) palette.accent else palette.muted.copy(alpha = 0.28f), shape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        PalettePreview(palette)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(palette.label, Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
            if (selected) {
                DesktopIcon(Icons.Filled.Check, contentDescription = null, tint = palette.accent, modifier = Modifier.size(16.dp))
            }
        }
        Text(palette.description, color = palette.muted, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun PalettePreview(palette: DesktopPalette) {
    val icons = listOf(Icons.Filled.Home, Icons.Filled.Search, Icons.Filled.LibraryMusic)
    val cover: @Composable (Modifier) -> Unit = { modifier ->
        Box(
            modifier.clip(palette.artworkShape).background(palette.accent.copy(alpha = 0.22f)),
            contentAlignment = Alignment.Center
        ) {
            DesktopIcon(Icons.Filled.MusicNote, null, Modifier.size(20.dp), tint = palette.accent)
        }
    }
    val preview = Modifier.fillMaxWidth().height(88.dp).clip(palette.artworkShape).background(palette.bg).padding(7.dp)
    CompositionLocalProvider(LocalDesktopPalette provides palette) {
        if (palette == DesktopPalette.NIGHT) {
            Row(preview, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Column(
                    Modifier.width(24.dp).fillMaxHeight().background(palette.rail),
                    verticalArrangement = Arrangement.SpaceEvenly,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    icons.forEach { DesktopIcon(it, null, Modifier.size(12.dp), tint = palette.accent) }
                }
                repeat(2) { cover(Modifier.weight(1f).fillMaxHeight()) }
            }
        } else {
            val bar: @Composable () -> Unit = {
                Row(
                    Modifier.fillMaxWidth().height(22.dp).clip(palette.panelShape).background(palette.rail),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    icons.forEach { DesktopIcon(it, null, Modifier.size(14.dp), tint = palette.accent) }
                }
            }
            Column(preview, verticalArrangement = Arrangement.spacedBy(5.dp)) {
                if (palette == DesktopPalette.OCEAN) bar()
                cover(Modifier.fillMaxWidth().weight(1f))
                if (palette == DesktopPalette.VIOLET) bar()
            }
        }
    }
}
