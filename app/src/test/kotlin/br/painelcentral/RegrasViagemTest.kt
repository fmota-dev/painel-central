package br.painelcentral

import br.painelcentral.EsperaCabo.Passo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RegrasViagemTest {
    private val minuto = 60_000L
    private val aqui = Lugar(-23.5, -46.6)

    @Test
    fun `cabo fora cala uma vez, espera 10 min e acaba`() {
        val e = EsperaCabo()
        assertEquals(Passo.SEGUE, e.passo(true, 0))
        assertEquals(Passo.CAIU, e.passo(false, minuto))
        assertTrue(e.emPausa)
        assertEquals(Passo.ESPERA, e.passo(false, 11 * minuto - 1))
        assertEquals(Passo.ACABOU, e.passo(false, 11 * minuto))
    }

    @Test
    fun `cabo de volta segue, e outra queda conta do zero`() {
        val e = EsperaCabo()
        e.passo(true, 0)
        e.passo(false, 0)
        assertEquals(Passo.SEGUE, e.passo(true, 9 * minuto))
        assertFalse(e.emPausa)
        assertEquals(Passo.CAIU, e.passo(false, 12 * minuto))
        assertEquals(Passo.ESPERA, e.passo(false, 20 * minuto))
    }

    @Test
    fun `retomada depois de reiniciar espera o cabo mesmo que ele ja tenha saido`() {
        val e = EsperaCabo()
        e.retomando()
        assertEquals(Passo.CAIU, e.passo(false, 0))
        e.esquecer()
        assertEquals("rota nova, começada no celular", Passo.SEGUE, e.passo(false, minuto))
    }

    @Test
    fun `rota so no celular nao espera cabo nenhum`() {
        val e = EsperaCabo()
        for (m in 0..60) assertEquals(Passo.SEGUE, e.passo(false, m * minuto))
        assertFalse(e.emPausa)
        e.passo(true, 61 * minuto)
        assertEquals("com o cabo posto no meio, passa a valer", Passo.CAIU, e.passo(false, 62 * minuto))
    }

    @Test
    fun `a viagem guardada volta igual, e vale por 10 min`() {
        val v = ViagemGuardada(listOf(LugarSalvo("Casa", aqui), LugarSalvo("Posto", null, "z")), 1000)
        assertEquals(v, ViagemGuardada.ler(v.texto()))
        assertTrue(v.vale(1000 + 10 * minuto - 1))
        assertFalse(v.vale(1000 + 10 * minuto))
        assertFalse("relógio atrasado", v.vale(0))
        assertNull(ViagemGuardada.ler("x"))
    }

    @Test
    fun `da busca guarda so o codigo`() {
        assertNull(ViagemGuardada.alvo(Destino("Posto", aqui, "z", proprio = false)).lugar)
        assertEquals(aqui, ViagemGuardada.alvo(Destino("Posto", aqui, "z")).lugar)
    }
}
