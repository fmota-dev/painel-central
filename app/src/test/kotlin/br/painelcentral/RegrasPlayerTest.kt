package br.painelcentral

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RegrasPlayerTest {
    private val todos = ModoPlayer.entries.flatMap { modo ->
        listOf("cheia" to RegrasPlayer.inteiro(modo, true), "baixa" to RegrasPlayer.inteiro(modo, false), "ao lado" to RegrasPlayer.aoLado(modo))
            .map { (tela, lugares) -> "$modo $tela" to lugares }
    }

    private fun LugaresPlayer.pecas() = listOfNotNull(capa, nome, artista, progresso, controles, volume, troca)

    private fun batem(a: Caixa, b: Caixa) = a.x < b.x + b.w && b.x < a.x + a.w && a.y < b.y + b.h && b.y < a.y + a.h

    @Test
    fun `o botao passa pelos tres modos e volta, comecando pela capa cheia`() {
        assertEquals(ModoPlayer.CAPA_CHEIA, ModoPlayer.entries.first())
        assertEquals(ModoPlayer.CLASSICO, ModoPlayer.CAPA_CHEIA.proximo())
        assertEquals(ModoPlayer.CAPA_E_FUNDO, ModoPlayer.CLASSICO.proximo())
        assertEquals(ModoPlayer.CAPA_CHEIA, ModoPlayer.CAPA_E_FUNDO.proximo())
    }

    @Test
    fun `nenhuma peca cobre outra nem a barra de baixo`() {
        for ((qual, lugares) in todos) {
            val pecas = lugares.pecas()
            for (i in pecas.indices) for (j in 0 until i) assertFalse("$qual: ${pecas[i]} e ${pecas[j]}", batem(pecas[i], pecas[j]))
            val base = if ("baixa" in qual) 370 else if ("ao lado" in qual) 520 else 492
            for (peca in pecas) assertTrue("$qual: $peca", peca.x >= 0 && peca.y >= 0 && peca.x + peca.w <= 1000 && peca.y + peca.h <= base)
            if ("ao lado" in qual) for (peca in pecas) assertTrue("$qual: $peca", peca.x >= RegrasDividida.MAPA)
        }
    }

    @Test
    fun `nenhum botao cai sob o botao da central`() {
        for (modo in ModoPlayer.entries) {
            val lugares = RegrasPlayer.inteiro(modo, true)
            for (peca in listOf(lugares.controles, lugares.volume, lugares.troca)) assertFalse(batem(peca, RegrasMedidas.BOTAO_DA_CENTRAL))
        }
    }

    @Test
    fun `classico tem o mesmo alinhamento da capa com fundo, e ao lado do mapa os botoes nunca mudam de lugar`() {
        for (cheia in listOf(true, false)) {
            assertEquals(RegrasPlayer.inteiro(ModoPlayer.CAPA_E_FUNDO, cheia), RegrasPlayer.inteiro(ModoPlayer.CLASSICO, cheia))
        }
        assertEquals(RegrasPlayer.aoLado(ModoPlayer.CAPA_E_FUNDO), RegrasPlayer.aoLado(ModoPlayer.CLASSICO))
        assertEquals(1, ModoPlayer.entries.map { RegrasPlayer.aoLado(it).run { listOf(progresso, controles, volume, troca) } }.toSet().size)
    }

    @Test
    fun `na central, o toque que cai na quina troca a visualizacao, sem invadir outra peca`() {
        for ((qual, lugares) in todos) {
            if ("baixa" in qual) continue
            val canto = lugares.canto!!
            for ((x, y) in listOf(936 to 46, 946 to 60, 990 to 16, 999 to 0)) assertTrue("$qual: $x,$y", canto.contem(x.toFloat(), y.toFloat()))
            for (peca in lugares.pecas() - lugares.troca) assertFalse("$qual: $peca", batem(canto, peca))
        }
    }

    @Test
    fun `na central, a troca tem lugar para o dedo abaixo da barra do Android`() {
        for (troca in ModoPlayer.entries.flatMap { listOf(RegrasPlayer.aoLado(it).troca, RegrasPlayer.inteiro(it, true).troca) }) {
            assertTrue(troca.y + troca.h / 2 > RegrasPlayer.BARRA_DO_ANDROID)
        }
    }

    @Test
    fun `capa entra inteira, sem esticar`() {
        val espaco = Caixa(604, 74, 376, 172)
        assertEquals(Caixa(706, 74, 172, 172), RegrasPlayer.encaixar(500, 500, espaco))
        assertEquals(Caixa(639, 74, 306, 172), RegrasPlayer.encaixar(1280, 720, espaco))
        assertEquals(Caixa(40, 133, 400, 225), RegrasPlayer.encaixar(320, 180, Caixa(40, 46, 400, 400)))
        assertEquals(espaco, RegrasPlayer.encaixar(0, 0, espaco))
    }

    @Test
    fun `cor vem do matiz que mais pesa, e capa cinza nao da cor`() {
        val vermelho = 0xFFC02020.toInt()
        val azul = 0xFF2040C0.toInt()
        val cinza = 0xFF808080.toInt()
        assertEquals(7, RegrasPlayer.matiz(IntArray(100) { if (it < 60) vermelho else azul }))
        assertEquals(232, RegrasPlayer.matiz(IntArray(100) { if (it < 40) vermelho else azul }))
        assertEquals(7, RegrasPlayer.matiz(IntArray(100) { if (it < 20) vermelho else cinza }))
        assertNull(RegrasPlayer.matiz(IntArray(100) { cinza }))
        assertNull(RegrasPlayer.matiz(IntArray(100) { if (it < 1) vermelho else cinza }))
    }

    @Test
    fun `botao principal se le em qualquer cor de capa`() {
        for (matiz in listOf(null) + (0 until 360)) {
            val tema = RegrasPlayer.tema(matiz)
            assertTrue("$matiz", RegrasTema.contraste(tema.destaque, tema.sobreDestaque) >= 7)
        }
    }

    /** O pior caso: uma capa toda branca atrás do texto. */
    private fun contraste(texto: Int, vararg veus: Float): Double {
        var claro = 255f
        for (veu in veus) claro *= 1 - veu
        val tom = claro.toInt() + 14
        return RegrasTema.contraste(texto, (0xFF shl 24) or (tom shl 16) or (tom shl 8) or tom)
    }

    @Test
    fun `texto se le ate sobre uma capa branca`() {
        val tema = RegrasPlayer.tema(null)
        val lado = RegrasPlayer.aoLado(ModoPlayer.CAPA_CHEIA)
        for (y in lado.nome.y..lado.artista.y + lado.artista.h) {
            assertTrue("$y", contraste(tema.apoio, RegrasPlayer.veu(RegrasPlayer.VEU_AO_LADO, y / 600f)) >= 4.5)
        }
        // As letras da hora e da bateria, no meio da linha do alto.
        val meio = RegrasPlayer.ALTO_AO_LADO.run { y + h / 2 }
        for (y in meio - 18..meio + 18) assertTrue("$y", contraste(tema.apoio, RegrasPlayer.veu(RegrasPlayer.VEU_AO_LADO, y / 600f)) >= 4.5)
        val inteiro = RegrasPlayer.inteiro(ModoPlayer.CAPA_CHEIA, true)
        for (x in 0..inteiro.nome.x + inteiro.nome.w) {
            assertTrue("$x", contraste(tema.apoio, RegrasPlayer.veu(RegrasPlayer.VEU_INTEIRO, x / 1000f)) >= 4.5)
        }
        assertTrue(contraste(tema.apoio, RegrasPlayer.veu(RegrasPlayer.VEU_BORRADO, 0.5f)) >= 4.5)
    }

    @Test
    fun `desfoque espalha sem mudar o tom de uma area lisa`() {
        val liso = IntArray(100) { 0xFF336699.toInt() }
        RegrasPlayer.borrar(liso, 10, 10, 2)
        assertTrue(liso.all { it == 0xFF336699.toInt() })
        val ponto = IntArray(100) { if (it == 55) 0xFFFFFFFF.toInt() else 0xFF000000.toInt() }
        RegrasPlayer.borrar(ponto, 10, 10, 2)
        assertTrue(ponto[55] and 0xFF in 1..60)
        assertTrue(ponto[56] and 0xFF > 0)
    }
}
