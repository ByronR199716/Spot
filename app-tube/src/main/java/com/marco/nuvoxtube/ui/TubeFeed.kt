package com.marco.nuvoxtube

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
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
import com.marco.nuvoxtube.ui.home.*

@Composable
internal fun TubeFeed(
    state: FeedUiState,
    likedIds: Set<String>,
    onLike: (TubeVideo) -> Unit,
    onDownload: (TubeVideo) -> Unit,
    onRefresh: () -> Unit,
    onVideoClick: (TubeVideo) -> Unit,
    onChannelClick: (TubeVideo) -> Unit,
    onDeleteDownload: (TubeVideo) -> Unit,
    onRetry: () -> Unit,
    onClearFilters: (() -> Unit)? = null
) {
    FeedRefreshContainer(state, onRefresh) {
        when {
            state.isLoading && state.items.isEmpty() -> {
                LazyColumn(
                    contentPadding = PaddingValues(14.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp)
                ) {
                    items(5) { VideoCardSkeleton() }
                }
            }

            state.items.isEmpty() -> {
                Column(
                    modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = when (state.mode) {
                            FeedMode.SUBSCRIPTIONS, FeedMode.LIBRARY -> Icons.Rounded.VideoLibrary
                            else -> Icons.Rounded.WifiOff
                        },
                        contentDescription = null,
                        tint = MutedText,
                        modifier = Modifier.size(44.dp)
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = state.error ?: "No hay videos para mostrar.",
                        color = MutedText,
                        fontSize = 13.sp
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    if (state.mode != FeedMode.LIBRARY) {
                        Button(
                            onClick = onClearFilters ?: onRetry,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color.White,
                                contentColor = Color.Black
                            ),
                            shape = RoundedCornerShape(50)
                        ) {
                            Text(if (onClearFilters != null) "Volver a Todos" else "Reintentar",
                                fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }
                    }
                }
            }

            else -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 24.dp)
                ) {
                    val sectionTitle = when (state.mode) {
                        FeedMode.SHORTS -> "Shorts"
                        FeedMode.SUBSCRIPTIONS -> null
                        FeedMode.LIBRARY -> when (state.librarySection) {
                            LibrarySection.HISTORY -> "Historial"
                            LibrarySection.LIKED -> "Me gusta"
                            LibrarySection.DOWNLOADS -> "Descargas"
                            LibrarySection.WATCH_LATER -> "Ver más tarde"
                        }
                        FeedMode.HOME -> null
                    }
                    if (sectionTitle != null) {
                        item {
                            Text(
                                text = sectionTitle,
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 18.sp,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                            )
                        }
                    }
                    if (state.isLoading && state.mode != FeedMode.SUBSCRIPTIONS) {
                        item {
                            LinearProgressIndicator(
                                modifier = Modifier.fillMaxWidth().height(2.dp),
                                color = TubeRed,
                                trackColor = Color.Transparent
                            )
                        }
                    }
                    if (state.mode == FeedMode.SHORTS) {
                        items(state.items.chunked(3)) { row ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                row.forEach { video ->
                                    TubeShortCard(
                                        video = video,
                                        modifier = Modifier.weight(1f),
                                        onClick = { onVideoClick(video) }
                                    )
                                }
                                repeat(3 - row.size) {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                            Spacer(modifier = Modifier.height(14.dp))
                        }
                    } else {
                        val showDownloads = state.mode == FeedMode.LIBRARY && state.librarySection == LibrarySection.DOWNLOADS
                        items(state.items, key = { if (showDownloads) it.localPath ?: it.id else it.id }) { video ->
                            VideoCard(
                                video = video,
                                onClick = { onVideoClick(video) },
                                onChannelClick = { onChannelClick(video) },
                                liked = video.id in likedIds,
                                onLike = { onLike(video) },
                                onDownload = { onDownload(video) },
                                modifier = Modifier.padding(horizontal = 14.dp),
                                onDeleteDownload = if (showDownloads) {
                                    { onDeleteDownload(video) }
                                } else null
                            )
                            Spacer(modifier = Modifier.height(18.dp))
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FeedRefreshContainer(state: FeedUiState, onRefresh: () -> Unit, content: @Composable () -> Unit) {
    if (state.mode == FeedMode.SUBSCRIPTIONS) {
        PullToRefreshBox(
            isRefreshing = state.isLoading && state.items.isNotEmpty(),
            onRefresh = onRefresh,
            modifier = Modifier.fillMaxSize()
        ) { content() }
    } else {
        content()
    }
}

/** Tarjeta vertical 9:16 para la pestaña Shorts. */
@Composable
private fun TubeShortCard(
    video: TubeVideo,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Column(modifier = modifier.clickable(onClick = onClick)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(9f / 16f)
                .clip(RoundedCornerShape(10.dp))
                .background(CardSurface)
        ) {
            if (video.thumbnail.isNotBlank()) {
                AsyncImage(
                    model = video.thumbnail,
                    contentDescription = video.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f))
                        )
                    )
            )
            Row(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(TubeRed),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(12.dp)
                    )
                }
                Spacer(modifier = Modifier.width(4.dp))
                Text("Short", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = video.title,
            color = Color.White,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = video.channel,
            color = MutedText,
            fontSize = 11.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
internal fun TubeLibraryTabs(
    section: LibrarySection,
    canClearHistory: Boolean,
    onSelect: (LibrarySection) -> Unit,
    onClearHistory: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf(
                LibrarySection.LIKED to "Me gusta",
                LibrarySection.WATCH_LATER to "Ver más tarde",
                LibrarySection.HISTORY to "Historial",
                LibrarySection.DOWNLOADS to "Descargas"
            ).forEach { (value, label) ->
                val isSelected = section == value
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (isSelected) Color.White else ChipBg)
                        .clickable { onSelect(value) }
                        .padding(horizontal = 14.dp, vertical = 7.dp)
                ) {
                    Text(
                        text = label,
                        color = if (isSelected) Color.Black else Color.White,
                        fontSize = 13.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                    )
                }
            }
        }
        if (canClearHistory) {
            ClearHistoryButton(onClearHistory)
        }
    }
}
