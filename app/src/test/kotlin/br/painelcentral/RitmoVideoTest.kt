package br.painelcentral

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RitmoVideoTest {
    private val ritmo = RitmoImagemCompleta()

    private fun pedir(agora: Long, esperando: Boolean = false, pausada: Boolean = false) =
        ritmo.devePedir(agora, esperando, pausada)

    @Test
    fun `pede uma imagem completa por segundo de relogio`() {
        ritmo.enviada(5000)
        assertFalse(pedir(5999))
        assertTrue(pedir(6000))
        ritmo.enviada(6050)
        assertFalse(pedir(7049))
        assertTrue(pedir(7050))
    }

    @Test
    fun `sem resposta do codificador insiste a cada 300 ms`() {
        ritmo.enviada(5000)
        assertTrue(pedir(6000))
        assertFalse(pedir(6299))
        assertTrue(pedir(6300))
    }

    @Test
    fun `esperando imagem completa pede na hora, mas nunca durante a pausa`() {
        ritmo.enviada(5000)
        assertFalse(pedir(5100, esperando = true, pausada = true))
        assertTrue(pedir(5100, esperando = true))
    }

    @Test
    fun `pedir ja nao espera a repeticao`() {
        assertTrue(pedir(5000, esperando = true))
        assertFalse(pedir(5010, esperando = true))
        ritmo.pedirJa()
        assertTrue(pedir(5020, esperando = true))
    }

    @Test
    fun `so um envio parado conta como engasgo`() {
        assertFalse(RitmoImagemCompleta.engasgou(500))
        assertTrue(RitmoImagemCompleta.engasgou(501))
    }

    @Test
    fun `uma tela a 60 quadros sai a no maximo 30 e o ultimo quadro nao se perde`() {
        val limite = LimiteQuadros(30)
        val desenhos = mutableListOf<Long>()
        var agendado: Long? = null
        for (chegada in (0..1000L step 16)) {
            agendado?.takeIf { it <= chegada }?.let { desenhos += it; limite.desenhado(it); agendado = null }
            if (agendado != null) continue
            val espera = limite.espera(chegada)
            if (espera == 0L) { desenhos += chegada; limite.desenhado(chegada) } else agendado = chegada + espera
        }
        agendado?.let { desenhos += it }
        assertTrue("${desenhos.size}", desenhos.size in 28..32)
        assertTrue(desenhos.zipWithNext().all { (a, b) -> b - a >= 33 })
        assertTrue(desenhos.last() >= 992)
    }

    @Test
    fun `quadro isolado sai sem espera`() {
        val limite = LimiteQuadros(30)
        assertEquals(0, limite.espera(10))
        limite.desenhado(10)
        assertEquals(23, limite.espera(20))
        assertEquals(0, limite.espera(500))
    }
}
