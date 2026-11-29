package com.gowayki.nesh.core.network

import com.gowayki.nesh.core.config.AppConfig
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.request.header
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json

object HttpClientFactory {

    val client: HttpClient by lazy {
        platformHttpClient {
            install(ContentNegotiation) {
                json(Json {
                    prettyPrint = true
                    isLenient = true
                    ignoreUnknownKeys = true
                    coerceInputValues = true
                    encodeDefaults = true
                })
            }

            install(HttpTimeout) {
                requestTimeoutMillis = 15_000
                connectTimeoutMillis = 15_000
                socketTimeoutMillis = 15_000
            }

            defaultRequest {
                contentType(ContentType.Application.Json)
                com.gowayki.nesh.core.session.AuthTokenState.authorizationHeader?.let { valor ->
                    header(HttpHeaders.Authorization, valor)
                }
            }
        }
    }

    val uploadClient: HttpClient by lazy {
        platformHttpClient {
            install(HttpTimeout) {
                requestTimeoutMillis = 30_000
                connectTimeoutMillis = 15_000
                socketTimeoutMillis = 30_000
            }
            // El audio también va autenticado: el backend toma el emisor del token.
            defaultRequest {
                com.gowayki.nesh.core.session.AuthTokenState.authorizationHeader?.let { valor ->
                    header(HttpHeaders.Authorization, valor)
                }
            }
        }
    }

    /**
     * Cliente para los endpoints de autenticación (login, registro, recuperación).
     *
     * NO adjunta el token: estas llamadas ocurren antes de tener sesión. Usar el
     * cliente principal aquí filtraba un JWT huérfano tras matar la app desde
     * multitarea, y el backend rechazaba la petición con "PIN incorrecto" o la
     * dejaba colgada.
     */
    val authClient: HttpClient by lazy {
        platformHttpClient {
            install(ContentNegotiation) {
                json(Json {
                    prettyPrint = true
                    isLenient = true
                    ignoreUnknownKeys = true
                    coerceInputValues = true
                    encodeDefaults = true
                })
            }
            install(HttpTimeout) {
                requestTimeoutMillis = 15_000
                connectTimeoutMillis = 10_000
                socketTimeoutMillis = 15_000
            }
            defaultRequest {
                contentType(ContentType.Application.Json)
                // Exclusión explícita de /auth/** por cliente dedicado: authClient
                // NO instala el plugin Auth ni añade cabecera Authorization, así
                // que nunca envía un JWT vencido al endpoint de login.
            }
        }
    }

    val wsClient: HttpClient by lazy {
        platformHttpClient {
            install(io.ktor.client.plugins.websocket.WebSockets) {
                pingIntervalMillis = 20_000
            }
        }
    }

    val baseUrl: String
        get() = AppConfig.BACKEND_URL

    val wsChatUrl: String
        get() = AppConfig.BACKEND_URL
            .replace("http://", "ws://")
            .replace("https://", "wss://")
            .removeSuffix("/api") + "/ws/chat"
}

