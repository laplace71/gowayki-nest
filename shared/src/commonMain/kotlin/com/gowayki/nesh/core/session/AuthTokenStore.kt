// Guarda la sesión (JWT + usuario). El chat manda el token en cada petición y
// en el handshake del WebSocket; sin él el backend responde 401.
package com.gowayki.nesh.core.session

import com.gowayki.nesh.domain.model.User
import kotlin.concurrent.Volatile

expect object AuthTokenStore {
    fun read(): String?
    fun write(token: String?)
}

/**
 * Token de la sesión en memoria, restaurado desde el almacenamiento persistente.
 *
 * Al matar la app desde multitarea el proceso muere, pero [SessionPersistence]
 * guarda el JWT y el usuario: el siguiente arranque restaura la sesión y entra
 * directo a Inicio, sin pedir otro login (que era lo que se quedaba colgado).
 * Solo se borra con logout explícito, con un 401 del backend o si el JWT venció.
 */
object AuthTokenState {

    private val inicial = runCatching { SessionPersistence.leerValida() }.getOrNull()

    @Volatile
    var token: String? = inicial?.token
        private set

    /** Usuario guardado con el token, listo para restaurar en el arranque. */
    val restoredUser: User? = inicial?.user

    /** Cabecera lista para usar, o null si no hay sesión. */
    val authorizationHeader: String?
        get() = token?.let { "Bearer $it" }

    /** Actualiza solo la copia en memoria (la persistencia la hace SessionPersistence). */
    internal fun setMemoria(nuevo: String?) {
        token = nuevo?.trim()?.takeIf { it.isNotBlank() }
    }

    fun save(nuevo: String?) {
        val limpio = nuevo?.trim()?.takeIf { it.isNotBlank() }
        val user = UserSession.currentUser
        if (limpio != null && user != null) {
            SessionPersistence.guardar(limpio, user)
        } else {
            setMemoria(limpio)
            SessionPersistence.limpiar()
        }
    }

    fun clear() {
        setMemoria(null)
        SessionPersistence.limpiar()
    }
}
