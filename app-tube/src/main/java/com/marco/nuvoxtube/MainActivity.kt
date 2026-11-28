package com.marco.nuvoxtube

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.ComponentName
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.Rational
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.stream.StreamInfo

class MainActivity : ComponentActivity() {

    private lateinit var mediaConnection: ListenableFuture<MediaController>
    private val pipMode = MutableStateFlow(false)
    private val tubeViewModel: TubeViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) acceptLink(intent)

        val app = application as TubeApp
        val token = SessionToken(this, ComponentName(this, TubePlaybackService::class.java))
        mediaConnection = MediaController.Builder(this, token).buildAsync()
        var mediaController by mutableStateOf<MediaController?>(null)
        var connectionFailed by mutableStateOf(false)
        mediaConnection.addListener({
            if (!isDestroyed) {
                runCatching { mediaConnection.get() }
                    .onSuccess { mediaController = it }
                    .onFailure {
                        android.util.Log.e("NuvoxTube", "No se pudo conectar al reproductor", it)
                        connectionFailed = true
                    }
            }
        }, ContextCompat.getMainExecutor(this))

        setContent {
            val inPip by pipMode.collectAsStateWithLifecycle()
            val playback by app.playback.collectAsStateWithLifecycle()
            MaterialTheme(
                colorScheme = darkColorScheme(background = Color.Black, surface = Color.Black)
            ) {
                val activePlayback = playback
                if (activePlayback != null && mediaController != null) {
                    CompositionLocalProvider(LocalTubeMediaController provides mediaController) {
                        NuvoxTubeApp(activePlayback, inPip, ::enterPip, tubeViewModel)
                    }
                } else {
                    Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
                        if (connectionFailed) Text("No se pudo conectar al reproductor.", color = Color.White)
                        else CircularProgressIndicator()
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        acceptLink(intent)
    }

    private fun acceptLink(intent: Intent) {
        intent.toTubeLinkRequest()?.let(tubeViewModel::receiveExternalLink)
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        pipMode.value = isInPictureInPictureMode
    }

    private fun enterPip(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
        return runCatching {
            enterPictureInPictureMode(
                PictureInPictureParams.Builder()
                    .setAspectRatio(Rational(16, 9))
                    .build()
            )
        }.getOrDefault(false)
    }

    /**
     * Al salir con Inicio, si hay un video reproduciéndose, se entra en
     * Picture-in-Picture en vez de cortar la reproducción. Es el mismo
     * comportamiento que YouTube.
     */
    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        val state = (application as TubeApp).playback.value?.state?.value ?: return
        if (state.video != null && state.isPlaying && !state.audioOnly) {
            enterPip()
        }
    }

    override fun onDestroy() {
        MediaController.releaseFuture(mediaConnection)
        super.onDestroy()
    }
}

private val LocalTubeMediaController = staticCompositionLocalOf<MediaController?> { null }
private val TubeRed = Color(0xFFFF0033)
private val CardSurface = Color(0xFF161616)
private val ChipBg = Color(0xFF222222)
private val MutedText = Color(0xFFAAAAAA)

private fun speedLabel(speed: Float): String = when {
    speed == 1f -> "Normal (1x)"
    speed % 1f == 0f -> "${speed.toInt()}x"
    else -> "${speed}x"
}

