package com.marco.nuvox.desktop

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.*
import androidx.compose.material.icons.automirrored.rounded.*
import androidx.compose.material.icons.automirrored.sharp.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material.icons.sharp.*
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

internal enum class DesktopPalette(
    val id: String,
    val label: String,
    val description: String,
    val bg: Color,
    val rail: Color,
    val card: Color,
    val accent: Color,
    val muted: Color,
    val corner: Dp,
    val artworkCorner: Dp
) {
    NIGHT(
        "noche", "Noche", "Barra lateral y portadas compactas",
        Color(0xFF101214), Color(0xFF090B0D), Color(0xFF1B2023), Color(0xFF38D98B), Color(0xFFADB7B2),
        10.dp, 7.dp
    ),
    VIOLET(
        "violeta", "Violeta", "Dock inferior y portadas redondeadas",
        Color(0xFF151020), Color(0xFF100B1B), Color(0xFF241933), Color(0xFFD1A5FF), Color(0xFFC9BBD7),
        28.dp, 22.dp
    ),
    OCEAN(
        "oceano", "Océano", "Barra superior y portadas panorámicas",
        Color(0xFF091820), Color(0xFF071118), Color(0xFF122833), Color(0xFF68D9F4), Color(0xFFB9CED9),
        16.dp, 12.dp
    );

    val panelShape get() = RoundedCornerShape(corner)
    val artworkShape get() = RoundedCornerShape(artworkCorner)

    fun icon(vector: ImageVector): ImageVector {
        val icons = when (this) {
            NIGHT -> nightIcons
            VIOLET -> violetIcons
            OCEAN -> oceanIcons
        }
        return icons[vector.name.substringAfterLast('.')] ?: vector
    }
}

internal val desktopPalettes = DesktopPalette.entries
internal val LocalDesktopPalette = compositionLocalOf { DesktopPalette.NIGHT }

@Composable
internal fun DesktopIcon(
    imageVector: ImageVector,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current
) {
    Icon(LocalDesktopPalette.current.icon(imageVector), contentDescription, modifier, tint)
}

private val nightIcons by lazy {
    listOf(
        Icons.AutoMirrored.Sharp.ArrowBack, Icons.AutoMirrored.Sharp.PlaylistPlay, Icons.AutoMirrored.Sharp.QueueMusic,
        Icons.AutoMirrored.Sharp.VolumeOff, Icons.AutoMirrored.Sharp.VolumeUp, Icons.Sharp.AccountCircle,
        Icons.Sharp.Add, Icons.Sharp.Album, Icons.Sharp.ArrowDownward,
        Icons.Sharp.ArrowUpward, Icons.Sharp.Bedtime, Icons.Sharp.Bookmark,
        Icons.Sharp.BookmarkBorder, Icons.Sharp.Check, Icons.Sharp.CheckCircle,
        Icons.Sharp.ChevronLeft, Icons.Sharp.ChevronRight, Icons.Sharp.Close,
        Icons.Sharp.Delete, Icons.Sharp.Download, Icons.Sharp.DownloadDone,
        Icons.Sharp.Edit, Icons.Sharp.Explore, Icons.Sharp.Favorite,
        Icons.Sharp.FavoriteBorder, Icons.Sharp.Fullscreen, Icons.Sharp.FullscreenExit,
        Icons.Sharp.History, Icons.Sharp.Home,
        Icons.Sharp.LibraryMusic, Icons.Sharp.Mic, Icons.Sharp.MoreVert,
        Icons.Sharp.Pause, Icons.Sharp.PlayArrow, Icons.Sharp.Podcasts,
        Icons.Sharp.Refresh, Icons.Sharp.Repeat, Icons.Sharp.RepeatOne,
        Icons.Sharp.Search, Icons.Sharp.Settings, Icons.Sharp.Shuffle,
        Icons.Sharp.SkipNext, Icons.Sharp.SkipPrevious, Icons.Sharp.Speed
    ).associateBy { it.name.substringAfterLast('.') } + ("AutoAwesome" to Icons.Sharp.GraphicEq) + ("MusicNote" to Icons.Sharp.GraphicEq)
}

