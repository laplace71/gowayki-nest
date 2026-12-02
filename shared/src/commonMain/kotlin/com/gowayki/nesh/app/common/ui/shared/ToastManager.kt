package com.gowayki.nesh.app.common.ui.shared

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.gowayki.nesh.core.theme.core.AppColors
import com.gowayki.nesh.core.theme.core.AppMotion
import kotlinx.coroutines.delay

data class ToastMessage(val id: Long, val text: String)

/**
 * Cola simple de toasts in-app.
 */
object ToastManager {
    private var counter = 0L
    val messages = mutableStateListOf<ToastMessage>()

    fun show(message: String) {
        messages.add(ToastMessage(++counter, message))
    }

    fun dismiss(id: Long) {
        messages.removeAll { it.id == id }
    }
}

/** Aviso flotante con entrada M3: fade + descenso corto + escala de resorte. */
@Composable
fun ToastHost(modifier: Modifier = Modifier) {
    val current = ToastManager.messages.firstOrNull()

    AnimatedVisibility(
        visible = current != null,
        modifier = modifier,
        enter = fadeIn(
            animationSpec = tween(AppMotion.revealMs, easing = AppMotion.emphasizedDecelerate)
        ) + slideInVertically(
            animationSpec = tween(AppMotion.revealMs, easing = AppMotion.emphasizedDecelerate)
        ) { -it / 3 } + scaleIn(
            animationSpec = AppMotion.softSpring(),
            initialScale = 0.94f,
        ),
        exit = fadeOut(
            animationSpec = tween(AppMotion.exitMs, easing = AppMotion.emphasizedAccelerate)
        ) + slideOutVertically(
            animationSpec = tween(AppMotion.exitMs, easing = AppMotion.emphasizedAccelerate)
        ) { -it / 4 },
    ) {
        current?.let { toast ->
            LaunchedEffect(toast.id) {
                delay(2800)
                ToastManager.dismiss(toast.id)
            }
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = AppColors.toastBackground,
                shadowElevation = 12.dp,
                tonalElevation = 4.dp
            ) {
                Text(
                    text = toast.text,
                    color = AppColors.onToast,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
                    style = androidx.compose.material3.MaterialTheme.typography.bodyMedium.copy(
                        fontWeight = FontWeight.SemiBold
                    )
                )
            }
        }
    }
}
