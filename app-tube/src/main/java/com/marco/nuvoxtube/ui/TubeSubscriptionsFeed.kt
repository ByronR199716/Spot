package com.marco.nuvoxtube

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PersonRemove
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage

private val subscriptionBlue = Color(0xFF83D6FF)
private val subscriptionPanel = Color(0xFF141C24)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TubeSubscriptionsFeed(
    state: FeedUiState,
    subscriptions: List<TubeSubscription>,
    likedIds: Set<String>,
    onLike: (TubeVideo) -> Unit,
    onDownload: (TubeVideo) -> Unit,
    onRefresh: () -> Unit,
    onVideoClick: (TubeVideo) -> Unit,
    onOpenChannel: (TubeVideo) -> Unit,
    onUnsubscribe: (TubeSubscription) -> Unit,
    onDeleteDownload: (TubeVideo) -> Unit
) {
    var selectedChannel by rememberSaveable { mutableStateOf<String?>(null) }
    var filter by rememberSaveable { mutableStateOf(SubscriptionFeedFilter.ALL) }
    var showChannels by rememberSaveable { mutableStateOf(false) }
    val activeChannel = subscriptions.firstOrNull { it.carouselKey == selectedChannel }
    val clearFilters = {
        selectedChannel = null
        filter = SubscriptionFeedFilter.ALL
    }
    LaunchedEffect(subscriptions, selectedChannel) {
        if (activeChannel == null) selectedChannel = null
    }

    val nowMs = remember(state.items) { System.currentTimeMillis() }
    val channels = remember(subscriptions, state.items, nowMs) {
        subscriptions.map { subscription ->
            val videos = state.items.filter(subscription::matches)
            SubscriptionChannel(
                subscription,
                subscription.avatar.ifBlank { videos.firstOrNull { it.channelAvatar.isNotBlank() }?.channelAvatar.orEmpty() },
                videos.any { video -> video.subscriptionAgeMinutes(nowMs)?.let { it < 48 * 60 } == true },
                subscription.channelUrl.ifBlank { videos.firstOrNull { it.channelUrl.isNotBlank() }?.channelUrl.orEmpty() }
            )
        }
    }
    val filtered = remember(state.items, activeChannel, filter, nowMs) {
        filterSubscriptionFeed(state.items, activeChannel, filter, nowMs)
    }
    val filtersActive = activeChannel != null || filter != SubscriptionFeedFilter.ALL

    if (channels.isNotEmpty()) {
        Row(
            Modifier.fillMaxWidth().background(subscriptionPanel).padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            LazyRow(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(start = 10.dp, end = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                items(channels, key = { it.subscription.carouselKey }) { channel ->
                    val isSelected = channel.subscription.carouselKey == selectedChannel
                    Column(
                        Modifier.width(72.dp).clip(RoundedCornerShape(13.dp))
                            .semantics {
                                selected = isSelected
                                if (channel.recent) stateDescription = "Tiene publicaciones recientes"
                            }
                            .clickable(role = Role.Button) {
                                selectedChannel = if (isSelected) null else channel.subscription.carouselKey
                            }.padding(vertical = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        SubscriptionAvatar(channel, isSelected, showRecent = true)
                        Text(
                            channel.subscription.channel, Modifier.width(68.dp),
                            color = if (isSelected) subscriptionBlue else Color.White, fontSize = 11.sp,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            TextButton(onClick = { showChannels = true }, modifier = Modifier.padding(end = 6.dp)) {
                Text("Todos", color = subscriptionBlue, fontWeight = FontWeight.Bold)
            }
        }
        LazyRow(
            contentPadding = PaddingValues(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(SubscriptionFeedFilter.entries) { option ->
                FilterChip(
                    selected = filter == option,
                    onClick = { filter = option },
                    label = { Text(option.label) },
                    shape = RoundedCornerShape(20.dp),
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = subscriptionBlue,
                        selectedLabelColor = Color(0xFF10212C)
                    )
                )
            }
        }
    }

    TubeFeed(
        state = state.copy(
            items = filtered,
            error = if (filtersActive && filtered.isEmpty() && state.error == null) {
                "No hay publicaciones que coincidan con estos filtros."
            } else state.error
        ),
        likedIds = likedIds,
        onLike = onLike,
        onDownload = onDownload,
        onRefresh = onRefresh,
        onVideoClick = onVideoClick,
        onChannelClick = onOpenChannel,
        onDeleteDownload = onDeleteDownload,
        onRetry = onRefresh,
        onClearFilters = clearFilters.takeIf { filtersActive }
    )

    if (showChannels) {
        ModalBottomSheet(onDismissRequest = { showChannels = false }, containerColor = subscriptionPanel) {
            Text("Canales suscriptos", Modifier.padding(horizontal = 18.dp, vertical = 8.dp),
                color = Color.White, style = MaterialTheme.typography.titleMedium)
            LazyColumn(
                modifier = Modifier.fillMaxWidth().fillMaxHeight(0.7f),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
            ) {
                if (channels.isEmpty()) {
                    item { Text("Todavía no sigues ningún canal.", Modifier.padding(12.dp), color = Color.White) }
                }
                items(channels, key = { it.subscription.carouselKey }) { channel ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Row(
                            modifier = Modifier.weight(1f).clickable(
                                enabled = channel.url.isNotBlank(),
                                role = Role.Button,
                                onClickLabel = "Abrir canal"
                            ) {
                                showChannels = false
                                onOpenChannel(TubeVideo(
                                    id = "", title = channel.subscription.channel,
                                    channel = channel.subscription.channel, thumbnail = "",
                                    channelUrl = channel.url, channelAvatar = channel.avatar
                                ))
                            }.padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            SubscriptionAvatar(channel)
                            Column {
                                Text(channel.subscription.channel, color = Color.White, maxLines = 1,
                                    overflow = TextOverflow.Ellipsis)
                                if (channel.url.isBlank()) {
                                    Text("Enlace del canal no disponible", color = Color.LightGray, fontSize = 11.sp)
                                }
                            }
                        }
                        IconButton(onClick = { onUnsubscribe(channel.subscription) }) {
                            Icon(Icons.Rounded.PersonRemove, "Anular suscripción a ${channel.subscription.channel}",
                                tint = subscriptionBlue)
                        }
                    }
                }
            }
        }
    }
}

private data class SubscriptionChannel(
    val subscription: TubeSubscription,
    val avatar: String,
    val recent: Boolean,
    val url: String
)

private val TubeSubscription.carouselKey: String
    get() = channelUrl.trimEnd('/').ifBlank { channel.trim().lowercase() }

@Composable
private fun SubscriptionAvatar(
    channel: SubscriptionChannel,
    selected: Boolean = false,
    showRecent: Boolean = false
) {
    val name = channel.subscription.channel
    Box(Modifier.size(60.dp)) {
        Box(
            Modifier.fillMaxSize().border(
                2.dp, if (selected) subscriptionBlue else Color.Transparent, CircleShape
            ).padding(3.dp).clip(CircleShape)
                .background(Color.hsv((name.lowercase().hashCode().toUInt() % 360u).toFloat(), 0.55f, 0.55f)),
            contentAlignment = Alignment.Center
        ) {
            Text(name.trim().take(1).uppercase(), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 20.sp)
            if (channel.avatar.isNotBlank()) {
                AsyncImage(channel.avatar, null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
            }
        }
        if (showRecent && channel.recent) {
            Box(Modifier.align(Alignment.BottomEnd).offset(x = (-4).dp, y = (-4).dp)
                .size(12.dp).background(subscriptionPanel, CircleShape).padding(2.dp)
                .background(subscriptionBlue, CircleShape))
        }
    }
}
