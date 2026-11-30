// Guarda la sesión (JWT + usuario). El chat manda el token en cada petición y
// en el handshake del WebSocket; sin él el backend responde 401.
package com.gowayki.nesh.core.session

import com.gowayki.nesh.domain.model.User
import kotlin.concurrent.Volatile

expect object AuthTokenStore {
    fun read(): String?
    fun write(token: String?)
    fun initialize()
}

/**
 * Token de la sesión en memoria, restaurado desde el almacenamiento persistente.
 *
 * Al matar la app desde multitarea el proceso muere, pero [SessionPersistence]
 * guarda el JWT y el usuario: el siguiente arranque restaura la sesión y entra
 * directo a Inicio, sin pedir otro login. Solo se borra con logout explícito,
 * con un 401 del backend o si el JWT venció.
 */
object AuthTokenState {

    @Volatile
    private var _initialized = false

    @Volatile
    private var _token: String? = null

    @Volatile
    private var _restoredUser: User? = null

    /** Cabecera lista para usar, o null si no hay sesión. */
    val authorizationHeader: String?
        get() = _token?.let { "Bearer $it" }

    /** Usuario restaurado en el arranque (o null si no hay sesión válida). */
    val restoredUser: User?
        get() = _restoredUser

    /** Inicializa la sesión leyendo del almacenamiento persistente.
     *  Debe llamarse UNA vez al arrancar la app (desde MainActivity / AppDelegate). */
    fun initialize() {
        if (_initialized) return
        val snap = runCatching { SessionPersistence.leerValida() }.getOrNull()
        _token = snap?.token
        _restoredUser = snap?.user
        _initialized = true
    }

    /** Actualiza solo la copia en memoria (la persistencia la hace SessionPersistence). */
    internal fun setMemoria(nuevo: String?) {
        _token = nuevo?.trim()?.takeIf { it.isNotBlank() }
    }

    /** Guarda token + usuario en memoria y persistencia. */
    fun save(token: String?, user: User?) {
        val limpio = token?.trim()?.takeIf { it.isNotBlank() }
        if (limpio != null && user != null) {
            _token = limpio
            _restoredUser = user
            SessionPersistence.guardar(limpio, user)
        } else {
            clear()
        }
    }

    /** Limpia token, usuario y persistencia (logout, token vencido, cuenta eliminada). */
    fun clear() {
        _token = null
        _restoredUser = null
        SessionPersistence.limpiar()
    }
}