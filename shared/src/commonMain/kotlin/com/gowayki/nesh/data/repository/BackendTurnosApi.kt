package com.gowayki.nesh.data.repository

import com.gowayki.nesh.core.network.HttpClientFactory
import com.gowayki.nesh.data.entities.backend.ActualizarPosicionGpsRequestDto
import com.gowayki.nesh.data.entities.backend.AsignarTurnoRequestDto
import com.gowayki.nesh.data.entities.backend.BackendMensajeDto
import com.gowayki.nesh.data.entities.backend.BackendTurnoDto
import com.gowayki.nesh.data.entities.backend.BackendUnidadDto
import com.gowayki.nesh.data.entities.backend.CrearUnidadRequestDto
import com.gowayki.nesh.data.entities.backend.PosicionGpsDto
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.http.isSuccess
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * API de turnos y unidades.
 *
 * Un turno vincula al chofer con una unidad; la unidad pertenece a una línea.
 * Es la fuente para saber qué ruta/combi tiene asignada cada persona.
 *
 * Toda petición se ejecuta en IO: estas funciones se llaman también desde
 * `LaunchedEffect`, que corre en Main. Si la petición se cancela al salir de la
 * pantalla, Ktor cierra el stream en el hilo de la corrutina; en Main eso
 * lanza `NetworkOnMainThreadException`.
 */
object BackendTurnosApi {
    private val client = HttpClientFactory.client
    private val baseUrl get() = HttpClientFactory.baseUrl

    /**
     * Turno activo del chofer, o null si todavía no le asignaron unidad.
     *
     * Devuelve `Result` para distinguir «no tiene turno» (204) de un fallo de
     * red: si la consulta falla, la sesión conserva el turno anterior en vez
     * de vaciar el Home.
     */
    suspend fun turnoActivo(choferId: String): Result<BackendTurnoDto?> =
        withContext(Dispatchers.Default) {
            try {
                val response = client.get("$baseUrl/turnos/chofer/$choferId/activo")
                when {
                    response.status.value == 204 -> Result.success(null)
                    response.status.isSuccess() -> Result.success(response.body<BackendTurnoDto>())
                    else -> Result.failure(
                        Exception(mensajeDeError(response, "No se pudo consultar tu turno"))
                    )
                }
            } catch (e: Exception) {
                Result.failure(Exception(e.message ?: "No se pudo conectar con el servidor"))
            }
        }

    /** Todos los turnos en curso (para saber qué unidades están ocupadas). */
    suspend fun turnosActivos(): List<BackendTurnoDto> = withContext(Dispatchers.Default) {
        // Sin token la petición da 401 y bloquea el pool de Ktor. Retornar vacío
        // es equivalente a "aún no hay datos", el polling reintentará cuando haya sesión.
        if (com.gowayki.nesh.core.session.AuthTokenState.authorizationHeader == null) return@withContext emptyList()
        try {
            val response = client.get("$baseUrl/turnos/activos")
            if (response.status.isSuccess()) response.body<List<BackendTurnoDto>>() else emptyList()
        } catch (_: Exception) {
            emptyList()
        }
    }

    /**
     * Las combis dadas de baja no se ofrecen en la app: el panel puede dejar
     * la unidad en BAJA en vez de eliminarla cuando tiene historial. Se filtra
     * aquí para que ninguna pantalla (mapa, selector de turno, etc.) la muestre.
     */
    private fun List<BackendUnidadDto>.vigentes(): List<BackendUnidadDto> = filter { unidad ->
        when (unidad.estado?.trim()?.uppercase()) {
            null, "" -> true
            "BAJA", "INACTIVA", "DADA_DE_BAJA", "DE_BAJA" -> false
            else -> true
        }
    }

    /** Todas las unidades vigentes del sistema, con su línea. */
    suspend fun unidadesTodas(): List<BackendUnidadDto> = withContext(Dispatchers.Default) {
        try {
            val response = client.get("$baseUrl/unidades")
            if (response.status.isSuccess()) response.body<List<BackendUnidadDto>>().vigentes() else emptyList()
        } catch (_: Exception) {
            emptyList()
        }
    }

