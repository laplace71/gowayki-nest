package com.gowayki.nesh.data.repository

import androidx.compose.runtime.snapshotFlow
import com.gowayki.nesh.app.common.util.currentTimeMillis
import com.gowayki.nesh.app.common.util.parseIsoToMillis
import com.gowayki.nesh.domain.model.Conversation
import com.gowayki.nesh.domain.model.GroupMember
import com.gowayki.nesh.domain.model.Message
import com.gowayki.nesh.domain.model.MessageKind
import com.gowayki.nesh.domain.model.MessageStatus
import com.gowayki.nesh.domain.repository.ChatRepository
import com.gowayki.nesh.app.features.map.presentation.SelectedRouteHolder
import com.gowayki.nesh.app.features.map.presentation.SubrouteLabels
import com.gowayki.nesh.core.config.AppConfig
import com.gowayki.nesh.core.io.AudioFileUtils
import com.gowayki.nesh.core.network.HttpClientFactory
import com.gowayki.nesh.core.session.UserSession
import com.gowayki.nesh.data.entities.backend.ConversacionResponseDto
import com.gowayki.nesh.data.entities.backend.CrearConversacionRequestDto
import com.gowayki.nesh.data.entities.backend.MensajeResponseDto
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.client.request.header
import io.ktor.http.HttpHeaders
import io.ktor.websocket.CloseReason
import io.ktor.websocket.Frame
import io.ktor.websocket.WebSocketSession
import io.ktor.websocket.close
import io.ktor.websocket.readText
import kotlin.concurrent.Volatile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Limpiar un chat conserva la conversación: solo oculta su contenido. */
internal fun conversacionTrasLimpiar(
    conversacion: Conversation,
    conversationId: String,
): Conversation = if (conversacion.id == conversationId) {
    conversacion.copy(preview = "Sin mensajes", unreadCount = 0, lastMessageId = null)
} else {
    conversacion
}

class KtorChatRepository : ChatRepository {

    private val chatJson = Json { ignoreUnknownKeys = true }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val _conversations = MutableStateFlow<List<Conversation>>(emptyList())
    private val _archived = MutableStateFlow<List<Conversation>>(emptyList())
    private val _messages = MutableStateFlow<Map<String, List<Message>>>(emptyMap())

    /**
     * Conversaciones que el usuario ocultó en ESTE dispositivo.
     *
     * El backend es la fuente de verdad sobre la visibilidad (él ya no las
     * devuelve), pero no expone un listado de ocultas: para poder restaurar una
     * hay que recordar aquí su título. Ocultar no borra mensajes ni adhesivos.
     */
    private val _hidden = MutableStateFlow<List<Conversation>>(emptyList())

    /**
     * Chats ocultos guardados por cuenta. Al salir se limpia la lista viva para
     * no filtrar información entre cuentas, pero se conserva el metadata debajo
     * del userId para poder restaurar "Ocultos" al volver a entrar.
     */
    private val hiddenPorCuenta = mutableMapOf<String, List<Conversation>>()
    private var hiddenCargadoPara: String? = null

    /** Chats cuya carga inicial desde el backend ya terminó (para el loader). */
    private val _mensajesCargados = MutableStateFlow<Set<String>>(emptySet())

    /**
     * Grupos con eliminación pedida: desaparecen de las listas normales, pero
     * se conservan aquí para poder cancelar la purga antes de las 72 horas.
     */
    private val _eliminacionesPendientes = MutableStateFlow<List<Conversation>>(emptyList())
    override fun eliminacionesPendientes(): Flow<List<Conversation>> = _eliminacionesPendientes.asStateFlow()

    private val _colleagues = MutableStateFlow<List<GroupMember>>(emptyList())
    override val colleaguesFlow: Flow<List<GroupMember>> = _colleagues.asStateFlow()

    /**
     * Subruta asignada localmente a los grupos creados a mano (y a los grupos
     * "globales" heredados). El backend no siempre devuelve `claveRuta` en un
     * GRUPO normal, así que lo recordamos aquí para que dejen de aparecer en
     * todas las subrutas.
     */
    private val manualGroupSubroutes = mutableMapOf<String, String>()

    /**
     * Marca de tiempo local de los chats "limpiados" (regla 1: solo visual).
     * Los mensajes con fecha anterior a esta marca no se muestran en este
     * dispositivo; si llega uno nuevo, el chat reaparece con solo ese mensaje.
     */
    private val chatsLimpiados = mutableMapOf<String, Long>()

    /**
     * Ids de mensajes borrados en este dispositivo. El backend no tiene borrado
     * por mensaje: el texto/audio sigue en la BD hasta que se elimina el grupo
     * completo (plazo de 72 h). Guardamos esta "lápida" localmente y la aplicamos
     * en cada carga para que el polling y el WebSocket no lo traigan de vuelta.
     */
    private val mensajesBorrados = mutableSetOf<String>()

    // Conversaciones cuyas pantallas de chat están observando mensajes.
    private val watchedConversations = MutableStateFlow<Set<String>>(emptySet())
    // Subruta cuyo grupo de ruta ya se aseguró en el backend (entrar = unirse).
    @Volatile private var joinedRouteClave: String? = null
    @Volatile private var persistPending = false
    private var persistJob: Job? = null
    /** Usuario dueño del estado actual en memoria. Cambiarlo fuerza un reset. */
    private var estadoUserId: String? = null
    private val joinMutex = Mutex()
    private val fetchMutex = Mutex()
    private val fetchingMessages = mutableSetOf<String>()

    init {
        // NO restaurar aquí: el repositorio se crea antes del login. La
        // restauración se hace en refreshConversations() con el userId ya activo.
        refreshConversations(ensureRouteGroup = true, anchorManualGroups = true)
        startWebSocketListener()
        startPolling()
        observeSelectedRoute()
        fetchColleagues()
    }

    override fun availableColleagues(): List<GroupMember> = _colleagues.value

    override fun activeSubrouteLabel(): String? = getActiveConcreteSubroute()?.name?.trim()

    /**
     * Clave de subruta de una conversación del backend: la que manda el backend
     * o, si es un grupo manual creado en este dispositivo, el ancla local.
     * Nunca se inventa una clave a partir de la subruta activa: hacerlo hacía
     * que un grupo de otra subruta se "adoptara" como propio y se viera en todas.
     */
    private fun claveVisible(dto: ConversacionResponseDto): String? {
        claveRutaValida(dto.claveRuta)?.let { return it }
        if (!dto.esGrupo) return null
        return manualGroupSubroutes[dto.id]
    }

    private fun claveRutaValida(valor: String?): String? = claveSubrutaValida(valor)

    override fun fetchColleagues() {
        val myId = UserSession.currentUserId ?: return
        scope.launch {
            val route = getActiveConcreteSubroute() ?: run {
                _colleagues.value = emptyList()
                return@launch
            }
            val byId = linkedMapOf<String, GroupMember>()

            // 1) Turnos activos: fuente simétrica. Todos los choferes consultan
            //    /turnos/activos, así que quien está en mi subruta me ve y yo lo veo,
            //    aunque todavía no haya participantes en el grupo de ruta.
            com.gowayki.nesh.core.session.TurnoSession.refreshActiveTurnos()
            com.gowayki.nesh.core.session.TurnoSession.companerosEnSubruta(route)
                .forEach { t ->
                    val userId = t.choferId!!
                    val nombre = t.choferNombre?.trim()?.takeIf { it.isNotBlank() }
                        ?: t.numeroPadron?.let { "Unidad $it" }
                        ?: return@forEach
                    val initials = nombre
                        .split(" ")
                        .filter { it.isNotBlank() }
                        .take(2)
                        .joinToString("") { it.first().uppercase() }
                        .ifBlank { "C" }
                    byId[userId] = GroupMember(
                        userId = userId,
                        name = nombre,
                        initials = initials,
                        isOnline = true,
                        subruta = route.name.trim()
                    )
                }

            // 2) Participantes del grupo automático de ruta (no de un grupo
            //    manual creado dentro de ella). Sobrescribe para conservar rol
            //    y estado reales del backend.
            var convId = (_conversations.value + _archived.value)
                .firstOrNull { it.tipoConversacion == "GRUPO_RUTA" && isSameRouteGroup(it, route) }
                ?.id ?: (_conversations.value + _archived.value)
                .firstOrNull { isSameRouteGroup(it, route) }
                ?.id

            if (convId == null) {
                BackendChatApi.conversaciones().onSuccess { list ->
                    convId = list.firstOrNull { dto ->
                        dto.tipoConversacion == "GRUPO_RUTA" &&
                            isRouteGroupDto(dto) && matchesRouteGroup(claveVisible(dto), dto.titulo, route)
                    }?.id ?: list.firstOrNull { dto ->
                        isRouteGroupDto(dto) && matchesRouteGroup(claveVisible(dto), dto.titulo, route)
                    }?.id
                }
            }

            val id = convId
            if (id != null) {
                BackendChatApi.participantes(id).onSuccess { parts ->
                    parts
                        .filter { it.userId != myId }
                        .filter { !it.nombre.isNullOrBlank() }
                        .forEach { u ->
                            val nombre = u.nombre!!.trim()
                            val initials = nombre
                                .split(" ")
                                .filter { it.isNotBlank() }
                                .take(2)
                                .joinToString("") { it.first().uppercase() }
                                .ifBlank { "C" }
                            byId[u.userId] = GroupMember(
                                userId = u.userId,
                                name = nombre,
                                initials = initials,
                                isOnline = u.isOnline == true,
                                rol = u.rol,
                                subruta = route.name.trim()
                            )
                        }
                }
            }

            _colleagues.value = byId.values.toList()
        }
    }

