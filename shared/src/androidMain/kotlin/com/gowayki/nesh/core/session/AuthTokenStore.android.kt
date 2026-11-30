package com.gowayki.nesh.core.session

import android.content.Context
import com.gowayki.nesh.app.features.sos.domain.model.AndroidSosContext

/**
 * Token de sesión SOLO en memoria.
 *
 * Antes se cifraba con Android Keystore y se persistía en SharedPreferences.
 * Eso dejaba un JWT huérfano tras matar la app desde multitarea: al reabrirla
 * el socket y las peticiones REST arrancaban con ese token viejo y la app
 * quedaba colgada ("se queda cargando").
 *
 * Ahora, como en iOS, el token vive únicamente en memoria: al cerrar la app
 * desde multitarea (o al ser matada por el sistema) se pierde y el siguiente
 * arranque obliga a iniciar sesión de nuevo. Evita por completo el estado
 * huérfano.
 *
 * El DNI (LastDniStore) SÍ se persiste, para no obligar a teclearlo cada vez.
 */
actual object AuthTokenStore {
    @Volatile
    private var token: String? = null

    actual fun read(): String? = token?.takeIf { it.isNotBlank() }

    actual fun write(token: String?) {
        this.token = token?.trim()?.takeIf { it.isNotBlank() }
    }
}