    /** Crea una combi nueva para la línea/subruta del jefe. */
    suspend fun crearUnidad(
        numeroPadron: String,
        placa: String,
        lineaId: Int,
        subrutaId: Int?,
    ): Result<BackendUnidadDto> = withContext(Dispatchers.Default) {
        try {
            val response = client.post("$baseUrl/unidades") {
                setBody(
                    CrearUnidadRequestDto(
                        numeroPadron = numeroPadron,
                        placa = placa,
                        lineaId = lineaId,
                        subrutaId = subrutaId,
                    )
                )
            }
            if (response.status.isSuccess()) {
                Result.success(response.body<BackendUnidadDto>())
            } else {
                Result.failure(Exception(mensajeDeError(response, "No se pudo crear la combi")))
            }
        } catch (e: Exception) {
            Result.failure(Exception(e.message ?: "No se pudo conectar con el servidor"))
        }
    }

    /** Unidades vigentes que pertenecen a una línea. */
    suspend fun unidadesPorLinea(lineaId: Int): List<BackendUnidadDto> = withContext(Dispatchers.Default) {
        try {
            val response = client.get("$baseUrl/lineas/$lineaId/unidades")
            if (response.status.isSuccess()) response.body<List<BackendUnidadDto>>().vigentes() else emptyList()
        } catch (_: Exception) {
            emptyList()
        }
    }

    suspend fun actualizarPosicion(
        unidadId: Int,
        latitud: Double,
        longitud: Double,
        velocidadKmh: Double = 0.0,
        rumboGrados: Int = 0
    ): Result<PosicionGpsDto> = withContext(Dispatchers.Default) {
        runCatching {
            val response: HttpResponse = client.put("$baseUrl/unidades/$unidadId/posicion") {
                setBody(
                    ActualizarPosicionGpsRequestDto(
                        latitud = latitud,
                        longitud = longitud,
                        velocidadKmh = velocidadKmh,
                        rumboGrados = rumboGrados
                    )
                )
            }
            if (response.status.isSuccess()) {
                response.body<PosicionGpsDto>()
            } else {
                throw Exception("HTTP ${response.status.value}")
            }
        }
    }

    /** Crea el turno: deja al chofer en ruta con la unidad indicada (y subruta concreta). */
    suspend fun asignar(
        choferId: String,
        unidadId: Int,
        subrutaId: Int? = null,
        subrutaCodigo: String? = null,
    ): Result<BackendTurnoDto> = withContext(Dispatchers.Default) {
        try {
            val response: HttpResponse = client.post("$baseUrl/turnos/asignar") {
                setBody(
                    AsignarTurnoRequestDto(
                        choferId = choferId,
                        unidadId = unidadId,
                        subrutaId = subrutaId,
                        subrutaCodigo = subrutaCodigo,
                    )
                )
            }
            if (response.status.isSuccess()) {
                Result.success(response.body<BackendTurnoDto>())
            } else {
                Result.failure(Exception(mensajeDeError(response, "No se pudo asignar la ruta")))
            }
        } catch (e: Exception) {
            Result.failure(Exception(e.message ?: "No se pudo conectar con el servidor"))
        }
    }

    /** Finaliza el turno actual para poder elegir otra unidad. */
    suspend fun finalizar(turnoId: String): Result<BackendTurnoDto> = withContext(Dispatchers.Default) {
        try {
            val response: HttpResponse = client.post("$baseUrl/turnos/$turnoId/finalizar")
            if (response.status.isSuccess()) {
                Result.success(response.body<BackendTurnoDto>())
            } else {
                Result.failure(Exception(mensajeDeError(response, "No se pudo finalizar el turno")))
            }
        } catch (e: Exception) {
            Result.failure(Exception(e.message ?: "No se pudo conectar con el servidor"))
        }
    }

    private suspend fun mensajeDeError(response: HttpResponse, fallback: String): String =
        runCatching { response.body<BackendMensajeDto>().mensaje }
            .getOrNull()
            ?.takeIf { it.isNotBlank() }
            ?: "$fallback (${response.status.value})"
}