    /**
     * Comprueba si una cadena representa un código de línea principal (ej. C2, C11, Línea C2, Canal de Línea C3).
     * En este sistema las líneas NO tienen chats: solo las subrutas concretas.
     */
    private val lineCodeRegex = Regex("""^(?:l[ií]nea\s+|canal\s+de\s+(?:l[ií]nea\s+)?)?c(?:10|11|[0-9]+)$""", RegexOption.IGNORE_CASE)

    private fun isLineCode(value: String?): Boolean {
        val clean = value?.trim().orEmpty()
        if (clean.isEmpty()) return false
        if (lineCodeRegex.matches(clean)) return true
        if (Regex("""^(?:l[ií]nea|linea)\s*\d+$""", RegexOption.IGNORE_CASE).matches(clean)) return true
        if (Regex("""^(?:l[ií]nea|linea)\s*c\d+$""", RegexOption.IGNORE_CASE).matches(clean)) return true
        if (clean.equals("general", ignoreCase = true)) return true
        return false
    }

    private fun isLineLevelChat(titulo: String?, claveRuta: String?): Boolean {
        if (isLineCode(titulo) || isLineCode(claveRuta)) return true
        val t = titulo?.trim().orEmpty()
        val c = claveRuta?.trim().orEmpty()
        if (t.startsWith("Línea C", ignoreCase = true) || t.startsWith("Linea C", ignoreCase = true)) return true
        if (t.startsWith("Canal de Línea", ignoreCase = true) || t.startsWith("Canal de Linea", ignoreCase = true)) return true
        if (c.startsWith("c", ignoreCase = true) && c.drop(1).all { it.isDigit() }) return true
        return false
    }

    /**
     * Subruta en la que el chofer se encuentra activamente.
     * C2…C11 no cuentan: dos personas solo se encuentran si entraron a la MISMA subruta.
     */
    private fun esJefeDeRuta(): Boolean =
        UserSession.currentUser?.rol?.equals("JEFE_RUTA", ignoreCase = true) == true

    private fun getActiveConcreteSubroute(): com.gowayki.nesh.app.features.map.domain.model.CombiRoute? {
        // El jefe no tiene turno de chofer: su subruta viene del panel.
        if (esJefeDeRuta()) {
            val codigo = UserSession.currentUser?.subrutaId?.trim()?.takeIf { it.isNotBlank() }
                ?: return null
            val nombre = UserSession.currentUser?.subrutaNombre?.trim()?.takeIf { it.isNotBlank() }
            val catalogo = SelectedRouteHolder.catalog.value +
                com.gowayki.nesh.app.features.map.domain.model.ArequipaRoutes.all
            val norm = { value: String? -> value?.trim()?.removePrefix("SB-")?.removePrefix("sb-")?.trim() }
            val encontrada = catalogo.firstOrNull { r ->
                r.isSub && (r.id.equals(codigo, true) || norm(r.id) == norm(codigo) ||
                    r.routeId.equals(codigo, true) || norm(r.routeId) == norm(codigo))
            }
            if (encontrada != null) return encontrada
            return com.gowayki.nesh.app.features.map.domain.model.CombiRoute(
                id = codigo,
                name = nombre ?: codigo,
                operator = "",
                color = androidx.compose.ui.graphics.Color(0xFFE53935),
                waypoints = emptyList(),
                isSub = true,
                parent = null,
            )
        }

        // La asignación oficial (Mi ruta / unidad) manda. El selector manual
        // solo se usa si aún no hay turno asignado.
        val fromTurno = exactSubrouteFromTurno()
        if (fromTurno != null) return fromTurno

        val selected = SelectedRouteHolder.selected.value
        return if (isConcreteSubroute(selected)) selected else null
    }

    private fun isConcreteSubroute(route: com.gowayki.nesh.app.features.map.domain.model.CombiRoute?): Boolean {
        if (route == null || !route.isSub) return false
        if (route.id.isBlank() || isLineCode(route.id)) return false
        if (isLineCode(route.name)) return false
        return true
    }

    /** Solo el código de subruta guardado en el turno. Nunca una línea general. */
    private fun exactSubrouteFromTurno(): com.gowayki.nesh.app.features.map.domain.model.CombiRoute? {
        val turno = com.gowayki.nesh.core.session.TurnoSession.turno ?: return null
        val code = turno.subrutaCodigo?.trim()?.takeIf { it.isNotBlank() && !isLineCode(it) }
        val name = turno.subrutaNombre?.trim()?.takeIf { it.isNotBlank() && !isLineCode(it) }

        if (code == null && name == null) return null

        val catalog = SelectedRouteHolder.catalog.value
        val allRoutes = (catalog + com.gowayki.nesh.app.features.map.domain.model.ArequipaRoutes.all)
        fun norm(value: String?) = value?.trim()
            ?.removePrefix("SB-")?.removePrefix("sb-")?.trim()
            ?.takeIf { it.isNotBlank() }
        val codeNorm = norm(code)
        val matched = allRoutes.firstOrNull { r ->
            r.isSub && code != null &&
                (r.id.equals(code, ignoreCase = true) ||
                    norm(r.id).equals(codeNorm, ignoreCase = true) ||
                    r.routeId.equals(code, ignoreCase = true) ||
                    norm(r.routeId).equals(codeNorm, ignoreCase = true))
        } ?: allRoutes.firstOrNull { it.isSub && (name != null && it.name.equals(name, ignoreCase = true)) }

        if (matched != null) return matched

        // Si no está aún en el catálogo local, sintetiza la subruta con el código/nombre oficial del turno
        val fallbackId = code ?: "SUB-$name"
        val fallbackName = name ?: code ?: "Subruta"
        return com.gowayki.nesh.app.features.map.domain.model.CombiRoute(
            id = fallbackId,
            name = fallbackName,
            operator = turno.lineaNombre ?: "",
            color = androidx.compose.ui.graphics.Color(0xFFE53935),
            waypoints = emptyList(),
            isSub = true,
            parent = null
        )
    }

    /** Clave estable del grupo: el id de la subruta (SB-…), nunca C2…C11. */
    private fun routeGroupKey(route: com.gowayki.nesh.app.features.map.domain.model.CombiRoute): String =
        route.id.trim()

    /** Título legible del grupo de esa subruta. */
    private fun routeGroupTitle(route: com.gowayki.nesh.app.features.map.domain.model.CombiRoute): String =
        "GRUPO · ${route.name.trim()}"

    /** Vista mínima de la subruta activa que consume la regla de visibilidad. */
    private fun subrutaActivaDe(
        route: com.gowayki.nesh.app.features.map.domain.model.CombiRoute
    ): SubrutaActiva = SubrutaActiva(
        clave = routeGroupKey(route),
        nombre = route.name.trim(),
        routeId = route.routeId,
    )

    private fun matchesRouteGroup(
        claveRuta: String?,
        titulo: String?,
        route: com.gowayki.nesh.app.features.map.domain.model.CombiRoute
    ): Boolean = matchesSubruta(claveRuta, titulo, subrutaActivaDe(route))

    private fun isSameRouteGroup(
        conv: Conversation,
        route: com.gowayki.nesh.app.features.map.domain.model.CombiRoute
    ): Boolean = conv.isGroup && matchesRouteGroup(conv.claveRuta, conv.title, route)

    private fun isRouteGroupDto(dto: ConversacionResponseDto): Boolean =
        isLineLevelChat(dto.titulo, dto.claveRuta) ||
        dto.tipoConversacion == "GRUPO_RUTA" ||
        (dto.esGrupo && (dto.titulo.startsWith("GRUPO · ") || dto.titulo.startsWith("GRUPO - "))) ||
        // Backend antiguo: no enviaba `tipoConversacion` y solo guardaba la
        // clave en los grupos de ruta. Un GRUPO manual ya trae su tipo, así que
        // su clave (ancla de subruta) no lo convierte en grupo de ruta.
        (dto.tipoConversacion == null && !dto.claveRuta.isNullOrBlank())

    /**
     * Regla única de visibilidad (ver [chatVisibleEnSubruta]). La lista, los
     * archivados, la restauración y el badge usan la MISMA función para que un
     * chat de otra subruta no pueda colarse por un camino distinto.
     *
     * Solo lectura: el badge la llama cada 20 s. Anclar grupos aquí (como hacía
     * `effectiveClaveRuta`) "adoptaba" un grupo ajeno a la subruta actual.
     */
    private fun visibleOnThisDevice(
        dto: ConversacionResponseDto,
        activeRoute: com.gowayki.nesh.app.features.map.domain.model.CombiRoute?,
    ): Boolean = chatVisibleEnSubruta(
        esGrupo = dto.esGrupo,
        titulo = dto.titulo,
        claveRuta = claveVisible(dto),
        tipoConversacion = dto.tipoConversacion,
        esProtegido = dto.esProtegido,
        activa = activeRoute?.let(::subrutaActivaDe),
    )

    private fun visibleOnThisDevice(
        conv: Conversation,
        activeRoute: com.gowayki.nesh.app.features.map.domain.model.CombiRoute?,
    ): Boolean = chatVisibleEnSubruta(
        esGrupo = conv.isGroup,
        titulo = conv.title,
        claveRuta = conv.claveRuta,
        tipoConversacion = conv.tipoConversacion,
        esProtegido = conv.esProtegido,
        activa = activeRoute?.let(::subrutaActivaDe),
    )

