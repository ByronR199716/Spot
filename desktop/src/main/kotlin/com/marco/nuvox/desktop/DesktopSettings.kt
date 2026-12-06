package com.marco.nuvox.desktop

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.res.loadImageBitmap
import androidx.compose.ui.res.useResource
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.OndemandVideo
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.marco.nuvox.NuvoxProjectLinks
import com.marco.nuvox.data.LibraryBackup
import com.marco.nuvox.data.LibraryImportResult
import com.marco.nuvox.player.AudioQuality
import kotlinx.coroutines.*
import java.awt.FileDialog
import java.awt.Frame
import java.io.File
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import javax.swing.JFileChooser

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

@OptIn(ExperimentalLayoutApi::class)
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
    onPreset: (String?) -> Unit,
    onImportSpotify: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val uriHandler = LocalUriHandler.current
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var playbackError by remember { mutableStateOf("") }
    var overwrite by remember { mutableStateOf<File?>(null) }
    fun transfer(file: File, export: Boolean) {
        busy = true
        val audioDownloads = DesktopPreferences.audioDownloads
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
                        when (val result = LibraryBackup.importLibrary(
                            dir, file.readText(), audioDownloads, listOf(DesktopPreferences.defaultAudioDownloads)
                        )) {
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
            dialog.file = if (export) "SpotMusic-biblioteca.json" else "*.json"
            dialog.isVisible = true
            dialog.files.firstOrNull()
        } finally { dialog.dispose() } ?: return
        if (export && file.exists()) overwrite = file else transfer(file, export)
    }
    fun savePlayback(update: () -> Unit) {
        playbackError = try {
            update()
            ""
        } catch (_: IOException) {
            "No se pudo guardar el ajuste de reproducción."
        }
    }
    fun setDownloadFolder(folder: File?) {
        try {
            DesktopPreferences.updateDownloadFolder(folder)
            message = "Carpeta de descargas actualizada."
        } catch (e: IOException) {
            message = e.localizedMessage ?: "No se pudo guardar la carpeta de descargas."
        } catch (_: SecurityException) {
            message = "No se pudo acceder a la carpeta de descargas."
        }
    }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            Modifier.widthIn(max = 880.dp).fillMaxWidth().padding(top = 8.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text("Ajustes", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
            SettingsSection("Apariencia") {
                SettingsRow(Icons.Filled.Palette, "Tema", "Elige el estilo y la disposición de SpotMusic.")
                BoxWithConstraints(Modifier.fillMaxWidth().selectableGroup()) {
                    if (maxWidth >= 490.dp) {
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
                // Selector de ícono oculto: SpotMusic tiene un solo ícono.
                if (DesktopLogo.entries.size > 1) {
                SettingsDivider()
                SettingsRow(Icons.Filled.Wallpaper, "Ícono de la ventana")
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).selectableGroup(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    DesktopLogo.entries.forEach { logo ->
                        val selected = logo == selectedLogo
                        val shape = RoundedCornerShape(12.dp)
                        val colors = MaterialTheme.colorScheme
                        Column(
                            Modifier.clip(shape).background(colors.surfaceContainerLow)
                                .border(1.dp, if (selected) colors.primary else colors.outlineVariant.copy(alpha = 0.55f), shape)
                                .selectable(selected = selected, role = Role.RadioButton) { onLogo(logo) }
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Image(BitmapPainter(useResource(logo.resource, ::loadImageBitmap)), null, Modifier.size(44.dp))
                            Text(logo.label, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
                if (logoError) Text("No se pudo guardar el ícono en esta PC.", color = MaterialTheme.colorScheme.error)
                }
            }

            SettingsSection("Reproducción") {
                SettingsRow(
                    Icons.Filled.OndemandVideo,
                    "Mostrar mini reproductor al minimizar",
                    "Controla la reproducción desde una ventana flotante."
                ) {
                    Switch(DesktopPreferences.miniPlayerOnMinimize, onCheckedChange = {
                        savePlayback { DesktopPreferences.updateMiniPlayerOnMinimize(it) }
                    })
                }
                SettingsDivider()
                SettingsChoice(
                    Icons.Filled.HighQuality, "Calidad de audio", "Para streaming y nuevas descargas de música.",
                    DesktopPreferences.audioQuality, AudioQuality.entries,
                    label = {
                        when (it) {
                            AudioQuality.HIGH -> "Alta"
                            AudioQuality.NORMAL -> "Normal"
                            AudioQuality.DATA_SAVER -> "Ahorro de datos"
                        }
                    },
                    onSelect = { savePlayback { DesktopPreferences.updateAudioQuality(it) } }
                )
                SettingsDivider()
                SettingsChoice(
                    Icons.Filled.OndemandVideo, "Resolución preferida de Tube", "Se aplica al abrir un video.",
                    DesktopPreferences.maxVideoHeight, DesktopPreferences.videoHeights,
                    label = { if (it == 0) "Auto (hasta 1080p)" else "${it}p" },
                    onSelect = { savePlayback { DesktopPreferences.updateVideoHeight(it) } }
                )
                SettingsDivider()
                SettingsRow(Icons.Filled.Memory, "Decodificación por hardware", "Se aplica al abrir un video en Tube.") {
                    Switch(DesktopPreferences.hardwareDecoding, onCheckedChange = {
                        savePlayback { DesktopPreferences.updateHardwareDecoding(it) }
                    })
                }
                SettingsDivider()
                SettingsChoice(
                    Icons.Filled.Subtitles, "Compensación de letras", "Se usa en canciones sin ajuste propio.",
                    DesktopPreferences.lyricsOffsetMs, DesktopPreferences.lyricsOffsets,
                    label = { offset ->
                        val sign = if (offset > 0) "+" else ""
                        "$sign${(offset / 1000.0).toString().replace('.', ',')} s"
                    },
                    onSelect = { savePlayback { DesktopPreferences.updateLyricsOffset(it) } }
                )
                SettingsDivider()
                if (presets.isNotEmpty()) {
                    SettingsChoice(
                        Icons.Filled.GraphicEq, "Ecualizador de música", "Elige un perfil de sonido.",
                        preset, listOf<String?>(null) + presets, { it ?: "Desactivado" }, onPreset
                    )
                } else {
                    SettingsRow(Icons.Filled.GraphicEq, "Ecualizador de música", "libmpv no disponible")
                }
                SettingsDivider()
                SettingsRow(Icons.Filled.Shield, "SponsorBlock", "Omite automáticamente los tipos de segmento que elijas.") {
                    Switch(DesktopSponsorBlock.enabled, onCheckedChange = {
                        savePlayback { DesktopSponsorBlock.updateEnabled(it) }
                    })
                }
                if (DesktopSponsorBlock.enabled) {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        for ((id, label) in sponsorCategoryLabels) {
                            val selected = id in DesktopSponsorBlock.categories
                            FilterChip(
                                selected = selected,
                                onClick = { savePlayback { DesktopSponsorBlock.updateCategory(id, !selected) } },
                                label = { Text(label) },
                                shape = RoundedCornerShape(50),
                                leadingIcon = if (selected) {
                                    { Icon(Icons.Filled.Check, null, Modifier.size(FilterChipDefaults.IconSize)) }
                                } else null
                            )
                        }
                    }
                }
                if (playbackError.isNotBlank()) Text(playbackError, color = MaterialTheme.colorScheme.error)
            }

            SettingsSection("Biblioteca y Datos") {
                SettingsRow(Icons.Filled.Folder, "Carpeta de descargas", "Los cambios se aplican a las próximas descargas.")
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        DownloadPath("Audio", DesktopPreferences.audioDownloads.path)
                        DownloadPath("Tube", DesktopPreferences.videoDownloads.path)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End), modifier = Modifier.fillMaxWidth()) {
                            FilledTonalButton(onClick = {
                                val chooser = JFileChooser(DesktopPreferences.audioDownloads.takeIf { it.isDirectory }).apply {
                                    dialogTitle = "Elegir carpeta de descargas"
                                    fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
                                }
                                if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) setDownloadFolder(chooser.selectedFile)
                            }, enabled = !busy) { Text("Cambiar carpeta") }
                            FilledTonalButton(onClick = { setDownloadFolder(null) }, enabled = !busy) { Text("Restablecer") }
                        }
                    }
                }
                SettingsDivider()
                SettingsRow(Icons.Filled.Backup, "Copia de biblioteca", "Comparte tu biblioteca con SpotMusic App mediante un archivo JSON.") {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                        FilledTonalButton(onClick = { choose(true) }, enabled = !busy) { Text("Exportar copia") }
                        FilledTonalButton(onClick = { choose(false) }, enabled = !busy) { Text("Importar copia") }
                    }
                }
                SettingsDivider()
                SettingsRow(Icons.Filled.LibraryMusic, "Playlists", "Importa desde Spotify, YouTube o YouTube Music.") {
                    FilledTonalButton(onClick = onImportSpotify, enabled = !busy) { Text("Importar playlist") }
                }
                SettingsDivider()
                SettingsRow(Icons.Filled.Storage, "Caché", "Imágenes, enlaces de audio y traducciones temporales.") {
                    FilledTonalButton(onClick = {
                        busy = true
                        scope.launch {
                            try {
                                clearDesktopCache()
                                message = "Caché limpiada."
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: Exception) {
                                message = "No se pudo limpiar toda la caché."
                            } finally {
                                busy = false
                            }
                        }
                    }, enabled = !busy) { Text("Limpiar caché") }
                }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (message.isNotBlank()) Text(message, style = MaterialTheme.typography.bodySmall)
            }

            SettingsSection("Mi acceso") {
                DesktopAccessStatus()
            }

            SettingsSection("Acerca de") {
                val version = System.getProperty("nuvox.desktop.version")
                SettingsRow(
                    title = "SpotMusic",
                    icon = {
                        Image(
                            BitmapPainter(useResource(selectedLogo.resource, ::loadImageBitmap)),
                            null, Modifier.size(46.dp)
                        )
                    },
                    detail = {
                        if (version != null) {
                            Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.secondaryContainer) {
                                Text("v$version", Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                                    style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                ) {
                    // Enlaces al proyecto original ocultos (como en el celular).
                    /*
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                        FilledTonalButton(onClick = { uriHandler.openUri(NuvoxProjectLinks.REPOSITORY) }) {
                            Text("Repositorio en GitHub")
                            Spacer(Modifier.width(6.dp))
                            Icon(Icons.Filled.OpenInNew, null, Modifier.size(16.dp))
                        }
                        FilledTonalButton(onClick = { uriHandler.openUri(NuvoxProjectLinks.RELEASES) }) {
                            Text("Releases")
                        }
                    }
                    */
                }
            }
        }
    }
    overwrite?.let { file ->
        AlertDialog(onDismissRequest = { overwrite = null }, title = { Text("Reemplazar copia") },
            text = { Text("Ya existe ${file.name}. ¿Quieres reemplazarlo?") },
            confirmButton = { TextButton({ overwrite = null; transfer(file, true) }) { Text("Reemplazar") } },
            dismissButton = { TextButton({ overwrite = null }) { Text("Cancelar") } })
    }
}