private val violetIcons by lazy {
    listOf(
        Icons.AutoMirrored.Rounded.ArrowBack, Icons.AutoMirrored.Rounded.PlaylistPlay, Icons.AutoMirrored.Rounded.QueueMusic,
        Icons.AutoMirrored.Rounded.VolumeOff, Icons.AutoMirrored.Rounded.VolumeUp, Icons.Rounded.AccountCircle,
        Icons.Rounded.Add, Icons.Rounded.Album, Icons.Rounded.ArrowDownward,
        Icons.Rounded.ArrowUpward, Icons.Rounded.Bedtime, Icons.Rounded.Bookmark,
        Icons.Rounded.BookmarkBorder, Icons.Rounded.Check, Icons.Rounded.CheckCircle,
        Icons.Rounded.ChevronLeft, Icons.Rounded.ChevronRight, Icons.Rounded.Close,
        Icons.Rounded.Delete, Icons.Rounded.Download, Icons.Rounded.DownloadDone,
        Icons.Rounded.Edit, Icons.Rounded.Explore, Icons.Rounded.Favorite,
        Icons.Rounded.FavoriteBorder, Icons.Rounded.Fullscreen, Icons.Rounded.FullscreenExit,
        Icons.Rounded.History, Icons.Rounded.LibraryMusic,
        Icons.Rounded.Mic, Icons.Rounded.MusicNote, Icons.Rounded.Pause,
        Icons.Rounded.PlayArrow, Icons.Rounded.Podcasts, Icons.Rounded.Refresh,
        Icons.Rounded.Repeat, Icons.Rounded.RepeatOne, Icons.Rounded.Search,
        Icons.Rounded.Settings, Icons.Rounded.Shuffle, Icons.Rounded.SkipNext,
        Icons.Rounded.SkipPrevious, Icons.Rounded.Speed
    ).associateBy { it.name.substringAfterLast('.') } + ("AutoAwesome" to Icons.Rounded.Celebration) + ("Home" to Icons.Rounded.SpaceDashboard) + ("MoreVert" to Icons.Rounded.MoreHoriz)
}

private val oceanIcons by lazy {
    listOf(
        Icons.AutoMirrored.Outlined.ArrowBack, Icons.AutoMirrored.Outlined.PlaylistPlay, Icons.AutoMirrored.Outlined.QueueMusic,
        Icons.AutoMirrored.Outlined.VolumeOff, Icons.AutoMirrored.Outlined.VolumeUp, Icons.Outlined.AccountCircle,
        Icons.Outlined.Add, Icons.Outlined.Album, Icons.Outlined.ArrowDownward,
        Icons.Outlined.ArrowUpward, Icons.Outlined.Bedtime, Icons.Outlined.Bookmark,
        Icons.Outlined.BookmarkBorder, Icons.Outlined.Check, Icons.Outlined.CheckCircle,
        Icons.Outlined.ChevronLeft, Icons.Outlined.ChevronRight, Icons.Outlined.Close,
        Icons.Outlined.Delete, Icons.Outlined.Download, Icons.Outlined.DownloadDone,
        Icons.Outlined.Edit, Icons.Outlined.Explore, Icons.Outlined.Favorite,
        Icons.Outlined.FavoriteBorder, Icons.Outlined.Fullscreen, Icons.Outlined.FullscreenExit,
        Icons.Outlined.History, Icons.Outlined.Home,
        Icons.Outlined.Mic, Icons.Outlined.MoreVert, Icons.Outlined.Pause,
        Icons.Outlined.Podcasts, Icons.Outlined.Refresh, Icons.Outlined.Repeat,
        Icons.Outlined.RepeatOne, Icons.Outlined.Search, Icons.Outlined.Settings,
        Icons.Outlined.Shuffle, Icons.Outlined.SkipNext, Icons.Outlined.SkipPrevious,
        Icons.Outlined.Speed
    ).associateBy { it.name.substringAfterLast('.') } + ("AutoAwesome" to Icons.Outlined.Waves) + ("LibraryMusic" to Icons.Outlined.Album) + ("MusicNote" to Icons.Outlined.Headphones) + ("PlayArrow" to Icons.Outlined.PlayCircleOutline)
}
