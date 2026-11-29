package com.gowayki.nesh.app.features.home.presentation.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gowayki.nesh.app.common.ui.shared.WaykiBackground
import com.gowayki.nesh.app.common.ui.shared.ToastManager
import com.gowayki.nesh.app.common.ui.shared.WaykiBottomNav
import com.gowayki.nesh.app.common.ui.shared.WaykiCascadeItem
import com.gowayki.nesh.app.common.util.currentHourMinute
import com.gowayki.nesh.core.AppSettings
import com.gowayki.nesh.core.session.TurnoSession
import com.gowayki.nesh.core.session.UserSession
import com.gowayki.nesh.app.features.home.presentation.components.RouteAssignmentDialog
import com.gowayki.nesh.app.common.ui.shared.WaykiReveal
import com.gowayki.nesh.app.common.ui.shared.WaykiDrawerSheet
import com.gowayki.nesh.app.common.ui.shared.WaykiSidebarContent
import com.gowayki.nesh.app.common.ui.shared.BackHandler
import com.gowayki.nesh.app.features.map.data.RouteStopsStore
import com.gowayki.nesh.app.features.map.data.SitRouteStop
import com.gowayki.nesh.app.features.map.data.RouteImageLoader
import com.gowayki.nesh.app.features.map.presentation.SelectedRouteHolder
import com.gowayki.nesh.app.features.map.presentation.SubrouteLabels
import com.gowayki.nesh.app.features.map.domain.model.CombiRoute
import com.gowayki.nesh.core.theme.AppTextStyles
import com.gowayki.nesh.core.theme.core.AppColors
import com.gowayki.nesh.core.theme.core.AppRadius
import com.gowayki.nesh.core.theme.core.AppSpacing
import compose.icons.FeatherIcons
import compose.icons.feathericons.Bell
import compose.icons.feathericons.Menu

import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.rememberDrawerState
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import compose.icons.fontawesomeicons.SolidGroup
import compose.icons.fontawesomeicons.solid.Bus

