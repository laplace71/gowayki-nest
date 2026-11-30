package com.gowayki.nesh.app.features.sign_in.presentation.stateflow

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gowayki.nesh.core.session.AuthTokenState
import com.gowayki.nesh.core.session.LastDniStore
import com.gowayki.nesh.core.session.UserSession
import com.gowayki.nesh.domain.model.AuthError
import com.gowayki.nesh.domain.model.AuthPolicy
import com.gowayki.nesh.domain.model.User
import com.gowayki.nesh.domain.repository.AuthRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

private const val NETWORK_TIMEOUT_MS = 12_000L
private const val HARD_DEADLINE_MS = 15_000L

/**
 * Fases del login. Una sola variable describe la pantalla: no hay un flag de
 * "cargando" separado del error, así que es imposible mostrar el spinner y el
 * mensaje a la vez (ni dejar el spinner encendido tras un fallo).
 */
enum class LoginPhase {
    READY, SUBMITTING, FAILED, BLOCKED, SUCCESS
}

data class LoginViewState(
    val dni: String = "",
    val pin: String = "",
    val phase: LoginPhase = LoginPhase.READY,
    val attemptsLeft: Int = AuthPolicy.MAX_INTENTOS,
    val blockSeconds: Int = 0,
    val message: String? = null,
    val user: User? = null,
)

/**
 * Login por DNI + PIN, reescrito desde cero para ser robusto.
 *
 * Reglas:
 *  - La petición de login usa SIEMPRE el cliente sin Authorization.
 *  - `SUBMITTING` tiene un plazo duro: si la red no responde, se apaga igual.
 *  - Cualquier fallo de AUTENTICACIÓN limpia el token; fallos de red NO.
 *  - Al volver a entrar a la pantalla se resetea todo a READY (menos DNI).
 */
class LoginViewModel(private val repo: AuthRepository) : ViewModel() {

    var state by mutableStateOf(LoginViewState(dni = leerDniInicial()))
        private set

    private var submitJob: Job? = null
    private var deadlineJob: Job? = null
    private var blockJob: Job? = null

    private fun leerDniInicial(): String {
        val guardado = runCatching { LastDniStore.read() }.getOrNull()?.trim().orEmpty()
        val dni = guardado.takeIf { it.length == 8 && it.all(Char::isDigit) }
            ?: UserSession.activeDni.takeIf { it.length == 8 && it.all(Char::isDigit) }
            ?: ""
        UserSession.activeDni = dni
        return dni
    }

    fun onDigit(digit: Int) {
        if (digit !in 0..9) return
        if (state.phase != LoginPhase.READY) return
        if (state.pin.length >= 6) return
        val nuevo = state.pin + digit.toString()
        state = state.copy(pin = nuevo, message = null)
        if (nuevo.length == 6) enviar(nuevo)
    }

    fun onDelete() {
        if (state.phase != LoginPhase.READY) return
        if (state.pin.isEmpty()) return
        state = state.copy(pin = state.pin.dropLast(1), message = null)
    }

    fun changeDni(valor: String) {
        val limpio = valor.trim()
        if (limpio.length != 8 || !limpio.all(Char::isDigit)) return
        cancelarTrabajos()
        state = LoginViewState(dni = limpio)
        UserSession.activeDni = limpio
        runCatching { LastDniStore.write(limpio) }
    }

    /** Entrar a la pantalla: estado limpio, sin cargas ni mensajes heredados. */
    fun reset() {
        cancelarTrabajos()
        state = LoginViewState(dni = state.dni)
    }

    /** La navegación ya ocurrió: limpiamos el userInfo para no repetirla. */
    fun consumeSuccess() {
        state = state.copy(phase = LoginPhase.READY, user = null, pin = "")
    }

    private fun cancelarTrabajos() {
        submitJob?.cancel()
        submitJob = null
        deadlineJob?.cancel()
        deadlineJob = null
        blockJob?.cancel()
        blockJob = null
    }

    private fun enviar(pin: String) {
        cancelarTrabajos()
        val dni = state.dni
        state = state.copy(pin = "", phase = LoginPhase.SUBMITTING, message = null)

        // Deadline independiente de la corrutina de red: aunque el cliente
        // Ktor se cuelgue, la UI deja de cargar y muestra un error.
        deadlineJob = viewModelScope.launch {
            delay(HARD_DEADLINE_MS)
            if (state.phase == LoginPhase.SUBMITTING) fallar(AuthError.SinConexion())
        }

        submitJob = viewModelScope.launch {
            val resultado = runCatching {
                withTimeoutOrNull(NETWORK_TIMEOUT_MS) { repo.loginWithDni(dni, pin) }
            }
            // Si el deadline ya disparó, no hacemos nada (fallar ya se encargó)
            if (state.phase != LoginPhase.SUBMITTING) {
                submitJob = null
                return@launch
            }
            deadlineJob?.cancel()
            deadlineJob = null

            val respuesta = resultado.getOrNull()
            when {
                respuesta == null -> fallar(AuthError.SinConexion())
                respuesta.isSuccess -> state = state.copy(
                    phase = LoginPhase.SUCCESS,
                    pin = "",
                    message = null,
                    user = respuesta.getOrThrow(),
                )
                else -> fallar(respuesta.exceptionOrNull() ?: AuthError.SinConexion())
            }
            submitJob = null
        }
    }

    private fun fallar(error: Throwable) {
        val motivo = error as? AuthError ?: AuthError.SinConexion()

        // SOLO limpiamos el token si es un fallo de AUTENTICACIÓN (PIN incorrecto, cuenta bloqueada, etc.)
        // Los fallos de RED (SinConexion) NO borran la sesión: el usuario puede tener token válido
        // y solo estar sin internet. Al recuperar conexión, el token sigue sirviendo.
        val esFalloAuth = motivo !is AuthError.SinConexion
        if (esFalloAuth) {
            AuthTokenState.clear()
        }

        when (motivo) {
            is AuthError.CuentaBloqueada -> iniciarBloqueo(
                motivo.message ?: "La cuenta está bloqueada temporalmente."
            )

            is AuthError.PinIncorrecto -> {
                val restantes = motivo.restantes
                    ?: (state.attemptsLeft - 1).coerceAtLeast(0)
                if (restantes <= 0) {
                    iniciarBloqueo("Demasiados intentos. La cuenta quedó bloqueada por seguridad.")
                } else {
                    state = state.copy(
                        phase = LoginPhase.FAILED,
                        attemptsLeft = restantes,
                        pin = "",
                        message = motivo.message,
                    )
                }
            }

            else -> state = state.copy(
                phase = LoginPhase.FAILED,
                pin = "",
                message = motivo.message ?: "No se pudo iniciar sesión. Intenta de nuevo.",
            )
        }
    }

    private fun iniciarBloqueo(mensaje: String) {
        blockJob?.cancel()
        state = state.copy(
            phase = LoginPhase.BLOCKED,
            blockSeconds = AuthPolicy.SEGUNDOS_DE_BLOQUEO,
            attemptsLeft = 0,
            pin = "",
            message = mensaje,
        )
        blockJob = viewModelScope.launch {
            while (state.blockSeconds > 0) {
                delay(1_000)
                // Verificar que no se canceló el job
                if (blockJob?.isCancelled == true) return@launch
                state = state.copy(blockSeconds = state.blockSeconds - 1)
            }
            state = state.copy(
                phase = LoginPhase.READY,
                attemptsLeft = AuthPolicy.MAX_INTENTOS,
                message = null,
            )
            blockJob = null
        }
    }
}