package com.gowayki.nesh.app.common.ui.shared

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gowayki.nesh.core.session.TurnoSession
import com.gowayki.nesh.core.session.UserSession
import com.gowayki.nesh.core.theme.AppTextStyles
import com.gowayki.nesh.core.theme.core.AppColors
import compose.icons.FeatherIcons
import compose.icons.feathericons.AlertTriangle
import compose.icons.feathericons.GitCommit
import compose.icons.feathericons.HelpCircle
import compose.icons.feathericons.Home
import compose.icons.feathericons.LogOut
import compose.icons.feathericons.Map
import compose.icons.feathericons.Radio
import compose.icons.feathericons.Sliders

@Composable
fun WaykiSidebarContent(
    onClose: () -> Unit,
    selectedTab: Int = 0,
    onSosClick: () -> Unit = {},
    onInicioClick: () -> Unit = {},
    onCommunicationClick: () -> Unit = {},
    onRecorridoClick: () -> Unit = {},
    onMapaClick: () -> Unit = {},
    onSettingsClick: () -> Unit = {},
    onSupportClick: () -> Unit = {},
    onLogoutClick: () -> Unit = {}
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp, vertical = 24.dp)
    ) {
        LaunchedEffect(Unit) { TurnoSession.refresh() }
        // 1. Marca (se cierra tocando fuera, sin botón X)
        Text(
            text = "Wayki Nest",
            style = AppTextStyles.waykiHeader,
            color = AppColors.ink
        )

        Spacer(modifier = Modifier.height(20.dp))

        // 2. Conductor
        Text(
            text = UserSession.displayName,
            style = AppTextStyles.waykiLabelMedium.copy(fontWeight = FontWeight.Bold, fontSize = 18.sp),
            color = AppColors.ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = if (TurnoSession.hasTurno) {
                "${TurnoSession.lineaNombre} • ${TurnoSession.unidadTexto} • ${TurnoSession.placa ?: "Sin placa"}"
            } else {
                "Sin unidad asignada • Arequipa"
            },
            style = AppTextStyles.waykiMini,
            color = AppColors.slate,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        Spacer(modifier = Modifier.height(20.dp))

        // El menú ocupa el espacio restante y se desplaza en pantallas bajas;
        // el botón SOS queda siempre visible y completo al pie del drawer.
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
        ) {
            // 3. Menu Principal label
            Text(
                text = "Menu Principal",
                style = AppTextStyles.waykiMini.copy(fontWeight = FontWeight.Bold),
                color = AppColors.slate
            )
            Spacer(modifier = Modifier.height(16.dp))

            // 4. Navegacion Principal
            DrawerMenuItem(
                icon = FeatherIcons.Home,
                title = "Inicio",
                subtitle = "Tu ritmo y próximo control",
                isSelected = selectedTab == 0,
                onClick = onInicioClick
            )
            DrawerMenuItem(
                icon = FeatherIcons.Radio,
                title = "Comunicación",
                subtitle = TurnoSession.subrutaNombre?.let { "Canal de $it" }
                    ?: com.gowayki.nesh.app.features.map.presentation.SelectedRouteHolder.selected.value?.name?.let { "Canal de $it" }
                    ?: "Canal de tu subruta",
                isSelected = selectedTab == 1,
                onClick = onCommunicationClick
            )
            DrawerMenuItem(
                icon = FeatherIcons.GitCommit,
                title = "Recorrido",
                subtitle = "Tus recorridos y horarios",
                isSelected = selectedTab == 2,
                onClick = onRecorridoClick
            )
            DrawerMenuItem(
                icon = FeatherIcons.Map,
                title = "Mapa",
                subtitle = "Informacion de tus rutas",
                isSelected = selectedTab == 3,
                onClick = onMapaClick
            )

            Spacer(modifier = Modifier.height(20.dp))

            // 5. Separador
            Box(
                modifier = Modifier.fillMaxWidth().height(1.dp).background(AppColors.slate.copy(alpha = 0.2f))
            )

            Spacer(modifier = Modifier.height(20.dp))

            // 6. Preferencias y ayuda
            DrawerSimpleItem(icon = FeatherIcons.Sliders, title = "Configuración", onClick = onSettingsClick)
            DrawerSimpleItem(icon = FeatherIcons.HelpCircle, title = "Soporte técnico", onClick = onSupportClick)
            DrawerSimpleItem(icon = FeatherIcons.LogOut, title = "Cerrar sesión", onClick = onLogoutClick)

            Spacer(modifier = Modifier.height(12.dp))
        }

        Spacer(modifier = Modifier.height(12.dp))

        // 7. SOS
        val sosInteractionSource = remember { MutableInteractionSource() }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(AppColors.primary, RoundedCornerShape(16.dp))
                .clickable(
                    interactionSource = sosInteractionSource,
                    indication = ripple(color = AppColors.cream.copy(alpha = 0.12f)),
                    onClick = onSosClick
                )
                .padding(horizontal = 20.dp, vertical = 24.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = FeatherIcons.AlertTriangle,
                    contentDescription = "SOS",
                    tint = AppColors.cream,
                    modifier = Modifier.size(28.dp),
                )
                Spacer(modifier = Modifier.width(16.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "S.O.S",
                        style = AppTextStyles.waykiLabelMedium.copy(fontWeight = FontWeight.Bold, fontSize = 16.sp),
                        color = AppColors.cream
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Informacion de emergencias.",
                        style = AppTextStyles.waykiMini,
                        color = AppColors.cream.copy(alpha = 0.8f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Text(
            text = "Recorrido en curso • GPS activo",
            style = AppTextStyles.waykiMini,
            color = AppColors.slate,
            modifier = Modifier.align(Alignment.CenterHorizontally)
        )

        Spacer(modifier = Modifier.height(8.dp))
    }
}

@Composable
private fun DrawerMenuItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    isSelected: Boolean,
    onClick: () -> Unit = {}
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    // M3: indicador activo = secondary-container (tonal) con forma pill.
    val bgColor by animateColorAsState(
        targetValue = when {
            isSelected -> AppColors.primary.copy(alpha = 0.16f)
            isPressed -> AppColors.primary.copy(alpha = 0.10f)
            else -> Color.Transparent
        },
        animationSpec = tween(200, easing = androidx.compose.animation.core.FastOutSlowInEasing),
        label = "drawerItemBg"
    )
    val contentColor = if (isSelected) AppColors.primary else AppColors.ink
    val subtitleColor = if (isSelected) AppColors.primary.copy(alpha = 0.8f) else AppColors.slate

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .background(bgColor, CircleShape) // active indicator: CornerFull (pill)
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(color = AppColors.primary.copy(alpha = 0.15f)),
                onClick = onClick
            )
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = contentColor,
            modifier = Modifier.size(24.dp)
        )
        Spacer(modifier = Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = AppTextStyles.waykiLabelMedium.copy(
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                    fontSize = 14.sp
                ),
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = AppTextStyles.waykiMini.copy(fontSize = 11.sp),
                color = subtitleColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun DrawerSimpleItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    onClick: () -> Unit = {}
) {
    val interactionSource = remember { MutableInteractionSource() }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(color = AppColors.primary.copy(alpha = 0.15f)),
                onClick = onClick
            )
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = AppColors.slate,
            modifier = Modifier.size(24.dp)
        )
        Spacer(modifier = Modifier.width(16.dp))
        Text(
            text = title,
            style = AppTextStyles.waykiLabelMedium.copy(fontWeight = FontWeight.Medium, fontSize = 14.sp),
            color = AppColors.ink,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
