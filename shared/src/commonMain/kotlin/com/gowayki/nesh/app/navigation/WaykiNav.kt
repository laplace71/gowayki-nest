package com.gowayki.nesh.app.navigation

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.savedstate.read
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.gowayki.nesh.app.di.AppDi
import com.gowayki.nesh.core.session.SesionExpiradaState
import com.gowayki.nesh.core.session.AuthTokenState
import com.gowayki.nesh.core.session.UserSession
import com.gowayki.nesh.app.di.ChatDi
import com.gowayki.nesh.app.features.communication.domain.repository.ChatRepository
import com.gowayki.nesh.data.repository.KtorChatRepository
import com.gowayki.nesh.app.features.communication.presentation.chat.ChatScreen
import com.gowayki.nesh.app.features.communication.presentation.chat.NewGroupViewModel
import com.gowayki.nesh.app.features.communication.presentation.chat.NewGroupScreen
import com.gowayki.nesh.app.features.communication.presentation.chat.CommunicationVoiceViewModel
import com.gowayki.nesh.app.features.communication.presentation.chat.CommunicationVoicePopup
import com.gowayki.nesh.app.features.map.presentation.SubrouteLabels
import com.gowayki.nesh.app.features.map.presentation.SelectedRouteHolder
import com.gowayki.nesh.app.features.reports.presentation.screens.ReportsScreen
import com.gowayki.nesh.app.features.sign_in.presentation.stateflow.AuthViewModel
import com.gowayki.nesh.app.features.sign_in.presentation.stateflow.LoginPhase
import com.gowayki.nesh.app.features.sign_in.presentation.stateflow.LoginViewModel
import com.gowayki.nesh.app.features.sign_in.presentation.screens.LoginScreen
import com.gowayki.nesh.app.features.sos.presentation.stateflow.SosViewModel
import com.gowayki.nesh.app.features.sos.presentation.components.SosAudioPopup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.gowayki.nesh.app.features.sign_in.presentation.screens.PinScreen
import com.gowayki.nesh.app.common.ui.shared.ToastManager
import com.gowayki.nesh.domain.repository.AuthRepository
import com.gowayki.nesh.app.features.sign_in.presentation.screens.RegisterScreen
import com.gowayki.nesh.app.features.welcome.presentation.screens.WelcomeScreen
import com.gowayki.nesh.core.theme.core.AppMotion
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

// Aparición estilo Welcome para TODAS las pantallas: escala 0.92→1, opacidad
// 0→1 y caída de 40 dp, con LinearOutSlowInEasing a 620 ms. La salida es corta
// y el retroceso solo fade para no competir con el gesto del sistema.
private fun forwardEnter(dropPx: Int): EnterTransition {
    val fadeSpec = tween<Float>(AppMotion.welcomeMs, easing = AppMotion.enter)
    val slideSpec = tween<IntOffset>(AppMotion.welcomeMs, easing = AppMotion.enter)
    return fadeIn(animationSpec = fadeSpec) +
        scaleIn(animationSpec = fadeSpec, initialScale = 0.92f) +
        slideInVertically(animationSpec = slideSpec) { -dropPx }
}

private fun forwardExit(): ExitTransition =
    fadeOut(tween(AppMotion.exitMs, easing = AppMotion.emphasizedAccelerate)) +
        scaleOut(animationSpec = AppMotion.softSpring(), targetScale = 0.99f)

private fun backEnter(): EnterTransition =
    fadeIn(tween(280, easing = AppMotion.standard)) +
        scaleIn(animationSpec = AppMotion.softSpring(), initialScale = 0.985f)

private fun backExit(): ExitTransition =
    fadeOut(tween(AppMotion.exitMs, easing = AppMotion.emphasizedAccelerate))

