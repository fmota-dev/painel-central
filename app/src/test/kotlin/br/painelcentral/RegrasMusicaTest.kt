package br.painelcentral

import br.painelcentral.RegrasMusica.Sessao
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RegrasMusicaTest {
    @Test
    fun `mostra a que toca, depois a pausada com nome`() {
        assertEquals(1, RegrasMusica.escolher(listOf(Sessao(false, true), Sessao(true, true))))
        assertEquals(1, RegrasMusica.escolher(listOf(Sessao(true, false), Sessao(false, true))))
        assertEquals(0, RegrasMusica.escolher(listOf(Sessao(true, true), Sessao(true, true))))
        assertNull(RegrasMusica.escolher(listOf(Sessao(true, false))))
        assertNull(RegrasMusica.escolher(emptyList()))
    }

    @Test
    fun `posicao anda so tocando e nao passa do fim`() {
        assertEquals(7000, RegrasMusica.posicao(5000, 100, 2100, 1f, true, 60_000))
        assertEquals(5000, RegrasMusica.posicao(5000, 100, 2100, 1f, false, 60_000))
        assertEquals(6000, RegrasMusica.posicao(5000, 100, 9100, 1f, true, 6000))
        assertEquals("1:54", RegrasMusica.relogio(114_900))
        assertEquals("1:02:03", RegrasMusica.relogio(3_723_000))
    }

    @Test
    fun `musica que comeca abre o player uma vez`() {
        val inicio = InicioMusica()
        assertFalse(inicio.comecou(0, tocando = false, ultimoComando = null))
        assertTrue(inicio.comecou(1000, tocando = true, ultimoComando = null))
        assertFalse(inicio.comecou(2000, tocando = true, ultimoComando = null))
    }

    @Test
    fun `musica que ja tocava ao abrir o painel nao conta como comeco`() {
        assertFalse(InicioMusica().comecou(0, tocando = true, ultimoComando = null))
    }

    @Test
    fun `pausa menor que 30 s nao reabre, maior reabre`() {
        fun retomar(pausa: Long): Boolean {
            val inicio = InicioMusica()
            inicio.comecou(0, true, null)
            inicio.comecou(1000, false, null)
            return inicio.comecou(1000 + pausa, true, null)
        }
        assertFalse(retomar(29_999))
        assertTrue(retomar(30_000))
    }

    @Test
    fun `tocar pelos botoes do painel nao abre o player`() {
        val inicio = InicioMusica()
        inicio.comecou(0, false, null)
        assertFalse(inicio.comecou(10_000, true, ultimoComando = 9_000))
    }
}
