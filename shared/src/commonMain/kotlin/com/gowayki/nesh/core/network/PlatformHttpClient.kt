package com.gowayki.nesh.core.network

import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig

/**
 * Crea un [HttpClient] con el motor HTTP propio de cada plataforma.
 *
 * No se usa `HttpClient { }` sin motor: en Android convivían dos motores en el
 * classpath (`ktor-client-android` y `ktor-client-okhttp`) y el elegido lo
 * decidía el ServiceLoader. Cuando ganaba el motor Android, que va sobre
 * `com.android.okhttp` (HttpURLConnection), al cancelar una petición en vuelo
 * su `AsyncTimeout` lanzaba `IllegalStateException: Unbalanced enter/exit`
 * desde un completion handler y tumbaba la app.
 *
 * Fijarlo aquí hace el motor determinista: OkHttp en Android (cierra la
 * conexión de forma limpia al cancelar) y Darwin en iOS.
 */
internal expect fun platformHttpClient(block: HttpClientConfig<*>.() -> Unit): HttpClient
