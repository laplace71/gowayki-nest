package com.gowayki.nesh.app.features.map.domain

import com.gowayki.nesh.app.features.map.data.ActiveDriver
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Distancia y tiempo estimado entre mi combi y otra de la misma subruta.
 *
 * El cálculo es puro (sin estado, sin coroutines): solo recibe posiciones ya
 * proyectadas sobre la ruta, así que se puede derivar en capas superiores sin
 * coste. Se mide a lo largo del trazado (no en línea recta), respetando el
 * sentido de la ruta: si el otro tiene más metros acumulados, va adelante.
 */
data class FleetGap(
    val driverId: String,
    val label: String,
    val distanceMeters: Int,
    val ahead: Boolean,
    val minutes: Int,
) {
    /** "U-12 · 450 m · 1 min adelante" */
    val texto: String
        get() {
            val dist = when {
                distanceMeters >= 1_000 -> {
                    val km = distanceMeters / 1000.0
                    "${(km * 10).roundToInt() / 10.0}".replace('.', ',') + " km"
                }
                distanceMeters >= 100 -> "${(distanceMeters / 10.0).roundToInt() * 10} m"
                else -> "$distanceMeters m"
            }
            return "$label · $dist · $minutes min ${if (ahead) "adelante" else "atrás"}"
        }
}

object FleetGapCalculator {

    /**
     * Velocidad por defecto para estimar el tiempo cuando el GPS no reporta
     * velocidad fiable. 28 km/h ≈ 467 m/min, acorde a tránsito urbano.
     */
    private const val DEFAULT_SPEED_KMH = 28.0
    private const val MIN_SPEED_KMH = 8.0
    private const val MAX_SPEED_KMH = 60.0

    /**
     * Calcula el hueco con cada compañero.
     *
     * @param myProgress metros acumulados de mi posición sobre la ruta.
     * @param mySpeedKmh velocidad actual mía (0 si no hay señal).
     * @param others pares (conductor, metros acumulados sobre la ruta).
     */
    fun calcular(
        myProgress: Double,
        mySpeedKmh: Double,
        others: List<Pair<ActiveDriver, Double>>,
    ): List<FleetGap> {
        if (others.isEmpty()) return emptyList()

        // Usamos la velocidad de quien va delante para estimar el tiempo en
        // alcanzarlo; si no hay datos, la mía; si tampoco, la de referencia.
        val speed = when {
            mySpeedKmh in MIN_SPEED_KMH..MAX_SPEED_KMH -> mySpeedKmh
            else -> DEFAULT_SPEED_KMH
        }
        val metrosPorMinuto = speed * 1000.0 / 60.0

        return others.map { (driver, progress) ->
            val diff = progress - myProgress
            val distance = abs(diff).roundToInt().coerceAtLeast(0)
            val minutes = (distance / metrosPorMinuto).roundToInt().coerceAtLeast(1)
            FleetGap(
                driverId = driver.id,
                label = driver.numeroPadron?.let { "U-$it" } ?: "Combi",
                distanceMeters = distance,
                ahead = diff >= 0,
                minutes = minutes,
            )
        }.sortedBy { it.distanceMeters }
    }
}
