package com.gowayki.nesh.app.common.ui.shared

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.gowayki.nesh.core.theme.core.AppMotion

/**
 * Aparición estilo Welcome, reutilizable en cualquier módulo:
 * escala 0.92→1, opacidad 0→1 y una caída corta desde arriba, con la misma
 * curva [AppMotion.enter] (LinearOutSlowInEasing) y duración [AppMotion.welcomeMs].
 *
 * El estado arranca en 0 y se enciende en el primer frame: con
 * `animateFloatAsState(targetValue = 1f)` directo la animación nunca corría.
 *
 * Es solo opacidad y transform, así que la maneja el compositor sin coste de
 * recomposición por frame.
 */
@Composable
fun WaykiReveal(
    modifier: Modifier = Modifier,
    delayMillis: Int = 0,
    offsetY: Dp = 40.dp,
    scaleFrom: Float = 0.92f,
    content: @Composable () -> Unit,
) {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { visible = true }

    val appear by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = tween(
            durationMillis = AppMotion.welcomeMs,
            delayMillis = delayMillis,
            easing = AppMotion.enter,
        ),
        label = "waykiReveal",
    )

    val offsetPx = with(LocalDensity.current) { offsetY.toPx() }
    Box(
        modifier = modifier
            .graphicsLayer {
                alpha = appear
                scaleX = scaleFrom + (1f - scaleFrom) * appear
                scaleY = scaleX
                // Negativo: arranca arriba y cae hasta su posición final.
                translationY = -offsetPx * (1f - appear)
            }
    ) {
        content()
    }
}
