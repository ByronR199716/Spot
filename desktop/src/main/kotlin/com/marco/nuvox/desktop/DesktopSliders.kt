package com.marco.nuvox.desktop

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

internal fun sliderFraction(value: Float, valueRange: ClosedFloatingPointRange<Float>): Float {
    val span = valueRange.endInclusive - valueRange.start
    return if (span > 0f) ((value - valueRange.start) / span).coerceIn(0f, 1f) else 0f
}

internal fun sliderValueFromOffset(
    x: Float,
    widthPx: Float,
    padPx: Float,
    valueRange: ClosedFloatingPointRange<Float>
): Float {
    val span = valueRange.endInclusive - valueRange.start
    if (span <= 0f || widthPx <= 0f) return valueRange.start
    val pad = padPx.coerceIn(0f, widthPx * 0.25f)
    val usable = (widthPx - 2f * pad).coerceAtLeast(1f)
    val fraction = ((x - pad) / usable).coerceIn(0f, 1f)
    return valueRange.start + fraction * span
}

@Composable
internal fun SlimSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    onValueChangeFinished: (() -> Unit)? = null,
    trackHeight: Dp = 4.dp,
    thumbRadius: Dp = 6.dp,
    activeColor: Color = Green,
    inactiveColor: Color = TextMain.copy(alpha = 0.16f),
    thumbColor: Color = TextMain,
    showThumbAlways: Boolean = true,
    scrollStep: Float = 0f,
    trackOverlay: (DrawScope.(startX: Float, endX: Float, centerY: Float, trackStroke: Float) -> Unit)? = null
) {
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()
    var dragging by remember { mutableStateOf(false) }
    val active = enabled && (hovered || dragging)
    val reducedMotion = DesktopLayoutPreferences.reduceMotion
    val targetThumbRadius = when {
        active -> thumbRadius
        showThumbAlways -> (thumbRadius * 0.68f).coerceAtLeast(3.5.dp)
        else -> 0.dp
    }
    val animatedThumbRadius by animateDpAsState(
        targetValue = targetThumbRadius,
        animationSpec = tween(if (reducedMotion) 0 else 150)
    )
    val currentOnValueChange by rememberUpdatedState(onValueChange)
    val currentOnFinished by rememberUpdatedState(onValueChangeFinished)
    val currentRange by rememberUpdatedState(valueRange)
    val currentEnabled by rememberUpdatedState(enabled)
    val currentValue by rememberUpdatedState(value)
    val currentThumbRadius by rememberUpdatedState(thumbRadius)
    val fraction = sliderFraction(value, valueRange)

    Box(
        modifier
            .height(22.dp)
            .hoverable(interactionSource, enabled = enabled)
            .pointerHoverIcon(if (enabled) PointerIcon.Hand else PointerIcon.Default)
            .semantics(mergeDescendants = true) {
                progressBarRangeInfo = ProgressBarRangeInfo(
                    current = value.coerceIn(valueRange.start, valueRange.endInclusive),
                    range = valueRange
                )
                if (enabled) {
                    setProgress { target ->
                        val clamped = target.coerceIn(valueRange.start, valueRange.endInclusive)
                        currentOnValueChange(clamped)
                        currentOnFinished?.invoke()
                        true
                    }
                }
            }
            .pointerInput(Unit) {
                fun updateFromX(x: Float) {
                    val widthPx = size.width.toFloat()
                    val padPx = currentThumbRadius.toPx().coerceAtMost(widthPx * 0.25f)
                    currentOnValueChange(sliderValueFromOffset(x, widthPx, padPx, currentRange))
                }
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val isMouse = down.type == PointerType.Mouse
                    if (!currentEnabled || (isMouse && !currentEvent.buttons.isPrimaryPressed)) {
                        return@awaitEachGesture
                    }
                    down.consume()
                    dragging = true
                    updateFromX(down.position.x)
                    try {
                        var pointerId = down.id
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == pointerId }
                                ?: event.changes.firstOrNull()
                                ?: break
                            pointerId = change.id
                            if (!change.pressed || (isMouse && !event.buttons.isPrimaryPressed)) {
                                change.consume()
                                break
                            }
                            change.consume()
                            if (currentEnabled) {
                                updateFromX(change.position.x)
                            }
                        }
                    } finally {
                        dragging = false
                        currentOnFinished?.invoke()
                    }
                }
            }
            .then(
                if (scrollStep > 0f) {
                    Modifier.pointerInput(scrollStep) {
                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent()
                                if (event.type == PointerEventType.Scroll && currentEnabled) {
                                    val deltaY = event.changes.firstOrNull()?.scrollDelta?.y ?: 0f
                                    if (deltaY != 0f) {
                                        event.changes.forEach { it.consume() }
                                        val next = (currentValue - deltaY * scrollStep)
                                            .coerceIn(currentRange.start, currentRange.endInclusive)
                                        currentOnValueChange(next)
                                        currentOnFinished?.invoke()
                                    }
                                }
                            }
                        }
                    }
                } else {
                    Modifier
                }
            )
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val padPx = thumbRadius.toPx().coerceAtMost(size.width * 0.25f)
            val usableWidth = (size.width - 2f * padPx).coerceAtLeast(0f)
            val centerY = size.height / 2f
            val startX = padPx
            val endX = padPx + usableWidth
            val thumbX = padPx + usableWidth * fraction
            val trackStroke = trackHeight.toPx()
            val resolvedInactive = if (enabled) inactiveColor else inactiveColor.copy(alpha = 0.45f)
            val resolvedActive = if (enabled) activeColor else activeColor.copy(alpha = 0.45f)

            drawLine(
                color = resolvedInactive,
                start = Offset(startX, centerY),
                end = Offset(endX, centerY),
                strokeWidth = trackStroke,
                cap = StrokeCap.Round
            )
            if (usableWidth > 0f && fraction > 0f) {
                drawLine(
                    color = resolvedActive,
                    start = Offset(startX, centerY),
                    end = Offset(thumbX, centerY),
                    strokeWidth = trackStroke,
                    cap = StrokeCap.Round
                )
            }
            trackOverlay?.invoke(this, startX, endX, centerY, trackStroke)
            val radiusPx = animatedThumbRadius.toPx()
            if (radiusPx > 0.5f) {
                if (active) {
                    drawCircle(
                        color = resolvedActive.copy(alpha = 0.24f),
                        radius = radiusPx + 3.dp.toPx(),
                        center = Offset(thumbX, centerY)
                    )
                }
                drawCircle(
                    color = if (enabled) thumbColor else thumbColor.copy(alpha = 0.5f),
                    radius = radiusPx,
                    center = Offset(thumbX, centerY)
                )
            }
        }
    }
}
