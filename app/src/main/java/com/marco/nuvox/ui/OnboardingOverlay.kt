package com.marco.nuvox.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.OndemandVideo
import androidx.compose.material.icons.rounded.Podcasts
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.marco.nuvox.data.AppSettings

private val OnboardingGreen = Color(0xFF1ED760)

private enum class BubblePosition {
    TOP_RIGHT_ACCOUNT,
    TOP_LEFT_PILLS,
    CENTER_PLAYER_VIDEO,
    BOTTOM_SEARCH,
    BOTTOM_LIBRARY
}

private data class OnboardingStep(
    val badge: String,
    val title: String,
    val description: String,
    val highlightTip: String,
    val icon: ImageVector,
    val position: BubblePosition
)

private val ONBOARDING_STEPS = listOf(
    OnboardingStep(
        badge = "PASO 1 DE 6 • TU ESPACIO",
        title = "Tu perfil y tus cuentas",
        description = "Tocá tu avatar arriba a la derecha para vincular o cambiar entre varias cuentas de Google sin que se pisen, y para entrar a Descargas offline, Historial de reproducción y Donar.",
        highlightTip = "Podés cambiar de perfil en 1 toque cuando quieras.",
        icon = Icons.Rounded.AccountCircle,
        position = BubblePosition.TOP_RIGHT_ACCOUNT
    ),
    OnboardingStep(
        badge = "PASO 2 DE 6 • INICIO Y PODCASTS",
        title = "Música y Podcasts a tu medida",
        description = "Usá las píldoras superiores para filtrar entre Música y Podcasts. En las fichas de Podcast podés activar la campana de alertas, auto-descargar episodios y calificar programas. Los episodios guardan el minuto exacto donde los dejaste.",
        highlightTip = "En Inicio las carátulas van limpias: mantené presionada una para descargar, agregar a playlist o compartir.",
        icon = Icons.Rounded.Podcasts,
        position = BubblePosition.TOP_LEFT_PILLS
    ),
    OnboardingStep(
        badge = "PASO 3 DE 6 • REPRODUCTOR PRO",
        title = "Video con SponsorBlock, Letras y Karaoke",
        description = "En el reproductor contás con salto automático de intros/espónsors (SponsorBlock), gestos de brillo y volumen en pantalla, letras sincronizadas y modo Karaoke a pantalla completa.",
        highlightTip = "También podés agregar el Widget de Nuvox en la pantalla de inicio de tu celular.",
        icon = Icons.Rounded.OndemandVideo,
        position = BubblePosition.CENTER_PLAYER_VIDEO
    ),
    OnboardingStep(
        badge = "PASO 4 DE 6 • BUSCADOR INTELIGENTE",
        title = "Categorías, Conciertos y Reconocedor",
        description = "Desde la pestaña Buscar accedés rápido a Conciertos en vivo, Audiolibros, Rankings de Spotify y búsqueda por voz o sonido para encontrar cualquier tema al instante.",
        highlightTip = "Usá los 3 puntos de cualquier canción para iniciar un Mix IA o descargarla offline.",
        icon = Icons.Rounded.GraphicEq,
        position = BubblePosition.BOTTOM_SEARCH
    ),
    OnboardingStep(
        badge = "PASO 5 DE 6 • TU BIBLIOTECA",
        title = "Pulso Musical y Listas Inteligentes",
        description = "Tu Biblioteca genera automáticamente las listas 'En repetición', 'Recién sumadas' y 'Joyas olvidadas', limpia canciones duplicadas y te permite fijar hasta 4 favoritos arriba.",
        highlightTip = "Tus descargas y tu historial los encontrás en el menú de tu perfil.",
        icon = Icons.Rounded.LibraryMusic,
        position = BubblePosition.BOTTOM_LIBRARY
    ),
    OnboardingStep(
        badge = "PASO 6 DE 6 • AJUSTES",
        title = "Todo en una lista clara",
        description = "Entrá desde tu avatar > Ajustes: apariencia y país, reproducción, ecualizador, privacidad, copia de seguridad (exportar y restaurar) y ayuda, todo ordenado en categorías simples.",
        highlightTip = "Podés volver a ver esta guía desde Ajustes > Ayuda, Donar y Acerca de.",
        icon = Icons.Rounded.Settings,
        position = BubblePosition.TOP_RIGHT_ACCOUNT
    )
)