    private fun observeSelectedRoute() {
        // Escuchamos el evento explícito de confirmación, no el StateFlow:
        // si el usuario vuelve a elegir la MISMA subruta tras reactivar la
        // cuenta, el id no cambia y un collect por estado se lo saltaría.
        scope.launch {
            SelectedRouteHolder.routeConfirmed.collect {
                joinedRouteClave = null
                refreshConversations(ensureRouteGroup = true)
                fetchColleagues()
            }
        }
        // La asignación oficial ("Mi ruta / unidad") puede cambiar sin que el
        // selector manual cambie (lo impone TurnoSession). Escuchamos también
        // el turno para recalcular el grupo y los compañeros de ESA subruta.
        scope.launch {
            snapshotFlow { com.gowayki.nesh.core.session.TurnoSession.turno?.subrutaCodigo }
                .distinctUntilChanged()
                .collect { codigo ->
                    joinedRouteClave = null
                    // Si se perdió la asignación oficial NO hacemos join: la
                    // selección global todavía apunta a la ruta anterior y
                    // reeditar el grupo sería un reingreso no deseado.
                    refreshConversations(
                        ensureRouteGroup = !codigo.isNullOrBlank(),
                        anchorManualGroups = !codigo.isNullOrBlank(),
                    )
                    fetchColleagues()
                }
        }
    }

    fun refreshConversations(
        ensureRouteGroup: Boolean = false,
        anchorManualGroups: Boolean = false,
    ) {
        val myId = UserSession.currentUserId ?: return
        // Cambio de cuenta (o primer login): vaciar TODO el estado en memoria y
        // restaurar SOLO el de este usuario. Sin esto, Carlos ve los grupos de Jean.
        if (estadoUserId != myId) {
            estadoUserId = myId
            limpiarEstadoEnMemoria()
            restorePara(myId)
        }
        // El backend no lista los chats ocultos: al volver a entrar con la
        // misma cuenta recuperamos sus ids/títulos del guardado por cuenta.
        if (hiddenCargadoPara != myId) {
            hiddenCargadoPara = myId
            hiddenPorCuenta[myId]?.let { guardados ->
                if (_hidden.value.isEmpty() && guardados.isNotEmpty()) {
                    _hidden.value = guardados
                }
            }
        }
        scope.launch {
            val activeRoute = getActiveConcreteSubroute()
            val clave = activeRoute?.let { routeGroupKey(it) }
            // El jefe NO hace join aquí: el scheduler de Spring ya lo puso como
            // ADMIN del grupo de su subruta. Llamar a crearConversacion daría
            // 403 porque el endpoint valida turno de chofer.
            val debeUnirse = !esJefeDeRuta()
            // Entrar a la subruta une al grupo de esa clave. Quien ya está ahí
            // se reencuentra; el backend saca al chofer de las otras subrutas.
            if (debeUnirse && ensureRouteGroup && activeRoute != null && clave != null && joinedRouteClave != clave) {
                // Acotamos el join a 10 s: si el backend tarda, no bloqueamos
                // el refresh ni el loading de la lista indefinidamente.
                runCatching {
                    withTimeout(10_000) {
                        joinMutex.withLock {
                            if (joinedRouteClave != clave) {
                                val joined = BackendChatApi.crearConversacion(
                                    CrearConversacionRequestDto(
                                        titulo = routeGroupTitle(activeRoute),
                                        esGrupo = true,
                                        tipoConversacion = "GRUPO_RUTA",
                                        claveRuta = clave,
                                        createdBy = myId,
                                        participanteIds = listOf(myId)
                                    )
                                )
                                if (joined.isSuccess) joinedRouteClave = clave
                            }
                        }
                    }
                }
            } else if (clave == null) {
                joinedRouteClave = null
            }

            // Blindaje: si la red falla o tarda, no propagamos la excepción ni
            // dejamos el loading colgado; el polling de 45 s reintenta.
            runCatching {
                BackendChatApi.conversaciones().onSuccess { list ->
                    filterAndEmitConversations(list, anchorManualGroups)
                    if (ensureRouteGroup && clave != null) fetchColleagues()
                }
            }
        }
    }

    /**
     * Si la app estaba apagada cuando venció el plazo, pudo perderse el aviso
     * WebSocket. Anclamos la purga local a la fecha devuelta por el backend para
     * que el grupo tampoco aparezca en Archivados/Ocultos.
     */
    private fun purgeEliminacionesVencidas() {
        val ahora = currentTimeMillis()
        val vencidas = (_conversations.value + _archived.value + _hidden.value +
            _eliminacionesPendientes.value)
            .filter { it.eliminacionPendiente }
            .filter { conv ->
                val programada = conv.eliminacionProgramadaPara?.let(::parseIsoToMillis)
                programada != null && programada <= ahora
            }
            .map { it.id }
            .toSet()
        if (vencidas.isEmpty()) return
        vencidas.forEach(::quitarConversacionLocal)
        // Si perdimos el evento final, la entrada pendiente también debe irse.
        _eliminacionesPendientes.update { list -> list.filterNot { it.id in vencidas } }
        manualGroupSubroutes.keys.removeAll(vencidas)
        persist()
    }

    private fun filterAndEmitConversations(
        list: List<ConversacionResponseDto>,
        anchorManualGroups: Boolean = false,
    ) {
        purgeEliminacionesVencidas()
        // El backend ya excluye las conversaciones que el usuario ocultó.
        // Los grupos de ruta de otra subruta tampoco se muestran: cada subruta
        // es un chat aparte. C2…C11 no agrupan a nadie.
        val activeRoute = getActiveConcreteSubroute()
        // Un grupo manual sin clave (el backend ignora `claveRuta` en los GRUPO
        // normales) se ancla a la subruta activa la primera vez que el chofer
        // abre la bandeja. Así deja de verse en las demás subrutas sin
        // desaparecer de la suya. Solo en interacción explícita: el badge no
        // debe "adoptar" grupos por su cuenta.
        if (anchorManualGroups && activeRoute != null) {
            val claveActiva = routeGroupKey(activeRoute)
            list.asSequence()
                .filter { it.esGrupo }
                .filter { claveRutaValida(it.claveRuta) == null }
                // Los GRUPO · X ya se resuelven por título: anclarlos aquí
                // mostraría en esta subruta un grupo que es de otra. La clave
                // ya se descartó, así que solo el tipo y el título deciden.
                .filterNot { dto ->
                    dto.tipoConversacion.equals("GRUPO_RUTA", ignoreCase = true) ||
                        dto.titulo.startsWith("GRUPO · ") ||
                        dto.titulo.startsWith("GRUPO - ")
                }
                .forEach { dto ->
                    if (!manualGroupSubroutes.containsKey(dto.id)) {
                        manualGroupSubroutes[dto.id] = claveActiva
                    }
                }
        }
        val filtered = list.filter { visibleOnThisDevice(it, activeRoute) }
        val existingById = (_conversations.value + _archived.value).associateBy { it.id }
        val mapped = filtered.map { dto ->
            val fresh = mapDtoToConversation(dto)
            val existing = existingById[dto.id]
            // Solo un reingreso explícito a la subruta (join confirmado) debe
            // limpiar el "saliste": un refresh cualquiera no te reincorpora.
            val rejoinedAhora = joinedRouteClave != null &&
                fresh.claveRuta.equals(joinedRouteClave, ignoreCase = true)
            if (existing != null) {
                val lastLocal = _messages.value[dto.id]?.lastOrNull()?.sentAtMillis ?: 0L
                // Actividad nueva = el backend tiene otro último mensaje que el
                // que ya conocíamos. Solo entonces el chat sube en la lista.
                val hayActividadNueva = dto.ultimoMensaje?.id != null &&
                    dto.ultimoMensaje.id != existing.lastMessageId
                val marcaTiempo = when {
                    lastLocal > existing.lastMessageAtMillis -> lastLocal
                    hayActividadNueva -> currentTimeMillis()
                    else -> existing.lastMessageAtMillis
                }
                // El backend es la fuente de verdad del no leído por usuario.
                // Si es una versión antigua que no envía el campo, caemos al
                // heurístico: actividad nueva y el emisor no soy yo.
                val noLeido = when {
                    dto.id in watchedConversations.value -> 0 // chat abierto = leído
                    dto.noLeidos != null -> dto.noLeidos.coerceAtLeast(0)
                    hayActividadNueva &&
                        dto.ultimoMensaje.emisorId != com.gowayki.nesh.core.session.UserSession.currentUserId ->
                        existing.unreadCount + 1
                    else -> existing.unreadCount
                }
                fresh.copy(
                    photoPath = existing.photoPath,
                    unreadCount = noLeido,
                    lastMessageAtMillis = marcaTiempo,
                    lastMessageId = dto.ultimoMensaje?.id ?: existing.lastMessageId,
                    // Si el servidor devuelve la conversación NO significa que
                    // hayas vuelto: conservamos "saliste" salvo rejoin explícito.
                    hasLeft = if (rejoinedAhora) false else existing.hasLeft
                )
            } else fresh
        }.sortedWith(
            compareByDescending<Conversation> { it.esProtegido || it.tipoConversacion == "GRUPO_RUTA" }
                .thenByDescending { it.lastMessageAtMillis }
        )

        mapped.firstOrNull { it.esProtegido || it.tipoConversacion == "GRUPO_RUTA" }
            ?.let { conv ->
                val scope = com.gowayki.nesh.core.session.chatPreferencesScope(
                    accountId = com.gowayki.nesh.core.session.UserSession.currentUserId,
                    subrouteId = activeRoute?.id,
                )
                com.gowayki.nesh.core.session.ChatPreferencesStore
                    .setDefaultRouteGroupId(conv.id, scope)
            }

        // Los grupos de los que saliste ya no los devuelve el servidor (no eres
        // participante), pero deben seguir visibles en tu dispositivo hasta que
        // los borres tú. Se conservan tal cual estaban guardados localmente.
        val serverIds = mapped.map { it.id }.toSet()
        val keptLeft = _conversations.value.filter { conv ->
            conv.hasLeft && conv.id !in serverIds && visibleOnThisDevice(conv, activeRoute)
        }
        val merged = (mapped + keptLeft)
            .distinctBy { it.id } // ids únicos: son las keys del LazyColumn
            .sortedWith(
                compareByDescending<Conversation> { it.esProtegido || it.tipoConversacion == "GRUPO_RUTA" }
                    .thenByDescending { it.lastMessageAtMillis }
            )

        val prev = _conversations.value
        if (merged != prev) {
            _conversations.value = merged
            persist()
        }
        actualizarBadgeNoLeidos()
    }

