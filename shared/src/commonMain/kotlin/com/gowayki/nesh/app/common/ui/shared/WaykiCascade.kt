package com.gowayki.nesh.app.common.ui.shared

import androidx.compose.animation.core.EaseOutCubic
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

/**
 * Animación en cascada (staggered) para listas de cards de un módulo.
 *
 * Cada elemento entra deslizando suavemente desde arriba hacia abajo (slide down)
 * mientras aumenta su opacidad (fade in), con un retraso progresivo
 * (`staggerDelayMillis` por elemento) y curva [EaseOutCubic].
 *
 * Uso típico dentro de un `LazyColumn`:
 *
 *     items(list, key = { it.id }) { item, index ->
 *         WaykiCascadeItem(index = index) { MyCard(item) }
 *     }
 *
 * Solo transforma y opacidad: lo maneja el compositor sin coste de
 * recomposición por frame.
 */
@Composable
fun WaykiCascadeItem(
    index: Int,
    modifier: Modifier = Modifier,
    staggerDelayMillis: Int = 70,
    durationMillis: Int = 460,
    offsetY: Dp = 28.dp,
    // En listas largas (paraderos, etc.) solo se animan los primeros items:
    // animar los 200+ que se van componiendo al hacer scroll rápido satura el
    // compositor y los items no aparecen a tiempo. El resto entra directo.
    animate: Boolean = true,
    content: @Composable () -> Unit,
) {
    if (!animate) {
        // Sin wrapper: composición directa para scroll rápido en listas largas.
        content()
        return
    }
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { visible = true }

    val appear by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = tween(
            durationMillis = durationMillis,
            delayMillis = index * staggerDelayMillis,
            easing = EaseOutCubic,
        ),
        label = "waykiCascade$index",
    )

    val offsetPx = with(LocalDensity.current) { offsetY.toPx() }
    Box(
        modifier = modifier
            .graphicsLayer {
                alpha = appear
                // Negativo: arranca arriba y cae hasta su posición final.
                translationY = -offsetPx * (1f - appear)
            }
    ) {
        content()
    }
}

/**
 * Variante para listas no perezosas: recibe el índice y el total para calcular
 * el retraso. Equivalente a [WaykiCascadeItem] pero pensada para `forEach`.
 */
@Composable
fun WaykiCascadeColumn(
    index: Int,
    modifier: Modifier = Modifier,
    staggerDelayMillis: Int = 70,
    durationMillis: Int = 460,
    offsetY: Dp = 28.dp,
    content: @Composable () -> Unit,
) = WaykiCascadeItem(
    index = index,
    modifier = modifier,
    staggerDelayMillis = staggerDelayMillis,
    durationMillis = durationMillis,
    offsetY = offsetY,
    content = content,
)