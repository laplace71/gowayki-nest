package com.gowayki.nesh.core.session

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * El backend revoca el JWT cuando otra cuenta inicia sesión. El 401 se detecta
 * en la capa de datos (chat), pero quien puede cerrar la UI es el NavHost:
 * este bus une ambas capas sin que `data` dependa de `navigation`.
 */
object SessionRevocationBus {
    private val _events = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val events: SharedFlow<Unit> = _events.asSharedFlow()

    fun notifyTokenRevoked() {
        _events.tryEmit(Unit)
    }
}
