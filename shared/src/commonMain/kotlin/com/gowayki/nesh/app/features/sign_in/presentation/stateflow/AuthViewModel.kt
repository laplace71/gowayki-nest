package com.gowayki.nesh.app.features.sign_in.presentation.stateflow

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gowayki.nesh.core.session.LastDniStore
import com.gowayki.nesh.core.session.UserSession
import com.gowayki.nesh.domain.model.User
import com.gowayki.nesh.domain.repository.AuthRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout

private const val AUTH_TIMEOUT_MS = 20_000L

/** Estado general de las pantallas de registro/recuperación/cambio de PIN. */
data class AuthUiState(
    val isLoading: Boolean = false,
    val error: String? = null,
    val user: User? = null,
    val mensaje: String? = null,
)

/**
 * Operaciones de registro y recuperación.
 *
 * El login (DNI + PIN) vive en [LoginViewModel], con su propia máquina de
 * estados: aquí solo quedan los flujos que no son login.
 */
class AuthViewModel(private val repo: AuthRepository) : ViewModel() {

    var state by mutableStateOf(AuthUiState())
        private set

    fun register(name: String, dni: String, phone: String, email: String, pin: String) {
        state = AuthUiState(isLoading = true)
        conTimeout("No pudimos completar la solicitud. Inténtalo otra vez.") {
            repo.register(name, dni, phone, email, pin)
                .onSuccess { registered ->
                    recordarDni(registered.dni.ifBlank { dni.trim() })
                    state = AuthUiState(user = registered)
                }
                .onFailure {
                    state = AuthUiState(error = it.message ?: "Error inesperado")
                }
        }
    }

    /**
     * Recuperación de acceso. El backend aún no expone un endpoint de SMS, así
     * que el envío se simula; el resultado es observable por la UI.
     */
    fun sendRecoveryCode(dni: String) {
        val clean = dni.trim()
        if (clean.length != 8 || !clean.all(Char::isDigit)) {
            state = AuthUiState(error = "Ingresa un DNI válido de 8 dígitos.")
            return
        }
        state = AuthUiState(isLoading = true)
        conTimeout("No pudimos enviar el código. Inténtalo otra vez.") {
            delay(1_500)
            state = AuthUiState(mensaje = "Código enviado al celular registrado.")
        }
    }

    fun savePin(phone: String, pin: String) = exec { repo.savePin(phone, pin) }

    /** Registro del chofer: queda pendiente de aprobación del jefe de ruta. */
    fun registrarSolicitud(
        name: String,
        dni: String,
        phone: String,
        email: String,
        pin: String,
        subrutaId: String,
    ) {
        state = AuthUiState(isLoading = true)
        conTimeout("No se pudo enviar la solicitud. Inténtalo otra vez.") {
            repo.registrarSolicitud(name, dni, phone, email, pin, subrutaId)
                .onSuccess {
                    state = AuthUiState(mensaje =
                        "Solicitud enviada. El jefe de ruta debe aprobar tu acceso.")
                }
                .onFailure {
                    state = AuthUiState(error = it.message ?: "No se pudo enviar la solicitud")
                }
        }
    }

    fun cambiarPin(pinActual: String, pinNuevo: String) {
        state = AuthUiState(isLoading = true)
        conTimeout("No se pudo cambiar el PIN. Inténtalo otra vez.") {
            repo.cambiarPin(pinActual, pinNuevo)
                .onSuccess { state = AuthUiState(mensaje = "PIN actualizado correctamente") }
                .onFailure { state = AuthUiState(error = it.message ?: "No se pudo cambiar el PIN") }
        }
    }

    fun google(idToken: String) = exec { repo.google(idToken) }

    fun consumeUser() {
        state = state.copy(user = null)
    }

    fun consumeMensaje() {
        state = state.copy(mensaje = null)
    }

    fun clearAuthError() {
        if (state.error != null) state = state.copy(error = null)
    }

    private fun recordarDni(dni: String) {
        UserSession.activeDni = dni
        runCatching { LastDniStore.write(dni) }
    }

    private fun exec(block: suspend () -> Result<User>) {
        state = AuthUiState(isLoading = true)
        conTimeout("No pudimos completar la solicitud. Inténtalo otra vez.") {
            block()
                .onSuccess { state = AuthUiState(user = it) }
                .onFailure { state = AuthUiState(error = it.message ?: "Error inesperado") }
        }
    }

    private fun conTimeout(mensajeError: String, block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                withTimeout(AUTH_TIMEOUT_MS) { block() }
            } catch (e: TimeoutCancellationException) {
                state = AuthUiState(error = mensajeError)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                state = AuthUiState(error = mensajeError)
            } finally {
                if (state.isLoading) state = state.copy(isLoading = false)
            }
        }
    }
}