    /** Refresca el total que muestra el puntito en la barra inferior. */
    private fun actualizarBadgeNoLeidos() {
        val abiertas = watchedConversations.value
        val activa = getActiveConcreteSubroute()
        com.gowayki.nesh.app.common.ui.shared.ChatUnreadBadge.total =
            _conversations.value
                // La lista puede traer chats de la subruta anterior hasta que
                // llegue el refresco: el badge cuenta solo los visibles.
                .filter { visibleOnThisDevice(it, activa) }
                // El chat que está abierto YA fue visto: nunca cuenta para el badge.
                .filterNot { it.id in abiertas }
                .sumOf { it.unreadCount.coerceAtLeast(0) }
    }

    override fun conversations(): Flow<List<Conversation>> {
        // Abrir la bandeja es interacción explícita: se anclan los grupos manuales.
        refreshConversations(ensureRouteGroup = false, anchorManualGroups = true)
        // Se filtra también al emitir: al cambiar de subruta la lista vieja no
        // debe seguir viéndose mientras llega la respuesta del backend.
        return _conversations
            .map { list ->
                val activa = getActiveConcreteSubroute()
                list.filter { visibleOnThisDevice(it, activa) }
            }
            .distinctUntilChanged()
    }

    override fun archived(): Flow<List<Conversation>> =
        _archived
            .map { list ->
                val activa = getActiveConcreteSubroute()
                list.filter { visibleOnThisDevice(it, activa) }
            }
            .distinctUntilChanged()

    override fun messagesLoaded(conversationId: String): Flow<Boolean> =
        _mensajesCargados.map { conversationId in it }.distinctUntilChanged()

    override fun messages(conversationId: String): Flow<List<Message>> {
        fetchMessages(conversationId)
        return _messages
            .map { all -> all[conversationId].orEmpty() }
            .distinctUntilChanged()
            .onStart {
                watchedConversations.update { it + conversationId }
                // Al abrir el chat, ese contador pasa a cero y el punto del
                // bottom nav se recalcula en el momento.
                _conversations.update { list ->
                    list.map { c ->
                        if (c.id == conversationId) c.copy(unreadCount = 0) else c
                    }
                }
                actualizarBadgeNoLeidos()
            }
            .onCompletion {
                watchedConversations.update { it - conversationId }
                // Al salir del chat, confirma al backend que viste TODOS los
                // mensajes (incluidos los que llegaron mientras estabas dentro).
                // Si no, el poll de 20 s devuelve el contador en rojo otra vez.
                scope.launch { markAsRead(conversationId) }
            }
    }

    private fun fetchMessages(conversationId: String) {
        val myId = UserSession.currentUserId ?: ""
        scope.launch {
            val start = fetchMutex.withLock { fetchingMessages.add(conversationId) }
            if (!start) return@launch
            try {
                BackendChatApi.mensajes(conversationId).onSuccess { dtos ->
                    val prev = _messages.value[conversationId].orEmpty()
                    val prevById = prev.associateBy { it.id }
                    // El backend puede repetir filas (joins/duplicados): un id
                    // repetido rompe la key del LazyColumn y cierra la app.
                    val list = dtos.distinctBy { it.id }.map { dto ->
                        val mapped = mapDtoToMessage(dto, myId)
                        val existing = prevById[mapped.id]
                        if (existing == null) mapped
                        else mapped.copy(
                            sentAtMillis = parseIsoToMillis(dto.createdAt) ?: existing.sentAtMillis,
                            // El estado LEIDO nunca debe retroceder a ENTREGADO
                            // aunque el servidor reenvíe el mensaje cacheado.
                            status = if (existing.status == MessageStatus.READ ||
                                mapped.status == MessageStatus.READ
                            ) {
                                MessageStatus.READ
                            } else {
                                mapped.status
                            }
                        )
                    }.let { todos ->
                        // Regla 1: en un chat limpiado solo se ven los mensajes
                        // posteriores al momento en que se limpió (marca local).
                        val corte = chatsLimpiados[conversationId]
                        val visibles = if (corte != null) {
                            todos.filter { it.sentAtMillis > corte }
                        } else {
                            todos
                        }
                        // Regla 2: lo borrado aquí sigue oculto aunque el backend
                        // lo siga devolviendo (no hay borrado por mensaje allí).
                        visibles.filterNot { it.id in mensajesBorrados }
                    }
                    // Si el WebSocket no entregó nada, el polling también debe
                    // contar los mensajes ajenos nuevos como no leídos. Solo se
                    // cuenta cuando ya teníamos historial (no al cargar por
                    // primera vez) y cuando el chat no está abierto.
                    val prevIds = prev.map { it.id }.toSet()
                    val nuevosAjenos = if (prev.isEmpty()) {
                        0
                    } else {
                        list.count { it.id !in prevIds && !it.isMine }
                    }
                    if (conversationId in watchedConversations.value) {
                        // El chat está abierto: aunque el mensaje viniera por
                        // polling (no WebSocket), se considera leído ya.
                        _conversations.update { convs ->
                            convs.map { c ->
                                if (c.id == conversationId) c.copy(unreadCount = 0) else c
                            }
                        }
                        actualizarBadgeNoLeidos()
                        scope.launch { markAsRead(conversationId) }
                    } else if (nuevosAjenos > 0) {
                        _conversations.update { convs ->
                            convs.map { c ->
                                if (c.id == conversationId) {
                                    c.copy(unreadCount = c.unreadCount + nuevosAjenos)
                                } else c
                            }
                        }
                        actualizarBadgeNoLeidos()
                    }

                    if (list != prev) {
                        _messages.update { it + (conversationId to list) }
                        list.lastOrNull()?.let { updateConversationPreview(conversationId, it) }
                        persist()
                    }
                }
            } finally {
                // La carga inicial terminó (con o sin datos): el loader puede
                // apagarse. Si el backend falló, se muestra la caché local.
                _mensajesCargados.update { it + conversationId }
                fetchMutex.withLock { fetchingMessages.remove(conversationId) }
            }
        }
    }

    private fun startPolling() {
        // Polling de respaldo para lista de chats: intervalo moderado para no cargar la app.
        scope.launch {
            while (true) {
                delay(45_000)
                if (UserSession.currentUserId != null) {
                    refreshConversations(ensureRouteGroup = false)
                }
            }
        }
        // Respaldo si el WebSocket no entrega el mensaje. 3,2 s es suficiente
        // para sentirlo "en vivo" sin recargar el historial tan seguido como
        // cuando se usaban 2 s (eso trababa la UI). El socket sigue siendo la
        // fuente principal en tiempo real.
        scope.launch {
            while (true) {
                delay(3_200)
                val watched = watchedConversations.value
                if (watched.isNotEmpty() && UserSession.currentUserId != null) {
                    watched.forEach { fetchMessages(it) }
                }
            }
        }
        // El badge del bottom nav se actualiza aunque no estés en Comunicación
        // y aunque el WebSocket esté caído, pero NUNCA con el total crudo del
        // backend: ese total incluye chats de línea (C2…) y grupos de otras
        // subrutas que la pantalla no muestra. Se aplica el mismo filtro.
        scope.launch {
            while (true) {
                // 20 s (3/min) en vez de 5 s (12/min): el inbox ya se refresca
                // por WebSocket y por el poll de mensajes, esto es solo respaldo.
                delay(20_000)
                if (UserSession.currentUserId != null) {
                    BackendChatApi.conversaciones().onSuccess { dtos ->
                        val activa = getActiveConcreteSubroute()
                        val abiertas = watchedConversations.value
                        com.gowayki.nesh.app.common.ui.shared.ChatUnreadBadge.total =
                            dtos.filter { visibleOnThisDevice(it, activa) }
                                .filterNot { it.id in abiertas } // el chat abierto ya está leído
                                .sumOf { dto ->
                                    val local = _conversations.value
                                        .firstOrNull { it.id == dto.id }?.unreadCount ?: 0
                                    (dto.noLeidos ?: local).coerceAtLeast(0)
                                }
                    }
                }
            }
        }
    }

