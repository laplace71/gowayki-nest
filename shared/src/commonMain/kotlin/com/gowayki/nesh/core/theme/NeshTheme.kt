package com.gowayki.nesh.core.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import com.gowayki.nesh.core.theme.ThemeManager
import com.gowayki.nesh.core.theme.AppColorScheme
import com.gowayki.nesh.core.theme.AppTextStyles
import com.gowayki.nesh.core.theme.core.AppBreakpoints
import com.gowayki.nesh.core.theme.core.AppColors
import com.gowayki.nesh.core.theme.core.AppMotion
import com.gowayki.nesh.core.theme.core.AppRadius
import com.gowayki.nesh.core.theme.core.AppSpacing

/**
 * 🎨 Tema raíz de Gowayki Nesh — paleta Wayki (clara).
 *
 * ```kotlin
 * NeshTheme {
 *     Scaffold { ... }
 * }
 *
 * // Acceso a tokens:
 * Text(color = NeshTheme.colors.primary)
 * Modifier.padding(NeshTheme.spacing.lg)
 * Surface(shape = NeshTheme.radius.card)
 * ```
 */
@Composable
fun NeshTheme(
    content: @Composable () -> Unit
) {
    // Lee el estado para que el tema se recomponga al cambiar claro/oscuro.
    val dark = ThemeManager.isDark.value
    MaterialTheme(
        colorScheme = if (dark) AppColorScheme.dark else AppColorScheme.light,
        typography  = AppTextStyles.typography,
        content     = content
    )
}

object NeshTheme {
    val colors      = AppColors
    val spacing     = AppSpacing
    val radius      = AppRadius
    val motion      = AppMotion
    val breakpoints = AppBreakpoints

    val typography
        @ReadOnlyComposable @Composable
        get() = MaterialTheme.typography

    val colorScheme
        @ReadOnlyComposable @Composable
        get() = MaterialTheme.colorScheme

    val shapes
        @ReadOnlyComposable @Composable
        get() = MaterialTheme.shapes
}
