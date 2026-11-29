package com.gowayki.nesh.core.session

import com.gowayki.nesh.domain.model.User
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlin.time.Clock

/**
 * Sesión que sobrevive a que la app sea matada desde multitarea: guarda el JWT
 * y el usuario junto con él, en un solo valor que la plataforma persiste.
 *
 * Antes el token vivía solo en RAM, así que al reabrir la app se pedía otro
 * login; eso era justamente lo que se quedaba colgado. Ahora se restaura la
 * sesión y se entra directo a Inicio. Si el JWT venció, se borra y la pantalla
 * de PIN aparece limpia, lista para reintentar.
 */
@Serializable
internal data class SessionSnapshot(val token: String, val user: User)

object SessionPersistence {

    private val json = Json { ignoreUnknownKeys = true }

    /** Guarda token + usuario. Se llama al hacer login/registro. */
    fun guardar(token: String, user: User) {
        val limpio = token.trim()
        AuthTokenState.setMemoria(limpio)
        runCatching { AuthTokenStore.write(json.encodeToString(SessionSnapshot(limpio, user))) }
    }

    /**
     * Lee la sesión guardada. Devuelve null y limpia el almacenamiento si no
     * hay datos, están corruptos o el JWT ya venció.
     */
    internal fun leerValida(): SessionSnapshot? {
        val raw = AuthTokenStore.read()?.takeIf { it.isNotBlank() } ?: return null
        val snap = runCatching { json.decodeFromString<SessionSnapshot>(raw) }.getOrNull()
        if (snap == null || !tokenVigente(snap.token)) {
            limpiar()
            return null
        }
        return snap
    }

    /** Borra la sesión persistida (logout, token vencido o cuenta eliminada). */
    fun limpiar() {
        runCatching { AuthTokenStore.write(null) }
    }

    /** Revisa el claim `exp` del JWT sin llamar al backend. */
    @OptIn(ExperimentalEncodingApi::class)
    private fun tokenVigente(token: String): Boolean {
        val partes = token.split('.')
        if (partes.size != 3) return false
        val normalizado = partes[1].replace('-', '+').replace('_', '/')
        val relleno = (4 - normalizado.length % 4) % 4
        val payload = runCatching {
            Base64.Default.decode(normalizado + "=".repeat(relleno))
        }.getOrNull() ?: return false
        val elemento = runCatching { json.parseToJsonElement(payload.decodeToString()) }.getOrNull()
        val exp = (elemento as? JsonObject)?.get("exp") as? JsonPrimitive
        val expiraEn = exp?.content?.toLongOrNull() ?: return false
        // Margen de 30 s para no restaurar un token que vence al instante.
        return expiraEn > Clock.System.now().epochSeconds + 30
    }
}
