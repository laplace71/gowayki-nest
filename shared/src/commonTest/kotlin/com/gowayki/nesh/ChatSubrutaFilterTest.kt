package com.gowayki.nesh

import com.gowayki.nesh.data.repository.SubrutaActiva
import com.gowayki.nesh.data.repository.chatVisibleEnSubruta
import com.gowayki.nesh.data.repository.claveSubrutaValida
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ChatSubrutaFilterTest {

    private val arequipa = SubrutaActiva(
        clave = "SB-AREQUIPA",
        nombre = "Arequipa",
        routeId = "r-arequipa",
    )

    private val puno = SubrutaActiva(
        clave = "SB-PUNO",
        nombre = "Puno",
        routeId = "r-puno",
    )

    @Test
    fun `grupo de otra subruta no se muestra`() {
        val visible = chatVisibleEnSubruta(
            esGrupo = true,
            titulo = "GRUPO · Puno",
            claveRuta = "SB-PUNO",
            tipoConversacion = "GRUPO_RUTA",
            esProtegido = false,
            activa = arequipa,
        )
        assertFalse(visible)
    }

    @Test
    fun `grupo de la subruta activa se muestra`() {
        val visible = chatVisibleEnSubruta(
            esGrupo = true,
            titulo = "GRUPO · Arequipa",
            claveRuta = "SB-AREQUIPA",
            tipoConversacion = "GRUPO_RUTA",
            esProtegido = false,
            activa = arequipa,
        )
        assertTrue(visible)
    }

    @Test
    fun `grupo manual sin clave no se muestra en ninguna subruta`() {
        // El repositorio lo ancla a la subruta activa antes de filtrar; la
        // regla pura nunca lo deja pasar como si fuera un chat privado.
        val visible = chatVisibleEnSubruta(
            esGrupo = true,
            titulo = "pruebas2",
            claveRuta = null,
            tipoConversacion = "GRUPO",
            esProtegido = false,
            activa = arequipa,
        )
        assertFalse(visible)
    }

    @Test
    fun `grupo manual anclado solo se ve en su subruta`() {
        val enArequipa = chatVisibleEnSubruta(
            esGrupo = true,
            titulo = "pruebas2",
            claveRuta = "SB-AREQUIPA",
            tipoConversacion = "GRUPO",
            esProtegido = false,
            activa = arequipa,
        )
        val enPuno = chatVisibleEnSubruta(
            esGrupo = true,
            titulo = "pruebas2",
            claveRuta = "SB-AREQUIPA",
            tipoConversacion = "GRUPO",
            esProtegido = false,
            activa = puno,
        )
        assertTrue(enArequipa)
        assertFalse(enPuno)
    }

    @Test
    fun `chat privado se ve en cualquier subruta`() {
        val visible = chatVisibleEnSubruta(
            esGrupo = false,
            titulo = "jean",
            claveRuta = null,
            tipoConversacion = "PRIVADA",
            esProtegido = false,
            activa = null,
        )
        assertTrue(visible)
    }

    @Test
    fun `grupo protegido sin clave es global`() {
        val visible = chatVisibleEnSubruta(
            esGrupo = true,
            titulo = "SOS",
            claveRuta = null,
            tipoConversacion = "GRUPO_RUTA",
            esProtegido = true,
            activa = null,
        )
        assertTrue(visible)
    }

    @Test
    fun `grupo protegido de otra subruta si tiene clave ajena se oculta`() {
        val visible = chatVisibleEnSubruta(
            esGrupo = true,
            titulo = "GRUPO · Puno",
            claveRuta = "SB-PUNO",
            tipoConversacion = "GRUPO_RUTA",
            esProtegido = true,
            activa = arequipa,
        )
        assertFalse(visible)
    }

    @Test
    fun `grupo protegido antiguo sin clave se confina por titulo`() {
        val enArequipa = chatVisibleEnSubruta(
            esGrupo = true,
            titulo = "GRUPO · Arequipa",
            claveRuta = null,
            tipoConversacion = "GRUPO_RUTA",
            esProtegido = true,
            activa = arequipa,
        )
        val enPuno = chatVisibleEnSubruta(
            esGrupo = true,
            titulo = "GRUPO · Arequipa",
            claveRuta = null,
            tipoConversacion = "GRUPO_RUTA",
            esProtegido = true,
            activa = puno,
        )
        assertTrue(enArequipa)
        assertFalse(enPuno)
    }

    @Test
    fun `grupo de ruta sin clave se reconoce por titulo`() {
        val visible = chatVisibleEnSubruta(
            esGrupo = true,
            titulo = "GRUPO · Arequipa",
            claveRuta = null,
            tipoConversacion = "GRUPO_RUTA",
            esProtegido = false,
            activa = arequipa,
        )
        assertTrue(visible)
    }

    @Test
    fun `grupo manual con titulo de otra subruta se oculta`() {
        val visible = chatVisibleEnSubruta(
            esGrupo = true,
            titulo = "GRUPO · Puno",
            claveRuta = null,
            tipoConversacion = "GRUPO",
            esProtegido = false,
            activa = arequipa,
        )
        assertFalse(visible)
    }

    @Test
    fun `chat de linea nunca se muestra`() {
        val visible = chatVisibleEnSubruta(
            esGrupo = true,
            titulo = "GRUPO · Arequipa",
            claveRuta = "C2",
            tipoConversacion = "GRUPO_RUTA",
            esProtegido = false,
            activa = arequipa,
        )
        assertFalse(visible)
    }

    @Test
    fun `claveRuta literal GRUPO_RUTA no cuenta como subruta`() {
        assertEquals(null, claveSubrutaValida("GRUPO_RUTA"))
        assertEquals(null, claveSubrutaValida("C11"))
        assertEquals("SB-AREQUIPA", claveSubrutaValida(" SB-AREQUIPA "))
    }
}
