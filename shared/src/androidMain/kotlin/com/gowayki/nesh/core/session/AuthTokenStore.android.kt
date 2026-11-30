package com.gowayki.nesh.core.session

import android.content.Context
import com.gowayki.nesh.app.features.sos.domain.model.AndroidSosContext

/**
 * Persiste la sesión (token + usuario, serializados por SessionPersistence) en
 * SharedPreferences. Así sobrevive a que maten la app desde multitarea.
 *
 * El valor puede contener un JWT vencido: SessionPersistence.validarlo() lo
 * comprueba antes de usarlo y lo borra si ya no sirve.
 */
actual object AuthTokenStore {
    private const val FILE = "wayki_session"
    private const val KEY = "session_snapshot"

    @Volatile
    private var cache: String? = null

    actual fun read(): String? {
        cache?.let { return it }
        val guardado = runCatching {
            AndroidSosContext.appContext
                ?.getSharedPreferences(FILE, Context.MODE_PRIVATE)
                ?.getString(KEY, null)
                ?.takeIf { it.isNotBlank() }
        }.getOrNull()
        cache = guardado
        return guardado
    }

    actual fun write(token: String?) {
        val valor = token?.trim()?.takeIf { it.isNotBlank() }
        cache = valor
        runCatching {
            val prefs = AndroidSosContext.appContext
                ?.getSharedPreferences(FILE, Context.MODE_PRIVATE)
                ?: return
            prefs.edit().apply {
                if (valor == null) remove(KEY) else putString(KEY, valor)
            }.apply()
        }
    }

    actual fun initialize() {
        // Forza la lectura temprano para poblar el cache si el contexto ya existe
        read()
    }
}