    override suspend fun sendMessage(
        conversationId: String,
        text: String,
        kind: MessageKind,
        audioDurationSeconds: Int,
        audioFilePath: String?
    ): Result<Message> {
        val myId = UserSession.currentUserId
            ?: return Result.failure(IllegalStateException("Sesión sin usuario"))
        val myName = UserSession.displayName

        if (kind == MessageKind.AUDIO) {
            val bytes = audioFilePath?.let { AudioFileUtils.readBytes(it) }
            if (bytes == null || bytes.isEmpty()) {
                return Result.failure(IllegalArgumentException("No se pudo leer el archivo de audio"))
            }

            val apiResult = BackendChatApi.enviarAudio(
                conversacionId = conversationId,
                audioBytes = bytes,
                duracionSegundos = audioDurationSeconds
            )

            return apiResult.fold(
                onSuccess = { dto ->
                    val fullAudioUrl = dto.audioUrl?.let { url ->
                        if (url.startsWith("http")) url
                        else "${AppConfig.BACKEND_URL.removeSuffix("/api")}$url"
                    } ?: audioFilePath

                    val message = Message(
                        id = dto.id,
                        conversationId = conversationId,
                        senderId = myId,
                        senderName = myName,
                        text = text,
                        kind = MessageKind.AUDIO,
                        audioDurationSeconds = audioDurationSeconds,
                        audioFilePath = fullAudioUrl,
                        sentAtMillis = currentTimeMillis(),
                        status = MessageStatus.DELIVERED,
                        isMine = true
                    )
                    _messages.update { all -> all.upsert(message) }
                    updateConversationPreview(conversationId, message)
                    persist()
                    Result.success(message)
                },
                onFailure = { error ->
                    Result.failure(error)
                }
            )
        } else {
            if (text.isBlank()) {
                return Result.failure(IllegalArgumentException("El mensaje está vacío"))
            }

            val apiResult = BackendChatApi.enviarTexto(
                conversacionId = conversationId,
                contenido = text
            )

            return apiResult.fold(
                onSuccess = { dto ->
                    val message = Message(
                        id = dto.id,
                        conversationId = conversationId,
                        senderId = myId,
                        senderName = myName,
                        text = text,
                        kind = MessageKind.TEXT,
                        sentAtMillis = currentTimeMillis(),
                        status = MessageStatus.DELIVERED,
                        isMine = true
                    )
                    _messages.update { all -> all.upsert(message) }
                    updateConversationPreview(conversationId, message)
                    persist()
                    Result.success(message)
                },
                onFailure = { error ->
                    Result.failure(error)
                }
            )
        }
    }

    override suspend fun solicitarCambioSubruta(subrutaId: String): Result<Unit> =
        BackendChatApi.solicitarCambioSubruta(subrutaId)

    override suspend fun markAsRead(conversationId: String): Result<Unit> {
        // Avisamos al backend: si solo limpiáramos lo local, el próximo refresh
        // traería otra vez el noLeidos y el marcador reaparecería.
        val remoto = BackendChatApi.marcarLeido(conversationId)
        _conversations.update { list ->
            list.map { if (it.id == conversationId) it.copy(unreadCount = 0) else it }
        }
        actualizarBadgeNoLeidos()
        _messages.update { all ->
            val current = all[conversationId].orEmpty().map { m ->
                if (!m.isMine && m.status != MessageStatus.READ) {
                    m.copy(status = MessageStatus.READ)
                } else m
            }
            all + (conversationId to current)
        }
        persist()
        return remoto
    }

    override suspend fun createGroup(name: String, members: List<GroupMember>): Result<Conversation> {
        if (name.isBlank()) return Result.failure(IllegalArgumentException("El grupo necesita nombre"))
        val myId = UserSession.currentUserId
            ?: return Result.failure(IllegalStateException("Sesión sin usuario"))

        // Un grupo creado a mano queda anclado a la subruta en la que se crea.
        // Así no aparece en las demás (el backend puede ignorar este campo en un
        // GRUPO normal; por eso también lo guardamos en manualGroupSubroutes).
        val claveSubruta = getActiveConcreteSubroute()?.let(::routeGroupKey)
        val request = CrearConversacionRequestDto(
            titulo = name,
            esGrupo = true,
            createdBy = myId,
            claveRuta = claveSubruta,
            participanteIds = listOf(myId) + members.map { it.userId }
        )

        return BackendChatApi.crearConversacion(request).map { dto ->
            if (claveSubruta != null) manualGroupSubroutes[dto.id] = claveSubruta
            val group = mapDtoToConversation(dto)
            _hidden.update { list -> list.filterNot { it.id == group.id } }
            _conversations.update { listOf(group) + it.filterNot { c -> c.id == group.id } }
            _messages.update { it + (group.id to (it[group.id].orEmpty())) }
            persist()
            group
        }
    }

    override suspend fun addMembers(conversationId: String, members: List<GroupMember>): Result<Unit> {
        if (members.isEmpty()) return Result.success(Unit)
        val group = (_conversations.value + _archived.value + _hidden.value)
            .firstOrNull { it.id == conversationId }
            ?: return Result.failure(IllegalArgumentException("Grupo no encontrado"))

        // Se invita por ID de conversación: funciona igual para grupos normales
        // y de ruta, sin depender de que el backend "reutilice" un grupo por
        // título o clave (eso solo estaba garantizado para los de subruta).
        return BackendChatApi.agregarParticipantes(
            conversationId,
            members.map { it.userId },
        )
            .onSuccess {
                refreshConversations()
                getParticipants(conversationId).onSuccess { participantes ->
                    fun update(list: List<Conversation>) = list.map { c ->
                        if (c.id == conversationId) c.copy(members = participantes) else c
                    }
                    _conversations.update(::update)
                    _archived.update(::update)
                    _hidden.update(::update)
                }
                persist()
            }
    }

    override suspend fun asignarRol(conversationId: String, userId: String, rol: String): Result<Unit> =
        BackendChatApi.asignarRol(conversationId, userId, rol)
            .onSuccess { refreshConversations() }

    override suspend fun openPrivateChat(member: GroupMember): Result<Conversation> {
        _conversations.value.firstOrNull {
            !it.isGroup && it.title == member.name
        }?.let { return Result.success(it) }

        val myId = UserSession.currentUserId
            ?: return Result.failure(IllegalStateException("Sesión sin usuario"))
        val request = CrearConversacionRequestDto(
            titulo = member.name,
            esGrupo = false,
            createdBy = myId,
            participanteIds = listOf(myId, member.userId)
        )

        return BackendChatApi.crearConversacion(request).map { dto ->
            val chat = mapDtoToConversation(dto)
            _hidden.update { list -> list.filterNot { it.id == chat.id } }
            _conversations.update { listOf(chat) + it.filterNot { c -> c.id == chat.id } }
            _messages.update { it + (chat.id to (it[chat.id].orEmpty())) }
            persist()
            chat
        }
    }

    override suspend fun markMessageRead(messageId: String): Result<Unit> {
        _messages.update { all ->
            all.mapValues { (_, list) ->
                list.map { if (it.id == messageId && !it.isMine) it.copy(status = MessageStatus.READ) else it }
            }
        }
        persist()
        return Result.success(Unit)
    }

    override suspend fun clearMessages(conversationId: String): Result<Unit> {
        if (UserSession.currentUserId == null) {
            return Result.failure(IllegalStateException("Sesión sin usuario"))
        }
        // La marca se guarda en el backend (sobrevive a reinstalar); el estado
        // local es solo una caché para que el efecto sea inmediato.
        BackendChatApi.limpiarConversacion(conversationId)
            .getOrElse { return Result.failure(it) }
        aplicarLimpiezaLocal(conversationId)
        return Result.success(Unit)
    }

    /**
     * Efecto visual local de limpiar un chat. Los mensajes siguen en la BD y los
     * demás participantes no notan nada. Cuando llegue un mensaje nuevo solo se
     * mostrará lo posterior a la marca.
     */
    private fun aplicarLimpiezaLocal(conversationId: String, marcaMillis: Long = currentTimeMillis()) {
        chatsLimpiados[conversationId] = marcaMillis
        _messages.update { all -> all + (conversationId to emptyList()) }
        // La conversación permanece: solo se ocultan sus mensajes anteriores.
        fun sinMensajes(list: List<Conversation>) = list.map {
            conversacionTrasLimpiar(it, conversationId)
        }
        _conversations.update(::sinMensajes)
        _archived.update(::sinMensajes)
        persist()
    }

    override suspend fun ocultarConversacion(conversationId: String): Result<Unit> {
        if (UserSession.currentUserId == null) {
            return Result.failure(IllegalStateException("Sesión sin usuario"))
        }
        val conv = _conversations.value.firstOrNull { it.id == conversationId }
            ?: _archived.value.firstOrNull { it.id == conversationId }

        // Optimista: sacar el chat de la lista al instante para que la animación
        // de desaparición (fadeOut del animateItem) se vea sin esperar al backend.
        _conversations.update { list -> list.filterNot { it.id == conversationId } }
        _archived.update { list -> list.filterNot { it.id == conversationId } }
        if (conv != null) {
            _hidden.update { listOf(conv) + it.filterNot { c -> c.id == conversationId } }
        }
        persist()

        // Sincronizar con el backend; si falla, revertir para no perder el chat.
        val result = BackendChatApi.ocultarConversacion(conversationId)
        if (result.isFailure && conv != null) {
            _hidden.update { list -> list.filterNot { it.id == conversationId } }
            _conversations.update { list -> listOf(conv) + list.filterNot { it.id == conversationId } }
            persist()
        }
        return result
    }

    override fun hiddenConversations(): Flow<List<Conversation>> =
        _hidden
            .map { list ->
                val activa = getActiveConcreteSubroute()
                list.filter { visibleOnThisDevice(it, activa) }
            }
            .distinctUntilChanged()