private val sponsorCategoryLabels = mapOf(
    "music_offtopic" to "Secciones sin música",
    "sponsor" to "Patrocinios",
    "intro" to "Intros",
    "outro" to "Créditos finales",
    "selfpromo" to "Autopromoción"
)

@Composable
private fun SettingsSection(title: String, content: @Composable ColumnScope.() -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = colors.surfaceContainer,
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.6f))
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                title,
                Modifier.padding(bottom = 4.dp).semantics { heading() },
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold
            )
            content()
        }
    }
}

@Composable
private fun SettingsDivider() {
    HorizontalDivider(Modifier.padding(start = 50.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.42f))
}

@Composable
private fun SettingsRow(
    image: ImageVector,
    title: String,
    subtitle: String? = null,
    action: (@Composable () -> Unit)? = null
) {
    SettingsRow(
        title = title,
        icon = {
            Surface(shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                Box(Modifier.size(38.dp), contentAlignment = Alignment.Center) {
                    Icon(image, null, Modifier.size(19.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        },
        detail = {
            if (subtitle != null) {
                Text(subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
        },
        action = action
    )
}

@Composable
private fun SettingsRow(
    title: String,
    icon: @Composable () -> Unit,
    detail: @Composable () -> Unit,
    action: (@Composable () -> Unit)?
) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val inline = maxWidth >= 420.dp
        val actionWidth = maxWidth * 0.53f
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                Modifier.fillMaxWidth().padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                icon()
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    detail()
                }
                if (inline && action != null) {
                    Box(Modifier.widthIn(max = actionWidth), contentAlignment = Alignment.CenterEnd) { action() }
                }
            }
            if (!inline && action != null) {
                Box(Modifier.align(Alignment.End)) { action() }
            }
        }
    }
}

@Composable
private fun DownloadPath(label: String, path: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        Text(label, Modifier.width(42.dp), style = MaterialTheme.typography.labelMedium)
        Text(
            path,
            Modifier.weight(1f),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontFamily = FontFamily.Monospace,
            style = MaterialTheme.typography.bodySmall
        )
    }
}

@Composable
private fun <T> SettingsChoice(
    icon: ImageVector,
    title: String,
    subtitle: String,
    selected: T,
    options: List<T>,
    label: (T) -> String,
    onSelect: (T) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    SettingsRow(icon, title, subtitle) {
        Box {
            FilledTonalButton(onClick = { expanded = true }) {
                Text(label(selected))
                Spacer(Modifier.width(6.dp))
                Icon(Icons.Filled.ArrowDropDown, null, Modifier.size(18.dp))
            }
            DropdownMenu(expanded, onDismissRequest = { expanded = false }) {
                options.forEach { option ->
                    DropdownMenuItem(
                        text = { Text(label(option)) },
                        trailingIcon = if (option == selected) { { Icon(Icons.Filled.Check, null) } } else null,
                        onClick = {
                            expanded = false
                            onSelect(option)
                        }
                    )
                }
            }
        }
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