@Composable
fun NuvoxOnboardingOverlay() {
    if (AppSettings.hasCompletedOnboarding) return

    var currentStepIndex by remember { mutableIntStateOf(0) }
    val step = ONBOARDING_STEPS[currentStepIndex]

    val infiniteTransition = rememberInfiniteTransition(label = "onboarding_pulse")
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 0.94f,
        targetValue = 1.08f,
        animationSpec = infiniteRepeatable(
            animation = tween(850, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_scale"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.78f))
            .clickable(
                indication = null,
                interactionSource = remember { MutableInteractionSource() }
            ) { /* Bloquea toques accidentales debajo del overlay */ }
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Indicador luminoso pulsante en la zona exacta que señala el paso actual
        TargetSpotlightIndicator(
            position = step.position,
            pulseScale = pulseScale,
            modifier = Modifier.fillMaxSize()
        )

        // Contenedor del globo informativo posicionado según el elemento señalado
        val boxAlignment = when (step.position) {
            BubblePosition.TOP_RIGHT_ACCOUNT,
            BubblePosition.TOP_LEFT_PILLS -> Alignment.TopCenter
            BubblePosition.CENTER_PLAYER_VIDEO -> Alignment.Center
            BubblePosition.BOTTOM_SEARCH,
            BubblePosition.BOTTOM_LIBRARY -> Alignment.BottomCenter
        }

        val verticalPadding = when (step.position) {
            BubblePosition.TOP_RIGHT_ACCOUNT -> Modifier.padding(top = 72.dp, start = 16.dp, end = 16.dp)
            BubblePosition.TOP_LEFT_PILLS -> Modifier.padding(top = 122.dp, start = 16.dp, end = 16.dp)
            BubblePosition.CENTER_PLAYER_VIDEO -> Modifier.padding(horizontal = 16.dp)
            BubblePosition.BOTTOM_SEARCH,
            BubblePosition.BOTTOM_LIBRARY -> Modifier.padding(bottom = 96.dp, start = 16.dp, end = 16.dp)
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(verticalPadding),
            contentAlignment = boxAlignment
        ) {
            AnimatedContent(
                targetState = currentStepIndex,
                transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(180)) },
                label = "onboarding_step_card"
            ) { idx ->
                val current = ONBOARDING_STEPS[idx]
                OnboardingBubbleCard(
                    step = current,
                    stepIndex = idx,
                    totalSteps = ONBOARDING_STEPS.size,
                    onPrevious = {
                        if (currentStepIndex > 0) currentStepIndex--
                    },
                    onNext = {
                        if (currentStepIndex < ONBOARDING_STEPS.lastIndex) {
                            currentStepIndex++
                        } else {
                            AppSettings.markOnboardingCompleted()
                        }
                    },
                    onSkip = {
                        AppSettings.markOnboardingCompleted()
                    }
                )
            }
        }
    }
}

