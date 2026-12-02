package com.gowayki.nesh.core.session

/** Preferencias pequeñas y por cuenta/subruta para el flujo de audio de emergencia. */
expect object ChatPreferencesStore {
    fun defaultRouteGroupId(scope: String): String?
    fun setDefaultRouteGroupId(conversationId: String, scope: String)
}

/**
 * Un teléfono compartido no puede mezclar el grupo del chofer anterior con el
 * del nuevo: la preferencia se guarda por cuenta Y subruta.
 */
fun chatPreferencesScope(accountId: String?, subrouteId: String?): String =
    "${accountId.orEmpty()}|${subrouteId.orEmpty()}"
