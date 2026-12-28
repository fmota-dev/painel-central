package br.painelcentral

import kotlin.math.pow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ClareamentoTest {
    /** O tom, de 0 a 255, como a placa gráfica o calcula. */
    private fun tom(original: Int, brilho: Int, contraste: Int) =
        255 * Clareamento.luz(brilho) * (original / 255f).pow(Clareamento.expoente(brilho, contraste))

    @Test
    fun `tudo em zero mantem a imagem`() {
        assertEquals(1f, Clareamento.expoente(0, 0), 0f)
        assertEquals(1f, Clareamento.luz(0), 0f)
        assertEquals(1f, Clareamento.saturacao(0), 0f)
    }

    @Test
    fun `brilho clareia os tons medios sem passar do branco, e negativo escurece ate o branco`() {
        assertTrue((-10..10).map { tom(64, it, 0) }.zipWithNext().all { (a, b) -> b > a })
        assertTrue(tom(64, 10, 0) < 0.6f * 255)
        assertEquals(255f, tom(255, 10, 0), 0.01f)
        assertTrue(tom(255, -2, 0) < 235)
        assertTrue(tom(255, -10, 0) > 120)
    }

    @Test
    fun `cada nivel de contraste separa mais o cartao claro do fundo claro`() {
        // Verde do fundo e do cartão dos Ajustes no alto do tema Dia.
        for (brilho in listOf(0, 4)) {
            val distancia = (0..10).map { tom(247, brilho, it) - tom(231, brilho, it) }
            assertTrue(distancia.zipWithNext().all { (a, b) -> b > a })
        }
        assertTrue(tom(247, -2, 5) - tom(231, -2, 5) > 1.2f * (247 - 231))
        // O texto segue preto, e o branco segue sendo o mais claro.
        assertTrue(tom(42, 0, 10) < 42)
        assertEquals(255f, tom(255, 0, 10), 0.01f)
    }

    @Test
    fun `cada nivel de cor aumenta`() {
        assertTrue((0..10).map(Clareamento::saturacao).zipWithNext().all { (a, b) -> b > a })
    }

    @Test
    fun `nivel fora da faixa fica no limite`() {
        assertEquals(Clareamento.luz(-10), Clareamento.luz(-99), 0f)
        assertEquals(Clareamento.expoente(10, 0), Clareamento.expoente(99, -1), 0f)
        assertEquals(Clareamento.expoente(0, 10), Clareamento.expoente(0, 99), 0f)
        assertEquals(2f, Clareamento.saturacao(99), 0f)
    }

    @Test
    fun `o brilho escolhido antes continua valendo`() {
        assertEquals("clareamento", AjusteImagem.BRILHO.chave)
        assertEquals(4, AjusteImagem.BRILHO.padrao)
    }

    @Test
    fun `so o brilho mostra o sinal`() {
        assertEquals("+4", Clareamento.texto(AjusteImagem.BRILHO, 4))
        assertEquals("0", Clareamento.texto(AjusteImagem.BRILHO, 0))
        assertEquals("−3", Clareamento.texto(AjusteImagem.BRILHO, -3))
        assertEquals("4", Clareamento.texto(AjusteImagem.COR, 4))
    }
}
