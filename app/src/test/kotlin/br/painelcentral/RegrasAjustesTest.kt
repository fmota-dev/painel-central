package br.painelcentral

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RegrasAjustesTest {
    @Test
    fun `menu traz os nove cartoes na ordem combinada`() {
        assertEquals(
            listOf("Tema do painel", "Cor do carro", "Animações", "Imagem", "Bluetooth", "Mensagens", "GPS", "Permissões", "Diagnóstico"),
            RegrasAjustes.cartoes(podeTelaCheia = false, emTelaCheia = false).map { it.nome },
        )
        assertEquals(
            listOf("Tela cheia"), RegrasAjustes.cartoes(podeTelaCheia = true, emTelaCheia = false).drop(9).map { it.nome },
        )
        assertEquals(
            listOf("Tela cheia", "Tamanhos"),
            RegrasAjustes.cartoes(podeTelaCheia = true, emTelaCheia = true).drop(9).map { it.nome },
        )
        assertEquals(
            listOf("Tela cheia", "Depuração USB", "Tamanhos"),
            RegrasAjustes.cartoes(podeTelaCheia = true, emTelaCheia = true, podeDepuracao = true).drop(9).map { it.nome },
        )
        // Ela só serve à tela cheia.
        assertEquals(9, RegrasAjustes.cartoes(podeTelaCheia = false, emTelaCheia = false, podeDepuracao = true).size)
    }

    @Test
    fun `cartoes grandes, dentro da tela e sem se cobrir, com e sem faixas`() {
        // Os nove juntos só existem em tela cheia.
        for ((altura, quantos) in listOf(450, 600).flatMap { a -> (7..8).map { a to it } } + (600 to 9)) {
            val lugares = RegrasAjustes.lugares(quantos, altura)
            assertEquals(quantos, lugares.size)
            for (c in lugares) {
                assertTrue("$altura/$quantos: $c", c.h >= 120 && c.w >= 200)
                assertTrue("$altura/$quantos: $c", c.x >= 0 && c.y >= 80 && c.direita <= 1000 && c.base <= altura)
            }
            for (a in lugares) for (b in lugares) if (a !== b) assertFalse("$a cobre $b", a.cobre(b))
        }
    }

    @Test
    fun `com todos os cartoes o texto cabe na tela do celular e na da central`() {
        for (altura in listOf(450, 600)) for (cartoes in listOf(true, false).flatMap { d -> listOf(RegrasAjustes.cartoes(true, false, d), RegrasAjustes.cartoes(true, true, d)) }) {
            for (c in RegrasAjustes.lugares(cartoes.size, altura)) {
                val precisa = if (RegrasAjustes.deitado(c.h)) 72 else RegrasAjustes.ALTURA_EM_PE
                assertTrue("$altura/${cartoes.size}: $c", c.h >= precisa && c.w >= 200)
            }
        }
        assertTrue("celular", RegrasAjustes.deitado(RegrasAjustes.lugares(9, 450)[0].h))
        assertFalse("central", RegrasAjustes.deitado(RegrasAjustes.lugares(12, 600)[0].h))
        // ao lado do ícone, "Brilho, contraste e cor" precisa de um terço da tela.
        assertTrue(RegrasAjustes.lugares(10, 450).all { it.w >= 300 && it.base <= 450 })
    }

    @Test
    fun `voltar anda um passo de cada vez`() {
        for (opcao in listOf(Vista.TEMAS, Vista.CARRO, Vista.TAMANHOS, Vista.BRILHO, Vista.DIAGNOSTICO)) {
            assertEquals(Vista.AJUSTES, opcao.volta)
        }
        assertEquals(Vista.INICIO, Vista.AJUSTES.volta)
        assertEquals(Vista.INICIO, Vista.PLAYER.volta)
        assertNull(Vista.INICIO.volta)
    }

    @Test
    fun `situacao e botao do alto`() {
        assertEquals("Conecte o cabo na central", RegrasAjustes.situacao(EstadoPainel.SEM_CABO))
        assertEquals("Toque em Começar", RegrasAjustes.situacao(EstadoPainel.SEM_CAPTURA))
        assertEquals("Esperando a central", RegrasAjustes.situacao(EstadoPainel.ESPERANDO))
        assertEquals("Pausado pela central", RegrasAjustes.situacao(EstadoPainel.PAUSADO))
        assertEquals("Enviando a tela", RegrasAjustes.situacao(EstadoPainel.ENVIANDO))
        assertFalse(RegrasAjustes.podeUsarBotao(capturando = false, conectada = false))
        assertTrue(RegrasAjustes.podeUsarBotao(capturando = false, conectada = true))
        // Cabo retirado com a captura ainda ativa: ainda dá para parar.
        assertTrue(RegrasAjustes.podeUsarBotao(capturando = true, conectada = false))
    }

    @Test
    fun `cartao do Bluetooth diz se ha aparelho conectado`() {
        assertEquals("Toque para conectar", RegrasAjustes.detalheBluetooth(false, null))
        assertEquals("Conectado", RegrasAjustes.detalheBluetooth(true, null))
        assertEquals("Conectado: Carro", RegrasAjustes.detalheBluetooth(true, "Carro"))
    }

    @Test
    fun `os ajustes do GPS voltam para onde foram abertos`() {
        assertEquals(Vista.GPS, RegrasAjustes.volta(Vista.AJUSTES_GPS, veioDoGps = true))
        assertEquals(Vista.AJUSTES, RegrasAjustes.volta(Vista.AJUSTES_GPS, veioDoGps = false))
        assertEquals(Vista.INICIO, RegrasAjustes.volta(Vista.GPS, veioDoGps = false))
    }
}
