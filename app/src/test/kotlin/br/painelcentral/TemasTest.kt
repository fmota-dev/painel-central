package br.painelcentral

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TemasTest {
    private fun conferir(nome: String, t: Tema) {
        for (fundo in listOf(t.topo, t.base)) {
            assertTrue("$nome texto", RegrasTema.contraste(t.texto, fundo) >= 4.5)
            assertTrue("$nome apoio", RegrasTema.contraste(t.apoio, fundo) >= 4.5)
        }
        assertTrue("$nome botao", RegrasTema.contraste(t.sobreDestaque, t.destaque) >= 4.5)
    }

    @Test
    fun `temas prontos sao legiveis`() = TemaPronto.entries.forEach { conferir(it.nome, it.tema) }

    @Test
    fun `cor propria e legivel em qualquer matiz`() {
        for (fundo in 0..360) conferir("fundo $fundo", RegrasTema.proprio(fundo, 180))
        for (destaque in 0..360) for (fundo in 0..360 step 30) conferir("destaque $destaque", RegrasTema.proprio(fundo, destaque))
    }

    @Test
    fun `converte matiz em cor`() {
        assertEquals(0xFFFF0000.toInt(), RegrasTema.hsl(0, 1f, 0.5f))
        assertEquals(0xFF00FF00.toInt(), RegrasTema.hsl(120, 1f, 0.5f))
        assertEquals(0xFF0000FF.toInt(), RegrasTema.hsl(240, 1f, 0.5f))
        assertEquals(RegrasTema.hsl(0, 1f, 0.5f), RegrasTema.hsl(360, 1f, 0.5f))
        assertEquals(21.0, RegrasTema.contraste(0xFFFFFFFF.toInt(), 0xFF000000.toInt()), 0.01)
    }

    @Test
    fun `automatico separa o tema do dia e o da noite`() {
        assertEquals(Quando.DIA, RegrasTema.quando(automatico = true, noite = false))
        assertEquals(Quando.NOITE, RegrasTema.quando(automatico = true, noite = true))
        assertEquals(Quando.SEMPRE, RegrasTema.quando(automatico = false, noite = false))
        assertEquals(Quando.SEMPRE, RegrasTema.quando(automatico = false, noite = true))
    }
}