@Composable
private fun TargetSpotlightIndicator(
    position: BubblePosition,
    pulseScale: Float,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier) {
        when (position) {
            BubblePosition.TOP_RIGHT_ACCOUNT -> {
                // Apunta al avatar de Cuenta arriba a la derecha
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 10.dp, end = 14.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .scale(pulseScale)
                            .clip(CircleShape)
                            .border(2.5.dp, OnboardingGreen, CircleShape)
                            .background(OnboardingGreen.copy(alpha = 0.20f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AccountCircle,
                            contentDescription = null,
                            tint = OnboardingGreen,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    Icon(
                        imageVector = Icons.Rounded.ArrowUpward,
                        contentDescription = null,
                        tint = OnboardingGreen,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            BubblePosition.TOP_LEFT_PILLS -> {
                // Apunta a la barra de píldoras (Música / Podcasts)
                Column(
                    horizontalAlignment = Alignment.Start,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(top = 64.dp, start = 16.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .scale(pulseScale)
                            .clip(RoundedCornerShape(50))
                            .border(2.dp, OnboardingGreen, RoundedCornerShape(50))
                            .background(OnboardingGreen.copy(alpha = 0.18f))
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Podcasts,
                            contentDescription = null,
                            tint = OnboardingGreen,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Todo  •  Música  •  Podcasts",
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                    }
                    Icon(
                        imageVector = Icons.Rounded.ArrowUpward,
                        contentDescription = null,
                        tint = OnboardingGreen,
                        modifier = Modifier
                            .padding(start = 28.dp, top = 2.dp)
                            .size(22.dp)
                    )
                }
            }

            BubblePosition.CENTER_PLAYER_VIDEO -> {
                // Brillo central para el reproductor
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .offset(y = (-145).dp)
                        .size(56.dp)
                        .scale(pulseScale)
                        .clip(CircleShape)
                        .border(2.dp, OnboardingGreen, CircleShape)
                        .background(OnboardingGreen.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = OnboardingGreen,
                        modifier = Modifier.size(28.dp)
                    )
                }
            }

            BubblePosition.BOTTOM_SEARCH -> {
                // Apunta al ícono central de Buscar en la barra inferior
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ArrowDownward,
                        contentDescription = null,
                        tint = OnboardingGreen,
                        modifier = Modifier.size(22.dp)
                    )
                    Box(
                        modifier = Modifier
                            .scale(pulseScale)
                            .clip(RoundedCornerShape(50))
                            .border(2.dp, OnboardingGreen, RoundedCornerShape(50))
                            .background(OnboardingGreen.copy(alpha = 0.22f))
                            .padding(horizontal = 18.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = "Buscar",
                            color = OnboardingGreen,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 12.sp
                        )
                    }
                }
            }

            BubblePosition.BOTTOM_LIBRARY -> {
                // Apunta al ícono derecho de Tu Biblioteca en la barra inferior
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(bottom = 12.dp, end = 28.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ArrowDownward,
                        contentDescription = null,
                        tint = OnboardingGreen,
                        modifier = Modifier.size(22.dp)
                    )
                    Box(
                        modifier = Modifier
                            .scale(pulseScale)
                            .clip(RoundedCornerShape(50))
                            .border(2.dp, OnboardingGreen, RoundedCornerShape(50))
                            .background(OnboardingGreen.copy(alpha = 0.22f))
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = "Tu Biblioteca",
                            color = OnboardingGreen,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 12.sp
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OnboardingBubbleCard(
    step: OnboardingStep,
    stepIndex: Int,
    totalSteps: Int,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onSkip: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF1B2E23),
                        Color(0xFF161616)
                    )
                )
            )
            .border(
                width = 1.5.dp,
                color = OnboardingGreen.copy(alpha = 0.55f),
                shape = RoundedCornerShape(24.dp)
            )
            .padding(20.dp)
    ) {
        // Cabecera del globo
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(OnboardingGreen.copy(alpha = 0.2f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = step.icon,
                    contentDescription = null,
                    tint = OnboardingGreen,
                    modifier = Modifier.size(22.dp)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = step.badge,
                    color = OnboardingGreen,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.6.sp
                )
                Text(
                    text = "Bienvenido a Nuvox",
                    color = Color(0xFFA7A7A7),
                    fontSize = 11.sp
                )
            }
            IconButton(
                onClick = onSkip,
                modifier = Modifier.size(32.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Cerrar guía",
                    tint = Color(0xFFA7A7A7),
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        Text(
            text = step.title,
            color = Color.White,
            fontSize = 19.sp,
            fontWeight = FontWeight.ExtraBold,
            lineHeight = 24.sp
        )

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = step.description,
            color = Color(0xFFD6D6D6),
            fontSize = 14.sp,
            lineHeight = 20.sp
        )

        Spacer(modifier = Modifier.height(12.dp))

        // Tip destacado
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(Color.White.copy(alpha = 0.06f))
                .border(1.dp, OnboardingGreen.copy(alpha = 0.25f), RoundedCornerShape(12.dp))
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Rounded.AutoAwesome,
                contentDescription = null,
                tint = OnboardingGreen,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = step.highlightTip,
                color = Color.White,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                lineHeight = 16.sp
            )
        }

        Spacer(modifier = Modifier.height(18.dp))

        // Puntos de progreso + Botones de navegación
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            // Indicadores de pasos
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                repeat(totalSteps) { index ->
                    val isSelected = index == stepIndex
                    Box(
                        modifier = Modifier
                            .height(7.dp)
                            .width(if (isSelected) 22.dp else 7.dp)
                            .clip(CircleShape)
                            .background(
                                if (isSelected) OnboardingGreen
                                else Color.White.copy(alpha = 0.25f)
                            )
                    )
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (stepIndex == 0) {
                    TextButton(onClick = onSkip) {
                        Text(
                            text = "Saltar",
                            color = Color(0xFFA7A7A7),
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp
                        )
                    }
                } else {
                    OutlinedButton(
                        onClick = onPrevious,
                        shape = RoundedCornerShape(50),
                        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF3E3E3E))
                    ) {
                        Text(
                            text = "Anterior",
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                Button(
                    onClick = onNext,
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = OnboardingGreen,
                        contentColor = Color.Black
                    )
                ) {
                    Text(
                        text = if (stepIndex == totalSteps - 1) "¡Empezar!" else "Siguiente",
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 13.sp
                    )
                }
            }
        }
    }
}