@Composable
fun NuvoxTubeApp(
    playerController: TubePlayerController,
    isInPictureInPicture: Boolean,
    onEnterPictureInPicture: () -> Boolean,
    viewModel: TubeViewModel = viewModel()
) {
    val feed by viewModel.state.collectAsStateWithLifecycle()
    val playerState by playerController.state.collectAsStateWithLifecycle()
    val subscriptions by viewModel.subscriptions.collectAsStateWithLifecycle()
    val likedIds by viewModel.likedIds.collectAsStateWithLifecycle()
    val downloadedVariants by viewModel.downloadedVariants.collectAsStateWithLifecycle()
    val downloadingVariants by com.marco.nuvox.data.DownloadStatus.downloading.collectAsStateWithLifecycle()
    val externalRequest by viewModel.externalLink.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val notices = remember { SnackbarHostState() }

    var selectedTab by remember { mutableIntStateOf(0) }
    var isMiniPlayer by remember { mutableStateOf(false) }
    var showSearch by remember { mutableStateOf(false) }
    var searchText by remember { mutableStateOf("") }
    var channelTarget by remember { mutableStateOf<TubeVideo?>(null) }
    var shortsTarget by remember { mutableStateOf<TubeVideo?>(null) }
    var externalShort by remember { mutableStateOf(false) }
    var playlistTarget by remember { mutableStateOf<TubeLink.Playlist?>(null) }
    var openPlaylist by remember { mutableStateOf<TubeLinkedPlaylist?>(null) }
    var showPlaylist by remember { mutableStateOf(false) }
    var linkError by remember { mutableStateOf<String?>(null) }
    var showLinkTools by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var showIconAppearance by remember { mutableStateOf(false) }

    LaunchedEffect(externalRequest, isInPictureInPicture, playerController) {
        val request = externalRequest ?: return@LaunchedEffect
        if (isInPictureInPicture) return@LaunchedEffect
        showLinkTools = false
        linkError = null
        val current = { viewModel.isCurrentExternalLink(request) }
        when (val link = request.link) {
            null -> if (current()) linkError = "Compartí un enlace válido de un video, Short o playlist de YouTube."
            is TubeLink.Playlist -> {
                val playlist = loadExternalLink { linkedPlaylist(link) }
                if (!current()) return@LaunchedEffect
                if (playlist == null) {
                    linkError = "No se pudo abrir la playlist. Puede ser privada, estar eliminada o requerir conexión."
                } else {
                    playlistTarget = link
                    openPlaylist = playlist
                    showPlaylist = true
                    channelTarget = null
                    shortsTarget = null
                }
            }
            is TubeLink.Video -> {
                val revision = playerController.playbackRevision
                val outcome = loadExternalLink {
                    val video = request.video ?: linkedVideo(link.id)
                    val status = playerController.playExternal(video, link, revision, current)
                    status to video
                }
                if (!current()) return@LaunchedEffect
                when (outcome?.first) {
                    ExternalPlayback.OPENED -> {
                        val video = outcome.second
                        if (openPlaylist?.target?.id != link.playlist?.id) openPlaylist = null
                        else if (link.playlist != null) openPlaylist = openPlaylist?.copy(target = link.playlist)
                        playlistTarget = link.playlist
                        showPlaylist = false
                        channelTarget = null
                        isMiniPlayer = false
                        externalShort = link.shorts
                        shortsTarget = video.takeIf { link.shorts }
                    }
                    ExternalPlayback.UNAVAILABLE, null ->
                        linkError = "No se pudo abrir el video. Puede estar restringido o requerir conexión."
                    ExternalPlayback.SUPERSEDED -> Unit
                }
            }
        }
        viewModel.finishExternalLink(request)
    }
    LaunchedEffect(linkError) {
        val message = linkError ?: return@LaunchedEffect
        notices.showSnackbar(message, withDismissAction = true)
        linkError = null
    }

    val activeVideo = playerState.video

    LaunchedEffect(activeVideo?.id) {
        activeVideo?.let { viewModel.recordPlayed(it) }
    }

    LaunchedEffect(Unit) { viewModel.ensureLoaded() }

    val selectTab: (Int) -> Unit = { index ->
        selectedTab = index
        showSearch = false
        searchText = ""
        viewModel.setMode(
            when (index) {
                1 -> FeedMode.SHORTS
                2 -> FeedMode.SUBSCRIPTIONS
                3 -> FeedMode.LIBRARY
                else -> FeedMode.HOME
            }
        )
    }

    // En Picture-in-Picture sólo se dibuja el video: nada de barras ni feed.
    if (isInPictureInPicture && activeVideo != null) {
        Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
            if (playerState.audioOnly) {
                AudioOnlyArtwork(video = activeVideo, modifier = Modifier.fillMaxSize())
            } else {
                TubePlayerSurface(
                    attach = true,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
        return
    }

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        Scaffold(
            containerColor = Color.Black,
            topBar = {
                // La top bar del Home la gestiona TubeHomeScreen;
                // para las otras pestañas se mantiene la barra clásica.
                if (feed.mode != FeedMode.HOME) {
                    TubeTopBar(
                        onSearchClick = { showSearch = !showSearch },
                        searchActive = showSearch,
                        onLinksClick = { showLinkTools = true },
                        onAppearanceClick = { showSettings = true },
                        onNewsClick = {
                            selectedTab = 0
                            showSearch = false
                            searchText = ""
                            viewModel.loadChip("Novedades")
                        }
                    )
                }
            },
            bottomBar = {
                Column {
                    if (activeVideo != null && isMiniPlayer) {
                        TubeMiniPlayer(
                            video = activeVideo,
                            state = playerState,
                            controller = playerController,
                            onExpand = { isMiniPlayer = false },
                            onClose = {
                                playerController.stop()
                                isMiniPlayer = false
                            }
                        )
                    }
                    TubeBottomBar(selectedTab = selectedTab, onSelectTab = selectTab)
                }
            }
        ) { innerPadding ->
            if (feed.mode == FeedMode.HOME) {
                // ── Pantalla Home rediseñada ─────────────────────────────
                com.marco.nuvoxtube.ui.home.TubeHomeScreen(
                    feed = feed,
                    viewModel = viewModel,
                    onVideoClick = { video ->
                        playlistTarget = null
                        openPlaylist = null
                        playerController.play(video)
                        isMiniPlayer = false
                    },
                    onChannelClick = { channelTarget = it },
                    onSettingsClick = { showSettings = true },
                    onLinksClick = { showLinkTools = true },
                    modifier = Modifier.padding(innerPadding)
                )
            } else {
                // ── Resto de pestañas (Shorts, Suscripciones, Biblioteca) ─
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    if (feed.mode == FeedMode.LIBRARY) {
                        TubeLibraryTabs(
                            section = feed.librarySection,
                            canClearHistory = feed.librarySection == LibrarySection.HISTORY &&
                                feed.items.isNotEmpty(),
                            onSelect = viewModel::showLibrarySection,
                            onClearHistory = viewModel::clearHistory
                        )
                    }
                    if (showSearch) {
                        TubeSearchRow(
                            query = searchText,
                            onQueryChange = { searchText = it },
                            onSearch = {
                                selectedTab = 0
                                showSearch = false
                                viewModel.search(searchText)
                            }
                        )
                    }
                    TubeFeed(
                        state = feed,
                        onVideoClick = { video ->
                            if (feed.mode == FeedMode.SHORTS) {
                                isMiniPlayer = false
                                playlistTarget = null
                                openPlaylist = null
                                externalShort = false
                                shortsTarget = video
                            } else {
                                playlistTarget = null
                                openPlaylist = null
                                playerController.play(video)
                                isMiniPlayer = false
                            }
                        },
                        onChannelClick = { channelTarget = it },
                        onDeleteDownload = viewModel::deleteDownload,
                        onRetry = viewModel::retry
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = activeVideo != null && !isMiniPlayer && shortsTarget == null && !showPlaylist,
            enter = slideInVertically(initialOffsetY = { it }),
            exit = slideOutVertically(targetOffsetY = { it })
        ) {
            activeVideo?.let { current ->
                BackHandler(enabled = shortsTarget == null && !showPlaylist) {
                    isMiniPlayer = true
                }
                val isSubscribed = subscriptions.any { sub ->
                    if (current.channelUrl.isNotBlank() && sub.channelUrl.isNotBlank()) {
                        sub.channelUrl == current.channelUrl
                    } else {
                        sub.channel.equals(current.channel, ignoreCase = true)
                    }
                }
                val downloadName = tubeDownloadWorkName(
                    current.id, TubeSettings(context).downloadAudioOnly(playerState.audioOnly)
                )
                TubePlayerScreen(
                    video = current,
                    related = (openPlaylist?.videos ?: feed.items).filter { it.id != current.id }.distinctBy { it.id },
                    state = playerState,
                    controller = playerController,
                    attachVideo = !isMiniPlayer,
                    isSubscribed = isSubscribed,
                    isLiked = current.id in likedIds,
                    isDownloaded = downloadName in downloadedVariants,
                    isDownloading = downloadName in downloadingVariants,
                    onMinimize = { isMiniPlayer = true },
                    onSelectVideo = { video ->
                        val playlist = playlistTarget
                        if (playlist == null) {
                            playerController.play(video)
                            isMiniPlayer = false
                        } else {
                            viewModel.receiveExternalLink(TubeLinkRequest(
                                TubeLink.Video(video.id, music = playlist.music, playlist = playlist), video
                            ))
                        }
                    },
                    onOpenPlaylist = playlistTarget?.let { target ->
                        {
                            if (openPlaylist?.target?.id == target.id) showPlaylist = true
                            else viewModel.receiveExternalLink(TubeLinkRequest(target))
                        }
                    },
                    onToggleSubscription = {
                        viewModel.toggleSubscription(current)
                    },
                    onToggleLike = {
                        viewModel.toggleLike(current)
                    },
                    onOpenChannel = { channelTarget = current },
                    onChannelClick = { channelTarget = it },
                    onEnterPictureInPicture = onEnterPictureInPicture,
                    onAppSettings = { showSettings = true }
                )
            }
        }

        AnimatedVisibility(
            visible = channelTarget != null,
            enter = slideInVertically(initialOffsetY = { it }),
            exit = slideOutVertically(targetOffsetY = { it })
        ) {
            channelTarget?.let { target ->
                BackHandler { channelTarget = null }
                val isSubscribed = subscriptions.any { sub ->
                    if (target.channelUrl.isNotBlank() && sub.channelUrl.isNotBlank()) {
                        sub.channelUrl == target.channelUrl
                    } else {
                        sub.channel.equals(target.channel, ignoreCase = true)
                    }
                }
                TubeChannelScreen(
                    channel = target,
                    isSubscribed = isSubscribed,
                    onBack = { channelTarget = null },
                    onToggleSubscription = { viewModel.toggleSubscription(target) },
                    onVideoClick = { video ->
                        channelTarget = null
                        playlistTarget = null
                        openPlaylist = null
                        playerController.play(video)
                        isMiniPlayer = false
                    }
                )
            }
        }
        AnimatedVisibility(
            visible = shortsTarget != null && !showPlaylist,
            enter = slideInVertically(initialOffsetY = { it }),
            exit = slideOutVertically(targetOffsetY = { it })
        ) {
            shortsTarget?.let { opening ->
                val videos = if (externalShort) listOf(opening) else feed.items
                key(opening.id, externalShort) { TubeShortsScreen(
                    videos = videos,
                    initialIndex = videos.indexOfFirst { it.id == opening.id }
                        .coerceAtLeast(0),
                    state = playerState,
                    controller = playerController,
                    likedIds = likedIds,
                    onToggleLike = viewModel::toggleLike,
                    onClose = {
                        shortsTarget = null
                        isMiniPlayer = true
                    },
                    onOpenChannel = { video ->
                        shortsTarget = null
                        isMiniPlayer = true
                        channelTarget = video
                    }
                ) }
            }
        }

        val playlist = openPlaylist
        if (showPlaylist && playlist != null) {
            TubeLinkedPlaylistScreen(
                playlist = playlist,
                opening = externalRequest != null,
                onBack = { showPlaylist = false },
                onPageLoaded = { if (openPlaylist === playlist) openPlaylist = it },
                onPlay = { index, video ->
                    val target = playlist.target.copy(index = index + 1)
                    viewModel.receiveExternalLink(TubeLinkRequest(
                        TubeLink.Video(video.id, music = target.music, playlist = target), video
                    ))
                }
            )
        }
        if (externalRequest != null) {
            LinearProgressIndicator(Modifier.align(Alignment.TopCenter).fillMaxWidth(), color = TubeRed)
        }
        SnackbarHost(notices, Modifier.align(Alignment.BottomCenter).navigationBarsPadding())
    }
    if (showLinkTools) {
        TubeLinkTools(
            onDismiss = { showLinkTools = false },
            onOpen = {
                showLinkTools = false
                viewModel.receiveExternalLink(TubeLinkRequest(it))
            },
            onSettings = {
                showLinkTools = false
                context.openTubeLinkSettings()
            }
        )
    }
    if (showSettings) {
        BackHandler { showSettings = false }
        TubeSettingsScreen(
            playerState = playerState,
            onQuality = playerController::setQuality,
            onSpeed = playerController::setPlaybackSpeed,
            onAudioOnly = playerController::setAudioOnly,
            onIconClick = { showIconAppearance = true },
            onLinksClick = { context.openTubeLinkSettings() },
            onDownloadsClick = {
                showSettings = false
                selectTab(3)
                viewModel.showLibrarySection(LibrarySection.DOWNLOADS)
            },
            onClearHistory = viewModel::clearHistory,
            onClose = { showSettings = false }
        )
    }
    if (showIconAppearance) {
        TubeIconAppearanceDialog(onDismiss = { showIconAppearance = false })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TubeLinkedPlaylistScreen(
    playlist: TubeLinkedPlaylist,
    opening: Boolean,
    onBack: () -> Unit,
    onPageLoaded: (TubeLinkedPlaylist) -> Unit,
    onPlay: (Int, TubeVideo) -> Unit
) {
    val scope = rememberCoroutineScope()
    val state = rememberLazyListState()
    var loading by remember(playlist.target.id) { mutableStateOf(false) }
    var pageError by remember(playlist.target.id) { mutableStateOf(false) }
    val index = playlist.target.index?.minus(1)
    LaunchedEffect(playlist.target.id, index, playlist.videos.size) {
        if (index != null && index in playlist.videos.indices) state.scrollToItem(index)
    }
    BackHandler(onBack = onBack)
    Column(Modifier.fillMaxSize().background(Color.Black)) {
        TopAppBar(
            title = { Text(playlist.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Volver")
                }
            }
        )
        if (playlist.channel.isNotBlank()) {
            Text(playlist.channel, color = MutedText, modifier = Modifier.padding(horizontal = 16.dp))
        }
        LazyColumn(state = state, modifier = Modifier.fillMaxSize()) {
            itemsIndexed(playlist.videos) { position, video ->
                TubeVideoCard(video = video, onClick = { if (!opening) onPlay(position, video) })
            }
            if (playlist.videos.isEmpty() && playlist.nextPage == null) {
                item { Text("La playlist no tiene videos disponibles.", Modifier.padding(16.dp)) }
            }
            if (playlist.nextPage != null) item {
                Column(Modifier.padding(16.dp)) {
                    if (pageError) Text("No se pudo cargar la siguiente página.")
                    TextButton(enabled = !loading, onClick = {
                        loading = true
                        pageError = false
                        scope.launch {
                            val page = loadExternalLink { moreLinkedPlaylist(playlist) }
                            loading = false
                            if (page == null) pageError = true else onPageLoaded(page)
                        }
                    }) {
                        Text(if (loading) "Cargando…" else "Cargar más")
                    }
                }
            }
        }
    }
}

@Composable
private fun TubeFeed(
    state: FeedUiState,
    onVideoClick: (TubeVideo) -> Unit,
    onChannelClick: (TubeVideo) -> Unit,
    onDeleteDownload: (TubeVideo) -> Unit = {},
    onRetry: () -> Unit
) {
    when {
        state.isLoading && state.items.isEmpty() -> {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = TubeRed)
            }
        }

        state.items.isEmpty() -> {
            Column(
                modifier = Modifier.fillMaxSize().padding(32.dp),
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
        }

        else -> {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 24.dp)
            ) {
                val sectionTitle = when (state.mode) {
                    FeedMode.SHORTS -> "Shorts"
                    FeedMode.SUBSCRIPTIONS -> "Suscripciones"
                    FeedMode.LIBRARY -> when (state.librarySection) {
                        LibrarySection.HISTORY -> "Historial"
                        LibrarySection.LIKED -> "Me gusta"
                        LibrarySection.DOWNLOADS -> "Descargas"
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
                if (state.isLoading) {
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
                        TubeVideoCard(
                            video = video,
                            onClick = { onVideoClick(video) },
                            onChannelClick = { onChannelClick(video) },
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

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TubeShortsScreen(
    videos: List<TubeVideo>,
    initialIndex: Int,
    state: PlayerUiState,
    controller: TubePlayerController,
    likedIds: Set<String>,
    onToggleLike: (TubeVideo) -> Unit,
    onClose: () -> Unit,
    onOpenChannel: (TubeVideo) -> Unit
) {
    if (videos.isEmpty()) return

    val pagerState = rememberPagerState(
        initialPage = initialIndex.coerceIn(0, videos.lastIndex),
        pageCount = { videos.size }
    )

    BackHandler(onBack = onClose)

    // Al cambiar de página se prepara el video de esa página en el mismo
    // ExoPlayer; sólo la página visible dibuja la superficie de video.
    LaunchedEffect(pagerState.currentPage) {
        val video = videos.getOrNull(pagerState.currentPage) ?: return@LaunchedEffect
        if (controller.state.value.video?.id != video.id) controller.play(video)
    }

    VerticalPager(
        state = pagerState,
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
        beyondViewportPageCount = 1
    ) { page ->
        val video = videos[page]
        val isActive = state.video?.id == video.id

        Box(modifier = Modifier.fillMaxSize()) {
            if (video.thumbnail.isNotBlank()) {
                AsyncImage(
                    model = video.thumbnail,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }

            if (isActive && !state.audioOnly) {
                TubePlayerSurface(
                    attach = true,
                    modifier = Modifier.fillMaxSize()
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Black.copy(alpha = 0.45f),
                            0.25f to Color.Transparent,
                            0.65f to Color.Transparent,
                            1f to Color.Black.copy(alpha = 0.80f)
                        )
                    )
            )

            // Tocar el video lo pausa o reanuda, como en YouTube Shorts.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {
                        if (isActive) controller.togglePlayPause()
                    }
            )

            if (isActive && state.isBuffering) {
                CircularProgressIndicator(
                    modifier = Modifier.align(Alignment.Center),
                    color = Color.White
                )
            } else if (isActive && !state.isPlaying) {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = "Reproducir",
                    tint = Color.White.copy(alpha = 0.9f),
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(64.dp)
                )
            }

            if (isActive && state.error != null) {
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = state.error,
                        color = Color.White,
                        fontSize = 13.sp
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Button(
                        onClick = { controller.retry() },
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

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onClose) {
                    Icon(Icons.Rounded.Close, contentDescription = "Cerrar", tint = Color.White)
                }
                Text(
                    text = "Shorts",
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp
                )
            }

            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 16.dp, end = 76.dp, bottom = 28.dp)
            ) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .clickable { onOpenChannel(video) }
                        .padding(vertical = 4.dp, horizontal = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (video.channelAvatar.isNotBlank()) {
                        AsyncImage(
                            model = video.channelAvatar,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(ChipBg)
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(ChipBg),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = video.channel.take(1).uppercase(),
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = video.channel,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = video.title,
                    color = Color.White,
                    fontSize = 14.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Column(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 12.dp, bottom = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                IconButton(onClick = { onToggleLike(video) }) {
                    Icon(
                        imageVector = if (video.id in likedIds) {
                            Icons.Rounded.Favorite
                        } else {
                            Icons.Rounded.FavoriteBorder
                        },
                        contentDescription = "Me gusta",
                        tint = if (video.id in likedIds) TubeRed else Color.White,
                        modifier = Modifier.size(30.dp)
                    )
                }
                Text("Me gusta", color = Color.White, fontSize = 10.sp)
                Spacer(modifier = Modifier.height(12.dp))
                IconButton(onClick = { onOpenChannel(video) }) {
                    Icon(
                        imageVector = Icons.Rounded.AccountCircle,
                        contentDescription = "Ver canal",
                        tint = Color.White,
                        modifier = Modifier.size(30.dp)
                    )
                }
                Text("Canal", color = Color.White, fontSize = 10.sp)
            }
        }
    }
}

@Composable
private fun TubeSearchRow(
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TubeTopBar(
    onSearchClick: () -> Unit,
    searchActive: Boolean,
    onNewsClick: () -> Unit,
    onLinksClick: () -> Unit,
    onAppearanceClick: () -> Unit
) {
    TopAppBar(
        colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Black),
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
            IconButton(onClick = onAppearanceClick) {
                Icon(Icons.Rounded.Settings, contentDescription = "Configuración", tint = Color.White)
            }
            IconButton(onClick = onLinksClick) {
                Icon(Icons.Rounded.Link, contentDescription = "Abrir o configurar enlaces", tint = Color.White)
            }
            IconButton(onClick = onNewsClick) {
                Icon(Icons.Rounded.NotificationsNone, contentDescription = "Novedades", tint = Color.White)
            }
            IconButton(onClick = onSearchClick) {
                Icon(
                    imageVector = if (searchActive) Icons.Rounded.Close else Icons.Rounded.Search,
                    contentDescription = if (searchActive) "Cerrar búsqueda" else "Buscar",
                    tint = Color.White
                )
            }
        }
    )
}

@Composable
private fun TubeCategoryPills(selected: String, onSelect: (String) -> Unit) {
    val chips = listOf("Todo", "Novedades", "Musica", "En directo", "Videojuegos", "Infantil", "Programacion", "Podcasts")
    LazyRow(
        modifier = Modifier
            .fillMaxWidth()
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

@Composable
private fun TubeLibraryTabs(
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
        listOf(
            LibrarySection.LIKED to "Me gusta",
            LibrarySection.HISTORY to "Historial",
            LibrarySection.DOWNLOADS to "Descargas"
        ).forEach { (value, label) ->
            val isSelected = section == value
            Box(
                modifier = Modifier
                    .padding(end = 8.dp)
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
        Spacer(modifier = Modifier.weight(1f))
        if (canClearHistory) {
            Text(
                text = "Borrar historial",
                color = MutedText,
                fontSize = 12.sp,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onClearHistory)
                    .padding(horizontal = 8.dp, vertical = 6.dp)
            )
        }
    }
}

@Composable
private fun TubeVideoCard(
    video: TubeVideo,
    onClick: () -> Unit,
    onChannelClick: () -> Unit = {},
    onDeleteDownload: (() -> Unit)? = null
) {
    val context = LocalContext.current
    var menuExpanded by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp)
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(12.dp))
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
                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.45f))
                        )
                    )
            )
            Icon(
                imageVector = Icons.Rounded.PlayCircleOutline,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.75f),
                modifier = Modifier
                    .size(58.dp)
                    .align(Alignment.Center)
            )
            if (video.isDownloaded) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(10.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color(0xFF00AA44).copy(alpha = 0.9f))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = "Descargado",
                        color = Color.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            if (video.durationText.isNotBlank()) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(10.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color.Black.copy(alpha = 0.82f))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = video.durationText,
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.Top
        ) {
            if (video.channelAvatar.isNotBlank()) {
                AsyncImage(
                    model = video.channelAvatar,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(ChipBg)
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(ChipBg),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = video.channel.take(1).uppercase(),
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp
                    )
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = video.title,
                    color = Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    lineHeight = 20.sp
                )
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = video.metaLine,
                    color = MutedText,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Box {
                IconButton(onClick = { menuExpanded = true }, modifier = Modifier.size(28.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = "Mas opciones",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                    modifier = Modifier.background(CardSurface)
                ) {
                    DropdownMenuItem(
                        text = { Text("Ver canal", color = Color.White, fontSize = 14.sp) },
                        leadingIcon = {
                            Icon(Icons.Rounded.AccountCircle, contentDescription = null, tint = Color.White)
                        },
                        onClick = {
                            menuExpanded = false
                            onChannelClick()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Compartir", color = Color.White, fontSize = 14.sp) },
                        leadingIcon = {
                            Icon(Icons.Rounded.Share, contentDescription = null, tint = Color.White)
                        },
                        onClick = {
                            menuExpanded = false
                            context.shareVideo(video.watchUrl, video.title)
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Abrir en YouTube", color = Color.White, fontSize = 14.sp) },
                        leadingIcon = {
                            Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, tint = Color.White)
                        },
                        onClick = {
                            menuExpanded = false
                            context.openInYouTube(video.watchUrl)
                        }
                    )
                    if (video.isDownloaded || onDeleteDownload != null) {
                        DropdownMenuItem(
                            text = { Text("Eliminar descarga", color = TubeRed, fontSize = 14.sp) },
                            leadingIcon = {
                                Icon(Icons.Rounded.Delete, contentDescription = null, tint = TubeRed)
                            },
                            onClick = {
                                menuExpanded = false
                                onDeleteDownload?.invoke()
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TubePlayerScreen(
    video: TubeVideo,
    related: List<TubeVideo>,
    state: PlayerUiState,
    controller: TubePlayerController,
    attachVideo: Boolean,
    isSubscribed: Boolean,
    isLiked: Boolean,
    isDownloaded: Boolean,
    isDownloading: Boolean,
    onMinimize: () -> Unit,
    onSelectVideo: (TubeVideo) -> Unit,
    onOpenPlaylist: (() -> Unit)?,
    onToggleSubscription: () -> Unit,
    onToggleLike: () -> Unit,
    onOpenChannel: () -> Unit,
    onChannelClick: (TubeVideo) -> Unit,
    onEnterPictureInPicture: () -> Boolean,
    onAppSettings: () -> Unit
) {
    val context = LocalContext.current
    val view = LocalView.current
    val activity = remember(view, context) { context.findActivity() }
    var fullscreen by remember { mutableStateOf(false) }

    DisposableEffect(fullscreen, activity, view) {
        val window = activity?.window
        val insets = window?.let { WindowCompat.getInsetsController(it, view) }
        if (fullscreen && activity != null && insets != null) {
            insets.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            insets.hide(WindowInsetsCompat.Type.systemBars())
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        } else if (activity != null && insets != null) {
            insets.show(WindowInsetsCompat.Type.systemBars())
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
        onDispose {
            if (fullscreen && activity != null && insets != null) {
                insets.show(WindowInsetsCompat.Type.systemBars())
                activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
        }
    }

    BackHandler(enabled = fullscreen) { fullscreen = false }

    if (fullscreen) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
        ) {
            VideoStage(
                video = video,
                state = state,
                controller = controller,
                attachVideo = attachVideo,
                isFullscreen = true,
                onMinimize = onMinimize,
                onToggleFullscreen = { fullscreen = false },
                onEnterPictureInPicture = onEnterPictureInPicture,
                onAppSettings = { fullscreen = false; onAppSettings() },
                modifier = Modifier.fillMaxSize()
            )
        }
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .statusBarsPadding()
    ) {
        VideoStage(
            video = video,
            state = state,
            controller = controller,
            attachVideo = attachVideo,
            isFullscreen = false,
            onMinimize = onMinimize,
            onToggleFullscreen = { fullscreen = true },
            onEnterPictureInPicture = onEnterPictureInPicture,
            onAppSettings = onAppSettings,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
        )

        state.error?.let { message ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = message,
                    color = TubeRed,
                    fontSize = 12.sp,
                    modifier = Modifier.weight(1f)
                )
                if (state.canRetry) {
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "Reintentar",
                        color = TubeRed,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(TubeRed.copy(alpha = 0.15f))
                            .clickable { controller.retry() }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 32.dp)
        ) {
            item {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text(
                        text = video.title,
                        color = Color.White,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        lineHeight = 23.sp
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = listOf(video.views, video.published, "Sin anuncios (Motor Nuvox)")
                            .filter { it.isNotBlank() }
                            .joinToString(" • "),
                        color = MutedText,
                        fontSize = 12.sp
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(onClick = onOpenChannel)
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (video.channelAvatar.isNotBlank()) {
                            AsyncImage(
                                model = video.channelAvatar,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(ChipBg)
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(ChipBg),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(video.channel.take(1).uppercase(), color = Color.White, fontWeight = FontWeight.Bold)
                            }
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(video.channel, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            Text("YouTube · Ver canal", color = MutedText, fontSize = 12.sp)
                        }
                        Button(
                            onClick = onToggleSubscription,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isSubscribed) ChipBg else Color.White,
                                contentColor = if (isSubscribed) Color.White else Color.Black
                            ),
                            shape = RoundedCornerShape(50),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = if (isSubscribed) "Suscrito" else "Suscribirse",
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (onOpenPlaylist != null) {
                            ActionPill(Icons.Rounded.PlaylistPlay, "Playlist", onClick = onOpenPlaylist)
                        }
                        ActionPill(
                            icon = Icons.Rounded.ThumbUp,
                            text = if (isLiked) "Te gusta" else "Me gusta",
                            active = isLiked,
                            onClick = onToggleLike
                        )
                        ActionPill(
                            icon = Icons.Rounded.Headphones,
                            text = if (state.audioOnly) "Solo Audio: ON" else "Solo Audio",
                            active = state.audioOnly,
                            onClick = controller::toggleAudioOnly
                        )
                        ActionPill(
                            icon = when {
                                isDownloading -> Icons.Rounded.Sync
                                isDownloaded -> Icons.Rounded.CheckCircle
                                else -> Icons.Rounded.Download
                            },
                            text = when {
                                isDownloading -> "Descargando…"
                                isDownloaded -> "Descargado"
                                else -> "Descargar"
                            },
                            active = isDownloaded || isDownloading,
                            onClick = {
                                if (isDownloading) {
                                    Toast.makeText(context, "La descarga ya está en curso.", Toast.LENGTH_SHORT).show()
                                    return@ActionPill
                                }
                                if (isDownloaded) {
                                    Toast.makeText(context, "Este contenido ya está descargado en tu Biblioteca.", Toast.LENGTH_SHORT).show()
                                    return@ActionPill
                                }
                                // En Android 13+ pedimos permiso de notificaciones antes
                                // de lanzar el Worker (que muestra una notificación de progreso).
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    val hasPermission = context.checkSelfPermission(
                                        android.Manifest.permission.POST_NOTIFICATIONS
                                    ) == android.content.pm.PackageManager.PERMISSION_GRANTED
                                    if (!hasPermission) {
                                        activity?.requestPermissions(
                                            arrayOf(android.Manifest.permission.POST_NOTIFICATIONS),
                                            /* requestCode = */ 1001
                                        )
                                        // Lanzamos la descarga de todas formas; si el usuario
                                        // deniega el permiso, el Worker sigue corriendo
                                        // pero sin notificación visible.
                                    }
                                }

                                val downloadSettings = TubeSettings(context)
                                val audioOnly = downloadSettings.downloadAudioOnly(state.audioOnly)
                                val constraints = androidx.work.Constraints.Builder()
                                    .setRequiredNetworkType(
                                        if (downloadSettings.wifiOnlyDownloads) androidx.work.NetworkType.UNMETERED
                                        else androidx.work.NetworkType.CONNECTED
                                    )
                                    .build()
                                val workRequest = androidx.work.OneTimeWorkRequestBuilder<TubeDownloadWorker>()
                                    .setConstraints(constraints)
                                    .setInputData(
                                        androidx.work.workDataOf(
                                            TubeDownloadWorker.KEY_VIDEO_ID   to video.id,
                                            TubeDownloadWorker.KEY_TITLE      to video.title,
                                            TubeDownloadWorker.KEY_CHANNEL    to video.channel,
                                            TubeDownloadWorker.KEY_THUMBNAIL  to video.thumbnail,
                                            TubeDownloadWorker.KEY_AUDIO_ONLY to audioOnly
                                        )
                                    )
                                    .build()
                                androidx.work.WorkManager.getInstance(context).enqueueUniqueWork(
                                    tubeDownloadWorkName(video.id, audioOnly),
                                    androidx.work.ExistingWorkPolicy.KEEP,
                                    workRequest
                                )

                                val tipoDescarga = if (audioOnly) "audio" else "video"
                                Toast.makeText(
                                    context,
                                    "Descargando ${tipoDescarga} «${video.title}»…",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        )
                        ActionPill(
                            icon = Icons.Rounded.PictureInPictureAlt,
                            text = "Ventana PiP",
                            onClick = {
                                if (!onEnterPictureInPicture()) {
                                    Toast.makeText(
                                        context,
                                        "Picture-in-Picture no está disponible en este dispositivo.",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            }
                        )
                        ActionPill(
                            icon = Icons.Rounded.Share,
                            text = "Compartir",
                            onClick = { context.shareVideo(video.watchUrl, video.title) }
                        )
                        ActionPill(
                            icon = Icons.AutoMirrored.Rounded.OpenInNew,
                            text = "Ver en YouTube",
                            onClick = { context.openInYouTube(video.watchUrl) }
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // Descripción expandible (cargada lazy del video)
                    TubeVideoDescription(videoId = video.id, initialDescription = video.description)

                    TubeCommentsSection(videoId = video.id)
                }
            }

            item {
                Text(
                    text = "A continuacion",
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                )
            }

            items(related, key = { "rel_${it.id}" }) { item ->
                TubeVideoCard(
                    video = item,
                    onClick = { onSelectVideo(item) },
                    onChannelClick = { onChannelClick(item) }
                )
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}

private fun cleanHtmlDescription(raw: String): String {
    if (raw.isBlank()) return ""
    return raw
        .replace(Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE), "\n")
        .replace(Regex("""<p\s*/?>""", RegexOption.IGNORE_CASE), "\n")
        .replace(Regex("""</p>""", RegexOption.IGNORE_CASE), "\n")
        .replace(Regex("""<a[^>]*href="([^"]*)"[^>]*>.*?</a>""", RegexOption.IGNORE_CASE), "$1")
        .replace(Regex("""<[^>]+>"""), "")
        .replace("&amp;", "&")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&apos;", "'")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&nbsp;", " ")
        .trim()
}

/**
 * Descripción real del video dada por el artista o creador, cargada desde StreamInfo
 * de NewPipeExtractor. Se muestra colapsada por defecto con botón expandible.
 */
@Composable
private fun TubeVideoDescription(videoId: String, initialDescription: String) {
    var rawDescription by remember(videoId) { mutableStateOf(initialDescription) }
    var loading by remember(videoId) { mutableStateOf(initialDescription.isBlank()) }
    var expanded by remember { mutableStateOf(false) }

    LaunchedEffect(videoId) {
        if (rawDescription.isNotBlank()) { loading = false; return@LaunchedEffect }
        loading = true
        val result = withContext(Dispatchers.IO) {
            runCatching {
                val info = StreamInfo
                    .getInfo(NewPipe.getService(0), "https://www.youtube.com/watch?v=$videoId")
                info.description?.content?.trim().orEmpty()
            }
        }
        rawDescription = result.getOrNull().orEmpty()
        loading = false
    }

    val cleaned = remember(rawDescription) { cleanHtmlDescription(rawDescription) }

    if (!loading && cleaned.isBlank()) return

    Spacer(modifier = Modifier.height(10.dp))
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(CardSurface)
            .clickable { expanded = !expanded }
            .padding(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Rounded.Description,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = "Descripción",
                color = Color.White,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.weight(1f))
            if (loading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(14.dp),
                    color = TubeRed,
                    strokeWidth = 2.dp
                )
            } else {
                Text(
                    text = if (expanded) "Ocultar" else "Mostrar",
                    color = MutedText,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        if (loading) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Cargando descripción del artista…",
                color = MutedText,
                fontSize = 12.sp
            )
        } else if (cleaned.isNotBlank()) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = cleaned,
                color = Color.White.copy(alpha = 0.92f),
                fontSize = 13.sp,
                lineHeight = 18.sp,
                maxLines = if (expanded) Int.MAX_VALUE else 3,
                overflow = if (expanded) TextOverflow.Visible else TextOverflow.Ellipsis
            )
            if (!expanded && cleaned.length > 80) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "… ver más",
                    color = TubeRed,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

/**
 * Comentarios reales del video. La extracción es bloqueante, así que corre en
 * `Dispatchers.IO` y no frena la reproducción.
 */
@Composable
private fun TubeCommentsSection(videoId: String) {
    var page by remember(videoId) { mutableStateOf<TubeCommentsPage?>(null) }
    var loading by remember(videoId) { mutableStateOf(true) }
    var loadingMore by remember(videoId) { mutableStateOf(false) }
    var error by remember(videoId) { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(videoId) {
        loading = true
        error = null
        page = null
        runCatching {
            withContext(Dispatchers.IO) { YouTubeCommentsApi.fetchComments(videoId) }
        }.onSuccess {
            page = it
        }.onFailure {
            android.util.Log.w("NuvoxComments", "No se pudieron cargar los comentarios", it)
            error = "No se pudieron cargar los comentarios."
        }
        loading = false
    }

    val comments = page?.comments.orEmpty()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(CardSurface)
            .padding(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Comentarios", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            val total = page?.totalCount ?: -1
            if (total > 0) {
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "($total)",
                    color = MutedText,
                    fontSize = 12.sp
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        when {
            loading -> Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    color = TubeRed,
                    strokeWidth = 2.dp
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text("Cargando comentarios…", color = MutedText, fontSize = 13.sp)
            }

            error != null -> Text(error ?: "", color = MutedText, fontSize = 13.sp)

            page?.disabled == true -> Text(
                text = "El autor desactivó los comentarios en este video.",
                color = MutedText,
                fontSize = 13.sp
            )

            comments.isEmpty() -> Text(
                text = "Este video todavía no tiene comentarios.",
                color = MutedText,
                fontSize = 13.sp
            )

            else -> Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                comments.forEach { comment ->
                    TubeCommentRow(comment)
                }

                if (loadingMore) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            color = TubeRed,
                            strokeWidth = 2.dp
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Cargando más comentarios…", color = MutedText, fontSize = 12.sp)
                    }
                } else if (page?.hasMore == true) {
                    Text(
                        text = "Ver más comentarios",
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(50))
                            .background(ChipBg)
                            .clickable {
                                if (loadingMore) return@clickable
                                loadingMore = true
                                scope.launch {
                                    val more = withContext(Dispatchers.IO) {
                                        runCatching {
                                            YouTubeCommentsApi.fetchMoreComments(videoId)
                                        }.getOrNull()
                                    }
                                    page = page?.let { current ->
                                        if (more == null) {
                                            current.copy(hasMore = false)
                                        } else {
                                            current.copy(
                                                comments = (current.comments + more.comments)
                                                    .distinctBy { it.id },
                                                hasMore = more.hasMore
                                            )
                                        }
                                    }
                                    loadingMore = false
                                }
                            }
                            .padding(vertical = 10.dp),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                }
            }
        }
    }
}

@Composable
private fun TubeCommentRow(comment: TubeComment) {
    Row(modifier = Modifier.fillMaxWidth()) {
        if (comment.avatar.isNotBlank()) {
            AsyncImage(
                model = comment.avatar,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(ChipBg)
            )
        } else {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(ChipBg),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = comment.author.take(1).uppercase(),
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp
                )
            }
        }

        Spacer(modifier = Modifier.width(10.dp))

        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (comment.pinned) {
                    Text("📌 ", fontSize = 11.sp)
                }
                Text(
                    text = comment.author,
                    color = Color.White,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (comment.heartedByUploader) {
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("❤️", fontSize = 10.sp)
                }
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = comment.published,
                    color = MutedText,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.height(3.dp))

            Text(
                text = comment.text,
                color = Color.White,
                fontSize = 13.sp,
                lineHeight = 18.sp
            )

            val footer = listOfNotNull(
                comment.likes.takeIf { it.isNotBlank() }?.let { "👍 $it" },
                comment.replyCount.takeIf { it > 0 }?.let {
                    if (it == 1) "1 respuesta" else "$it respuestas"
                }
            ).joinToString("  ·  ")

            if (footer.isNotBlank()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(text = footer, color = MutedText, fontSize = 11.sp)
            }
        }
    }
}

/**
 * Pantalla de canal con sus videos reales. Se abre desde el nombre del canal
 * en el reproductor o desde el menú ⋮ de cada tarjeta.
 */
@Composable
private fun TubeChannelScreen(
    channel: TubeVideo,
    isSubscribed: Boolean,
    onBack: () -> Unit,
    onToggleSubscription: () -> Unit,
    onVideoClick: (TubeVideo) -> Unit
) {
    var videos by remember(channel.channelUrl, channel.channel) {
        mutableStateOf<List<TubeVideo>>(emptyList())
    }
    var loading by remember(channel.channelUrl, channel.channel) { mutableStateOf(true) }
    var error by remember(channel.channelUrl, channel.channel) { mutableStateOf<String?>(null) }
    var reloadKey by remember { mutableIntStateOf(0) }

    LaunchedEffect(channel.channelUrl, channel.channel, reloadKey) {
        loading = true
        error = null
        val result = withContext(Dispatchers.IO) {
            runCatching {
                if (channel.channelUrl.isNotBlank()) {
                    YouTubeSearchApi.channelVideos(channel.channelUrl, limit = 30)
                } else {
                    YouTubeSearchApi.searchVideos(channel.channel, limit = 30)
                }
            }
        }
        result.onSuccess { loaded ->
            videos = loaded
            if (loaded.isEmpty()) {
                error = "Este canal no tiene videos públicos para mostrar."
            }
        }.onFailure {
            android.util.Log.w("NuvoxChannel", "No se pudo cargar ${channel.channel}", it)
            error = "No se pudieron cargar los videos del canal."
        }
        loading = false
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .statusBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Volver",
                    tint = Color.White
                )
            }
            if (channel.channelAvatar.isNotBlank()) {
                AsyncImage(
                    model = channel.channelAvatar,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(ChipBg)
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(ChipBg),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = channel.channel.take(1).uppercase(),
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = channel.channel,
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text("YouTube", color = MutedText, fontSize = 12.sp)
            }
            Button(
                onClick = onToggleSubscription,
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isSubscribed) ChipBg else Color.White,
                    contentColor = if (isSubscribed) Color.White else Color.Black
                ),
                shape = RoundedCornerShape(50),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
            ) {
                Text(
                    text = if (isSubscribed) "Suscrito" else "Suscribirse",
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp
                )
            }
        }

        HorizontalDivider(color = Color.White.copy(alpha = 0.10f))

        when {
            loading -> Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = TubeRed)
            }

            error != null -> Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = error ?: "",
                    color = MutedText,
                    fontSize = 13.sp
                )
                Spacer(modifier = Modifier.height(12.dp))
                Button(
                    onClick = { reloadKey++ },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color.White,
                        contentColor = Color.Black
                    ),
                    shape = RoundedCornerShape(50)
                ) {
                    Text("Reintentar", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }
            }

            else -> LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = 10.dp, bottom = 24.dp)
            ) {
                item {
                    Text(
                        text = "Videos del canal",
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                    )
                }
                items(videos, key = { it.id }) { video ->
                    TubeVideoCard(
                        video = video,
                        onClick = { onVideoClick(video) }
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                }
            }
        }
    }
}

