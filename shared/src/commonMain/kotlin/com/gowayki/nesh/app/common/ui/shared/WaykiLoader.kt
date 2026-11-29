package com.gowayki.nesh.app.common.ui.shared

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gowayki.nesh.core.theme.AppTextStyles
import com.gowayki.nesh.core.theme.core.AppColors
import com.gowayki.nesh.core.theme.core.AppRadius
import gowaykinesh.shared.generated.resources.Res
import gowaykinesh.shared.generated.resources.logo
import org.jetbrains.compose.resources.painterResource

/**
 * Marca de la app (logo del bus) que respira mientras se carga algo.
 *
 * Es una alternativa "de marca" al spinner genérico: fondo crema, el logo
 * con un pulso lento y un arco fino girando debajo.
 */
@Composable
fun WaykiBrandLoader(
    message: String = "Un momento…",
    modifier: Modifier = Modifier,
) {
    val transition = rememberInfiniteTransition(label = "brandLoader")
    val pulse by transition.animateFloat(
        initialValue = 0.94f,
        targetValue = 1.04f,
        animationSpec = infiniteRepeatable(
            animation = tween(1100, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "brandLoaderPulse"
    )
    val spin by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(1400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "brandLoaderSpin"
    )

    Column(
        modifier = modifier
            .clip(AppRadius.card)
            .background(AppColors.cream)
            .padding(horizontal = 30.dp, vertical = 26.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(contentAlignment = Alignment.Center) {
            androidx.compose.foundation.Canvas(Modifier.size(72.dp)) {
                val stroke = 3.dp.toPx()
                val diameter = size.minDimension - stroke
                drawArc(
                    color = AppColors.primary.copy(alpha = 0.18f),
                    startAngle = 0f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = androidx.compose.ui.geometry.Offset(stroke / 2, stroke / 2),
                    size = Size(diameter, diameter),
                    style = Stroke(width = stroke, cap = StrokeCap.Round)
                )
                drawArc(
                    color = AppColors.primary,
                    startAngle = spin,
                    sweepAngle = 90f,
                    useCenter = false,
                    topLeft = androidx.compose.ui.geometry.Offset(stroke / 2, stroke / 2),
                    size = Size(diameter, diameter),
                    style = Stroke(width = stroke, cap = StrokeCap.Round)
                )
            }
            Image(
                painter = painterResource(Res.drawable.logo),
                contentDescription = null,
                colorFilter = ColorFilter.tint(AppColors.ink),
                modifier = Modifier
                    .size(38.dp)
                    .graphicsLayer {
                        scaleX = pulse
                        scaleY = pulse
                    }
            )
        }
        Spacer(Modifier.height(14.dp))
        Text(
            text = message,
            style = AppTextStyles.waykiMini.copy(fontSize = 13.sp, fontWeight = FontWeight.Medium),
            color = AppColors.slate
        )
    }
}

/**
 * Indicador de progreso lineal ondulado INDETERMINADO (Material 3 expresivo).
 *
 * Al no pasar `progress`, el componente genera un movimiento de onda
 * constante — ideal para cargas donde no se conoce el porcentaje.
 * Equivale a:
 *   `LinearWavyProgressIndicator()`
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WaykiWavyLoader(
    modifier: Modifier = Modifier,
    color: androidx.compose.ui.graphics.Color = AppColors.primary,
) {
    LinearWavyProgressIndicator(
        modifier = modifier.fillMaxWidth(),
        color = color,
    )
}

/**
 * Indicador circular ondulado INDETERMINADO (Material 3 expresivo), para
 * pantallas/estados de carga. Equivale a:
 *   `CircularWavyProgressIndicator()`
 *
 * Se centra directamente en el contenedor que está cargando.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WaykiCircularWavyLoader(
    modifier: Modifier = Modifier,
    color: androidx.compose.ui.graphics.Color = AppColors.primary,
) {
    CircularWavyProgressIndicator(
        modifier = modifier,
        color = color,
    )
}