    override suspend fun restaurarConversacion(conversationId: String): Result<Unit> {
        if (UserSession.currentUserId == null) {
            return Result.failure(IllegalStateException("Sesión sin usuario"))
        }
        BackendChatApi.mostrarConversacion(conversationId).getOrElse { return Result.failure(it) }

        _hidden.update { list -> list.filterNot { it.id == conversationId } }
        // El refresco trae la conversación con sus datos actualizados.
        refreshConversations()
        persist()
        return Result.success(Unit)
    }

    override suspend fun solicitarEliminacionGrupo(conversationId: String): Result<Unit> {
        if (UserSession.currentUserId == null) {
            return Result.failure(IllegalStateException("Sesión sin usuario"))
        }
        val respuesta = BackendChatApi.solicitarEliminacionGrupo(conversationId)
            .getOrElse { return Result.failure(it) }

        // El grupo desaparece AHORA de las listas normales, pero conservamos una
        // copia con rol y fecha para poder cancelar la purga antes de las 72 h.
        moverAPendientes(conversationId, respuesta.seEliminaraEn)
        persist()
        return Result.success(Unit)
    }

    override suspend fun cancelarEliminacionGrupo(conversationId: String): Result<Unit> {
        if (UserSession.currentUserId == null) {
            return Result.failure(IllegalStateException("Sesión sin usuario"))
        }
        BackendChatApi.cancelarEliminacionGrupo(conversationId).getOrElse { return Result.failure(it) }

        // La cancelación hecha por este dispositivo devuelve el grupo a la lista.
        restaurarDePendientes(conversationId)
        limpiarPendienteEliminacion(conversationId)
        persist()
        refreshConversations()
        return Result.success(Unit)
    }

    private fun marcarPendienteEliminacion(conversationId: String, cuando: String?) {
        fun marcar(list: List<Conversation>) = list.map {
            if (it.id == conversationId) it.copy(
                eliminacionPendiente = true,
                eliminacionProgramadaPara = cuando ?: it.eliminacionProgramadaPara
            ) else it
        }
        _conversations.update { marcar(it) }
        _archived.update { marcar(it) }
        _hidden.update { marcar(it) }
    }

    private fun limpiarPendienteEliminacion(conversationId: String) {
        fun limpiar(list: List<Conversation>) = list.map {
            if (it.id == conversationId) it.copy(
                eliminacionPendiente = false,
                eliminacionProgramadaPara = null
            ) else it
        }
        _conversations.update { limpiar(it) }
        _archived.update { limpiar(it) }
        _hidden.update { limpiar(it) }
    }

    /** Mueve un grupo a la lista de eliminaciones pendientes (conserva rol y fecha). */
    private fun moverAPendientes(conversationId: String, cuando: String?) {
        val actual = (_conversations.value + _archived.value + _hidden.value + _eliminacionesPendientes.value)
            .firstOrNull { it.id == conversationId } ?: return
        val conv = actual.copy(
            eliminacionPendiente = true,
            eliminacionProgramadaPara = cuando ?: actual.eliminacionProgramadaPara,
        )
        _eliminacionesPendientes.update { list ->
            list.filterNot { it.id == conversationId } + conv
        }
        quitarConversacionLocal(conversationId)
    }

    /** Devuelve un grupo cancelado desde la lista de pendientes a Archivados. */
    private fun restaurarDePendientes(conversationId: String) {
        val conv = _eliminacionesPendientes.value.firstOrNull { it.id == conversationId } ?: return
        _eliminacionesPendientes.update { list -> list.filterNot { it.id == conversationId } }
        val restaurada = conv.copy(eliminacionPendiente = false, eliminacionProgramadaPara = null)
        _archived.update { list -> listOf(restaurada) + list.filterNot { c -> c.id == conversationId } }
    }

    private fun quitarConversacionLocal(conversationId: String) {
        _conversations.update { list -> list.filterNot { it.id == conversationId } }
        _archived.update { list -> list.filterNot { it.id == conversationId } }
        _hidden.update { list -> list.filterNot { it.id == conversationId } }
        // El grupo ya se borró del todo (se cumplió el plazo de 72 h): sus
        // mensajes no volverán, así que las lápidas de esos ids ya no sirven.
        _messages.value[conversationId].orEmpty().forEach { mensajesBorrados -= it.id }
        _messages.update { all -> all - conversationId }
        manualGroupSubroutes.remove(conversationId)
        chatsLimpiados.remove(conversationId)
        watchedConversations.update { it - conversationId }
    }

    override suspend fun archiveConversation(conversationId: String): Result<Unit> {
        val idx = _conversations.value.indexOfFirst { it.id == conversationId }
        if (idx >= 0) {
            val c = _conversations.value[idx]
            _conversations.update { it.filterNot { x -> x.id == conversationId } }
            _archived.update { listOf(c) + it }
            persist()
        }
        return Result.success(Unit)
    }

    override suspend fun unarchiveConversation(conversationId: String): Result<Unit> {
        val idx = _archived.value.indexOfFirst { it.id == conversationId }
        if (idx >= 0) {
            val c = _archived.value[idx]
            // Un chat de otra subruta no se puede desarchivar aquí: seguiría
            // invisible y volvería a la lista de conversaciones.
            if (visibleOnThisDevice(c, getActiveConcreteSubroute())) {
                _archived.update { it.filterNot { x -> x.id == conversationId } }
                _conversations.update { listOf(c) + it }
                persist()
            }
        }
        return Result.success(Unit)
    }

    override suspend fun updateConversationPhoto(conversationId: String, path: String?): Result<Unit> {
        _conversations.update { list ->
            list.map { if (it.id == conversationId) it.copy(photoPath = path) else it }
        }
        _archived.update { list ->
            list.map { if (it.id == conversationId) it.copy(photoPath = path) else it }
        }
        persist()
        return Result.success(Unit)
    }

    override suspend fun deleteMessage(conversationId: String, messageId: String, deleteForEveryone: Boolean): Result<Unit> {
        // El backend es la fuente de verdad: "para mí" guarda una marca personal
        // y "para todos" oculta el mensaje a todos (solo lo permite el emisor).
        // La purga física a las 72 h la hace el servidor sin avisar al usuario.
        val respuesta = if (deleteForEveryone) {
            BackendChatApi.eliminarMensajeParaTodos(conversationId, messageId)
        } else {
            BackendChatApi.ocultarMensaje(conversationId, messageId)
        }
        return respuesta.onSuccess { aplicarBorradoLocal(conversationId, messageId) }
    }

    /** Quita el mensaje de la lista ya cargada y deja el resumen al día. */
    private fun aplicarBorradoLocal(conversationId: String, messageId: String) {
        mensajesBorrados += messageId
        _messages.update { all ->
            val current = all[conversationId].orEmpty().filterNot { it.id == messageId }
            all + (conversationId to current)
        }
        recomputePreview(conversationId)
        persist()
    }

    /** Deja el resumen del chat con el último mensaje que sigue visible. */
    private fun recomputePreview(conversationId: String) {
        val last = _messages.value[conversationId].orEmpty().lastOrNull()
        fun update(list: List<Conversation>) = list.map { c ->
            if (c.id != conversationId) {
                c
            } else if (last == null) {
                c.copy(preview = "", lastMessageAtMillis = 0L, lastMessageId = null)
            } else {
                c.copy(
                    preview = if (last.kind == MessageKind.AUDIO) "Audio" else last.text,
                    lastMessageAtMillis = last.sentAtMillis,
                    lastMessageId = last.id,
                )
            }
        }
        _conversations.update(::update)
        _archived.update(::update)
    }

    override suspend fun leaveGroup(conversationId: String): Result<Unit> {
        // El backend solo quita mi fila de participante: el grupo sigue existiendo
        // para los demás. Si falla, no se toca la lista.
        if (UserSession.currentUserId == null) {
            return Result.failure(IllegalStateException("Sesión sin usuario"))
        }
        BackendChatApi.salirConversacion(conversationId).getOrElse { return Result.failure(it) }

        // Salir del grupo de la ruta activa invalida el "ya unido": solo un
        // reingreso explícito podrá volver a limpiar hasLeft.
        val abandonada = (_conversations.value + _archived.value)
            .firstOrNull { it.id == conversationId }
        if (abandonada?.claveRuta != null &&
            abandonada.claveRuta.equals(joinedRouteClave, ignoreCase = true)
        ) {
            joinedRouteClave = null
        }

        // Como en WhatsApp: al salir sigues viendo el chat (solo lectura) hasta
        // que lo borres tú. Los demás conservan todo porque siguen en el grupo.
        _conversations.update { list ->
            list.map { if (it.id == conversationId) it.copy(hasLeft = true, unreadCount = 0, miRol = null) else it }
        }
        _archived.update { list ->
            list.map { if (it.id == conversationId) it.copy(hasLeft = true, unreadCount = 0, miRol = null) else it }
        }
        persist()
        return Result.success(Unit)
    }

    override suspend fun getParticipants(conversationId: String): Result<List<GroupMember>> {
        if (UserSession.currentUserId == null) {
            return Result.failure(IllegalStateException("Sesión sin usuario"))
        }
        val subruta = SubrouteLabels.nameOf(
            (_conversations.value + _archived.value)
                .firstOrNull { it.id == conversationId }?.claveRuta
        )
        return BackendChatApi.participantes(conversationId).map { list ->
            list.mapNotNull { p ->
                // Si el backend no trae nombre, NO fabricamos un "Conductor":
                // eso es lo que hacía parecer que había usuarios nuevos.
                val nombre = p.nombre?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val initials = nombre
                    .split(" ")
                    .filter { it.isNotBlank() }
                    .take(2)
                    .joinToString("") { it.first().uppercase() }
                    .ifBlank { "C" }
                GroupMember(
                    userId = p.userId,
                    name = nombre,
                    initials = initials,
                    isOnline = p.isOnline == true,
                    rol = p.rol,
                    subruta = subruta
                )
            }
        }
    }

