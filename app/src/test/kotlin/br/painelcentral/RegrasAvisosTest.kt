package br.painelcentral

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RegrasAvisosTest {
    private val origem = Lugar(-23.5, -46.6)
    private fun p(leste: Double, norte: Double) = Terra.adiante(Terra.adiante(origem, 90.0, leste), 0.0, norte)
    private fun radar(leste: Double, norte: Double, vararg rumos: Int, limite: Int? = 60) = AvisoNaVia(TipoDeAviso.RADAR, p(leste, norte), limite, rumos.toList())
    private fun lombada(leste: Double, norte: Double) = AvisoNaVia(TipoDeAviso.LOMBADA, p(leste, norte), null, listOf(0, 180))
    private val subindo = Caminho(listOf(p(0.0, 0.0), p(0.0, 1000.0), p(0.0, 2000.0)))
    private fun posicao(norte: Double, kmh: Double = 50.0, rumo: Float = 0f) = Posicao(p(0.0, norte), 5f, (kmh / 3.6).toFloat(), rumo, 0)

    @Test
    fun `na rota so entra o da pista e do sentido dela, em ordem`() {
        val meu = radar(3.0, 1500.0, 0)
        val antes = lombada(0.0, 400.0)
        val achados = RegrasAvisos.noCaminho(
            subindo, listOf(meu, antes, radar(12.0, 1200.0, 180), radar(5.0, 900.0, 90, 270), radar(40.0, 1500.0, 0)),
        )
        assertEquals(listOf(antes, meu), achados.map { it.second })
        assertEquals(400.0, achados[0].first, 2.0)
        assertEquals(1500.0, achados[1].first, 2.0)
    }

    @Test
    fun `o radar sem rua conhecida vale perto da pista, e o de cada faixa conta uma vez`() {
        val calcada = radar(20.0, 700.0)
        assertEquals(1, RegrasAvisos.noCaminho(subindo, listOf(calcada, radar(2.0, 710.0, 0))).size)
        assertTrue(RegrasAvisos.noCaminho(subindo, listOf(radar(30.0, 700.0))).isEmpty())
    }

    @Test
    fun `ida e volta pela mesma rua avisa nas duas vezes`() {
        val volta = Caminho((0..100).map { p(0.0, it * 10.0) } + (99 downTo 0).map { p(0.0, it * 10.0) })
        assertEquals(listOf(500.0, 1500.0), RegrasAvisos.noCaminho(volta, listOf(lombada(0.0, 500.0))).map { Math.round(it.first / 10) * 10.0 })
    }

    @Test
    fun `duas lombadas seguidas aparecem as duas`() {
        assertEquals(2, RegrasAvisos.noCaminho(subindo, listOf(lombada(0.0, 500.0), lombada(0.0, 520.0))).size)
    }

    @Test
    fun `radar a 300 m na cidade, a 12 s na estrada e no maximo a 500 m, e lombada a 150 m`() {
        val r = listOf(1500.0 to radar(0.0, 1500.0, 0))
        fun desde(kmh: Double) = (0..1500).first { RegrasAvisos.naRota(r, it.toDouble(), (kmh / 3.6).toFloat()).isNotEmpty() }.let { 1500 - it }
        assertEquals(300, desde(40.0))
        assertEquals(366, desde(110.0))
        assertEquals(500, desde(170.0))
        assertTrue(RegrasAvisos.naRota(r, 1501.0, 10f).isEmpty())
        val l = listOf(1500.0 to lombada(0.0, 1500.0))
        assertTrue(RegrasAvisos.naRota(l, 1349.0, 30f).isEmpty())
        assertEquals(150.0, RegrasAvisos.naRota(l, 1350.0, 30f).single().falta, 0.1)
    }

    @Test
    fun `sem rota avisa so o da frente, na mesma linha e no mesmo sentido`() {
        val meu = radar(5.0, 250.0, 0)
        assertEquals(meu, RegrasAvisos.semRota(listOf(meu), posicao(0.0), 0).single().aviso)
        assertTrue("ja passou", RegrasAvisos.semRota(listOf(meu), posicao(260.0), 0).isEmpty())
        assertTrue("rua do lado", RegrasAvisos.semRota(listOf(radar(60.0, 200.0, 0)), posicao(0.0), 0).isEmpty())
        assertTrue("outra mao", RegrasAvisos.semRota(listOf(radar(10.0, 200.0, 180)), posicao(0.0), 0).isEmpty())
        assertTrue("parado", RegrasAvisos.semRota(listOf(meu), posicao(0.0, kmh = 0.0), 0).isEmpty())
        assertTrue("posicao velha", RegrasAvisos.semRota(listOf(meu), posicao(0.0), 5_000).isEmpty())
    }

    @Test
    fun `acima do limite so com mais de 3 por hora de sobra`() {
        assertFalse(RegrasAvisos.passou(63, 60))
        assertTrue(RegrasAvisos.passou(64, 60))
        assertFalse(RegrasAvisos.passou(200, null))
        assertFalse(RegrasAvisos.passou(null, 60))
    }

    @Test
    fun `a voz diz o radar uma vez, e a curva vem antes`() {
        val r = radar(0.0, 1000.0, 0)
        val l = LocutorDeRadar()
        val dura = { _: String -> 2.5 }
        assertNull("voz ocupada", l.passo(0, AvisoAFrente(r, 300.0), 11f, null, false, dura))
        assertNull("curva logo ali", l.passo(0, AvisoAFrente(r, 300.0), 11f, 120.0, true, dura))
        assertEquals("Em trezentos metros, radar de sessenta.", l.passo(0, AvisoAFrente(r, 300.0), 11f, null, true, dura))
        assertNull("uma vez so", l.passo(1_000, AvisoAFrente(r, 280.0), 11f, null, true, dura))
        assertEquals("na volta, de novo", "Em trezentos metros, radar de sessenta.", l.passo(130_000, AvisoAFrente(r, 300.0), 11f, null, true, dura))
        assertNull("acabaria depois dele", l.passo(0, AvisoAFrente(radar(0.0, 0.0), 25.0), 11f, null, true, dura))
        assertNull("lombada nao fala", l.passo(0, AvisoAFrente(lombada(0.0, 0.0), 100.0), 11f, null, true, dura))
    }

    @Test
    fun `limite que nao foi gravado sai sem o numero`() {
        assertEquals("Em duzentos metros, radar.", Frases.radar(70, 200))
        assertEquals("Radar de cem.", Frases.radar(100, null))
        for (l in listOf(null, 30, 70, 110)) for (d in listOf(null, 100, 250, 600)) assertTrue(Frases.radar(l, d) in Frases.gravadas())
    }

    /** A lista vem vazia no projeto (`docs/GPS.md`); gerada, tem de estar inteira. */
    @Test
    fun `cada linha da lista do app e um aviso valido`() {
        val linhas = File("src/main/assets/avisos.tsv").readLines().filter { it.isNotBlank() }
        val lista = RegrasAvisos.ler(linhas.asSequence())
        assertEquals(linhas.size, lista.size)
        assertTrue(lista.all { it.rumos.all { r -> r in 0..359 } })
        assertTrue("lombada fora de rua nenhuma", lista.none { it.tipo == TipoDeAviso.LOMBADA && it.rumos.isEmpty() })
    }

    @Test
    fun `le radar e lombada como o gerador escreve`() {
        val (r, l) = RegrasAvisos.ler(sequenceOf("R\t-23.500000\t-46.500000\t60\t0,180", "L\t-23.600000\t-46.400000\t\t78"))
        assertEquals(TipoDeAviso.RADAR, r.tipo)
        assertEquals(Lugar(-23.5, -46.5), r.lugar)
        assertEquals(listOf(0, 180), r.rumos)
        assertEquals(TipoDeAviso.LOMBADA, l.tipo)
        assertEquals(listOf(78), l.rumos)
    }

    @Test
    fun `lombada antes do radar nao o esconde`() {
        val r = radar(0.0, 1000.0, 0)
        val l = lombada(0.0, 900.0)
        val naRota = RegrasAvisos.naRota(listOf(700.0 to lombada(0.0, 700.0), 900.0 to l, 1000.0 to r), 760.0, 16f)
        assertEquals(listOf(l, r), naRota.map { it.aviso })
        assertEquals(240.0, naRota[1].falta, 0.1)
        assertEquals(listOf(l, r), RegrasAvisos.semRota(listOf(r, l), posicao(760.0), 0).map { it.aviso })
    }

    @Test
    fun `sem rota, na estrada, avisa do radar a 12 s`() {
        assertEquals(1, RegrasAvisos.semRota(listOf(radar(0.0, 360.0, 0)), posicao(0.0, kmh = 110.0), 0).size)
        assertTrue(RegrasAvisos.semRota(listOf(radar(0.0, 375.0, 0)), posicao(0.0, kmh = 110.0), 0).isEmpty())
    }

    @Test
    fun `ida e volta curta, com poucos pontos, avisa nas duas vezes`() {
        val volta = Caminho(listOf(p(0.0, 0.0), p(0.0, 500.0), p(8.0, 500.0), p(8.0, 0.0)))
        assertEquals(listOf(250.0, 760.0), RegrasAvisos.noCaminho(volta, listOf(lombada(4.0, 250.0))).map { Math.round(it.first / 10) * 10.0 })
    }

    @Test
    fun `o radar espera a frase da curva que sairia por cima dele`() {
        val frente = AvisoAFrente(radar(0.0, 0.0, 0), 295.0)
        val dura = { _: String -> 2.5 }
        assertNull(LocutorDeRadar().passo(0, frente, 11f, 310.0, true, dura))
        assertEquals("Em trezentos metros, radar de sessenta.", LocutorDeRadar().passo(0, frente, 11f, 280.0, true, dura))
        assertNull("na estrada o aviso da curva sai a 1 km", LocutorDeRadar().passo(0, frente, 28f, 1050.0, true, dura))
    }
}