/**
 * Capa de video + controles propios. Se reutiliza en pantalla normal y en
 * pantalla completa para no duplicar la lógica de calidad/subtítulos/PiP.
 */
@Composable
private fun VideoStage(
    video: TubeVideo,
    state: PlayerUiState,
    controller: TubePlayerController,
    attachVideo: Boolean,
    isFullscreen: Boolean,
    onMinimize: () -> Unit,
    onToggleFullscreen: () -> Unit,
    onEnterPictureInPicture: () -> Boolean,
    onAppSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var qualityMenuExpanded by remember { mutableStateOf(false) }
    var settingsMenuExpanded by remember { mutableStateOf(false) }
    var dragging by remember { mutableStateOf(false) }
    var draggedFraction by remember { mutableFloatStateOf(0f) }

    Box(
        modifier = modifier.background(
            Brush.linearGradient(listOf(CardSurface, Color.Black))
        )
    ) {
        if (state.audioOnly) {
            AudioOnlyArtwork(video = video, modifier = Modifier.fillMaxSize())
        } else {
            TubePlayerSurface(
                attach = attachVideo,
                modifier = Modifier.fillMaxSize()
            )
        }

        if (state.isBuffering) {
            CircularProgressIndicator(
                color = TubeRed,
                modifier = Modifier
                    .size(38.dp)
                    .align(Alignment.Center)
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (isFullscreen) {
                IconButton(onClick = onToggleFullscreen) {
                    Icon(
                        Icons.Rounded.FullscreenExit,
                        contentDescription = "Salir de pantalla completa",
                        tint = Color.White,
                        modifier = Modifier.size(30.dp)
                    )
                }
            } else {
                IconButton(onClick = onMinimize) {
                    Icon(
                        Icons.Rounded.KeyboardArrowDown,
                        contentDescription = "Minimizar",
                        tint = Color.White,
                        modifier = Modifier.size(30.dp)
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box {
                    Surface(
                        color = Color.Black.copy(alpha = 0.6f),
                        shape = RoundedCornerShape(6.dp),
                        modifier = Modifier.clickable { qualityMenuExpanded = true }
                    ) {
                        Text(
                            text = state.qualityLabel,
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                    DropdownMenu(
                        expanded = qualityMenuExpanded,
                        onDismissRequest = { qualityMenuExpanded = false },
                        modifier = Modifier.background(CardSurface)
                    ) {
                        TubePlayerController.QUALITY_OPTIONS.forEach { height ->
                            DropdownMenuItem(
                                text = { Text("${height}p", color = Color.White, fontSize = 13.sp) },
                                trailingIcon = {
                                    if (state.qualityHeight == height) {
                                        Icon(Icons.Rounded.Check, contentDescription = null, tint = TubeRed)
                                    }
                                },
                                onClick = {
                                    qualityMenuExpanded = false
                                    controller.setQuality(height)
                                }
                            )
                        }
                    }
                }
                IconButton(onClick = controller::toggleSubtitles) {
                    Icon(
                        Icons.Rounded.Subtitles,
                        contentDescription = "Subtitulos",
                        tint = when {
                            state.subtitlesEnabled -> TubeRed
                            state.hasSubtitles -> Color.White
                            else -> Color.White.copy(alpha = 0.55f)
                        }
                    )
                }
                IconButton(onClick = {
                    if (!onEnterPictureInPicture()) {
                        Toast.makeText(
                            context,
                            "Picture-in-Picture no está disponible en este dispositivo.",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }) {
                    Icon(Icons.Rounded.PictureInPictureAlt, contentDescription = "Ventana PiP", tint = Color.White)
                }
                Box {
                    IconButton(onClick = { settingsMenuExpanded = true }) {
                        Icon(Icons.Rounded.Settings, contentDescription = "Ajustes", tint = Color.White)
                    }
                    DropdownMenu(
                        expanded = settingsMenuExpanded,
                        onDismissRequest = { settingsMenuExpanded = false },
                        modifier = Modifier.background(CardSurface)
                    ) {
                        Text(
                            text = "Calidad",
                            color = MutedText,
                            fontSize = 11.sp,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                        )
                        TubePlayerController.QUALITY_OPTIONS.forEach { height ->
                            DropdownMenuItem(
                                text = { Text("${height}p", color = Color.White, fontSize = 13.sp) },
                                trailingIcon = {
                                    if (state.qualityHeight == height) {
                                        Icon(Icons.Rounded.Check, contentDescription = null, tint = TubeRed)
                                    }
                                },
                                onClick = {
                                    settingsMenuExpanded = false
                                    controller.setQuality(height)
                                }
                            )
                        }
                        HorizontalDivider(color = Color.White.copy(alpha = 0.12f))
                        DropdownMenuItem(
                            text = {
                                Text(
                                    if (state.audioOnly) "Solo audio: ON" else "Solo audio",
                                    color = Color.White,
                                    fontSize = 13.sp
                                )
                            },
                            leadingIcon = {
                                Icon(Icons.Rounded.Headphones, contentDescription = null, tint = Color.White)
                            },
                            onClick = {
                                settingsMenuExpanded = false
                                controller.toggleAudioOnly()
                            }
                        )
                        DropdownMenuItem(
                            text = {
                                Text(
                                    if (state.subtitlesEnabled) "Subtítulos: ON" else "Subtítulos",
                                    color = Color.White,
                                    fontSize = 13.sp
                                )
                            },
                            leadingIcon = {
                                Icon(Icons.Rounded.Subtitles, contentDescription = null, tint = Color.White)
                            },
                            onClick = {
                                settingsMenuExpanded = false
                                controller.toggleSubtitles()
                            }
                        )
                        HorizontalDivider(color = Color.White.copy(alpha = 0.12f))
                        Text(
                            text = "Velocidad · ${speedLabel(state.playbackSpeed)}",
                            color = MutedText,
                            fontSize = 11.sp,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                        )
                        listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f).forEach { speed ->
                            DropdownMenuItem(
                                text = { Text(speedLabel(speed), color = Color.White, fontSize = 13.sp) },
                                trailingIcon = {
                                    if (state.playbackSpeed == speed) {
                                        Icon(Icons.Rounded.Check, contentDescription = null, tint = TubeRed)
                                    }
                                },
                                onClick = {
                                    settingsMenuExpanded = false
                                    controller.setPlaybackSpeed(speed)
                                }
                            )
                        }
                        HorizontalDivider(color = Color.White.copy(alpha = 0.12f))
                        DropdownMenuItem(
                            text = { Text("Configuración de Tube", color = Color.White) },
                            leadingIcon = { Icon(Icons.Rounded.Tune, contentDescription = null, tint = Color.White) },
                            onClick = {
                                settingsMenuExpanded = false
                                onAppSettings()
                            }
                        )
                    }
                }
            }
        }

        Row(
            modifier = Modifier.align(Alignment.Center),
            horizontalArrangement = Arrangement.spacedBy(28.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = { controller.seekBy(-10_000L) }) {
                Icon(Icons.Rounded.Replay10, contentDescription = "-10s", tint = Color.White, modifier = Modifier.size(36.dp))
            }
            IconButton(
                onClick = controller::togglePlayPause,
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.55f))
            ) {
                Icon(
                    imageVector = if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = "Play/Pause",
                    tint = Color.White,
                    modifier = Modifier.size(36.dp)
                )
            }
            IconButton(onClick = { controller.seekBy(10_000L) }) {
                Icon(Icons.Rounded.Forward10, contentDescription = "+10s", tint = Color.White, modifier = Modifier.size(36.dp))
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .padding(horizontal = 12.dp, vertical = 4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${formatDurationMs(state.positionMs)} / " +
                        if (state.durationMs > 0) formatDurationMs(state.durationMs) else video.durationText.ifBlank { "--:--" },
                    color = Color.White,
                    fontSize = 12.sp
                )
                IconButton(onClick = onToggleFullscreen, modifier = Modifier.size(28.dp)) {
                    Icon(
                        imageVector = if (isFullscreen) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                        contentDescription = "Pantalla completa",
                        tint = Color.White,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            val progress = if (dragging) draggedFraction else playerProgress(state)
            Slider(
                value = progress,
                onValueChange = {
                    dragging = true
                    draggedFraction = it
                },
                onValueChangeFinished = {
                    dragging = false
                    if (state.durationMs > 0) {
                        controller.seekTo((draggedFraction * state.durationMs).toLong())
                    }
                },
                enabled = state.durationMs > 0,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(22.dp),
                colors = SliderDefaults.colors(
                    thumbColor = TubeRed,
                    activeTrackColor = TubeRed,
                    inactiveTrackColor = Color.White.copy(alpha = 0.3f),
                    disabledThumbColor = Color.White.copy(alpha = 0.4f),
                    disabledActiveTrackColor = Color.White.copy(alpha = 0.2f),
                    disabledInactiveTrackColor = Color.White.copy(alpha = 0.15f)
                )
            )
        }
    }
}

@Composable
private fun AudioOnlyArtwork(video: TubeVideo, modifier: Modifier = Modifier) {
    Box(modifier = modifier.background(Color.Black), contentAlignment = Alignment.Center) {
        if (video.thumbnail.isNotBlank()) {
            AsyncImage(
                model = video.thumbnail,
                contentDescription = video.title,
                contentScale = ContentScale.Crop,
                alpha = 0.35f,
                modifier = Modifier.fillMaxSize()
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                imageVector = Icons.Rounded.Headphones,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(44.dp)
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Solo Audio",
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp
            )
        }
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun TubePlayerSurface(
    attach: Boolean,
    modifier: Modifier = Modifier
) {
    val controller = LocalTubeMediaController.current
    AndroidView(
        factory = { context ->
            PlayerView(context).apply {
                useController = false
                keepScreenOn = true
                setShutterBackgroundColor(android.graphics.Color.BLACK)
                // Android 14+ sincroniza las SurfaceView con Compose y puede
                // dejar el video clavado en el primer frame. Media3 trae este
                // workaround oficial; sin él se ve imagen fija + audio.
                setEnableComposeSurfaceSyncWorkaround(true)
            }
        },
        modifier = modifier,
        update = { view ->
            val target = if (attach) controller else null
            if (view.player !== target) view.player = target
            view.keepScreenOn = attach
        },
        onRelease = { view -> view.player = null }
    )
}

@Composable
private fun ActionPill(
    icon: ImageVector,
    text: String,
    active: Boolean = false,
    onClick: () -> Unit = {}
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (active) Color.White else ChipBg)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = if (active) Color.Black else Color.White,
            modifier = Modifier.size(18.dp)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = text,
            color = if (active) Color.Black else Color.White,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
private fun TubeMiniPlayer(
    video: TubeVideo,
    state: PlayerUiState,
    controller: TubePlayerController,
    onExpand: () -> Unit,
    onClose: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(CardSurface)
            .clickable(onClick = onExpand)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(width = 88.dp, height = 50.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(Color.Black),
            contentAlignment = Alignment.Center
        ) {
            if (state.audioOnly) {
                if (video.thumbnail.isNotBlank()) {
                    AsyncImage(
                        model = video.thumbnail,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                Icon(Icons.Rounded.Headphones, contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
            } else {
                TubePlayerSurface(
                    attach = true,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(video.title, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(video.channel, color = MutedText, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        IconButton(onClick = { controller.seekBy(10_000L) }) {
            Icon(Icons.Rounded.Forward10, contentDescription = "+10s", tint = Color.White)
        }
        IconButton(onClick = controller::togglePlayPause) {
            Icon(
                imageVector = if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                contentDescription = if (state.isPlaying) "Pausar" else "Reproducir",
                tint = Color.White
            )
        }
        IconButton(onClick = onClose) {
            Icon(Icons.Rounded.Close, contentDescription = "Cerrar", tint = Color.White)
        }
    }
}

@Composable
private fun TubeBottomBar(selectedTab: Int, onSelectTab: (Int) -> Unit) {
    NavigationBar(containerColor = Color.Black, tonalElevation = 0.dp) {
        val tabs = listOf(
            "Inicio" to Icons.Rounded.Home,
            "Shorts" to Icons.Rounded.Bolt,
            "Suscripciones" to Icons.Rounded.Subscriptions,
            "Biblioteca" to Icons.Rounded.VideoLibrary
        )
        tabs.forEachIndexed { index, (label, icon) ->
            NavigationBarItem(
                selected = selectedTab == index,
                onClick = { onSelectTab(index) },
                icon = { Icon(icon, contentDescription = label) },
                label = { Text(label, fontSize = 11.sp) },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = Color.White,
                    unselectedIconColor = MutedText,
                    selectedTextColor = Color.White,
                    unselectedTextColor = MutedText,
                    indicatorColor = Color(0xFF272727)
                )
            )
        }
    }
}

private fun playerProgress(state: PlayerUiState): Float {
    if (state.durationMs <= 0L) return 0f
    return (state.positionMs.toFloat() / state.durationMs.toFloat()).coerceIn(0f, 1f)
}

private fun formatDurationMs(millis: Long): String {
    val totalSeconds = (millis / 1000L).toInt().coerceAtLeast(0)
    if (totalSeconds == 0) return "0:00"
    return formatDurationSeconds(totalSeconds)
}

private fun Context.findActivity(): Activity? {
    var context: Context = this
    while (context is ContextWrapper) {
        if (context is Activity) return context
        context = context.baseContext
    }
    return null
}

private fun Context.shareVideo(url: String, title: String) {
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, title)
        putExtra(Intent.EXTRA_TEXT, url)
    }
    runCatching {
        startActivity(Intent.createChooser(intent, "Compartir video"))
    }.onFailure {
        Toast.makeText(this, "No hay aplicaciones para compartir.", Toast.LENGTH_SHORT).show()
    }
}

private fun Context.openInYouTube(url: String) {
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
    try {
        startActivity(Intent(intent).setPackage("com.google.android.youtube").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        return
    } catch (_: ActivityNotFoundException) {
        // The browser or another external handler can still open the video.
    }
    val chooser = Intent.createChooser(intent, "Abrir fuera de Nuvox Tube")
        .putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, arrayOf(ComponentName(this, MainActivity::class.java)))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching {
        startActivity(chooser)
    }.onFailure {
        Toast.makeText(this, "No se pudo abrir YouTube.", Toast.LENGTH_SHORT).show()
    }
}

private fun Context.openTubeLinkSettings() {
    val packageUri = Uri.fromParts("package", packageName, null)
    val settings = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        listOf(Settings.ACTION_APP_OPEN_BY_DEFAULT_SETTINGS, Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
    } else listOf(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
    if (!settings.any { action ->
            runCatching { startActivity(Intent(action, packageUri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
        }) {
        Toast.makeText(this, "Abrí los ajustes de Nuvox Tube desde Android.", Toast.LENGTH_LONG).show()
    }
}
