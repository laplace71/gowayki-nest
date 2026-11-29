package com.gowayki.nesh.data.repository

/**
 * Regla de visibilidad de chats por subruta.
 *
 * Vive fuera del repositorio para poder probarla sin backend ni estado global.
 * El repositorio la usa en TODOS los caminos (lista, archivados, restauración,
 * badge y WebSocket) para que un chat no pueda colarse por una ruta distinta.
 */

/** Datos mínimos de la subruta activa para comparar chats. */
internal data class SubrutaActiva(
    val clave: String,
    val nombre: String,
    val routeId: String? = null,
)

private val lineCodeRegex = Regex(
    """^(?:l[ií]nea\s+|canal\s+de\s+(?:l[ií]nea\s+)?)?c(?:10|11|[0-9]+)$""",
    RegexOption.IGNORE_CASE,
)

/**
 * ¿La cadena es un código de línea principal (C2, C11, "Línea C3")?
 * En este sistema las líneas NO tienen chats: solo las subrutas concretas.
 */
internal fun esCodigoDeLinea(value: String?): Boolean {
    val clean = value?.trim().orEmpty()
    if (clean.isEmpty()) return false
    if (lineCodeRegex.matches(clean)) return true
    if (Regex("""^(?:l[ií]nea|linea)\s*\d+$""", RegexOption.IGNORE_CASE).matches(clean)) return true
    if (Regex("""^(?:l[ií]nea|linea)\s*c\d+$""", RegexOption.IGNORE_CASE).matches(clean)) return true
    if (clean.equals("general", ignoreCase = true)) return true
    return false
}

/** Chat de línea (C2…): nunca debe verse como chat de subruta. */
internal fun esChatDeLinea(titulo: String?, claveRuta: String?): Boolean {
    if (esCodigoDeLinea(titulo) || esCodigoDeLinea(claveRuta)) return true
    val t = titulo?.trim().orEmpty()
    val c = claveRuta?.trim().orEmpty()
    if (t.startsWith("Línea C", ignoreCase = true) || t.startsWith("Linea C", ignoreCase = true)) return true
    if (t.startsWith("Canal de Línea", ignoreCase = true) || t.startsWith("Canal de Linea", ignoreCase = true)) return true
    if (c.startsWith("c", ignoreCase = true) && c.drop(1).all { it.isDigit() }) return true
    return false
}

/**
 * Una `claveRuta` válida es el id de una subruta concreta (SB-…), nunca el tipo
 * de conversación ni un código de línea. Versiones anteriores guardaron
 * literalmente "GRUPO_RUTA" y la UI mostraba "Subruta: GRUPO_RUTA".
 */
internal fun claveSubrutaValida(valor: String?): String? {
    val clave = valor?.trim()?.takeIf { it.isNotBlank() } ?: return null
    if (clave.equals("GRUPO_RUTA", ignoreCase = true)) return null
    if (esCodigoDeLinea(clave)) return null
    if (clave.startsWith("GRUPO ", ignoreCase = true)) return null
    return clave
}

/** ¿La clave/título del chat corresponde a [activa]? */
internal fun matchesSubruta(
    claveRuta: String?,
    titulo: String?,
    activa: SubrutaActiva,
): Boolean {
    if (esChatDeLinea(titulo, claveRuta)) return false
    val key = activa.clave.trim()
    val keyNorm = key.removePrefix("SB-").removePrefix("sb-").trim()

    if (!claveRuta.isNullOrBlank()) {
        val c = claveRuta.trim()
        val cNorm = c.removePrefix("SB-").removePrefix("sb-").trim()
        if (c.equals(key, ignoreCase = true) || (cNorm.isNotEmpty() && cNorm.equals(keyNorm, ignoreCase = true))) {
            return true
        }
        if (c.equals(activa.nombre.trim(), ignoreCase = true)) return true
        if (activa.routeId != null && c.equals(activa.routeId, ignoreCase = true)) return true
    }

    val expectedTitle = "GRUPO · ${activa.nombre.trim()}"
    if (!titulo.isNullOrBlank() && titulo.trim().equals(expectedTitle, ignoreCase = true)) {
        return true
    }
    val cleanTitle = titulo?.removePrefix("GRUPO · ")?.removePrefix("GRUPO - ")?.trim()
    if (!cleanTitle.isNullOrBlank() && cleanTitle.equals(activa.nombre.trim(), ignoreCase = true)) {
        return true
    }
    return false
}

/**
 * Regla única: ¿este chat pertenece a la subruta activa de este dispositivo?
 *
 * - Protegidos (grupo SOS): globales, salvo que traigan la clave de OTRA subruta.
 * - Chats de línea (C2…): nunca.
 * - Privados 1:1: siempre.
 * - Grupos: solo si su clave coincide con la subruta activa. Un grupo SIN clave
 *   solo se acepta si es el `GRUPO_RUTA` de la subruta activa (se compara por
 *   título); los grupos manuales sin ancla local no se muestran en ninguna
 *   subruta. Antes se colaban como "privados" y aparecían en todas.
 */
internal fun chatVisibleEnSubruta(
    esGrupo: Boolean,
    titulo: String,
    claveRuta: String?,
    tipoConversacion: String?,
    esProtegido: Boolean,
    activa: SubrutaActiva?,
): Boolean {
    val clave = claveSubrutaValida(claveRuta)
    if (esProtegido) {
        if (clave != null) return activa != null && matchesSubruta(clave, titulo, activa)
        // Protegido sin clave: si el título identifica una subruta, es un grupo
        // de ruta antiguo y se confina a esa subruta; si no, es global.
        val t = titulo.trim()
        val tituloDeRuta = t.startsWith("GRUPO · ", ignoreCase = true) ||
            t.startsWith("GRUPO - ", ignoreCase = true)
        if (!tituloDeRuta) return true
        return activa != null && matchesSubruta(null, titulo, activa)
    }
    if (esChatDeLinea(titulo, claveRuta)) return false
    if (!esGrupo) return true
    if (clave != null) {
        return activa != null && matchesSubruta(clave, titulo, activa)
    }
    if (activa == null) return false
    val t = titulo.trim()
    val tituloDeRuta = t.startsWith("GRUPO · ", ignoreCase = true) ||
        t.startsWith("GRUPO - ", ignoreCase = true)
    if (tipoConversacion.equals("GRUPO_RUTA", ignoreCase = true) || tituloDeRuta) {
        return matchesSubruta(null, titulo, activa)
    }
    // Grupo manual sin clave ni ancla local: no hay forma de saber a qué
    // subruta pertenece, así que no se muestra. El repositorio lo ancla a la
    // subruta activa la primera vez que el chofer abre la bandeja.
    return false
}
