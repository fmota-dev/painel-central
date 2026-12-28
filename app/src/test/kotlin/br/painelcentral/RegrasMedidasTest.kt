package br.painelcentral

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RegrasMedidasTest {
    private val passos = Tamanhos.MENOR..Tamanhos.MAIOR step Tamanhos.PASSO

    private fun conferir(quais: String, m: MedidasInicio) {
        val tela = Caixa(0, 0, 1000, m.altura)
        val barra = Caixa(0, m.altura - m.barra, 1000, m.barra)
        val fixas = mapOf(
            "hora" to m.hora, "dia" to m.dia, "data" to m.data, "volume" to m.volume, "visor" to m.visor, "capa" to m.capa,
            "nome" to m.nome, "artista" to m.artista, "controles" to m.controles, "barra" to barra,
        )
        for (centro in listOf(mapOf("carro" to m.carro), mapOf("carro menor" to m.carroMenor, "aviso" to m.aviso))) {
            val pecas = (fixas + centro).toList()
            for ((i, a) in pecas.withIndex()) {
                assertTrue("$quais: ${a.first} vazia ${a.second}", a.second.w > 0 && a.second.h > 0)
                assertTrue("$quais: ${a.first} fora da tela ${a.second}", a.second.dentroDe(tela))
                for (b in pecas.drop(i + 1)) assertTrue("$quais: ${a.first} ${a.second} cobre ${b.first} ${b.second}", !a.second.cobre(b.second))
            }
        }
        assertTrue("$quais: velocidade fora do visor", m.velocidade.dentroDe(m.visor) && m.unidade.dentroDe(m.visor))
        assertTrue("$quais: velocidade cobre a unidade", !m.velocidade.cobre(m.unidade))
        assertTrue("$quais: toque da capa cobre os botões", !m.musica.cobre(m.controles))
    }

    private fun Caixa.dentroDe(o: Caixa) = x >= o.x && y >= o.y && direita <= o.direita && base <= o.base

    @Test
    fun `no tamanho ideal as pecas tem as medidas do plano`() {
        val m = RegrasMedidas.cheia(Tamanhos())
        assertEquals(600, m.altura)
        assertTrue(m.volume.h >= 92 && m.controles.h >= 92)
        assertTrue(m.barra >= 132)
        assertEquals(150, m.fonteVelocidade)
        assertEquals(380, m.carro.w)
    }

    @Test
    fun `em nenhuma combinacao uma peca cobre outra ou sai da tela`() {
        conferir("com faixas", RegrasMedidas.comFaixas)
        for (v in passos) for (c in passos) for (m in passos) for (b in passos) {
            val t = Tamanhos(v, c, m, b)
            conferir(t.toString(), RegrasMedidas.cheia(t))
        }
    }

    @Test
    fun `aumentar um tamanho nunca diminui a propria peca`() {
        val pecas = listOf<Pair<(Tamanhos, Int) -> Tamanhos, (MedidasInicio) -> Int>>(
            { t: Tamanhos, n: Int -> t.copy(velocidade = n) } to { it.visor.h },
            { t: Tamanhos, n: Int -> t.copy(carro = n) } to { it.carro.w },
            { t: Tamanhos, n: Int -> t.copy(musica = n) } to { it.controles.h },
            { t: Tamanhos, n: Int -> t.copy(botoes = n) } to { it.barra },
        )
        for (outras in listOf(70, 100, 125)) for ((mudar, medir) in pecas) {
            val base = Tamanhos(outras, outras, outras, outras)
            val medidas = passos.map { medir(RegrasMedidas.cheia(mudar(base, it))) }
            assertEquals(medidas.sorted(), medidas)
            assertTrue("do menor ao maior tem de dar para ver: $medidas", medidas.last() > medidas.first() * 1.2)
        }
    }

    @Test
    fun `do ideal, cada controle ainda aumenta a sua peca`() {
        val ideal = RegrasMedidas.cheia(Tamanhos())
        assertTrue(RegrasMedidas.cheia(Tamanhos(velocidade = 125)).fonteVelocidade > ideal.fonteVelocidade)
        assertTrue(RegrasMedidas.cheia(Tamanhos(carro = 125)).carro.w > ideal.carro.w)
        assertTrue(RegrasMedidas.cheia(Tamanhos(musica = 125)).controles.h > ideal.controles.h)
        assertTrue(RegrasMedidas.cheia(Tamanhos(botoes = 125)).volume.h > ideal.volume.h)
    }

    @Test
    fun `valor gravado fora do limite volta para dentro`() {
        assertEquals(Tamanhos(70, 125, 100, 70), Tamanhos(0, 900, 100, -5).ajustados())
    }

    @Test
    fun `so a tela na proporcao da central usa o desenho alto`() {
        assertEquals(600, RegrasMedidas.alturaPara(1800, 1080))
        assertEquals(600, RegrasMedidas.alturaPara(1714, 1080))
        assertEquals(450, RegrasMedidas.alturaPara(2400, 1080))
        assertEquals(450, RegrasMedidas.alturaPara(1920, 1080))
    }

    @Test
    fun `nada que se toca fica no botao da central`() {
        val dela = RegrasMedidas.BOTAO_DA_CENTRAL
        assertTrue(RegrasMedidas.CANTO_LIVRE >= dela.direita)
        for (b in passos) {
            val v = RegrasMedidas.cheia(Tamanhos(botoes = b)).volume
            assertTrue("botões em $b", !dela.contem(v.x + v.h / 2f, v.y + v.h / 2f))
        }
    }

    @Test
    fun `no padrao a velocidade encolhe e o carro cresce`() {
        val ideal = RegrasMedidas.cheia(Tamanhos())
        val padrao = RegrasMedidas.cheia(Tamanhos.PADRAO)
        assertTrue(padrao.fonteVelocidade < ideal.fonteVelocidade)
        assertTrue("${ideal.carro.w} para ${padrao.carro.w}", padrao.carro.w > ideal.carro.w)
    }
}
