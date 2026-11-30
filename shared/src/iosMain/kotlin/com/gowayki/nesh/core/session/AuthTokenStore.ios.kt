package com.gowayki.nesh.core.session

import platform.Foundation.NSUserDefaults

/**
 * Persiste la sesión (token + usuario, serializados por SessionPersistence) en
 * NSUserDefaults, igual que el DNI. SessionPersistence valida el JWT antes de
 * usarlo y borra el valor si venció.
 */
actual object AuthTokenStore {
    private const val KEY = "wayki_session_snapshot"
    private const val LEGACY_KEY = "wayki_session_auth_token"

    init {
        // Instalaciones anteriores guardaban el JWT suelto en texto plano.
        NSUserDefaults.standardUserDefaults.removeObjectForKey(LEGACY_KEY)
    }

    actual fun read(): String? =
        NSUserDefaults.standardUserDefaults.stringForKey(KEY)?.takeIf { it.isNotBlank() }

    actual fun write(token: String?) {
        val valor = token?.trim()?.takeIf { it.isNotBlank() }
        if (valor == null) {
            NSUserDefaults.standardUserDefaults.removeObjectForKey(KEY)
        } else {
            NSUserDefaults.standardUserDefaults.setObject(valor, KEY)
        }
        NSUserDefaults.standardUserDefaults.removeObjectForKey(LEGACY_KEY)
    }

    actual fun initialize() {
        // En iOS no hay contexto, pero forzamos la lectura para consistencia
        read()
    }
}