package com.gowayki.nesh.core.session

/** Preferencias pequeñas y por usuario para el flujo de audio de emergencia. */
expect object ChatPreferencesStore {
    fun defaultRouteGroupId(): String?
    fun setDefaultRouteGroupId(conversationId: String)
}
