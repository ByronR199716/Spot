package com.marco.nuvox.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.marco.nuvox.data.PodcastDiscovery
import com.marco.nuvox.data.PodcastResult
import kotlinx.coroutines.CancellationException

// Categorías de podcasts (handoff 57, estilo Spotify): cada una es una
// consulta al buscador de podcasts (PodcastDiscovery.searchPodcasts) con un
// color propio. HomeScreen las muestra como mosaicos de colores y esta
// pantalla las abre. Editá la lista a gusto: la ruta de navegación usa el
// título, así que cada título tiene que ser único.
data class PodcastCategory(val title: String, val query: String, val color: Color)

val PODCAST_CATEGORIES = listOf(
    PodcastCategory("Argentina", "podcast argentino", Color(0xFF1E3264)),
    PodcastCategory("Noticias", "noticias argentina", Color(0xFFE8115B)),
    PodcastCategory("Fútbol", "fútbol argentino", Color(0xFF148A08)),
    PodcastCategory("Historia", "historia argentina", Color(0xFFBA5D07)),
    PodcastCategory("Humor", "humor", Color(0xFF8D67AB)),
    PodcastCategory("Educación", "educación docentes", Color(0xFF477D95)),
    PodcastCategory("Tecnología", "tecnología", Color(0xFF509BF5)),
    PodcastCategory("Ciencia", "ciencia divulgación", Color(0xFF006450)),
    PodcastCategory("Negocios", "negocios emprendedores", Color(0xFF7D4B32)),
    PodcastCategory("Salud y bienestar", "salud bienestar", Color(0xFF608108)),
    PodcastCategory("Cultura", "cultura", Color(0xFF8C1932)),
    PodcastCategory("Música", "música", Color(0xFFE13300)),
    PodcastCategory("Crímenes reales", "crímenes reales", Color(0xFF503750))
)

private val CategoryBg = Color(0xFF121212)
private val CategorySubtle = Color(0xFFB3B3B3)
private val CategoryAccent = Color(0xFF1ED760)

@Composable
fun PodcastCategoryScreen(
    title: String,
    onBackClick: () -> Unit,
    onPodcastClick: (String) -> Unit
) {
    val category = remember(title) { PODCAST_CATEGORIES.firstOrNull { it.title == title } }
    val query = category?.query ?: title
    val color = category?.color ?: Color(0xFF1E3264)

    // null = cargando.
    var results by remember(query) { mutableStateOf<List<PodcastResult>?>(null) }
    LaunchedEffect(query) {
        results = try {
            PodcastDiscovery.searchPodcasts(query)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emptyList()
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(CategoryBg)) {
        // Cabecera con el color de la categoría.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(280.dp)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(color.copy(alpha = 0.9f), CategoryBg)
                    )
                )
        )

        Column(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
            IconButton(
                onClick = onBackClick,
                modifier = Modifier.padding(start = 4.dp, top = 4.dp)
            ) {
                Icon(Icons.Rounded.ArrowBack, contentDescription = "Volver", tint = Color.White)
            }

            val list = results
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 140.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                item(key = "category_title", span = { GridItemSpan(maxLineSpan) }) {
                    Text(
                        text = title,
                        color = Color.White,
                        fontSize = 30.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                }
                item(key = "category_subheader", span = { GridItemSpan(maxLineSpan) }) {
                    Text(
                        text = "Podcasts para explorar",
                        color = Color.White,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                when {
                    list == null -> item(key = "category_loading", span = { GridItemSpan(maxLineSpan) }) {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(color = CategoryAccent)
                        }
                    }

                    list.isEmpty() -> item(key = "category_empty", span = { GridItemSpan(maxLineSpan) }) {
                        Text(
                            text = "No se encontraron podcasts en esta categoría. " +
                                    "Prueba de nuevo más tarde.",
                            color = CategorySubtle,
                            fontSize = 14.sp,
                            modifier = Modifier.padding(vertical = 32.dp)
                        )
                    }

                    else -> items(list, key = { "category_podcast_${it.browseId}" }) { podcast ->
                        CategoryPodcastCell(
                            podcast = podcast,
                            onClick = { onPodcastClick(podcast.browseId) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CategoryPodcastCell(podcast: PodcastResult, onClick: () -> Unit) {
    Column(modifier = Modifier.fillMaxWidth().clickable { onClick() }) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(8.dp))
                .background(Color(0xFF2A2A2A)),
            contentAlignment = Alignment.Center
        ) {
            if (podcast.thumbnail.isNotBlank()) {
                AsyncImage(
                    model = podcast.thumbnail,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(
                    Icons.Rounded.MusicNote,
                    contentDescription = null,
                    tint = Color(0xFF5A5A5A),
                    modifier = Modifier.size(32.dp)
                )
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = podcast.title,
            color = Color.White,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = podcast.subtitle.ifBlank { "Podcast" },
            color = CategorySubtle,
            fontSize = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}