    /**
     * Inserta o reemplaza un mensaje por id.
     *
     * El WebSocket y la respuesta REST entregan el MISMO mensaje (eco del
     * servidor) sin orden garantizado: si el eco llega primero y luego se
     * añade la respuesta de `enviarTexto`, el id queda repetido y el
     * LazyColumn del chat lanza "Key ... was already used" y cierra la app.
     */
    private fun Map<String, List<Message>>.upsert(message: Message): Map<String, List<Message>> {
        if (message.id in mensajesBorrados) return this
        val current = this[message.conversationId].orEmpty()
        val index = current.indexOfFirst { it.id == message.id }
        val updated = if (index >= 0) {
            current.toMutableList().also { it[index] = message }
        } else {
            current + message
        }
        return this + (message.conversationId to updated)
    }

    private fun mapDtoToMessage(dto: MensajeResponseDto, myId: String): Message {
        val isMine = dto.emisorId == myId
        val fullUrl = dto.audioUrl?.let { url ->
            if (url.startsWith("http")) url
            else "${AppConfig.BACKEND_URL.removeSuffix("/api")}$url"
        }
        return Message(
            id = dto.id,
            conversationId = dto.conversacionId,
            senderId = dto.emisorId,
            senderName = dto.emisorNombre ?: if (isMine) UserSession.displayName else "Conductor",
            text = if (dto.tipo == "SISTEMA") {
                textoPreview(dto)
            } else {
                dto.contenidoTexto ?: if (dto.tipo == "AUDIO") "Nota de voz" else ""
            },
            kind = when (dto.tipo) {
                "AUDIO" -> MessageKind.AUDIO
                "SISTEMA" -> MessageKind.SYSTEM
                else -> MessageKind.TEXT
            },
            audioDurationSeconds = dto.audioDuracionSegundos ?: 0,
            audioFilePath = fullUrl,
            sentAtMillis = parseIsoToMillis(dto.createdAt) ?: currentTimeMillis(),
            status = when (dto.estado) {
                "LEIDO" -> MessageStatus.READ
                "ENTREGADO" -> MessageStatus.DELIVERED
                else -> MessageStatus.DELIVERED
            },
            isMine = isMine
        )
    }

    private fun textoPreview(dto: MensajeResponseDto?): String {
        if (dto == null) return "Sin mensajes"
        if (dto.tipo == "AUDIO") return "Audio · ${dto.audioDuracionSegundos ?: 0}s"
        return dto.contenidoTexto?.takeIf { it.isNotBlank() } ?: dto.emisorNombre ?: "Sin mensajes"
    }

    private fun mapDtoToConversation(dto: ConversacionResponseDto): Conversation {
        val previewText = textoPreview(dto.ultimoMensaje)
        // No inventar participantes: "Conductor 1", "Conductor 2"… no son
        // usuarios reales y hacen que el grupo parezca lleno de cuentas nuevas.
        // La pantalla de info carga los miembros reales con getParticipants().
        return Conversation(
            id = dto.id,
            title = dto.titulo,
            isGroup = dto.esGrupo,
            preview = previewText,
            lastMessageAtMillis = parseIsoToMillis(dto.ultimoMensaje?.createdAt) ?: currentTimeMillis(),
            unreadCount = dto.noLeidos?.coerceAtLeast(0) ?: 0,
            avatarText = dto.titulo.take(2).uppercase(),
            avatarDark = dto.esGrupo,
            lastMessageId = dto.ultimoMensaje?.id,
            members = emptyList(),
            tipoConversacion = dto.tipoConversacion,
            claveRuta = claveVisible(dto),
            createdBy = dto.createdBy,
            miRol = dto.miRol,
            eliminacionPendiente = dto.eliminacionPendiente,
            eliminacionProgramadaPara = dto.eliminacionProgramadaPara,
            esProtegido = dto.esProtegido
        )
    }

    private fun updateConversationPreview(conversationId: String, message: Message) {
        _conversations.update { list ->
            list.map { c ->
                if (c.id != conversationId) c
                else c.copy(
                    preview = if (message.kind == MessageKind.AUDIO) "Audio"
                    else message.text.ifBlank { message.senderName },
                    lastMessageAtMillis = message.sentAtMillis,
                    lastMessageId = message.id
                )
            }
        }
    }

    @Volatile
    private var activeSocket: WebSocketSession? = null

    /**
     * Cierra el socket y vacía la caché al cerrar sesión o cambiar de cuenta.
     * Sin esto, el socket del usuario anterior seguía metiendo mensajes en el
     * repositorio compartido bajo la sesión nueva.
     */
    fun cerrarSesion() {
        // Cancelar el debounce ANTES de tocar el estado: si quedara un persist
        // pendiente, al dispararse con el userId del re-login sobrescribiría el
        // estado de la cuenta nueva con el de la anterior.
        persistJob?.cancel()
        persistJob = null
        persistPending = false
        // La memoria de "ya unido a esta ruta" es de sesión: al salir se limpia
        // para que un re-registro pueda volver a unirse al grupo de ruta.
        joinedRouteClave = null
        val usuario = estadoUserId ?: com.gowayki.nesh.core.session.UserSession.currentUserId
        // Guardar el estado de ESTA cuenta antes de vaciar la memoria, para que
        // otra cuenta no lo herede al iniciar sesión en el mismo dispositivo.
        guardarEstado(usuario)
        estadoUserId = null
        hiddenCargadoPara = null
        // Limpieza síncrona (no dentro de launch): un re-login rápido no debe
        // encontrar todavía mensajes/grupos de la cuenta anterior.
        val socket = activeSocket
        activeSocket = null
        scope.launch { runCatching { socket?.close(CloseReason(CloseReason.Codes.NORMAL, "logout")) } }
        _messages.value = emptyMap()
        _conversations.value = emptyList()
        _archived.value = emptyList()
        _hidden.value = emptyList()
        _eliminacionesPendientes.value = emptyList()
        mensajesBorrados.clear()
        chatsLimpiados.clear()
        _mensajesCargados.value = emptySet()
        manualGroupSubroutes.clear()
        watchedConversations.value = emptySet()
        com.gowayki.nesh.app.common.ui.shared.ChatUnreadBadge.total = 0
    }

    private fun startWebSocketListener() {
        scope.launch {
            bucleSocket@ while (true) {
                try {
                    val client = HttpClientFactory.wsClient
                    val wsUrl = HttpClientFactory.wsChatUrl
                    val token = com.gowayki.nesh.core.session.AuthTokenState.authorizationHeader
                    if (token == null) {
                        delay(5000)
                        continue
                    }
                    val tokenConexion = token
                    client.webSocket(
                        urlString = wsUrl,
                        request = { header(HttpHeaders.Authorization, tokenConexion) }
                    ) {
                        activeSocket = this
                        try {
                            for (frame in incoming) {
                                // Si el token cambió (logout o cambio de cuenta),
                                // cortamos esta conexión antes de seguir leyendo.
                                if (com.gowayki.nesh.core.session.AuthTokenState.authorizationHeader != tokenConexion) {
                                    break
                                }
                                if (frame is Frame.Text) {
                                    handleIncomingWebSocketMessage(frame.readText())
                                }
                            }
                        } finally {
                            if (activeSocket === this) activeSocket = null
                        }
                    }
                } catch (_: Throwable) {
                    // Si otra cuenta tomó la sesión, el handshake siempre falla:
                    // dejar de reconectar evita un bucle infinito de 401.

                }
                delay(5000)
            }
        }
    }

