package com.gowayki.nesh.app.common.ui.shared

import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.gowayki.nesh.core.theme.core.AppColors

/**
 * Hoja del navigation drawer con los colores de la app.
 *
 * - Ancho: 328 dp (como antes).
 * - Forma: esquinas redondeadas solo en el borde final.
 * - Color: crema de la app.
 * - El scrim y el gesto de arrastre (tocar fuera para cerrar) los aporta
 *   `ModalNavigationDrawer`; no hace falta botón de cierre.
 */
@Composable
fun WaykiDrawerSheet(
    modifier: Modifier = Modifier,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    ModalDrawerSheet(
        modifier = modifier
            .widthIn(max = 328.dp)
            .fillMaxWidth(0.88f)
            .fillMaxHeight(),
        drawerShape = androidx.compose.foundation.shape.RoundedCornerShape(
            topStart = 0.dp,
            bottomStart = 0.dp,
            topEnd = 28.dp,
            bottomEnd = 28.dp,
        ),
        drawerContainerColor = AppColors.cream,
        drawerContentColor = AppColors.ink,
        content = content,
    )
}
