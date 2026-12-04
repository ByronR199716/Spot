package com.marco.nuvox.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.marco.nuvox.data.PodcastDiscovery
import com.marco.nuvox.data.PodcastIdeaSection
import com.marco.nuvox.data.PodcastResult
import kotlinx.coroutines.delay

// Temas sugeridos para cuando no sabés qué buscar. `label` es lo que se ve en
// el chip y `query` lo que se busca al tocarlo. Editá esta lista a gusto.
private data class TopicIdea(val label: String, val query: String)

private val TOPIC_IDEAS = listOf(
    TopicIdea("Argentina", "podcast argentino"),
    TopicIdea("Noticias", "noticias argentina"),
    TopicIdea("Fútbol", "fútbol argentino"),
    TopicIdea("Historia", "historia argentina"),
    TopicIdea("Humor", "humor"),
    TopicIdea("Educación", "educación docentes"),
    TopicIdea("Tecnología", "tecnología"),
    TopicIdea("Ciencia", "ciencia divulgación"),
    TopicIdea("Negocios", "negocios emprendedores"),
    TopicIdea("Salud y bienestar", "salud bienestar"),
    TopicIdea("Cultura", "cultura"),
    TopicIdea("Música", "música"),
    TopicIdea("Crímenes reales", "crímenes reales")
)

// NUEVO (handoff 24): buscador real de "Agregar podcast", reemplaza el
// placeholder del handoff 23.
//
// CAMBIO (handoff 28): el diálogo no decide qué hacer con el podcast elegido:
// delega en onPodcastSelected, que le pasa el MainScreen (sigue el podcast Y
// navega a PodcastDetailScreen para ver episodios y reproducir).
//
// CAMBIO (esta sesión): la búsqueda ahora usa PodcastDiscovery.searchPodcasts
// (filtrada a podcasts, más resultados) y, mientras no se escribe nada, se
// muestran temas sugeridos (chips) y "ideas para seguir" tomadas de la página
// de Podcasts de YT Music según el país del teléfono.
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddPodcastDialog(
    onDismiss: () -> Unit,
    onPodcastSelected: (PodcastResult) -> Unit
) {
    val sheetState = rememberModalBottomSheetState()

    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<PodcastResult>>(emptyList()) }
    var isLoading by remember { mutableStateOf(false) }
    var hasSearchedOnce by remember { mutableStateOf(false) }

    var ideas by remember { mutableStateOf<List<PodcastIdeaSection>>(emptyList()) }
    var isLoadingIdeas by remember { mutableStateOf(true) }

    // Ideas para seguir: se piden una vez al abrir el diálogo (hay caché de 4 h).
    LaunchedEffect(Unit) {
        isLoadingIdeas = true
        ideas = PodcastDiscovery.getPodcastIdeas()
        isLoadingIdeas = false
    }

    // Debounce simple: espera a que el usuario deje de tipear antes de pegarle
    // a la red.
    LaunchedEffect(query) {
        val trimmed = query.trim()
        if (trimmed.isBlank()) {
            results = emptyList()
            isLoading = false
            return@LaunchedEffect
        }
        delay(400)
        isLoading = true
        hasSearchedOnce = true
        results = PodcastDiscovery.searchPodcasts(trimmed)
        isLoading = false
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Color(0xFF1A1A1A),
        dragHandle = { BottomSheetDefaults.DragHandle(color = Color.Gray) }
    ) {
        Column(modifier = Modifier.fillMaxWidth().heightIn(min = 300.dp, max = 560.dp)) {
            Text(
                text = "Agregar podcast",
                color = Color.White,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 16.dp)
            )

            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                placeholder = { Text("Buscar un podcast o un tema", color = Color.Gray) },
                singleLine = true,
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = Color.Gray) },
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = ImeAction.Search),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                    focusedBorderColor = Color(0xFF1DB954),
                    unfocusedBorderColor = Color(0xFF2A2A2A),
                    cursorColor = Color.White
                )
            )

            Spacer(modifier = Modifier.height(8.dp))

            when {
                // Sin texto: temas sugeridos + ideas para seguir.
                query.isBlank() -> {
                    LazyColumn(modifier = Modifier.fillMaxSize()) {
                        item(key = "topics_header") {
                            Text(
                                text = "Temas para explorar",
                                color = Color.White,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                            )
                        }
                        item(key = "topics_chips") {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(TOPIC_IDEAS, key = { it.label }) { topic ->
                                    TopicChip(
                                        label = topic.label,
                                        onClick = { query = topic.query }
                                    )
                                }
                            }
                        }

                        if (isLoadingIdeas) {
                            item(key = "ideas_loading") {
                                Box(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    CircularProgressIndicator(color = Color(0xFF1DB954))
                                }
                            }
                        }

                        ideas.forEachIndexed { sectionIndex, section ->
                            item(key = "idea_header_$sectionIndex") {
                                Text(
                                    text = section.title,
                                    color = Color.White,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(
                                        start = 16.dp, end = 16.dp, top = 20.dp, bottom = 4.dp
                                    )
                                )
                            }
                            items(
                                section.podcasts,
                                key = { "idea_${sectionIndex}_${it.browseId}" }
                            ) { podcast ->
                                AddPodcastResultRow(
                                    podcast = podcast,
                                    onSelect = {
                                        onPodcastSelected(podcast)
                                        onDismiss()
                                    }
                                )
                            }
                        }
                    }
                }

                isLoading -> {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(color = Color(0xFF1DB954))
                    }
                }

                results.isEmpty() && hasSearchedOnce -> {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp).padding(horizontal = 32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "No se encontraron podcasts para \"${query.trim()}\". Prueba con otro tema o con una palabra más corta.",
                            color = Color.Gray,
                            fontSize = 14.sp
                        )
                    }
                }

                else -> {
                    LazyColumn(modifier = Modifier.fillMaxSize()) {
                        items(results, key = { it.browseId }) { podcast ->
                            AddPodcastResultRow(
                                podcast = podcast,
                                onSelect = {
                                    onPodcastSelected(podcast)
                                    onDismiss()
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TopicChip(label: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(Color(0xFF2A2A2A))
            .clickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 8.dp)
    ) {
        Text(text = label, color = Color.White, fontSize = 14.sp)
    }
}

@Composable
private fun AddPodcastResultRow(podcast: PodcastResult, onSelect: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable { onSelect() }.padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier.size(56.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xFF2A2A2A)),
            contentAlignment = Alignment.Center
        ) {
            if (podcast.thumbnail.isNotBlank()) {
                AsyncImage(
                    model = podcast.thumbnail,
                    contentDescription = "Portada de ${podcast.title}",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(Icons.Rounded.MusicNote, contentDescription = "Podcast", tint = Color.Gray, modifier = Modifier.size(24.dp))
            }
        }
        Spacer(modifier = Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(text = podcast.title, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(modifier = Modifier.height(4.dp))
            val subtitleLine = if (podcast.subtitle.isNotBlank()) podcast.subtitle else "Podcast"
            Text(text = subtitleLine, color = Color.Gray, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        // Tocar la fila o el "+" hace lo mismo (onSelect): sigue el podcast Y
        // navega al detalle (handoff 28).
        IconButton(onClick = onSelect) {
            Icon(Icons.Rounded.Add, contentDescription = "Seguir", tint = Color(0xFF1DB954), modifier = Modifier.size(24.dp))
        }
    }
}