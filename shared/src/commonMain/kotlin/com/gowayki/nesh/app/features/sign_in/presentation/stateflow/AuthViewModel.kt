package com.gowayki.nesh.app.features.sign_in.presentation.stateflow

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gowayki.nesh.app.features.sign_in.presentation.screens.LoginStatus
import com.gowayki.nesh.app.features.sign_in.presentation.screens.LoginUiState
import com.gowayki.nesh.core.session.LastDniStore
import com.gowayki.nesh.core.session.UserSession
import com.gowayki.nesh.domain.model.AuthError
import com.gowayki.nesh.domain.model.AuthPolicy
import com.gowayki.nesh.domain.model.User
import com.gowayki.nesh.domain.repository.AuthRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout

private const val AUTH_TIMEOUT_MS = 20_000L

// Estado nico general (Mantenido por compatibilidad si otras pantallas lo usan)
data class AuthUiState(
    val isLoading: Boolean = false,
    val error: String? = null,
    val user: User? = null,
    val mensaje: String? = null,
    val recoveryDni: String? = null,
)

class AuthViewModel(private val repo: AuthRepository) : ViewModel() {

    // Estado general (para Welcome / Register)
    var state by mutableStateOf(AuthUiState())
        private set

    // Estado especifico para el Numpad (Login PIN)
    var loginState by mutableStateOf(LoginUiState())
        private set

    // Persona activa: el login se hace contra este DNI. Se recuerda el último
    // usado para no volver siempre al DNI de prueba.
    var activeDni by mutableStateOf(
        LastDniStore.read()?.takeIf { it.length == 8 } ?: UserSession.activeDni
    )
        private set

    init {
        UserSession.activeDni = activeDni
    }

    /** Cambia de persona y limpia cualquier intento de PIN en curso. */
    fun updateDni(dni: String) {
        val clean = dni.trim()
        if (clean.isBlank()) return
        activeDni = clean
        UserSession.activeDni = clean
        runCatching { LastDniStore.write(clean) }
        loginState = LoginUiState()
        state = AuthUiState()
    }

    /** Deja el teclado de login limpio (al volver a la pantalla). */
    fun resetLogin() {
        loginState = LoginUiState()
    }

    private var blockTimerJob: Job? = null

    // Funciones del Numpad
    fun onNumberClick(number: Int) {
        if (loginState.status == LoginStatus.BLOCKED || state.isLoading) return
        
        val currentPin = loginState.pin
        if (currentPin.length < 6) {
            val newPin = currentPin + number
            loginState = loginState.copy(pin = newPin, status = LoginStatus.NORMAL, errorMessage = null)
            
            if (newPin.length == 6) {
                verifyPin(newPin)
            }
        }
    }

    fun onDeleteClick() {
        if (loginState.status == LoginStatus.BLOCKED || state.isLoading) return
        
        val currentPin = loginState.pin
        if (currentPin.isNotEmpty()) {
            loginState = loginState.copy(
                pin = currentPin.dropLast(1),
                status = LoginStatus.NORMAL, // Resetear error al borrar
                errorMessage = null,
            )
        }
    }

    private fun verifyPin(pin: String) {
        state = AuthUiState(isLoading = true) // Mostrar loading si hubiera un overlay general

        viewModelScope.launch {
            repo.loginWithDni(activeDni, pin)
                .onSuccess {
                    // Limpia el teclado para el próximo ingreso (p. ej. tras cerrar sesión).
                    loginState = LoginUiState()
                    state = AuthUiState(user = it)
                }
                .onFailure { error ->
                    aplicarFallo(error)
                }
        }
    }

    /**
     * Traduce el fallo del intento a la pantalla.
     *
     * El backend manda: si dice que quedan N intentos, se muestran esos N; si
     * dice que la cuenta está bloqueada, se bloquea 15 minutos, igual que la
     * base de datos. Un fallo de red no gasta intentos ni bloquea nada.
     */
    private fun aplicarFallo(error: Throwable) {
        val motivo = error as? AuthError ?: AuthError.SinConexion()

        when (motivo) {
            is AuthError.SinConexion -> {
                loginState = loginState.copy(
                    status = LoginStatus.ERROR,
                    pin = "",
                    errorMessage = motivo.message,
                )
            }

            is AuthError.CuentaBloqueada -> startBlockTimer(motivo.message)

            is AuthError.PinIncorrecto -> {
                val restantes = motivo.restantes
                    ?: (loginState.attemptsLeft - 1).coerceAtLeast(0)

                if (restantes <= 0) {
                    startBlockTimer(
                        "Demasiados intentos con PIN incorrecto. La cuenta quedó bloqueada por seguridad."
                    )
                } else {
                    loginState = loginState.copy(
                        status = LoginStatus.ERROR,
                        attemptsLeft = restantes,
                        pin = "",
                        errorMessage = motivo.message,
                    )
                }
            }

            is AuthError.Rechazado -> {
                loginState = loginState.copy(
                    status = LoginStatus.ERROR,
                    pin = "",
                    errorMessage = motivo.message,
                )
            }
        }

        state = AuthUiState(error = motivo.message)
    }

