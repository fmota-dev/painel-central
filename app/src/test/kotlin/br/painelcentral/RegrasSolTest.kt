package br.painelcentral

import java.time.ZonedDateTime
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RegrasSolTest {
    private val fuso = TimeZone.getTimeZone("America/Sao_Paulo")
    private val brasilia = Lugar(-15.79, -47.88)
    private val saoPaulo = Lugar(-23.55, -46.63)

    private fun em(texto: String) = ZonedDateTime.parse("$texto-03:00").toInstant().toEpochMilli()
    private fun noite(texto: String, lugar: Lugar?) = RegrasSol.noite(em(texto), lugar, fuso)

    @Test
    fun `segue o nascer e o por do sol do lugar`() {
        // Verão em Brasília: nasce perto de 5h38 e se põe perto de 18h45.
        assertTrue(noite("2026-12-24T05:28:00", brasilia))
        assertFalse(noite("2026-12-24T05:48:00", brasilia))
        assertFalse(noite("2026-12-24T18:35:00", brasilia))
        assertTrue(noite("2026-12-24T18:55:00", brasilia))
        // Inverno em São Paulo: nasce perto de 6h47 e se põe perto de 17h28.
        assertTrue(noite("2026-06-21T06:37:00", saoPaulo))
        assertFalse(noite("2026-06-21T06:57:00", saoPaulo))
        assertFalse(noite("2026-06-21T17:18:00", saoPaulo))
        assertTrue(noite("2026-06-21T17:38:00", saoPaulo))
    }

    @Test
    fun `troca so duas vezes por dia`() {
        for (lugar in listOf(brasilia, saoPaulo, null)) {
            val inicio = em("2026-12-24T00:00:00")
            val minutos = (0..1440).map { RegrasSol.noite(inicio + it * 60_000L, lugar, fuso) }
            assertEquals("$lugar", 2, minutos.zipWithNext().count { (a, b) -> a != b })
        }
    }

    @Test
    fun `sem localizacao vale das 6h as 18h`() {
        assertTrue(noite("2026-12-24T05:59:59", null))
        assertFalse(noite("2026-12-24T06:00:00", null))
        assertFalse(noite("2026-12-24T17:59:59", null))
        assertTrue(noite("2026-12-24T18:00:00", null))
    }
}
