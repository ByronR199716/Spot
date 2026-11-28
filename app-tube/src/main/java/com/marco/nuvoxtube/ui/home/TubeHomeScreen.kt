package com.marco.nuvoxtube.ui.home

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.marco.nuvoxtube.FeedMode
import com.marco.nuvoxtube.FeedUiState
import com.marco.nuvoxtube.TubeVideo
import com.marco.nuvoxtube.TubeViewModel

/**
 * Pantalla principal (Home) de Nuvox Tube — estilo YouTube moderno.
 *
 * - Top bar minimalista que se colapsa al scrollear.
 * - Barra de chips fija debajo de la top bar.
 * - Pull-to-refresh conectado a `viewModel.refresh()`.
 * - Shimmer skeletons mientras carga, error con "Reintentar", vacío limpio.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TubeHomeScreen(
    feed: FeedUiState,
    viewModel: TubeViewModel,
    onVideoClick: (TubeVideo) -> Unit,
    onChannelClick: (TubeVideo) -> Unit,
    onSettingsClick: () -> Unit,
    onLinksClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showSearch by remember { mutableStateOf(false) }
    var searchText by remember { mutableStateOf("") }

    val listState = rememberLazyListState()
    // Top bar se oculta al scrollear hacia abajo
    val firstVisibleIndex by remember { derivedStateOf { listState.firstVisibleItemIndex } }
    val showTopBar by remember { derivedStateOf { firstVisibleIndex < 2 } }
    val topBarElevation by animateDpAsState(
        targetValue = if (firstVisibleIndex > 0) 4.dp else 0.dp,
        label = "top_bar_elevation"
    )

    val pullState = rememberPullToRefreshState()
    val isRefreshing = feed.isLoading && feed.items.isNotEmpty()

    Column(modifier = modifier.fillMaxSize().background(Color.Black)) {
        // ── Top Bar colapsable ──────────────────────────────────────────
        if (showTopBar || feed.items.isEmpty()) {
            HomeTopBar(
                showSearch = showSearch,
                elevation = topBarElevation,
                onSearchClick = { showSearch = !showSearch },
                onSettingsClick = onSettingsClick,
                onLinksClick = onLinksClick,
                onNewsClick = {
                    showSearch = false
                    searchText = ""
                    viewModel.loadChip("Novedades")
                }
            )
        }

        // ── Barra de búsqueda ───────────────────────────────────────────
        if (showSearch) {
            SearchRow(
                query = searchText,
                onQueryChange = { searchText = it },
                onSearch = {
                    showSearch = false
                    viewModel.search(searchText)
                }
            )
        }

        // ── Chips de categoría (fija) ───────────────────────────────────
        if (feed.mode == FeedMode.HOME) {
            CategoryChips(
                selected = feed.selectedChip,
                onSelect = { chip ->
                    searchText = ""
                    showSearch = false
                    viewModel.loadChip(chip)
                }
            )
        }

        // ── Contenido principal ─────────────────────────────────────────
        PullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = { viewModel.refresh() },
            state = pullState,
            modifier = Modifier.fillMaxSize()
        ) {
            when {
                // ── Estado: cargando (sin datos previos) → shimmer ───────
                feed.isLoading && feed.items.isEmpty() -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(24.dp)
                    ) {
                        items(5) { VideoCardSkeleton() }
                    }
                }

                // ── Estado: error / vacío ────────────────────────────────
                feed.items.isEmpty() -> {
                    EmptyState(
                        feed = feed,
                        onRetry = { viewModel.retry() }
                    )
                }

                // ── Estado: datos cargados ───────────────────────────────
                else -> {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(
                            start = 14.dp,
                            end = 14.dp,
                            top = 4.dp,
                            bottom = 80.dp
                        ),
                        verticalArrangement = Arrangement.spacedBy(20.dp)
                    ) {
                        items(feed.items, key = { it.id }) { video ->
                            VideoCard(
                                video = video,
                                onClick = { onVideoClick(video) },
                                onChannelClick = { onChannelClick(video) }
                            )
                        }
                    }
                }
            }
        }
    }
}

// ── Top Bar ─────────────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HomeTopBar(
    showSearch: Boolean,
    elevation: androidx.compose.ui.unit.Dp,
    onSearchClick: () -> Unit,
    onSettingsClick: () -> Unit,
    onLinksClick: () -> Unit,
    onNewsClick: () -> Unit
) {
    TopAppBar(
        colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Black),
        modifier = Modifier.shadow(elevation),
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(width = 32.dp, height = 22.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(TubeRed),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Nuvox Tube",
                    color = Color.White,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 20.sp
                )
            }
        },
        actions = {
            IconButton(onClick = onSettingsClick) {
                Icon(Icons.Rounded.Settings, contentDescription = "Configuración", tint = Color.White)
            }
            IconButton(onClick = onLinksClick) {
                Icon(Icons.Rounded.Link, contentDescription = "Enlaces", tint = Color.White)
            }
            IconButton(onClick = onNewsClick) {
                Icon(Icons.Rounded.NotificationsNone, contentDescription = "Novedades", tint = Color.White)
            }
            IconButton(onClick = onSearchClick) {
                Icon(
                    imageVector = if (showSearch) Icons.Rounded.Close else Icons.Rounded.Search,
                    contentDescription = if (showSearch) "Cerrar búsqueda" else "Buscar",
                    tint = Color.White
                )
            }
        }
    )
}

// ── Barra de búsqueda ───────────────────────────────────────────────────

@Composable
private fun SearchRow(
    query: String,
    onQueryChange: (String) -> Unit,
    onSearch: () -> Unit
) {
    val keyboard = LocalSoftwareKeyboardController.current
    val submit = {
        keyboard?.hide()
        onSearch()
    }
    TextField(
        value = query,
        onValueChange = onQueryChange,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp),
        placeholder = { Text("Buscar en Nuvox Tube", color = MutedText, fontSize = 14.sp) },
        singleLine = true,
        shape = RoundedCornerShape(10.dp),
        colors = TextFieldDefaults.colors(
            focusedContainerColor = ChipBg,
            unfocusedContainerColor = ChipBg,
            focusedTextColor = Color.White,
            unfocusedTextColor = Color.White,
            cursorColor = TubeRed,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
            focusedPlaceholderColor = MutedText,
            unfocusedPlaceholderColor = MutedText
        ),
        trailingIcon = {
            IconButton(onClick = submit) {
                Icon(Icons.Rounded.Search, contentDescription = "Buscar", tint = Color.White)
            }
        },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { submit() })
    )
}

// ── Chips de categoría ──────────────────────────────────────────────────

@Composable
private fun CategoryChips(selected: String, onSelect: (String) -> Unit) {
    val chips = listOf(
        "Todo", "Musica", "Novedades", "En directo",
        "Videojuegos", "Infantil", "Programacion", "Podcasts"
    )
    LazyRow(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color.Black)
            .padding(vertical = 8.dp),
        contentPadding = PaddingValues(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(chips) { chip ->
            val isSelected = chip == selected
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (isSelected) Color.White else ChipBg)
                    .clickable { onSelect(chip) }
                    .padding(horizontal = 14.dp, vertical = 7.dp)
            ) {
                Text(
                    text = chip,
                    color = if (isSelected) Color.Black else Color.White,
                    fontSize = 13.sp,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                )
            }
        }
    }
}

// ── Estado vacío / error ────────────────────────────────────────────────

@Composable
private fun EmptyState(feed: FeedUiState, onRetry: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = if (feed.error != null) Icons.Rounded.WifiOff
                else Icons.Rounded.VideoLibrary,
            contentDescription = null,
            tint = MutedText,
            modifier = Modifier.size(56.dp)
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = feed.error ?: "No hay videos para mostrar.",
            color = MutedText,
            fontSize = 14.sp
        )
        Spacer(modifier = Modifier.height(16.dp))
        Button(
            onClick = onRetry,
            colors = ButtonDefaults.buttonColors(
                containerColor = Color.White,
                contentColor = Color.Black
            ),
            shape = RoundedCornerShape(50)
        ) {
            Text("Reintentar", fontWeight = FontWeight.Bold, fontSize = 13.sp)
        }
    }
}