    private fun handleIncomingWebSocketMessage(text: String) {
        val evento = runCatching { chatJson.parseToJsonElement(text).jsonObject }.getOrNull()
        val tipo = evento?.get("tipo")?.jsonPrimitive?.content
        when (tipo) {
            // Ocultar/mostrar son personales: solo afectan a este usuario.
            "CONVERSACION_OCULTA" -> {
                val id = evento["conversacionId"]?.jsonPrimitive?.content ?: return
                val conv = _conversations.value.firstOrNull { it.id == id }
                    ?: _archived.value.firstOrNull { it.id == id }
                _conversations.update { list -> list.filterNot { it.id == id } }
                _archived.update { list -> list.filterNot { it.id == id } }
                if (conv != null) {
                    _hidden.update { listOf(conv) + it.filterNot { c -> c.id == id } }
                }
                persist()
                return
            }
            "ROLES_ACTUALIZADOS" -> {
                // Otro admin cambió roles: recalcular miRol y permisos en todas
                // las pantallas abiertas sin esperar al polling.
                refreshConversations()
                return
            }
            "CONVERSACION_MOSTRADA" -> {
                val id = evento["conversacionId"]?.jsonPrimitive?.content ?: return
                _hidden.update { list -> list.filterNot { it.id == id } }
                refreshConversations()
                persist()
                return
            }
            // Otro dispositivo del mismo usuario limpió el chat: sync de la marca.
            "CONVERSACION_LIMPIADA" -> {
                val id = evento["conversacionId"]?.jsonPrimitive?.content ?: return
                val marca = evento["limpiadoEn"]?.jsonPrimitive?.content?.let(::parseIsoToMillis)
                    ?: currentTimeMillis()
                aplicarLimpiezaLocal(id, marca)
                return
            }
            "GRUPO_ELIMINACION_PENDIENTE" -> {
                val id = evento["conversacionId"]?.jsonPrimitive?.content ?: return
                val cuando = evento["ejecutarDespues"]?.jsonPrimitive?.content
                moverAPendientes(id, cuando)
                persist()
                return
            }
            "GRUPO_ELIMINACION_CANCELADA" -> {
                val id = evento["conversacionId"]?.jsonPrimitive?.content ?: return
                restaurarDePendientes(id)
                limpiarPendienteEliminacion(id)
                // Se deshizo el soft delete en BD: traer el grupo de vuelta.
                refreshConversations()
                persist()
                return
            }
            // Purga definitiva cumplidas las 72 horas (aviso a los participantes).
            "CONVERSACION_ELIMINADA" -> {
                val id = evento["conversacionId"]?.jsonPrimitive?.content ?: return
                _eliminacionesPendientes.update { list -> list.filterNot { it.id == id } }
                quitarConversacionLocal(id)
                persist()
                return
            }
            // Otro dispositivo del mismo usuario ocultó este mensaje para sí.
            "MENSAJE_OCULTO" -> {
                val id = evento["conversacionId"]?.jsonPrimitive?.content ?: return
                val mensajeId = evento["mensajeId"]?.jsonPrimitive?.content ?: return
                aplicarBorradoLocal(id, mensajeId)
                return
            }
            // El emisor lo borró para todos: desaparece en todas las apps.
            "MENSAJE_ELIMINADO" -> {
                val id = evento["conversacionId"]?.jsonPrimitive?.content ?: return
                val mensajeId = evento["mensajeId"]?.jsonPrimitive?.content ?: return
                aplicarBorradoLocal(id, mensajeId)
                return
            }
        }

        val dto = runCatching { chatJson.decodeFromString<MensajeResponseDto>(text) }.getOrNull()
        if (dto != null) {
            val myId = UserSession.currentUserId ?: ""
            val message = mapDtoToMessage(dto, myId)

            // Borrado en este dispositivo: ni el WebSocket lo devuelve a la lista.
            if (message.id in mensajesBorrados) return

            // La conversación está oculta: el mensaje no debe hacerla reaparecer.
            if (_hidden.value.any { it.id == message.conversationId }) return

            var appended = false
            _messages.update { all ->
                val existing = all[message.conversationId].orEmpty()
                if (existing.any { it.id == message.id }) {
                    // Un ack de lectura puede llegar por WebSocket después del
                    // eco del envío: nunca lo dejamos volver a ENTREGADO.
                    val actual = existing.first { it.id == message.id }
                    if (actual.status != MessageStatus.READ && message.status == MessageStatus.READ) {
                        all + (message.conversationId to existing.map { m ->
                            if (m.id == message.id) m.copy(status = MessageStatus.READ) else m
                        })
                    } else {
                        all
                    }
                } else {
                    appended = true
                    all + (message.conversationId to (existing + message))
                }
            }
            if (appended && watchedConversations.value.contains(message.conversationId)) {
                // El chat está abierto: se considera leído al instante para que
                // el badge no vuelva a encenderse al salir.
                scope.launch { markAsRead(message.conversationId) }
            }
            if (appended) {
                updateConversationPreview(message.conversationId, message)
                // Si no es mi mensaje y nadie está viendo ese chat, marcar como no leído.
                if (!message.isMine && !watchedConversations.value.contains(message.conversationId)) {
                    _conversations.update { list ->
                        list.map { c ->
                            if (c.id == message.conversationId) c.copy(unreadCount = c.unreadCount + 1) else c
                        }
                    }
                    actualizarBadgeNoLeidos()
                }
                if (_conversations.value.none { it.id == message.conversationId } &&
                    _archived.value.none { it.id == message.conversationId }
                ) {
                    refreshConversations()
                }
                persist()
                if (!message.isMine && message.kind == MessageKind.AUDIO &&
                    com.gowayki.nesh.core.AppSettings.autoPlayAudio.value
                ) {
                    message.audioFilePath?.let { com.gowayki.nesh.core.audio.AutoPlayBridge.playRemoteAudio(it) }
                }
            }
            return
        }

        val convDto = runCatching { chatJson.decodeFromString<ConversacionResponseDto>(text) }.getOrNull()
        if (convDto != null) {
            refreshConversations()
            return
        }

        val posDto = runCatching { chatJson.decodeFromString<com.gowayki.nesh.data.entities.backend.PosicionGpsDto>(text) }.getOrNull()
        if (posDto != null && posDto.unidadId != null) {
            com.gowayki.nesh.app.features.map.data.ActiveDriversStore.updateRemoteDriver(
                posDto,
                com.gowayki.nesh.core.session.TurnoSession.turno?.unidadId
            )
            return
        }
    }

    /** Vacia caché y mapas al cambiar de usuario. No toca el almacenamiento. */
    private fun limpiarEstadoEnMemoria() {
        _conversations.value = emptyList()
        _archived.value = emptyList()
        _hidden.value = emptyList()
        _eliminacionesPendientes.value = emptyList()
        _messages.value = emptyMap()
        mensajesBorrados.clear()
        chatsLimpiados.clear()
        _mensajesCargados.value = emptySet()
        manualGroupSubroutes.clear()
        watchedConversations.value = emptySet()
        hiddenPorCuenta.clear()
        hiddenCargadoPara = null
        joinedRouteClave = null
        com.gowayki.nesh.app.common.ui.shared.ChatUnreadBadge.total = 0
    }

    private fun restorePara(userId: String): Boolean = runCatching {
        val raw = ChatStore.read(userId) ?: return false
        val saved = chatJson.decodeFromString<PersistedChatState>(raw)
        // Estados guardados por versiones anteriores pueden traer ids repetidos
        // (WS + REST). Se limpian al cargar para no reventar las keys de Compose.
        _conversations.value = saved.conversations.distinctBy { it.id }
        _archived.value = saved.archived.distinctBy { it.id }
        _hidden.value = saved.hidden.distinctBy { it.id }
        hiddenPorCuenta.clear()
        hiddenPorCuenta.putAll(saved.hiddenPorCuenta)
        _eliminacionesPendientes.value = saved.eliminacionesPendientes.distinctBy { it.id }
        _messages.value = saved.messages.mapValues { (_, list) -> list.distinctBy { it.id } }
        manualGroupSubroutes.clear()
        manualGroupSubroutes.putAll(saved.manualGroupSubroutes)
        chatsLimpiados.clear()
        chatsLimpiados.putAll(saved.chatsLimpiados)
        mensajesBorrados.clear()
        mensajesBorrados.addAll(saved.mensajesBorrados)
        // Por si una versión anterior guardó el mensaje antes de borrarlo.
        _messages.value = _messages.value.mapValues { (_, list) ->
            list.filterNot { it.id in mensajesBorrados }.distinctBy { it.id }
        }
        true
    }.getOrDefault(false)

    private fun persist() {
        // Debounce: coalesces rapid updates (p. ej. ráfaga de mensajes WS) en
        // una sola serialización/escritura para no bloquear con JSON grande.
        // Debounce real: una sola escritura pendiente, cancelable en logout.
        persistJob?.cancel()
        persistPending = true
        persistJob = scope.launch {
            delay(600)
            persistPending = false
            guardarEstado(estadoUserId ?: com.gowayki.nesh.core.session.UserSession.currentUserId)
        }
    }

    /** Escribe el snapshot actual bajo la clave del usuario indicado. */
    private fun guardarEstado(uid: String?) {
        runCatching {
            if (uid.isNullOrBlank()) return@runCatching
            hiddenPorCuenta[uid] = _hidden.value
            val historialCompleto = (_conversations.value + _archived.value + _hidden.value +
                _eliminacionesPendientes.value)
                .filter { it.hasLeft }
                .map { it.id }
                .toSet()
            val cappedMessages = _messages.value.mapValues { (id, list) ->
                if (id in historialCompleto) list else list.takeLast(30)
            }
            ChatStore.write(
                uid,
                chatJson.encodeToString(
                    PersistedChatState(
                        conversations = _conversations.value,
                        archived = _archived.value,
                        hidden = _hidden.value,
                        hiddenPorCuenta = hiddenPorCuenta.toMap(),
                        eliminacionesPendientes = _eliminacionesPendientes.value,
                        messages = cappedMessages,
                        manualGroupSubroutes = manualGroupSubroutes.toMap(),
                        chatsLimpiados = chatsLimpiados.toMap(),
                        mensajesBorrados = mensajesBorrados.toSet()
                    )
                )
            )
        }
    }

    @Serializable
    private data class PersistedChatState(
        val conversations: List<Conversation>,
        val archived: List<Conversation> = emptyList(),
        /** Conversaciones que el usuario ocultó: se guardan para poder restaurarlas. */
        val hidden: List<Conversation> = emptyList(),
        /** Chats ocultos por cuenta, para recuperar "Ocultos" tras un logout. */
        val hiddenPorCuenta: Map<String, List<Conversation>> = emptyMap(),
        /** Grupos con purga pendiente: se conservan para poder cancelarla. */
        val eliminacionesPendientes: List<Conversation> = emptyList(),
        val messages: Map<String, List<Message>> = emptyMap(),
        /** Subruta anclada a cada grupo manual, para no mostrarlo en todas partes. */
        val manualGroupSubroutes: Map<String, String> = emptyMap(),
        /** Marca local de los chats limpiados (solo visual, nunca se envía al backend). */
        val chatsLimpiados: Map<String, Long> = emptyMap(),
        /** Textos y audios borrados en este dispositivo; la BD los conserva hasta borrar el grupo. */
        val mensajesBorrados: Set<String> = emptySet()
    )
}

