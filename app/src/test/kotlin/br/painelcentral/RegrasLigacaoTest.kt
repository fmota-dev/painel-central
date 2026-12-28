package br.painelcentral

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RegrasLigacaoTest {
    private val tocando = Chamada(1, EstadoChamada.TOCANDO, "84 99999-0000")

    @Test
    fun `com o olho aberto mostra o nome e o numero que houver`() {
        assertEquals("Teste" to "84 99999-0000", tocando.copy(nome = "Teste").linhas(aberta = true))
        assertEquals("84 99999-0000" to "Ligação recebida", tocando.linhas(aberta = true))
        assertEquals("Número desconhecido" to "Ligação recebida", tocando.copy(numero = null).linhas(aberta = true))
    }

    @Test
    fun `oculta, a faixa nao diz nem o nome nem o numero`() {
        assertEquals("Ligação recebida" to "Toque no olho", tocando.copy(nome = "Teste").linhas(aberta = false))
    }

    @Test
    fun `sem chamada nao ha faixa, e a que toca vem antes`() {
        assertNull(RegrasLigacao.escolher(emptyList()))
        val ativa = Chamada(2, EstadoChamada.ATIVA, null)
        assertEquals(ativa, RegrasLigacao.escolher(listOf(ativa)))
        assertEquals(tocando, RegrasLigacao.escolher(listOf(ativa, tocando)))
        // Recusada a segunda, volta a primeira; acabada a segunda, a que esperava.
        val espera = Chamada(3, EstadoChamada.ESPERA, null)
        assertEquals(ativa, RegrasLigacao.escolher(listOf(espera, ativa)))
        assertEquals(espera, RegrasLigacao.escolher(listOf(espera)))
        val chamando = Chamada(4, EstadoChamada.CHAMANDO, null)
        assertEquals(chamando, RegrasLigacao.escolher(listOf(espera, chamando)))
    }

    @Test
    fun `tocando atende dos dois jeitos ou recusa, e em ligacao so desliga e muda o som`() {
        assertEquals(listOf("Viva-voz", "No celular", "Recusar"), RegrasLigacao.botoes(EstadoChamada.TOCANDO).map { it.texto })
        for (estado in listOf(EstadoChamada.CHAMANDO, EstadoChamada.ATIVA)) {
            assertEquals(listOf("Viva-voz", "Desligar"), RegrasLigacao.botoes(estado).map { it.texto })
        }
        assertEquals(listOf("Retomar", "Desligar"), RegrasLigacao.botoes(EstadoChamada.ESPERA).map { it.texto })
    }

    @Test
    fun `a faixa nao cobre a curva, o mapa nem o botao da central`() {
        for (quantos in 2..3) {
            assertTrue(RegrasLigacao.medidas(false, quantos).lugar.y >= 300)
            assertTrue(RegrasLigacao.medidas(true, quantos).lugar.x >= RegrasDividida.MAPA)
            for (dividida in listOf(false, true)) {
                val medidas = RegrasLigacao.medidas(dividida, quantos)
                assertFalse(medidas.lugar.cobre(RegrasMedidas.BOTAO_DA_CENTRAL))
                assertTrue(medidas.lugar.direita <= 1000 && medidas.lugar.base <= 600)
                assertEquals(quantos, medidas.botoes.size)
                assertTrue((medidas.botoes + medidas.olho).all { it.h >= 76 && it.w >= 76 })
                val pecas = medidas.botoes + medidas.nome + medidas.estado + medidas.olho
                assertTrue(pecas.all { it.x >= 0 && it.y >= 0 && it.direita <= medidas.lugar.w && it.base <= medidas.lugar.h })
                for ((i, a) in pecas.withIndex()) assertTrue(pecas.drop(i + 1).none(a::cobre))
            }
        }
    }

    @Test
    fun `toque no primeiro segundo nao vale, nem o que desceu antes da faixa`() {
        assertFalse(RegrasLigacao.valeToque(desceu = 5_999, botoesDesde = 5_000))
        assertTrue(RegrasLigacao.valeToque(desceu = 6_000, botoesDesde = 5_000))
        assertFalse(RegrasLigacao.valeToque(desceu = 4_000, botoesDesde = 5_000))
    }

    @Test
    fun `em espera, a segunda linha diz, com nome ou sem`() {
        val espera = tocando.copy(estado = EstadoChamada.ESPERA)
        assertEquals("Teste" to "Em espera · 84 99999-0000", espera.copy(nome = "Teste").linhas(aberta = true))
        assertEquals("84 99999-0000" to "Em espera", espera.linhas(aberta = true))
    }

    @Test
    fun `o Telefone sai da central quando a chamada chega ou muda, e ao voltar dele`() {
        assertTrue(RegrasLigacao.tirarTelefone(desdeMudanca = 0, voltouDele = false))
        assertTrue(RegrasLigacao.tirarTelefone(desdeMudanca = 5_000, voltouDele = false))
        assertFalse(RegrasLigacao.tirarTelefone(desdeMudanca = 5_001, voltouDele = false))
        assertFalse(RegrasLigacao.tirarTelefone(desdeMudanca = null, voltouDele = false))
        assertTrue(RegrasLigacao.tirarTelefone(desdeMudanca = null, voltouDele = true))
    }

    @Test
    fun `toque, ligacao e conversa de outro app contam como chamada`() {
        assertFalse(RegrasLigacao.emChamada(0))
        for (modo in 1..3) assertTrue(RegrasLigacao.emChamada(modo))
    }

    @Test
    fun `so conta chamada do telefone`() {
        assertTrue(RegrasLigacao.conta(deOutroApp = false, dentroDeConferencia = false))
        assertFalse(RegrasLigacao.conta(deOutroApp = true, dentroDeConferencia = false))
        assertFalse(RegrasLigacao.conta(deOutroApp = false, dentroDeConferencia = true))
    }

    @Test
    fun `o registro diz so o estado`() {
        assertEquals("Ligação: Ligação recebida", RegrasLigacao.linha(EstadoChamada.TOCANDO))
        assertEquals("Ligação: Encerrada", RegrasLigacao.linha(null))
    }

    @Test
    fun `nome e numero expostos na faixa e no Telefone`() {
        assertTrue(RegrasLigacao.exposto(faixa = true, aberto = Atalho.WAZE, painelNaFrente = true))
        assertTrue(RegrasLigacao.exposto(faixa = false, aberto = Atalho.TELEFONE, painelNaFrente = false))
        assertFalse(RegrasLigacao.exposto(faixa = false, aberto = Atalho.TELEFONE, painelNaFrente = true))
        assertFalse(RegrasLigacao.exposto(faixa = false, aberto = Atalho.WAZE, painelNaFrente = false))
        assertFalse(RegrasLigacao.exposto(faixa = false, aberto = null, painelNaFrente = false))
    }

    @Test
    fun `a copia para enquanto exposto e por mais um segundo`() {
        val sigilo = Sigilo()
        assertTrue(sigilo.podeCopiar(0))
        sigilo.mudar(100, true)
        assertFalse(sigilo.podeCopiar(100))
        assertFalse(sigilo.podeCopiar(90_000))
        sigilo.mudar(90_000, false)
        sigilo.mudar(90_500, false)
        assertFalse(sigilo.podeCopiar(90_999))
        assertTrue(sigilo.podeCopiar(91_000))
    }
}
