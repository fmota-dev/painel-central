package br.painelcentral

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RegrasDivididaTest {
    @Test
    fun `mapa e painel ficam com a parte de cada um`() {
        assertEquals(584, RegrasDividida.largura(1000))
        assertEquals(200, RegrasDividida.densidade(244))
    }

    @Test
    fun `o lado do toque e o de onde o dedo desceu`() {
        val lado = LadoDoToque()
        fun desce(x: Float, dividida: Boolean = true) = lado.noMapa(true, x, 100f, 1000, dividida)
        fun arrasta(x: Float) = lado.noMapa(false, x, 100f, 1000, true)
        assertTrue(desce(583f))
        assertFalse(desce(584f))
        assertTrue(desce(500f))
        assertTrue(arrasta(700f))
        assertFalse(desce(700f))
        assertFalse(arrasta(500f))
        assertFalse(desce(300f, dividida = false))
        assertFalse(arrasta(300f))
    }

    @Test
    fun `os botoes de zoom sobre o mapa sao do painel`() {
        fun noMapa(x: Float, y: Float, largura: Int = 1000) = LadoDoToque().noMapa(true, x, y, largura, true)
        for (botao in listOf(RegrasDividida.MAIS_ZOOM, RegrasDividida.MENOS_ZOOM)) {
            val x = botao.x + botao.w / 2f
            val y = botao.y + botao.h / 2f
            assertFalse(noMapa(x, y))
            assertFalse(noMapa(x * 1.8f, y * 1.8f, 1800))
            assertTrue(noMapa(botao.x + botao.w + 1f, y))
            assertTrue("fora da pinça", botao.x + botao.w < 142)
        }
        assertTrue(noMapa(40f, 180f))
        assertTrue(noMapa(40f, 360f))
        // O gesto que começou no mapa segue dele ao passar por um botão.
        val lado = LadoDoToque()
        assertTrue(lado.noMapa(true, 300f, 230f, 1000, true))
        assertTrue(lado.noMapa(false, 40f, 230f, 1000, true))
    }

    @Test
    fun `so divide Waze e Maps, e so com a tela virtual`() {
        for (atalho in Atalho.entries) {
            assertEquals(atalho == Atalho.WAZE || atalho == Atalho.MAPS, RegrasDividida.pode(atalho, telaVirtual = true))
            assertFalse(RegrasDividida.pode(atalho, telaVirtual = false))
        }
        assertFalse(RegrasDividida.pode(null, telaVirtual = true))
    }

    @Test
    fun `zoom abre ou fecha os dedos sem encostar nos botoes do mapa`() {
        val aproxima = RegrasDividida.zoom(true, 584, 600)
        val afasta = RegrasDividida.zoom(false, 584, 600)
        fun vao(p: Pair<Ponto, Ponto>) = p.second.x - p.first.x
        assertTrue(aproxima.zipWithNext().all { (a, b) -> vao(b) > vao(a) })
        assertEquals(aproxima.reversed(), afasta)
        for (dedo in (aproxima + afasta).flatMap { listOf(it.first, it.second) }) {
            assertTrue("$dedo", dedo.x in 142f..442f && dedo.y in 200f..250f)
        }
        // Numa tela com o dobro do tamanho, o dobro das medidas.
        assertEquals(Ponto(304f, 450f), RegrasDividida.zoom(true, 1168, 1200).last().first)
    }

    @Test
    fun `lugar do toque so vai ao registro quando e do painel`() {
        assertTrue(RegrasDividida.anotaLugar(painelNaFrente = true, noMapa = false))
        assertFalse(RegrasDividida.anotaLugar(painelNaFrente = true, noMapa = true))
        assertFalse(RegrasDividida.anotaLugar(painelNaFrente = false, noMapa = false))
    }

    @Test
    fun `abre no ultimo modo escolhido`() {
        assertTrue(RegrasDividida.abrirDividido(Atalho.WAZE, telaVirtual = true, lembrado = true))
        assertFalse(RegrasDividida.abrirDividido(Atalho.WAZE, telaVirtual = true, lembrado = false))
        assertFalse(RegrasDividida.abrirDividido(Atalho.MAPS, telaVirtual = false, lembrado = true))
        assertFalse(RegrasDividida.abrirDividido(Atalho.YOUTUBE, telaVirtual = true, lembrado = true))
    }
}