    private fun startBlockTimer(mensaje: String?) {
        blockTimerJob?.cancel()

        loginState = loginState.copy(
            status = LoginStatus.BLOCKED,
            blockTimerSeconds = AuthPolicy.SEGUNDOS_DE_BLOQUEO,
            attemptsLeft = 0,
            pin = "",
            errorMessage = mensaje,
        )

        blockTimerJob = viewModelScope.launch {
            while (loginState.blockTimerSeconds > 0) {
                delay(1000)
                loginState = loginState.copy(blockTimerSeconds = loginState.blockTimerSeconds - 1)
            }
            // Terminó el bloqueo: el próximo intento lo vuelve a decidir el servidor.
            loginState = loginState.copy(
                status = LoginStatus.NORMAL,
                attemptsLeft = AuthPolicy.MAX_INTENTOS,
                errorMessage = null,
            )
        }
    }

    // Registro en dos pasos: datos + PIN. El backend crea la cuenta con el PIN
    // hasheado, así que después se puede iniciar sesión con DNI + PIN.
    fun register(name: String, dni: String, phone: String, email: String, pin: String) {
        state = AuthUiState(isLoading = true)
        conTimeout("No pudimos completar la solicitud. Inténtalo otra vez.") {
            repo.register(name, dni, phone, email, pin)
                .onSuccess { registered ->
                    activeDni = registered.dni.ifBlank { dni.trim() }
                    UserSession.activeDni = activeDni
                    runCatching { LastDniStore.write(activeDni) }
                    state = AuthUiState(user = registered)
                }
                .onFailure {
                    state = AuthUiState(error = it.message ?: "Error inesperado")
                }
        }
    }

    /**
     * Recuperación de acceso. El backend aún no expone un endpoint de SMS, así
     * que el envío se simula; lo importante es que el resultado sea observable
     * por la UI (mensaje o error) en vez de un `delay` sin consecuencias.
     */
    fun sendRecoveryCode(dni: String) {
        val clean = dni.trim()
        if (clean.length != 8 || !clean.all(Char::isDigit)) {
            state = AuthUiState(error = "Ingresa un DNI válido de 8 dígitos.")
            return
        }
        state = AuthUiState(isLoading = true, recoveryDni = clean)
        conTimeout("No pudimos enviar el código. Inténtalo otra vez.") {
            delay(1_500) // Simulación del envío mientras el backend no tenga SMS.
            state = AuthUiState(mensaje = "Código enviado al celular registrado.", recoveryDni = clean)
        }
    }

    fun savePin(phone: String, pin: String) =
        exec { repo.savePin(phone, pin) }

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

    /** Establece un nuevo PIN tras recuperación de acceso (no exige PIN actual). */
    fun recuperarPin(pinNuevo: String) {
        val dni = state.recoveryDni
        if (dni == null) {
            state = AuthUiState(error = "Sesión de recuperación expirada. Vuelve a intentarlo.")
            return
        }
        state = AuthUiState(isLoading = true, recoveryDni = dni)
        conTimeout("No se pudo establecer el nuevo PIN. Inténtalo otra vez.") {
            repo.recuperarPin(dni, pinNuevo)
                .onSuccess { user ->
                    state = AuthUiState(user = user, recoveryDni = null)
                }
                .onFailure {
                    state = AuthUiState(error = it.message ?: "No se pudo establecer el PIN", recoveryDni = dni)
                }
        }
    }

    fun consumeUser() {
        state = state.copy(user = null)
    }

    fun consumeMensaje() {
        state = state.copy(mensaje = null)
    }

    /** Limpia el error compartido (al cambiar de pantalla o reintentar). */
    fun clearAuthError() {
        if (state.error != null) state = state.copy(error = null)
    }

    private fun exec(block: suspend () -> Result<User>) {
        state = AuthUiState(isLoading = true)
        conTimeout("No pudimos completar la solicitud. Inténtalo otra vez.") {
            block()
                .onSuccess { state = AuthUiState(user = it) }
                .onFailure { state = AuthUiState(error = it.message ?: "Error inesperado") }
        }
    }

    /** Envuelve una operación de red con límite de tiempo y error uniforme. */
    private fun conTimeout(mensajeError: String, block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                withTimeout(AUTH_TIMEOUT_MS) { block() }
            } catch (e: TimeoutCancellationException) {
                state = AuthUiState(error = mensajeError)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Excepción inesperada: nunca dejamos isLoading=true sin salida.
                state = AuthUiState(error = mensajeError)
            } finally {
                // Garantía de cierre: si el estado quedó en "cargando" por cualquier
                // excepción no capturada o cancelación externa, lo apagamos.
                if (state.isLoading) state = state.copy(isLoading = false)
            }
        }
    }
}