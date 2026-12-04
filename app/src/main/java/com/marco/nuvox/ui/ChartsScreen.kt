package com.marco.nuvox.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.marco.nuvox.data.HomeItem
import com.marco.nuvox.data.HomeItemType
import com.marco.nuvox.data.HomeSection
import com.marco.nuvox.data.HomeSectionLayout
import com.marco.nuvox.data.SearchResult
import com.marco.nuvox.data.YTMusicApi
import kotlinx.coroutines.CancellationException

private const val RANKED_ROWS_LIMIT = 10
private const val LIST_ROWS_LIMIT = 10

private fun HomeItem.toSearchResult() = SearchResult(
    videoId = id,
    title = title,
    artist = subtitle,
    duration = 0,
    thumbnail = thumbnail,
    views = "",
    durationText = "",
    publishedTime = ""
)

// NUEVO — "Listas de éxitos" (FEmusic_charts + params del shortcut). Misma
// forma de datos que Home/Explorar (List<HomeSection>), reusa
// YTMusicApi.getChartsFeed() en vez de pedir algo nuevo a la API.
//
// Sin verificar: si Charts trae un shelf de "Top videos musicales" (16:9),
// hoy lo trata como canción normal y lo intenta reproducir en audio directo
// — no tiene el menú "Ver video"/"Solo audio" que sí tiene ExploreScreen
// (VideoPlayerDialog). Agregar ese mecanismo aquí si hace falta.
@Composable
fun ChartsScreen(
    browseId: String,
    params: String?,
    title: String,
    onBackClick: () -> Unit,
    onSongClick: (List<SearchResult>, Int) -> Unit,
    onArtistClick: (String) -> Unit = {},
    onCatalogAlbumClick: (HomeItem) -> Unit = {},
    onCatalogPlaylistClick: (HomeItem) -> Unit = {}
) {
    var sections by remember { mutableStateOf<List<HomeSection>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var reloadCounter by remember { mutableIntStateOf(0) }

    LaunchedEffect(browseId, params, reloadCounter) {
        isLoading = true
        try {
            sections = YTMusicApi.getChartsFeed(browseId, params)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            e.printStackTrace()
        } finally {
            isLoading = false
        }
    }

    BackHandler { onBackClick() }

    Column(modifier = Modifier.fillMaxSize().background(Color(0xFF121212)).statusBarsPadding()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp).padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBackClick) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Volver", tint = Color.White)
            }
            Text(
                text = title,
                color = Color.White,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        }

        when {
            isLoading -> Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = Color(0xFF1ED760))
            }
            sections.isEmpty() -> Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("No se pudo cargar esta sección", color = Color(0xFFB3B3B3), fontSize = 14.sp)
                    TextButton(onClick = { reloadCounter++ }) {
                        Text("Reintentar", color = Color(0xFF1ED760))
                    }
                }
            }
            else -> LazyColumn(contentPadding = PaddingValues(bottom = 140.dp)) {
                sections.forEach { section ->
                    item {
                        Text(
                            text = section.title,
                            color = Color.White,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp)
                        )
                    }
                    item {
                        ChartsSectionContent(
                            section = section,
                            onItemClick = { item ->
                                handleChartsItemClick(
                                    item, section, onSongClick, onArtistClick,
                                    onCatalogAlbumClick, onCatalogPlaylistClick
                                )
                            }
                        )
                    }
                }
            }
        }
    }
}

private fun handleChartsItemClick(
    item: HomeItem,
    section: HomeSection,
    onSongClick: (List<SearchResult>, Int) -> Unit,
    onArtistClick: (String) -> Unit,
    onCatalogAlbumClick: (HomeItem) -> Unit,
    onCatalogPlaylistClick: (HomeItem) -> Unit
) {
    when (item.type) {
        HomeItemType.SONG -> {
            val songs = section.items.filter { it.type == HomeItemType.SONG }
            onSongClick(songs.map { it.toSearchResult() }, songs.indexOf(item).coerceAtLeast(0))
        }
        HomeItemType.ALBUM -> onCatalogAlbumClick(item)
        HomeItemType.PLAYLIST -> onCatalogPlaylistClick(item)
        HomeItemType.ARTIST -> onArtistClick(item.title)
    }
}

@Composable
private fun ChartsSectionContent(section: HomeSection, onItemClick: (HomeItem) -> Unit) {
    val items = section.items
    val isRanked = items.firstOrNull()?.rank != null

    when {
        isRanked -> Column {
            items.sortedBy { it.rank ?: Int.MAX_VALUE }
                .take(RANKED_ROWS_LIMIT)
                .forEach { item -> ChartsRow(item = item, onClick = { onItemClick(item) }) }
        }
        section.layout == HomeSectionLayout.CAROUSEL -> LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            items(items) { item -> ChartsCard(item = item, onClick = { onItemClick(item) }) }
        }
        else -> Column {
            items.take(LIST_ROWS_LIMIT).forEach { item ->
                ChartsRow(item = item, onClick = { onItemClick(item) })
            }
        }
    }
}

@Composable
private fun ChartsCard(item: HomeItem, onClick: () -> Unit) {
    val shape: Shape = if (item.type == HomeItemType.ARTIST) CircleShape else RoundedCornerShape(8.dp)
    Column(modifier = Modifier.width(140.dp).clickable(onClick = onClick)) {
        ChartsThumbnail(url = item.thumbnail, modifier = Modifier.size(140.dp), shape = shape)
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            item.title, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold,
            maxLines = 1, overflow = TextOverflow.Ellipsis
        )
        if (item.subtitle.isNotBlank()) {
            Text(
                item.subtitle, color = Color(0xFFB3B3B3), fontSize = 13.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ChartsRow(item: HomeItem, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (item.rank != null) {
            Text(
                text = "${item.rank}", color = Color(0xFFB3B3B3), fontSize = 16.sp,
                fontWeight = FontWeight.Bold, modifier = Modifier.width(28.dp)
            )
        }
        ChartsThumbnail(url = item.thumbnail, modifier = Modifier.size(48.dp), shape = RoundedCornerShape(4.dp))
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                item.title, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            if (item.subtitle.isNotBlank()) {
                Text(
                    item.subtitle, color = Color(0xFFB3B3B3), fontSize = 12.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun ChartsThumbnail(url: String, modifier: Modifier, shape: Shape) {
    Box(modifier = modifier.clip(shape).background(Color(0xFF2A2A2A)), contentAlignment = Alignment.Center) {
        if (url.isNotBlank()) {
            AsyncImage(model = url, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else {
            Icon(Icons.Rounded.MusicNote, contentDescription = null, tint = Color(0xFF5A5A5A))
        }
    }
}