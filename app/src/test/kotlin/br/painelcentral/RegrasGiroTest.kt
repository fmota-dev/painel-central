package br.painelcentral

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RegrasGiroTest {
    private fun GiroDoCarro.mover(larguras: Float, agora: Long): Long? {
        pegar(0f)
        arrastar(larguras)
        return passo(agora, true)
    }

    @Test
    fun `cada cinco graus e uma posicao, e a volta fecha`() {
        assertEquals(0, RegrasGiro.quadro(2.4f))
        assertEquals(1, RegrasGiro.quadro(5f))
        assertEquals(71, RegrasGiro.quadro(-5f))
        assertEquals(36, RegrasGiro.quadro(180f))
        assertEquals(0, RegrasGiro.quadro(359f))
    }

    @Test
    fun `o carro acompanha o dedo nos dois sentidos, a volta inteira`() {
        val direita = GiroDoCarro().apply { mover(45 / 190f, 0) }
        assertEquals(9, direita.quadro)
        val esquerda = GiroDoCarro().apply { mover(-45 / 190f, 0) }
        assertEquals(63, esquerda.quadro)
        val volta = GiroDoCarro()
        val vistos = (1..72).map {
            volta.mover(5 / 190f, it * 67L)
            volta.quadro
        }
        assertEquals((1..71) + 0, vistos)
    }

    @Test
    fun `entre um passo e outro o dedo nao muda a posicao`() {
        val giro = GiroDoCarro()
        giro.pegar(0f)
        repeat(20) { giro.arrastar(it / 40f) }
        assertEquals(0, giro.quadro)
        assertEquals(RegrasPista.PASSO_MS, giro.passo(0, true))
        assertFalse(giro.deCostas)
    }

    @Test
    fun `solto, fica onde parou por 5 s e volta pelo lado mais curto`() {
        val giro = GiroDoCarro().apply { mover(-100 / 190f, 1000) }
        giro.soltar(1000)
        assertEquals("sem redesenhar à toa", 4933L, giro.passo(1067, true))
        assertEquals(52, giro.quadro)
        val volta = generateSequence(6000L) { it + 67 }.map { giro.passo(it, true) to giro.quadro }.takeWhile { it.first != null }.toList()
        assertTrue("$volta", volta.size in 5..40)
        assertTrue("não passa pela frente", volta.all { it.second in 52..71 })
        assertTrue(giro.deCostas)
        assertNull(giro.passo(20_000, true))
    }

    @Test
    fun `a volta nao da salto, nem no primeiro passo depois da espera`() {
        for (larguras in listOf(170 / 190f, -170 / 190f)) {
            val giro = GiroDoCarro().apply { mover(larguras, 0) }
            giro.soltar(0)
            var antes = giro.quadro
            var agora = 5000L
            while (!giro.deCostas) {
                giro.passo(agora, true)
                val pulo = Math.floorMod(giro.quadro - antes, 72).let { minOf(it, 72 - it) }
                assertTrue("$antes para ${giro.quadro}", pulo <= 4)
                antes = giro.quadro
                agora += 67
            }
            assertTrue("volta em até 2 s", agora <= 7000)
        }
    }

    @Test
    fun `durante a entrada o carro nao gira`() {
        assertFalse(RegrasGiro.aceitaDedo(RegrasPista.entrada(-0.5f)))
        assertFalse(RegrasGiro.aceitaDedo(RegrasPista.entrada(0.6f)))
        assertTrue(RegrasGiro.aceitaDedo(RegrasPista.entrada(1.6f)))
    }

    @Test
    fun `com o dedo parado no carro ele nao volta, e um toque novo recomeca os 5 s`() {
        val giro = GiroDoCarro().apply { mover(0.5f, 0) }
        assertEquals(RegrasPista.PASSO_MS, giro.passo(60_000, true))
        assertEquals(19, giro.quadro)
        giro.soltar(60_000)
        giro.passo(64_000, true)
        giro.pegar(0f)
        giro.soltar(64_500)
        giro.passo(69_000, true)
        assertEquals(19, giro.quadro)
    }

    @Test
    fun `sem animacoes volta de uma vez`() {
        val giro = GiroDoCarro().apply { mover(0.9f, 0) }
        giro.soltar(0)
        assertNull(giro.passo(5000, false))
        assertTrue(giro.deCostas)
    }

    @Test
    fun `a cor entra pela pintura e o brilho se soma a ela`() {
        val m = RegrasGiro.matriz(0xFF804020.toInt())
        fun canal(linha: Int, cor: Float, brilho: Float) = m[linha * 5] * cor + m[linha * 5 + 1] * brilho
        assertEquals(128 / 255f * 0.5f + 0.1f, canal(0, 0.5f, 0.1f), 0.001f)
        assertEquals(64 / 255f * 0.5f + 0.1f, canal(1, 0.5f, 0.1f), 0.001f)
        assertEquals(32 / 255f * 0.5f + 0.1f, canal(2, 0.5f, 0.1f), 0.001f)
        assertEquals("a transparência não muda", listOf(0f, 0f, 0f, 1f, 0f), m.slice(15..19))
    }
}