@Composable
fun HomeScreen(
    onNotificationsClick: () -> Unit = {},
    onBack: () -> Unit = {},
    onSosClick: () -> Unit = {},
    onCommunicationClick: () -> Unit = {},
    onRecorridoClick: () -> Unit = {},
    onMapaClick: () -> Unit = {},
    onSettingsClick: () -> Unit = {},
    onSupportClick: () -> Unit = {},
    onLogoutClick: () -> Unit = {},
    onSolicitarCambioSubruta: (String) -> Unit = {},
) {
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val coroutineScope = rememberCoroutineScope()
    val scrollState = rememberScrollState()
    var showRouteDialog by remember { mutableStateOf(false) }
    var rutaObligatoria by remember { mutableStateOf(false) }
    val selectedRoute by SelectedRouteHolder.selected.collectAsState()
    val direction by SelectedRouteHolder.direction.collectAsState()
    val catalog by SelectedRouteHolder.catalog.collectAsState()
    var routeStops by remember { mutableStateOf<List<SitRouteStop>>(emptyList()) }
    var idaStops by remember { mutableStateOf<List<SitRouteStop>>(emptyList()) }

    // Subruta oficial del turno ("Mi ruta / unidad"). Se resuelve contra el
    // catálogo para que la tarjeta del Home no dependa de una selección
    // manual vieja: si el turno cambia, la tarjeta cambia con él.
    val codigoTurno = TurnoSession.turno?.subrutaCodigo
        ?.trim()
        ?.removePrefix("SB-")?.removePrefix("sb-")?.trim()
        ?.takeIf { it.isNotBlank() }
    val rutaTurno = remember(codigoTurno, catalog) {
        if (codigoTurno == null) null else catalog.firstOrNull {
            it.routeId == codigoTurno ||
                it.id.removePrefix("SB-").equals(codigoTurno, ignoreCase = true)
        }
    }
    val rutaActiva = rutaTurno ?: selectedRoute

    // Atrás/deslizar al costado en inicio no debe cerrar sesión: solo se sale con "Cerrar sesión".
    BackHandler(enabled = true) { }

    androidx.compose.runtime.LaunchedEffect(rutaActiva, direction) {
        val r = rutaActiva
        val routeId = if (direction == com.gowayki.nesh.app.features.map.presentation.RouteDirection.RETORNO) {
            r?.returnRouteId ?: r?.routeId
        } else {
            r?.routeId
        }
        routeStops = if (routeId != null) {
            runCatching { RouteStopsStore.stopsFor(routeId) }.getOrDefault(emptyList())
        } else {
            emptyList()
        }
        // Reutilizar el mismo resultado para idaStops si es la misma ruta.
        idaStops = if (r?.routeId != null && r.routeId == routeId) {
            routeStops
        } else if (r?.routeId != null) {
            runCatching { RouteStopsStore.stopsFor(r.routeId) }.getOrDefault(emptyList())
        } else {
            emptyList()
        }
    }

    // Avisos de almuerzo.
    // (Se quitó el toast "Ruta 12 a 7 min…": era texto fijo, no un cálculo.
    //  La distancia/tiempo real entre combis se muestra en el Mapa.)
    androidx.compose.runtime.LaunchedEffect(Unit) {
        // Avisos de almuerzo - usar una corrutina separada que no cause recomposición
        coroutineScope.launch {
            var lunchNotified = ""
            var endNotified = ""
            fun toMinutes(t: String): Int {
                val parts = t.split(":")
                return (parts.getOrNull(0)?.toIntOrNull() ?: 0) * 60 + (parts.getOrNull(1)?.toIntOrNull() ?: 0)
            }
            while (true) {
                val now = currentHourMinute()
                val nowMin = toMinutes(now)
                val endMin = toMinutes(AppSettings.lunchTime.value) + AppSettings.lunchDurationMinutes.value
                if (AppSettings.notificationsEnabled.value && AppSettings.lunchEnabled.value) {
                    val lunchStartMin = toMinutes(AppSettings.lunchTime.value)
                    val fiveBefore = (lunchStartMin - 5 + 1440) % 1440
                    if (nowMin == fiveBefore && now != lunchNotified) {
                        lunchNotified = now
                        ToastManager.show("Tu almuerzo empieza en 5 min")
                    }
                    if (now == AppSettings.lunchTime.value && now != lunchNotified) {
                        lunchNotified = now
                        ToastManager.show("Hora de almuerzo: ${AppSettings.lunchTime.value}")
                    }
                    // Notificar cuando falten 5 minutos para terminar.
                    if (nowMin in (endMin - 5)..(endMin - 1) && now != endNotified) {
                        endNotified = now
                        ToastManager.show("Faltan 5 min para terminar tu almuerzo")
                    }
                }
                kotlinx.coroutines.delay(30000)
            }
        }
    }

    // Turno real del chofer + compañeros de la misma subruta.
    // Se consulta al entrar al Home, cuando cambia el usuario logueado y cada
    // 20 s: así el cambio de ruta/unidad (panel o "Mi ruta / unidad") y la
    // lista de choferes se actualizan sin reiniciar la app.
    val userId = UserSession.currentUser?.id
    androidx.compose.runtime.LaunchedEffect(userId) {
        if (userId == null) return@LaunchedEffect
        TurnoSession.refresh()
        if (!TurnoSession.promptShown) {
            TurnoSession.promptShown = true
            // Con turno asignado, la confirmación de "seguir en esta ruta" es
            // obligatoria: no se cierra tocando fuera ni con el botón atrás.
            rutaObligatoria = TurnoSession.turno != null
            showRouteDialog = true
        }
        while (true) {
            kotlinx.coroutines.delay(20_000)
            runCatching { TurnoSession.refresh() }
        }
    }

    // Si el turno cambia (asignación, "seguir en ruta", panel), refrescar la
    // lista de turnos activos para que aparezcan/desaparezcan los compañeros.
    androidx.compose.runtime.LaunchedEffect(TurnoSession.turno?.id) {
        runCatching { TurnoSession.refreshActiveTurnos() }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            WaykiDrawerSheet {
                WaykiSidebarContent(
                    selectedTab = 0,
                    onClose = {
                        coroutineScope.launch { drawerState.close() }
                    },
                    onSosClick = {
                        coroutineScope.launch { drawerState.close() }
                        onSosClick()
                    },
                    onInicioClick = {
                        coroutineScope.launch { drawerState.close() }
                    },
                    onCommunicationClick = {
                        coroutineScope.launch { drawerState.close() }
                        onCommunicationClick()
                    },
                    onRecorridoClick = {
                        coroutineScope.launch { drawerState.close() }
                        onRecorridoClick()
                    },
                    onMapaClick = {
                        coroutineScope.launch { drawerState.close() }
                        onMapaClick()
                    },
                    onSettingsClick = {
                        coroutineScope.launch { drawerState.close() }
                        onSettingsClick()
                    },
                    onSupportClick = {
                        coroutineScope.launch { drawerState.close() }
                        onSupportClick()
                    },
                    onLogoutClick = {
                        coroutineScope.launch { drawerState.close() }
                        onLogoutClick()
                    }
                )
            }
        }
    ) {
        WaykiBackground(withRoads = true, roadsAnimated = false) {
            Column(
                modifier = Modifier
                    // En pantallas anchas (tablet, landscape, plegables) el
                    // contenido no se estira sin límite: se queda centrado con
                    // un ancho máximo legible. En teléfonos no cambia nada.
                    .align(Alignment.TopCenter)
                    .fillMaxHeight()
                    .widthIn(max = 720.dp)
                    .fillMaxWidth()
                    .verticalScroll(scrollState)
            ) {
                // ── Header azul pastel que se desplaza con el scroll ──
                WaykiReveal(delayMillis = 0) {
                    // El header es un bloque cerrado: su contenido (incluida la
                    // card) se recorta a la forma redondeada, así nada se sale
                    // del bloque azul al hacer scroll.
                    val headerShape = RoundedCornerShape(
                        topStart = 0.dp,
                        topEnd = 0.dp,
                        bottomStart = 40.dp,
                        bottomEnd = 40.dp
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                brush = androidx.compose.ui.graphics.Brush.verticalGradient(
                                    colors = listOf(
                                        AppColors.primary,
                                        androidx.compose.ui.graphics.lerp(
                                            AppColors.primary,
                                            AppColors.ink,
                                            0.22f
                                        )
                                    )
                                ),
                                shape = headerShape
                            )
                            .clip(headerShape)
                            .statusBarsPadding()
                            .padding(horizontal = AppSpacing.pageHorizontal)
                            .padding(top = AppSpacing.sm, bottom = 32.dp)
                    ) {
                        Column {
                        // Barra superior
                        // Sin boton de retroceso: la navegacion (incluido
                        // "cerrar sesion") vive en el menu lateral.
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
                                TopCircleButton(
                                    icon = FeatherIcons.Menu,
                                    description = "Menu",
                                    onClick = { coroutineScope.launch { drawerState.open() } }
                                )
                                TopCircleButton(
                                    icon = FeatherIcons.Bell,
                                    description = "Notificaciones",
                                    onClick = onNotificationsClick
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(28.dp))

                        // Saludo
                        Text(
                            text = "Sigamos",
                            style = AppTextStyles.waykiHeader,
                            color = AppColors.cream
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = UserSession.displayName,
                                style = AppTextStyles.waykiLabelMedium,
                                color = AppColors.cream.copy(alpha = 0.85f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val turno = TurnoSession.turno
                            val lineaResumen = if (turno != null) {
                                TurnoSession.resumen
                            } else {
                                rutaActiva?.name?.substringBefore(" · ")
                            }
                            if (lineaResumen != null) {
                                Spacer(Modifier.width(AppSpacing.sm))
                                Text(
                                    text = "•",
                                    style = AppTextStyles.waykiLabelMedium,
                                    color = AppColors.cream.copy(alpha = 0.5f)
                                )
                                Spacer(Modifier.width(6.dp))
                                Icon(
                                    SolidGroup.Bus,
                                    contentDescription = "Ruta de combi",
                                    tint = AppColors.cream.copy(alpha = 0.85f),
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = lineaResumen,
                                    style = AppTextStyles.waykiLabelMedium,
                                    color = AppColors.cream.copy(alpha = 0.85f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(28.dp))

                        // Etiqueta de sección, sobre el fondo azul.
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Tu recorrido del día",
                                style = AppTextStyles.waykiLabelMedium,
                                color = AppColors.cream
                            )
                            LiveBadge()
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        // Selector rápido de sentido (ida/vuelta) sin entrar a Recorrido.
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val isIda = direction == com.gowayki.nesh.app.features.map.presentation.RouteDirection.IDA
                            listOf(
                                com.gowayki.nesh.app.features.map.presentation.RouteDirection.IDA to "Ida",
                                com.gowayki.nesh.app.features.map.presentation.RouteDirection.RETORNO to "Vuelta"
                            ).forEach { (dir, label) ->
                                val selected = direction == dir
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(
                                            if (selected) AppColors.cream else AppColors.cream.copy(alpha = 0.18f),
                                            RoundedCornerShape(50)
                                        )
                                        .clickable { SelectedRouteHolder.setDirection(dir) }
                                        .padding(horizontal = 16.dp, vertical = 8.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = label,
                                        style = AppTextStyles.waykiMini.copy(fontWeight = FontWeight.Bold, fontSize = 12.sp),
                                        color = if (selected) AppColors.ink else AppColors.cream
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        // Indicador visible de la subruta concreta en la que está
                        // el chofer. La fuente es el turno oficial, no lo que se
                        // haya explorado en el mapa.
                        val subrutaCodigo = TurnoSession.turno?.subrutaCodigo?.trim()
                        val subrutaNombre = TurnoSession.turno?.subrutaNombre?.takeIf { it.isNotBlank() }
                            ?: rutaActiva?.name?.takeIf { it.isNotBlank() }
                        if (subrutaNombre != null || subrutaCodigo != null) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(AppColors.cream.copy(alpha = 0.16f))
                                    .padding(horizontal = 14.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(9.dp),
                            ) {
                                Icon(
                                    imageVector = SolidGroup.Bus,
                                    contentDescription = null,
                                    tint = AppColors.cream,
                                    modifier = Modifier.size(17.dp),
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Tu subruta activa",
                                        style = AppTextStyles.waykiMini.copy(fontSize = 10.sp),
                                        color = AppColors.cream.copy(alpha = 0.75f),
                                    )
                                    Text(
                                        text = subrutaNombre ?: subrutaCodigo!!,
                                        style = AppTextStyles.waykiMini.copy(
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 12.sp,
                                        ),
                                        color = AppColors.cream,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                if (subrutaCodigo != null) {
                                    Text(
                                        text = subrutaCodigo.removePrefix("SB-").removePrefix("sb-"),
                                        style = AppTextStyles.waykiMini.copy(
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 11.sp,
                                        ),
                                        color = AppColors.cream,
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        // Tarjeta principal: entra en cascada (staggered) junto
                        // con el resto del módulo; el floating bar queda estático.
                        WaykiCascadeItem(index = 0) {
                            RouteCard(
                                route = rutaActiva,
                                stops = routeStops,
                                offsetMinutes = if (direction == com.gowayki.nesh.app.features.map.presentation.RouteDirection.RETORNO) routeDurationMinutes(idaStops, rutaActiva) else 0,
                                isOnRoute = AppSettings.isOnRoute.value,
                                onClick = onRecorridoClick,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }

                // ── Contenido sobre fondo claro ─────────────────────────────
                WaykiReveal(delayMillis = 80) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = AppSpacing.pageHorizontal)
                            .padding(top = 28.dp)
                    ) {
                    // Turno del chofer: si aún no tiene unidad, se le invita a escogerla.
                    if (TurnoSession.loaded && !TurnoSession.hasTurno) {
                        androidx.compose.material3.Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = AppRadius.card,
                            colors = androidx.compose.material3.CardDefaults.cardColors(containerColor = AppColors.primary.copy(alpha = 0.08f)),
                            elevation = androidx.compose.material3.CardDefaults.cardElevation(defaultElevation = 0.dp)
                        ) {
                            Column(modifier = Modifier.padding(18.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        modifier = Modifier
                                            .size(44.dp)
                                            .background(AppColors.primary.copy(alpha = 0.14f), CircleShape),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = SolidGroup.Bus,
                                            contentDescription = null,
                                            tint = AppColors.primary,
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(14.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Sin ruta asignada",
                                            style = AppTextStyles.waykiLabelMedium.copy(fontWeight = FontWeight.Bold, fontSize = 14.sp),
                                            color = AppColors.ink
                                        )
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = "Escoge tu línea y tu combi para comenzar el turno.",
                                            style = AppTextStyles.waykiMini,
                                            color = AppColors.slate
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.height(10.dp))
                                androidx.compose.material3.TextButton(
                                    onClick = { rutaObligatoria = false; showRouteDialog = true },
                                    modifier = Modifier.align(Alignment.End)
                                ) {
                                    Text(
                                        text = "Escoger ruta",
                                        color = AppColors.primary,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                    // Separación fija aunque el chofer ya tenga turno asignado.
                    Spacer(modifier = Modifier.height(32.dp))

                    // Choferes en mi MISMA SUBRUTA concreta (turnos activos reales).
                    // La subruta oficial del turno manda: así los compañeros
                    // siempre son los de ESA subruta, aunque el usuario haya
                    // explorado otra ruta en el mapa.
                    val miRuta = rutaTurno ?: selectedRoute?.takeIf { it.isSub }
                    val companeros = TurnoSession.companerosEnSubruta(miRuta)
                    val nombreSubruta = TurnoSession.turno?.subrutaNombre?.takeIf { it.isNotBlank() }
                        ?: miRuta?.name?.takeIf { it.isNotBlank() }
                        ?: TurnoSession.turno?.subrutaCodigo?.let { SubrouteLabels.nameOf(it) }

                    // Si no hay nadie en mi subruta, no se muestra nada.
                    if (companeros.isNotEmpty()) {
                        WaykiCascadeItem(index = 1) {
                        androidx.compose.material3.Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(24.dp),
                            colors = androidx.compose.material3.CardDefaults.cardColors(containerColor = AppColors.cream),
                            elevation = androidx.compose.material3.CardDefaults.cardElevation(defaultElevation = 6.dp),
                            border = androidx.compose.foundation.BorderStroke(
                                1.dp, AppColors.outline.copy(alpha = 0.2f)
                            )
                        ) {
                            Column(modifier = Modifier.padding(20.dp)) {
                                // ── Encabezado tipo dashboard ──
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        modifier = Modifier
                                            .size(44.dp)
                                            .clip(CircleShape)
                                            .background(AppColors.primary),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = SolidGroup.Bus,
                                            contentDescription = null,
                                            tint = AppColors.cream,
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = if (nombreSubruta != null) "Choferes en $nombreSubruta" else "Choferes en tu subruta",
                                            style = AppTextStyles.waykiLabelMedium.copy(
                                                fontWeight = FontWeight.Bold, fontSize = 16.sp
                                            ),
                                            color = AppColors.ink,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "Equipo en ruta",
                                            style = AppTextStyles.waykiMini,
                                            color = AppColors.slate
                                        )
                                    }
                                    // Contador tipo KPI.
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(50))
                                            .background(AppColors.primary.copy(alpha = 0.12f))
                                            .padding(horizontal = 12.dp, vertical = 6.dp)
                                    ) {
                                        Text(
                                            text = "${companeros.size} en ruta",
                                            style = AppTextStyles.waykiMini.copy(
                                                fontWeight = FontWeight.Bold, fontSize = 11.sp
                                            ),
                                            color = AppColors.primary
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.height(16.dp))

                                // ── Filas de choferes ──
                                companeros.forEachIndexed { index, turno ->
                                    if (index > 0) {
                                        Spacer(modifier = Modifier.height(12.dp))
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(1.dp)
                                                .background(AppColors.slate.copy(alpha = 0.15f))
                                        )
                                        Spacer(modifier = Modifier.height(12.dp))
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        // Avatar con iniciales del chofer.
                                        val nombreChofer = turno.choferNombre ?: "Conductor"
                                        val iniciales = nombreChofer
                                            .split(" ")
                                            .filter { it.isNotBlank() }
                                            .take(2)
                                            .joinToString("") { it.first().uppercase() }
                                            .ifBlank { "C" }
                                        Box(
                                            modifier = Modifier
                                                .size(44.dp)
                                                .clip(CircleShape)
                                                .background(AppColors.primary.copy(alpha = 0.12f)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = iniciales,
                                                style = AppTextStyles.waykiLabelMedium.copy(
                                                    fontWeight = FontWeight.Bold, fontSize = 14.sp
                                                ),
                                                color = AppColors.primary
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "Unidad ${turno.numeroPadron ?: "—"} · ${turno.placa ?: "Sin placa"}",
                                                style = AppTextStyles.waykiLabelMedium.copy(
                                                    fontWeight = FontWeight.Bold, fontSize = 14.sp
                                                ),
                                                color = AppColors.ink
                                            )
                                            Text(
                                                text = nombreChofer,
                                                style = AppTextStyles.waykiMini,
                                                color = AppColors.slate
                                            )
                                        }
                                        // Chip de estado "En ruta".
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(50))
                                                .background(AppColors.primary.copy(alpha = 0.12f))
                                                .padding(horizontal = 10.dp, vertical = 5.dp)
                                        ) {
                                            Text(
                                                text = "En ruta",
                                                style = AppTextStyles.waykiMini.copy(
                                                    fontWeight = FontWeight.Bold, fontSize = 10.sp
                                                ),
                                                color = AppColors.primary
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        } // cierra WaykiCascadeItem
                    }

                    // Espacio para la barra inferior flotante
                    Spacer(modifier = Modifier.height(140.dp))
                }
            }
            }

            // Barra de navegación inferior, anclada al fondo
            WaykiBottomNav(
                selectedTab = 0, // "Inicio" es la pestaña activa
                onTabSelected = { tab ->
                    if (tab == 1) onCommunicationClick()
                    else if (tab == 2) onRecorridoClick()
                    else if (tab == 3) onMapaClick()
                },
                modifier = Modifier.align(Alignment.BottomCenter)
            )
        }
    }

    RouteAssignmentDialog(
        visible = showRouteDialog,
        obligatorio = rutaObligatoria,
        onDismiss = {
            showRouteDialog = false
            rutaObligatoria = false
        },
        onSolicitarCambioSubruta = { subrutaId ->
            onSolicitarCambioSubruta(subrutaId)
            showRouteDialog = false
            rutaObligatoria = false
        },
        onAssigned = { turno ->
            showRouteDialog = false
            rutaObligatoria = false
            val subCode = turno.subrutaCodigo?.takeIf { it.isNotBlank() }
            if (subCode != null) {
                SelectedRouteHolder.selectById(subCode)
            }
        },
    )
}

// ---------- Botón circular de la barra superior (menú, campana) ----------
@Composable
private fun TopCircleButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .size(AppSpacing.buttonSecondaryHeight)
            .background(AppColors.cream.copy(alpha = 0.18f), CircleShape)
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(color = AppColors.cream.copy(alpha = 0.15f)),
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            tint = AppColors.cream,
            modifier = Modifier.size(20.dp)
        )
    }
}

// ---------- Badge "EN VIVO" ----------
@Composable
private fun LiveBadge(modifier: Modifier = Modifier) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .background(AppColors.cream, AppRadius.card)
            .padding(horizontal = 10.dp, vertical = 5.dp)
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .background(AppColors.ink, CircleShape)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = "EN VIVO",
            style = AppTextStyles.waykiMini.copy(fontWeight = FontWeight.Bold, fontSize = 9.sp),
            color = AppColors.ink
        )
    }
}

// ---------- Tarjeta del recorrido del día ----------
@Composable
private fun RouteCard(
    route: CombiRoute? = null,
    stops: List<SitRouteStop> = emptyList(),
    offsetMinutes: Int = 0,
    isOnRoute: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val compliance = compliancePercent(isOnRoute)
    // La foto se descarga del backend (bytes guardados en la BD de rutas).
    var fotoRuta by remember(route?.routeId) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(route?.routeId) {
        fotoRuta = RouteImageLoader.load(route?.routeId)
    }
    val points = todayControlPoints(route, stops, offsetMinutes)
    val next = nextControlPoint(points)
    val oneWay = routeDurationMinutes(stops, route)
    val roundTrip = oneWay * 2
    // Línea activa: código corto (ej. C2, A15).
    val lineCode = route?.id ?: "—"
    androidx.compose.material3.Card(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shape = AppRadius.card,
        colors = androidx.compose.material3.CardDefaults.cardColors(containerColor = AppColors.cream),
        elevation = androidx.compose.material3.CardDefaults.cardElevation(defaultElevation = 4.dp),
        interactionSource = interactionSource
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            // Cabecera
            Row(verticalAlignment = Alignment.CenterVertically) {
                // Foto de la combi de esta ruta, servida por el backend desde la BD.
                // Si no hay foto, se mantiene el icono de bus de siempre.
                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .clip(CircleShape)
                        .background(AppColors.primary, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    if (fotoRuta != null) {
                        Image(
                            bitmap = fotoRuta!!,
                            contentDescription = "Foto de ${route?.name ?: "la ruta"}",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Icon(
                            imageVector = SolidGroup.Bus,
                            contentDescription = null,
                            tint = AppColors.cream,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = route?.name ?: "Sin ruta seleccionada",
                        style = AppTextStyles.waykiLabelMedium.copy(fontWeight = FontWeight.Bold, fontSize = 16.sp),
                        color = AppColors.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = route?.operator?.let { "Operador: $it" } ?: "Selecciona una ruta en Mapa",
                        style = AppTextStyles.waykiMini,
                        color = AppColors.slate
                    )
                }
                LiveBadge()
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Próximo punto de control (relacionado con el recorrido del mapa)
            Text(
                text = "PRÓXIMO PUNTO DE CONTROL",
                style = AppTextStyles.waykiMini.copy(fontWeight = FontWeight.Bold),
                color = AppColors.primary
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = next?.name ?: "Sin puntos",
                        style = AppTextStyles.waykiButtonLarge,
                        color = AppColors.ink
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = next?.let { "Hora programada: ${it.time}" } ?: "",
                        style = AppTextStyles.waykiMini,
                        color = AppColors.slate
                    )
                }
                next?.let {
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = it.time,
                            style = AppTextStyles.waykiHeader,
                            color = AppColors.ink
                        )
                        Text(
                            text = "hora",
                            style = AppTextStyles.waykiMini,
                            color = AppColors.ink
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Puntos de hoy (cada 20 min desde la hora de inicio)
            Text(
                text = "PUNTOS DE HOY",
                style = AppTextStyles.waykiMini.copy(fontWeight = FontWeight.Bold),
                color = AppColors.primary
            )
            Spacer(modifier = Modifier.height(6.dp))
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                points.forEach { pt ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = pt.name,
                            style = AppTextStyles.waykiMini,
                            color = AppColors.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = pt.time,
                            style = AppTextStyles.waykiMini.copy(fontWeight = FontWeight.Bold),
                            color = AppColors.slate,
                            maxLines = 1
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Duración ida y vuelta: ~$roundTrip min",
                style = AppTextStyles.waykiMini,
                color = AppColors.slate
            )

            Spacer(modifier = Modifier.height(16.dp))

            // Estadísticas
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                PillStat(top = "$compliance%", bottom = "Cumplimiento", modifier = Modifier.weight(1f))
                PillStat(top = "${points.size}", bottom = "Puntos hoy", modifier = Modifier.weight(1f))
                PillStat(top = lineCode, bottom = "Línea activa", modifier = Modifier.weight(1f))
            }
        }
    }
}

private data class ControlPoint(val name: String, val time: String)

private fun shiftStartMinutes(): Int {
    val t = AppSettings.shiftStartTime.value
    val p = t.split(":")
    return (p.getOrNull(0)?.toIntOrNull() ?: 5) * 60 + (p.getOrNull(1)?.toIntOrNull() ?: 0)
}

private fun toMinutesHome(t: String): Int {
    val p = t.split(":")
    return (p.getOrNull(0)?.toIntOrNull() ?: 0) * 60 + (p.getOrNull(1)?.toIntOrNull() ?: 0)
}

private fun formatMinutesHome(m: Int): String {
    val mm = ((m % 1440) + 1440) % 1440
    val h = (mm / 60).toString().padStart(2, '0')
    val min = (mm % 60).toString().padStart(2, '0')
    return "$h:$min"
}

private fun todayControlPoints(route: CombiRoute? = null, stops: List<SitRouteStop> = emptyList(), offsetMinutes: Int = 0): List<ControlPoint> {
    val chosenStops = pickImportantStops(stops, 6)
    val names = if (chosenStops.isNotEmpty()) {
        chosenStops.map { it.name }
    } else {
        val coords = route?.waypoints ?: emptyList()
        if (coords.isNotEmpty()) {
            sampleRoutePoints(coords, 6).mapIndexed { i, _ ->
                when (i) {
                    0 -> "Terminal salida"
                    5 -> "Terminal"
                    else -> "Punto ${i + 1}"
                }
            }
        } else {
            listOf("Terminal salida", "Av. Dolores", "Plaza de Armas", "Av. Ejército", "Terminal retorno", "Terminal")
        }
    }
    val count = names.size.coerceAtLeast(2)
    val oneWay = routeDurationMinutes(stops, route)
    val interval = (oneWay / (count - 1)).coerceAtLeast(5)
    val start = shiftStartMinutes() + offsetMinutes
    return names.mapIndexed { i, n -> ControlPoint(n, formatMinutesHome(start + i * interval)) }
}

private fun routeDurationMinutes(stops: List<SitRouteStop>, route: CombiRoute?): Int {
    // Estimación: ~3 min por paradero (ida). Mínimo 60 min.
    val base = if (stops.isNotEmpty()) stops.size * 3 else (route?.waypoints?.size ?: 6) * 3
    return base.coerceAtLeast(60)
}

private fun pickImportantStops(stops: List<SitRouteStop>, count: Int = 6): List<SitRouteStop> {
    if (stops.isEmpty()) return emptyList()
    if (stops.size <= count) return stops
    val result = mutableListOf<SitRouteStop>()
    for (i in 0 until count) {
        val idx = (i * (stops.size - 1)) / (count - 1)
        result.add(stops[idx])
    }
    return result.distinctBy { it.id }
}

private fun sampleRoutePoints(waypoints: List<Pair<Double, Double>>, count: Int): List<Pair<Double, Double>> {
    if (waypoints.isEmpty()) return emptyList()
    if (waypoints.size == 1) return List(count) { waypoints.first() }
    val result = mutableListOf<Pair<Double, Double>>()
    for (i in 0 until count) {
        val t = i.toDouble() / (count - 1)
        val pos = t * (waypoints.size - 1)
        val lo = pos.toInt().coerceIn(0, waypoints.size - 2)
        val hi = (lo + 1).coerceAtMost(waypoints.size - 1)
        val frac = pos - lo
        val lat = waypoints[lo].first + (waypoints[hi].first - waypoints[lo].first) * frac
        val lon = waypoints[lo].second + (waypoints[hi].second - waypoints[lo].second) * frac
        result.add(Pair(lat, lon))
    }
    return result
}

private fun compliancePercent(isOnRoute: Boolean): Int {
    if (!isOnRoute) return 0
    val now = toMinutesHome(currentHourMinute())
    val start = shiftStartMinutes()
    var elapsed = now - start
    if (elapsed < 0) elapsed += 1440
    val total = AppSettings.shiftDurationMinutes.value.coerceAtLeast(1)
    return (elapsed.toFloat() / total * 100).toInt().coerceIn(0, 100)
}

private fun nextControlPoint(points: List<ControlPoint>): ControlPoint? {
    val now = toMinutesHome(currentHourMinute())
    return points.firstOrNull { toMinutesHome(it.time) > now } ?: points.lastOrNull()
}

@Composable
private fun PillStat(top: String, bottom: String, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .height(64.dp)
            .background(AppColors.secondary, AppRadius.card)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = top,
                style = AppTextStyles.waykiButtonLarge.copy(fontSize = 14.sp),
                color = AppColors.ink,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = bottom,
                style = AppTextStyles.labelSmall.copy(fontSize = 9.sp),
                color = AppColors.ink.copy(alpha = 0.7f)
            )
        }
    }
}

