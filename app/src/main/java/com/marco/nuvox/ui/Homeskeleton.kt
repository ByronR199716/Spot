package com.marco.nuvox.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

// Archivo NUEVO e independiente: no depende de ninguna otra clase de Nuvox.

private val SkeletonBase = Color(0xFF1E1E1E)
private val SkeletonHighlight = Color(0xFF2E2E2E)

/**
 * Barrido de brillo de izquierda a derecha sobre un fondo gris oscuro.
 * Usar DESPUÉS de .clip(shape) para que el brillo respete las esquinas.
 */
fun Modifier.skeletonShimmer(durationMillis: Int = 1300): Modifier = composed {
    val transition = rememberInfiniteTransition(label = "skeletonShimmer")
    val progress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "skeletonShimmerProgress",
    )
    drawBehind {
        val band = size.width * 0.6f
        val startX = -band + (size.width + band) * progress
        drawRect(
            brush = Brush.linearGradient(
                colors = listOf(SkeletonBase, SkeletonHighlight, SkeletonBase),
                start = Offset(startX, 0f),
                end = Offset(startX + band, 0f),
            )
        )
    }
}

@Composable
private fun SkeletonBox(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(8.dp),
) {
    Box(modifier = modifier.clip(shape).skeletonShimmer())
}

/**
 * Reemplaza al CircularProgressIndicator del estado Loading de Home.
 * Si tu header queda debajo de la barra de estado, pasale .statusBarsPadding() en `modifier`.
 */
@Composable
fun HomeSkeleton(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 16.dp)
            .semantics { contentDescription = "Cargando contenido" },
    ) {
        // Título / saludo
        SkeletonBox(Modifier.width(160.dp).height(24.dp), RoundedCornerShape(6.dp))
        Spacer(Modifier.height(20.dp))

        // Recientes: dos filas de rectángulos redondeados (2 columnas)
        repeat(2) { index ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                SkeletonBox(Modifier.weight(1f).height(56.dp))
                SkeletonBox(Modifier.weight(1f).height(56.dp))
            }
            if (index == 0) Spacer(Modifier.height(12.dp))
        }

        Spacer(Modifier.height(32.dp))

        // Título de sección
        SkeletonBox(Modifier.width(120.dp).height(20.dp), RoundedCornerShape(6.dp))
        Spacer(Modifier.height(16.dp))

        // Podcasts: fila de círculos + etiqueta
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState(), enabled = false),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            repeat(4) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    SkeletonBox(Modifier.size(76.dp), CircleShape)
                    Spacer(Modifier.height(8.dp))
                    SkeletonBox(Modifier.width(56.dp).height(10.dp), RoundedCornerShape(4.dp))
                }
            }
        }
    }
}