@Composable
fun WaykiNav(
    nav: NavHostController = rememberNavController(),
) {
    // Utilizamos el contenedor de dependencias AppDi para obtener el ViewModel
    val vm: AuthViewModel = viewModel { AppDi.get<AuthViewModel>() }
    val state = vm.state
    val loginVm: LoginViewModel = viewModel { AppDi.get<LoginViewModel>() }
    val loginState = loginVm.state

    // Inicializar la sesión ANTES de decidir el startDestination.
    // AuthTokenState.initialize() lee del almacenamiento persistente y valida el JWT.
    // Debe llamarse una vez al arrancar; aquí es seguro porque WaykiNav es la raíz.
    val sesionInicializada = remember { mutableStateOf(false) }
    if (!sesionInicializada.value) {
        AuthTokenState.initialize()
        sesionInicializada.value = true
    }

    // Sesión persistida: si mataron la app desde multitarea, AuthTokenState ya
    // restauró el JWT y validó su vencimiento. Arrancamos en Inicio, sin pedir
    // el PIN otra vez.
    val sesionRestaurada = AuthTokenState.restoredUser?.takeIf { AuthTokenState.authorizationHeader != null }

    // Instancia raíz compartida entre módulos: BLE/GPS no se pierden al navegar.
    val sosVm: SosViewModel = viewModel {
        SosViewModel(chatRepository = AppDi.getOrNull<ChatRepository>())
    }
    // Instancia raíz para notas de voz de Comunicación.
    val communicationVoiceVm: CommunicationVoiceViewModel = viewModel {
        CommunicationVoiceViewModel(chatRepository = AppDi.getOrNull<ChatRepository>())
    }
    val sesionRepo = remember { AppDi.get<ChatRepository>() }
    val scope = rememberCoroutineScope()
    // Entrada estilo Welcome para todas las pantallas (la API de NavHost no es
    // composable, así que se calcula aquí y se reutiliza en cada transición).
    val dropPx = with(LocalDensity.current) { 40.dp.roundToPx() }
    val welcomeEnter = forwardEnter(dropPx)

    /** Cierra sesión de verdad: token, socket y todo el historial del back stack. */
    fun cerrarSesion() {
        // Resetear el token de inmediato para que un re-login arranque limpio,
        // incluso si el resto del cierre se interrumpe.
        AuthTokenState.clear()
        loginVm.reset()
        // Resetear señal de sesión expirada para no disparar logout fantasma en próximo login
        SesionExpiradaState.consumir()
        // El repositorio guarda metadata y cierra el socket. Se acota con timeout
        // para que un backend lento no bloquee el cierre de sesión.
        scope.launch {
            runCatching {
                withTimeout(3_000) { (sesionRepo as? KtorChatRepository)?.cerrarSesion() }
            }
        }
        // La ruta del chofer anterior no debe heredarla el siguiente.
        SelectedRouteHolder.resetForLogout()
        UserSession.clear()
        nav.navigate(Routes.WELCOME) {
            popUpTo(0) { inclusive = true }
            launchSingleTop = true
        }
    }

    /** Único punto de contacto a soporte: evita enlaces muertos en cada pantalla. */
    fun abrirSoporte() {
        ToastManager.show("Soporte técnico Wayki Nest: contacto@wayki.pe")
    }

    /** Elimina la cuenta (borrado lógico) y vuelve al inicio. */
    fun eliminarCuenta() {
        scope.launch {
            val resultado = AppDi.get<AuthRepository>().deleteAccount()
            if (resultado.isSuccess) {
                ToastManager.show("Cuenta eliminada. Vuelve a registrarte cuando quieras.")
                cerrarSesion()
            } else {
                ToastManager.show(
                    "No se pudo eliminar la cuenta: ${resultado.exceptionOrNull()?.message ?: "intenta de nuevo"}"
                )
            }
        }
    }

    // Repone el usuario guardado fuera de la composición: escribir estado de
    // Compose durante el render dejaba el snapshot en un estado inválido.
    LaunchedEffect(sesionRestaurada) {
        if (sesionRestaurada != null && UserSession.currentUser == null) {
            UserSession.saveUser(sesionRestaurada)
        }
    }

    // Si esta cuenta abrió sesión en otro dispositivo, el backend revoca el
    // token y el siguiente 401 enciende la señal: cerramos y volvemos al inicio.
    // En arranque en frío NO hacemos nada: la sesión persistida ya fue restaurada
    // y validada por AuthTokenState.
    DisposableEffect(Unit) {
        val job = scope.launch {
            SesionExpiradaState.expirada.collect { expirada ->
                if (expirada) {
                    SesionExpiradaState.consumir()
                    ToastManager.show("Tu sesión venció. Vuelve a iniciar sesión.")
                    cerrarSesion()
                }
            }
        }
        onDispose { job.cancel() }
    }

    // Observador de transición a SUCCESS: navega a HOME una sola vez.
    // Usamos una key separada para no reaccionar a cambios intermedios.
    val hasNavigatedToHome = remember { mutableStateOf(false) }
    LaunchedEffect(loginState.phase) {
        if (loginState.phase == LoginPhase.SUCCESS && !hasNavigatedToHome.value) {
            hasNavigatedToHome.value = true
            loginVm.consumeSuccess()
            nav.navigate(Routes.HOME) { popUpTo(Routes.WELCOME) { inclusive = true } }
        } else if (loginState.phase != LoginPhase.SUCCESS) {
            hasNavigatedToHome.value = false
        }
    }

    // Triple clic desde cualquier módulo lleva al SOS. Se observa en su propio
    // alcance: si se leyera directo aquí, cada cambio de estado del SOS
    // recompondría el NavHost completo (scroll y cambios de módulo con lag).
    SosTripWatcher(sosVm) { secuencia ->
        // Sin sesión iniciada el ESP32 no debe sacarnos del Welcome/Login.
        if (secuencia > 0 && UserSession.currentUserId != null &&
            nav.currentBackStackEntry?.destination?.route != Routes.SOS
        ) {
            nav.navigate(Routes.SOS)
        }
    }

    // Navegación entre pestañas: deja Inicio como raíz del back stack.
    // Antes cada toque en la barra inferior apilaba una pantalla nueva
    // (Inicio → Comunicación → Recorrido → Mapa → ...) y el botón Atrás
    // tenía que deshacer todo ese historial.
    fun goTab(route: String) {
        if (nav.currentBackStackEntry?.destination?.route == route) return
        if (route == Routes.HOME) {
            if (!nav.popBackStack(Routes.HOME, inclusive = false)) {
                nav.navigate(Routes.HOME) { launchSingleTop = true }
            }
            return
        }
        nav.navigate(route) {
            popUpTo(Routes.HOME) { inclusive = false }
            launchSingleTop = true
        }
    }

    Box(Modifier.fillMaxSize()) {
        NavHost(
        navController = nav,
        startDestination = if (sesionRestaurada != null) Routes.HOME else Routes.WELCOME,
        // El floating bar y el contenido de los módulos NO deben animarse al
        // cambiar de módulo: solo las pantallas de autenticación (Welcome/Login)
        // usan la entrada estilo Welcome. El resto aparece al instante para que
        // la barra inferior quede estática y no haya "marco" feo al navegar.
        enterTransition = {
            val route = targetState.destination.route
            if (route == Routes.WELCOME || route == Routes.LOGIN || route == Routes.PIN) {
                welcomeEnter
            } else {
                fadeIn(tween(0))
            }
        },
        exitTransition = {
            val route = initialState.destination.route
            if (route == Routes.WELCOME || route == Routes.LOGIN || route == Routes.PIN) {
                forwardExit()
            } else {
                fadeOut(tween(0))
            }
        },
        popEnterTransition = {
            val route = targetState.destination.route
            if (route == Routes.WELCOME || route == Routes.LOGIN || route == Routes.PIN) {
                backEnter()
            } else {
                fadeIn(tween(0))
            }
        },
        popExitTransition = {
            val route = initialState.destination.route
            if (route == Routes.WELCOME || route == Routes.LOGIN || route == Routes.PIN) {
                backExit()
            } else {
                fadeOut(tween(0))
            }
        }
    ) {
        composable(Routes.WELCOME) {
            WelcomeScreen(
                onEnterClick = { nav.navigate(Routes.LOGIN) },
                onSupportClick = { abrirSoporte() },
            )
        }

        composable(Routes.LOGIN) {
            LaunchedEffect(Unit) { loginVm.reset() }
            LoginScreen(
                state = loginState,
                activeDni = loginState.dni,
                onNumberClick = { loginVm.onDigit(it) },
                onDeleteClick = { loginVm.onDelete() },
                onDniChange = { loginVm.changeDni(it) },
                onRegisterClick = {
                    vm.clearAuthError()
                    nav.navigate(Routes.REGISTER)
                },
                onForgotPinClick = { nav.navigate(Routes.RECOVER_ACCESS) },
                onBackClick = { nav.popBackStack() },
                onSupportClick = { abrirSoporte() }
            )
        }

        composable(Routes.REGISTER) {
            RegisterScreen(
                isLoading = state.isLoading,
                error = state.error,
                onRegisterClick = { name, dni, phone, email, pin, subrutaId ->
                    vm.registrarSolicitud(name, dni, phone, email, pin, subrutaId)
                },
                onClearError = { vm.clearAuthError() },
                onLoginClick = { nav.popBackStack() },
                onBack = { nav.popBackStack() },
            )
            LaunchedEffect(state.mensaje) {
                state.mensaje?.let {
                    ToastManager.show(it)
                    vm.consumeMensaje()
                    nav.popBackStack()
                }
            }
            LaunchedEffect(state.user) {
                if (state.user != null) {
                    vm.consumeUser()
                    ToastManager.show("Registro exitoso. Se detectaron rutas cercanas usando la app.")
                    nav.navigate(Routes.HOME) { popUpTo(Routes.WELCOME) { inclusive = true } }
                }
            }
        }

        composable(Routes.RECOVER_ACCESS) {
            com.gowayki.nesh.app.features.sign_in.presentation.screens.RecoverAccessScreen(
                isLoading = state.isLoading,
                error = state.error,
                onSendCodeClick = { dni ->
                    vm.clearAuthError()
                    vm.sendRecoveryCode(dni)
                },
                onBack = { nav.popBackStack() },
                onSupportClick = { abrirSoporte() }
            )
            // El envío termina en el mensaje del ViewModel: ahí recién pasamos
            // a crear el nuevo PIN (paso 3 del flujo de recuperación).
            LaunchedEffect(state.mensaje) {
                state.mensaje?.let {
                    ToastManager.show(it)
                    vm.consumeMensaje()
                    nav.navigate(Routes.PIN)
                }
            }
        }

        composable(Routes.PIN) {
            PinScreen(
                isLoading = state.isLoading,
                error = state.error,
                onConfirm = { vm.recuperarPin(it) },
                onBack = { nav.popBackStack() },
            )
            LaunchedEffect(state.user) {
                if (state.user != null) {
                    vm.consumeUser()
                    nav.navigate(Routes.HOME) { popUpTo(Routes.WELCOME) { inclusive = true } }
                }
            }
        }

        composable(Routes.REPORTS) {
            ReportsScreen(
                onBack = { nav.popBackStack() },
                onNotificationsClick = { ToastManager.show("No tienes notificaciones nuevas por ahora") },
                onHomeClick = { goTab(Routes.HOME) },
                onSosClick = { nav.navigate(Routes.SOS) },
                onMapClick = { goTab(Routes.MAP) },
                onSettingsClick = { nav.navigate(Routes.SETTINGS) },
                onLogoutClick = { cerrarSesion() },
                sosVm = sosVm,
            )
        }
        composable(Routes.HOME) {
            com.gowayki.nesh.app.features.home.presentation.screens.HomeScreen(
                onNotificationsClick = { ToastManager.show("No tienes notificaciones nuevas por ahora") },
                onBack = { nav.popBackStack() },
                onSosClick = { nav.navigate(Routes.SOS) },
                onCommunicationClick = { goTab(Routes.COMMUNICATION) },
                onRecorridoClick = { goTab(Routes.ROUTE_DETAIL) },
                onMapaClick = { goTab(Routes.MAP) },
                onSettingsClick = { nav.navigate(Routes.SETTINGS) },
                onSupportClick = { abrirSoporte() },
                onLogoutClick = { cerrarSesion() },
                onSolicitarCambioSubruta = { subrutaId ->
                    scope.launch {
                        val resultado = sesionRepo.solicitarCambioSubruta(subrutaId)
                        ToastManager.show(
                            if (resultado.isSuccess) "Solicitud enviada. El jefe de la subruta debe aprobarla."
                            else resultado.exceptionOrNull()?.message ?: "No se pudo enviar la solicitud"
                        )
                    }
                }
            )
        }

        composable(Routes.COMMUNICATION) {
            val chatRepo = remember { AppDi.get<ChatRepository>() }
            val scope = rememberCoroutineScope()
            val pendingDeletions by chatRepo.eliminacionesPendientes().collectAsState(initial = emptyList())
            com.gowayki.nesh.app.features.communication.presentation.screens.CommunicationScreen(
                pendingDeletions = pendingDeletions,
                onConversationClick = { conversationId ->
                    scope.launch { chatRepo.markAsRead(conversationId) }
                    nav.navigate(Routes.chat(conversationId))
                },
                onNewGroupClick = { nav.navigate(Routes.NEW_GROUP) },
                onNotificationsClick = { ToastManager.show("No tienes notificaciones nuevas por ahora") },
                onClearChat = { id ->
                    scope.launch { chatRepo.clearMessages(id) }
                },
                onHideChat = { id ->
                    scope.launch {
                        val result = chatRepo.ocultarConversacion(id)
                        if (result.isFailure) ToastManager.show(result.exceptionOrNull()?.message ?: "No se pudo ocultar el chat")
                    }
                },
                onRestoreChat = { id ->
                    scope.launch {
                        val result = chatRepo.restaurarConversacion(id)
                        if (result.isFailure) ToastManager.show(result.exceptionOrNull()?.message ?: "No se pudo restaurar el chat")
                    }
                },
                onRequestGroupDeletion = { id ->
                    scope.launch {
                        val result = chatRepo.solicitarEliminacionGrupo(id)
                        if (result.isFailure) {
                            ToastManager.show(result.exceptionOrNull()?.message ?: "No se pudo solicitar la eliminación")
                        } else {
                            ToastManager.show("El grupo se eliminará en 72 horas")
                        }
                    }
                },
                onCancelGroupDeletion = { id ->
                    scope.launch {
                        val result = chatRepo.cancelarEliminacionGrupo(id)
                        if (result.isFailure) {
                            ToastManager.show(result.exceptionOrNull()?.message ?: "No se pudo cancelar la eliminación")
                        } else {
                            ToastManager.show("Se canceló la eliminación del grupo")
                        }
                    }
                },
                onLeaveGroup = { id ->
                    scope.launch {
                        val result = chatRepo.leaveGroup(id)
                        if (result.isFailure) {
                            ToastManager.show(result.exceptionOrNull()?.message ?: "No se pudo salir del grupo")
                        }
                    }
                },
                onTabSelected = { tab ->
                    when (tab) {
                        0 -> goTab(Routes.HOME)
                        2 -> goTab(Routes.ROUTE_DETAIL)
                        3 -> goTab(Routes.MAP)
                    }
                },
                onSosClick = { nav.navigate(Routes.SOS) },
                onInicioClick = { goTab(Routes.HOME) },
                onRecorridoClick = { goTab(Routes.ROUTE_DETAIL) },
                onMapaClick = { goTab(Routes.MAP) },
                onSettingsClick = { nav.navigate(Routes.SETTINGS) },
                onSupportClick = { abrirSoporte() },
                onLogoutClick = { cerrarSesion() }
            )
        }

        composable(Routes.ROUTE_DETAIL) {
            com.gowayki.nesh.app.features.route_detail.presentation.screens.RouteDetailScreen(
                onBack = { nav.popBackStack() },
                onNotificationsClick = { ToastManager.show("No tienes notificaciones nuevas por ahora") },
                onSosClick = { nav.navigate(Routes.SOS) },
                onInicioClick = { goTab(Routes.HOME) },
                onCommunicationClick = { goTab(Routes.COMMUNICATION) },
                // Ya estamos en Recorrido: no hace falta navegar.
                onRecorridoClick = {},
                onSettingsClick = { nav.navigate(Routes.SETTINGS) },
                onSupportClick = { abrirSoporte() },
                onMapaClick = { goTab(Routes.MAP) },
                onLogoutClick = { cerrarSesion() },
                onTabSelected = { tab ->
                    when (tab) {
                        0 -> goTab(Routes.HOME)
                        1 -> goTab(Routes.COMMUNICATION)
                        3 -> goTab(Routes.MAP)
                    }
                }
            )
        }

        composable(
            // El destino se declara con el placeholder: "chat/{conversationId}".
            // Usar Routes.CHAT ("chat") aquí revienta con IllegalArgumentException.
            Routes.CHAT_PATTERN,
            arguments = listOf(navArgument("conversationId") { type = NavType.StringType })
        ) { entry ->
            val conversationId = entry.arguments?.read { getString("conversationId") }.orEmpty()
            val chatVm = remember(conversationId) { ChatDi.chatViewModel(conversationId) }
            val chatRepo = remember { AppDi.get<ChatRepository>() }
            // Carga los conductores disponibles para el botón "Añadir miembros".
            val addMembersVm = remember { NewGroupViewModel(chatRepo) }
            val scope = rememberCoroutineScope()

            // La conversación puede ser nueva (recién creada), así que la
            // buscamos viva en el repositorio en vez de leer un argumento fijo.
            val conversations by remember { chatRepo.conversations() }
                .collectAsState(initial = emptyList())
            val archivedConversations by remember { chatRepo.archived() }
                .collectAsState(initial = emptyList())
            // Los chats abiertos desde "Ocultos" también deben conservar su
            // identidad de grupo, rol y estado de salida.
            val hiddenConversations by remember { chatRepo.hiddenConversations() }
                .collectAsState(initial = emptyList())
            val conversation = conversations.firstOrNull { it.id == conversationId }
                ?: archivedConversations.firstOrNull { it.id == conversationId }
                ?: hiddenConversations.firstOrNull { it.id == conversationId }
            val isArchived = archivedConversations.any { it.id == conversationId }

            ChatScreen(
                title = conversation?.title ?: "Conversación",
                isGroup = conversation?.isGroup ?: false,
                memberCount = if (chatVm.participants.isNotEmpty()) chatVm.participants.size else (conversation?.members?.size ?: 0),
                members = chatVm.participants,
                colleagues = addMembersVm.colleagues,
                messages = chatVm.messages,
                loading = chatVm.loading,
                draftProvider = { chatVm.draft },
                sendingProvider = { chatVm.sending },
                onDraftChange = chatVm::onDraftChange,
                onSend = chatVm::send,
                conversationId = conversationId,
                voiceVm = communicationVoiceVm,
                photoPath = conversation?.photoPath,
                onChangePhoto = { path ->
                    scope.launch { chatRepo.updateConversationPhoto(conversationId, path) }
                },
                onDeleteMessage = { messageId ->
                    scope.launch {
                        val result = chatRepo.deleteMessage(conversationId, messageId, false)
                        ToastManager.show(
                            if (result.isSuccess) "Mensaje eliminado de tu chat"
                            else "No se pudo eliminar el mensaje"
                        )
                    }
                },
                onDeleteMessageForAll = { messageId ->
                    scope.launch {
                        val result = chatRepo.deleteMessage(conversationId, messageId, true)
                        ToastManager.show(
                            if (result.isSuccess) "Mensaje eliminado de tu chat"
                            else "No se pudo eliminar el mensaje"
                        )
                    }
                },
                archived = isArchived,
                onArchive = {
                    scope.launch { chatRepo.archiveConversation(conversationId) }
                    nav.popBackStack()
                },
                onUnarchive = {
                    scope.launch { chatRepo.unarchiveConversation(conversationId) }
                },
                onClearChat = {
                    scope.launch { chatRepo.clearMessages(conversationId) }
                },
                onHideChat = {
                    scope.launch {
                        val result = chatRepo.ocultarConversacion(conversationId)
                        if (result.isSuccess) {
                            nav.popBackStack()
                        } else {
                            ToastManager.show(result.exceptionOrNull()?.message ?: "No se pudo ocultar el chat")
                        }
                    }
                },
                onLeaveGroup = {
                    scope.launch {
                        val result = chatRepo.leaveGroup(conversationId)
                        if (result.isFailure) {
                            ToastManager.show(result.exceptionOrNull()?.message ?: "No se pudo salir del grupo")
                        }
                    }
                },
                onRequestGroupDeletion = {
                    scope.launch {
                        val result = chatRepo.solicitarEliminacionGrupo(conversationId)
                        if (result.isSuccess) {
                            ToastManager.show("El grupo se eliminará en 72 horas")
                        } else {
                            ToastManager.show(result.exceptionOrNull()?.message ?: "No se pudo solicitar la eliminación")
                        }
                    }
                },
                onCancelGroupDeletion = {
                    scope.launch {
                        val result = chatRepo.cancelarEliminacionGrupo(conversationId)
                        if (result.isSuccess) {
                            ToastManager.show("Se canceló la eliminación del grupo")
                        } else {
                            ToastManager.show(result.exceptionOrNull()?.message ?: "No se pudo cancelar la eliminación")
                        }
                    }
                },
                onAddMembers = { nuevos ->
                    scope.launch {
                        val result = chatRepo.addMembers(conversationId, nuevos)
                        if (result.isSuccess) {
                            chatVm.loadParticipants()
                            ToastManager.show("Se añadieron ${nuevos.size} miembro${if (nuevos.size == 1) "" else "s"}")
                        } else {
                            ToastManager.show(result.exceptionOrNull()?.message ?: "No se pudieron añadir los miembros")
                        }
                    }
                },
                onRefreshColleagues = {
                    (chatRepo as? KtorChatRepository)?.fetchColleagues()
                },
                onAssignRole = { userId, rol ->
                    scope.launch {
                        val result = chatRepo.asignarRol(conversationId, userId, rol)
                        if (result.isSuccess) {
                            chatVm.loadParticipants()
                            (chatRepo as? KtorChatRepository)?.refreshConversations()
                            ToastManager.show(
                                if (rol == "ADMIN") "Ahora es administrador" else "Ya no es administrador"
                            )
                        } else {
                            ToastManager.show(result.exceptionOrNull()?.message ?: "No se pudo cambiar el rol")
                        }
                    }
                },
                miRol = conversation?.miRol,
                createdBy = conversation?.createdBy,
                hasLeft = conversation?.hasLeft ?: false,
                eliminacionPendiente = conversation?.eliminacionPendiente ?: false,
                esProtegido = conversation?.esProtegido ?: false,
                subrouteLabel = SubrouteLabels.nameOf(conversation?.claveRuta),
                onBack = { nav.popBackStack() }
            )
        }

        composable(
            Routes.NEW_GROUP
        ) {
            val groupVm = viewModel { NewGroupViewModel(AppDi.get<ChatRepository>()) }
            NewGroupScreen(
                name = groupVm.name,
                colleagues = groupVm.colleagues,
                selected = groupVm.selected,
                creating = groupVm.creating,
                onNameChange = groupVm::onNameChange,
                onToggle = groupVm::toggle,
                onCreate = {
                    groupVm.create { newId ->
                        // Abre el grupo recién creado y limpia el formulario.
                        nav.navigate(Routes.chat(newId)) {
                            popUpTo(Routes.NEW_GROUP) { inclusive = true }
                        }
                    }
                },
                onBack = { nav.popBackStack() },
                subrouteLabel = groupVm.subrouteLabel
            )
        }

        composable(Routes.ROUTE_PICKER) {
            com.gowayki.nesh.app.features.map.presentation.screens.RoutePickerScreen(
                onBack = { nav.popBackStack() },
                onRouteSelected = {
                    // Salta directo al mapa, descartando Settings y RoutePicker del
                    // backstack. popBackStack(MAP) era un no-op si el mapa no estaba
                    // apilado (entrada desde Home): popUpTo(RoutePicker) es siempre
                    // determinista y deja una sola copia del mapa.
                    nav.navigate(Routes.MAP) {
                        popUpTo(Routes.ROUTE_PICKER) { inclusive = true }
                        launchSingleTop = true
                    }
                }
            )
        }

        composable(Routes.MAP) {
            com.gowayki.nesh.app.features.map.presentation.screens.MapScreen(
                onBack = { nav.popBackStack() },
                onHomeClick = { goTab(Routes.HOME) },
                onCommunicationClick = { goTab(Routes.COMMUNICATION) },
                onRecorridoClick = { goTab(Routes.ROUTE_DETAIL) },
                onMapaClick = {},
                onSettingsClick = { nav.navigate(Routes.SETTINGS) },
                onLogoutClick = { cerrarSesion() }
            )
        }

        composable(Routes.SETTINGS) {
            com.gowayki.nesh.app.features.settings.presentation.screens.SettingsScreen(
                onBack = { if (!nav.popBackStack()) nav.navigate(Routes.HOME) },
                onNotificationsClick = { ToastManager.show("No tienes notificaciones nuevas por ahora") },
                onMapaClick = { nav.navigate(Routes.MAP) },
                onRoutePickerClick = { nav.navigate(Routes.ROUTE_PICKER) },
                onProfileClick = { nav.navigate(Routes.PROFILE) },
                onSupportClick = { abrirSoporte() },
                onDeleteAccount = { eliminarCuenta() },
                onChangePin = { actual, nueva -> vm.cambiarPin(actual, nueva) },
                onCambiarSubruta = { subrutaId ->
                    scope.launch {
                        val resultado = sesionRepo.solicitarCambioSubruta(subrutaId)
                        ToastManager.show(
                            if (resultado.isSuccess) "Solicitud enviada al jefe de la subruta."
                            else resultado.exceptionOrNull()?.message ?: "No se pudo enviar la solicitud"
                        )
                    }
                },
                sosVm = sosVm,
            )
            LaunchedEffect(state.mensaje) {
                state.mensaje?.let {
                    ToastManager.show(it)
                    vm.consumeMensaje()
                }
            }
            LaunchedEffect(state.error) {
                if (state.error != null && state.mensaje == null) {
                    ToastManager.show(state.error)
                    vm.clearAuthError()
                }
            }
        }

        composable(Routes.PROFILE) {
            com.gowayki.nesh.app.features.profile.presentation.screens.ProfileScreen(
                onBack = { nav.popBackStack() },
            )
        }

        composable(Routes.SOS) {
            com.gowayki.nesh.app.features.sos.presentation.screens.SosScreen(
                onBack = { nav.popBackStack() },
                onMapaClick = { nav.navigate(Routes.MAP) },
                sosVm = sosVm,
            )
        }
    }
    // Ventanas emergentes globales encima de cualquier módulo (fuera del NavHost).
    SosAudioPopup(sosVm)
    CommunicationVoicePopup(communicationVoiceVm)
    }
}

/** Lee solo el contador de SOS en su propio alcance para no recompensar la navegación. */
@Composable
private fun SosTripWatcher(vm: SosViewModel, onTrip: (Int) -> Unit) {
    val secuencia = vm.ui.sosTripRequestSeq
    LaunchedEffect(secuencia) { onTrip(secuencia) }
}