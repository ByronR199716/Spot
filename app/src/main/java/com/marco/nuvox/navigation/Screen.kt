package com.marco.nuvox.ui.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.ui.graphics.vector.ImageVector

sealed class Screen(
    val route: String,
    val title: String,
    val icon: ImageVector,
    val iconSelected: ImageVector
) {
    object Home : Screen("home", "Inicio", Icons.Outlined.Home, Icons.Rounded.Home)
    object Search : Screen("search", "Buscar", Icons.Outlined.Search, Icons.Rounded.Search)
    object Library : Screen("library", "Tu biblioteca", Icons.Outlined.LibraryMusic, Icons.Rounded.LibraryMusic)
    object Explore : Screen("explore", "Explorar", Icons.Outlined.Explore, Icons.Rounded.Explore)
}