package com.marco.nuvoxtube

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage

private val AccountCardBg = Color(0xFF1C1C1C)
private val AccountRowInactiveBg = Color(0xFF262626)
private val AccountAccentRed = Color(0xFFE53935)

@Composable
internal fun TubeAccountCard(
    state: TubeAccountUiState,
    accounts: List<SavedTubeAccount> = state.accounts,
    activeAccountId: String? = state.activeAccountId,
    onLogin: () -> Unit,
    onAddAccount: () -> Unit = onLogin,
    onSwitchAccount: (String) -> Unit = {},
    onSync: () -> Unit,
    onRemoveAccount: (String) -> Unit = {},
    onLogout: () -> Unit = {},
    scrollableList: Boolean = true
) {
    var pendingLogoutAccount by remember { mutableStateOf<SavedTubeAccount?>(null) }

    val resolvedAccounts = remember(accounts, state.isLoggedIn, state.profile) {
        if (accounts.isNotEmpty()) {
            accounts
        } else if (state.isLoggedIn) {
            val fallbackProfile = state.profile
            listOf(
                SavedTubeAccount(
                    id = "",
                    name = fallbackProfile?.name?.ifBlank { TubeAccountStore.DEFAULT_ACCOUNT_NAME }
                        ?: TubeAccountStore.DEFAULT_ACCOUNT_NAME,
                    handle = fallbackProfile?.handle.orEmpty(),
                    photoUrl = fallbackProfile?.photoUrl.orEmpty(),
                    cookie = ""
                )
            )
        } else {
            emptyList()
        }
    }
    val resolvedActiveId = activeAccountId ?: resolvedAccounts.firstOrNull()?.id

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(AccountCardBg)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (resolvedAccounts.isEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.AccountCircle,
                    contentDescription = null,
                    tint = Color.LightGray,
                    modifier = Modifier.size(42.dp)
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "Cuenta de YouTube",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                    Text(
                        "Iniciá sesión para sincronizar tus suscripciones, Me gusta, Ver más tarde e historial.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.LightGray
                    )
                }
            }
            Button(
                onClick = onAddAccount,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = AccountAccentRed,
                    contentColor = Color.White
                )
            ) {
                Text("Iniciar sesión")
            }
        } else {
            if (resolvedAccounts.size > 1) {
                Text(
                    text = "Cuentas guardadas (${resolvedAccounts.size}) · Tocá una para cambiar",
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.LightGray
                )
            }

            val listModifier = if (scrollableList && resolvedAccounts.size > 3) {
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = 188.dp)
                    .verticalScroll(rememberScrollState())
            } else {
                Modifier.fillMaxWidth()
            }

            Column(
                modifier = listModifier,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                resolvedAccounts.forEach { account ->
                    val isActive = state.isLoggedIn && account.id == resolvedActiveId
                    TubeSavedAccountItem(
                        account = account,
                        isActive = isActive,
                        isSyncing = isActive && state.isSyncing,
                        syncSummary = if (isActive) state.lastSyncSummary else null,
                        error = if (isActive) state.error else null,
                        interactionEnabled = !state.isSyncing,
                        onSelect = {
                            if (!isActive && account.id.isNotBlank()) {
                                onSwitchAccount(account.id)
                            }
                        },
                        onRemove = { pendingLogoutAccount = account }
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onSync,
                    enabled = state.isLoggedIn && !state.isSyncing,
                    modifier = Modifier.weight(1f),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.22f)),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = Color.White,
                        disabledContentColor = Color.White.copy(alpha = 0.45f)
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    if (state.isSyncing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = Color.White
                        )
                    } else {
                        Icon(
                            Icons.Rounded.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(Modifier.width(6.dp))
                    Text(
                        if (state.isSyncing) "Sincronizando" else "Sincronizar",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Button(
                    onClick = onAddAccount,
                    enabled = !state.isSyncing,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AccountAccentRed,
                        contentColor = Color.White,
                        disabledContainerColor = AccountAccentRed.copy(alpha = 0.45f),
                        disabledContentColor = Color.White.copy(alpha = 0.7f)
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Icon(
                        Icons.Rounded.PersonAdd,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        "Agregar cuenta",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }

    pendingLogoutAccount?.let { target ->
        val hasOthers = resolvedAccounts.any { it.id != target.id }
        val isTargetActive = target.id == resolvedActiveId
        ConfirmTubeLogoutDialog(
            accountName = target.name.ifBlank { TubeAccountStore.DEFAULT_ACCOUNT_NAME },
            hasOtherAccounts = hasOthers,
            isActiveAccount = isTargetActive,
            onConfirm = {
                pendingLogoutAccount = null
                if (target.id.isNotBlank()) {
                    onRemoveAccount(target.id)
                } else {
                    onLogout()
                }
            },
            onDismiss = { pendingLogoutAccount = null }
        )
    }
}

@Composable
private fun TubeSavedAccountItem(
    account: SavedTubeAccount,
    isActive: Boolean,
    isSyncing: Boolean,
    syncSummary: String?,
    error: String?,
    interactionEnabled: Boolean,
    onSelect: () -> Unit,
    onRemove: () -> Unit
) {
    val displayName = account.name.ifBlank { TubeAccountStore.DEFAULT_ACCOUNT_NAME }
    val subtitle = when {
        isActive && isSyncing -> "Sincronizando cuenta y biblioteca..."
        isActive && !error.isNullOrBlank() -> error
        isActive && !syncSummary.isNullOrBlank() -> {
            if (account.handle.isNotBlank()) "${account.handle} · $syncSummary" else syncSummary
        }
        isActive && account.handle.isNotBlank() -> account.handle
        isActive -> "Sesión activa"
        account.handle.isNotBlank() -> "${account.handle} · Tocá para cambiar"
        else -> "Tocá para usar esta cuenta"
    }

    val shape = RoundedCornerShape(12.dp)
    val rowBg = if (isActive) AccountAccentRed.copy(alpha = 0.14f) else AccountRowInactiveBg
    val borderColor = if (isActive) AccountAccentRed else Color.White.copy(alpha = 0.08f)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(rowBg)
            .border(1.dp, borderColor, shape)
            .clickable(enabled = interactionEnabled && !isActive, onClick = onSelect)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(if (isActive) AccountAccentRed else Color(0xFF383838)),
            contentAlignment = Alignment.Center
        ) {
            val photo = account.photoUrl
            if (photo.isNotBlank()) {
                AsyncImage(
                    model = photo,
                    contentDescription = displayName,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
            } else {
                Text(
                    displayName.take(1).uppercase(),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = displayName,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (isActive) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(AccountAccentRed)
                            .padding(horizontal = 7.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = "Activa",
                            color = Color.White,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = if (isActive && !error.isNullOrBlank()) Color(0xFFFFB74D) else Color.LightGray,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        IconButton(
            onClick = onRemove,
            enabled = interactionEnabled,
            modifier = Modifier.size(34.dp)
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.Logout,
                contentDescription = "Cerrar sesión de $displayName",
                tint = Color(0xFFFF8A80),
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
internal fun ConfirmTubeLogoutDialog(
    accountName: String? = null,
    hasOtherAccounts: Boolean = false,
    isActiveAccount: Boolean = true,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val label = accountName?.takeIf { it.isNotBlank() }
    val message = when {
        hasOtherAccounts && isActiveAccount && label != null ->
            "Se cerrará la sesión de \"$label\" en Nuvox Tube y se cambiará automáticamente a otra cuenta guardada. Tus suscripciones y biblioteca locales se conservarán en este dispositivo."
        hasOtherAccounts && label != null ->
            "Se quitará la cuenta \"$label\" de Nuvox Tube. Tu sesión activa actual no se verá afectada."
        label != null ->
            "Se desconectará la cuenta \"$label\" en Nuvox Tube y pasarás al modo sin cuenta. Tus suscripciones y biblioteca locales se conservarán en este dispositivo."
        else ->
            "Se desconectará tu cuenta de YouTube en Nuvox Tube. Tus suscripciones y biblioteca locales se conservarán en este dispositivo."
    }

    AlertDialog(
        shape = RoundedCornerShape(20.dp),
        containerColor = AccountCardBg,
        titleContentColor = Color.White,
        textContentColor = Color.LightGray,
        onDismissRequest = onDismiss,
        title = { Text("Cerrar sesión") },
        text = { Text(message) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text("Cerrar sesión", color = Color(0xFFFF8A80))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancelar", color = Color.LightGray)
            }
        }
    )
}
