package br.painelcentral

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CarroTest {
    @Test
    fun `sem cor gravada o carro nasce dourado`() {
        assertEquals(CorCarro.DOURADO, CorCarro.gravada(null))
        assertEquals(CorCarro.DOURADO, CorCarro.gravada("COR_QUE_NAO_EXISTE"))
        assertEquals("Dourado Poente", CorCarro.DOURADO.nome)
    }

    @Test
    fun `cada cor gravada volta igual, e a propria volta como propria`() {
        for (cor in CorCarro.entries) assertEquals(cor, CorCarro.gravada(cor.name))
        assertNull(CorCarro.gravada(CorCarro.PROPRIA))
    }

    @Test
    fun `as sete cores combinadas existem`() {
        assertEquals(
            listOf("Dourado Poente", "Branco", "Prata", "Cinza", "Preto", "Vermelho", "Azul"), CorCarro.entries.map { it.nome },
        )
    }

    @Test
    fun `a cor propria acompanha o matiz`() {
        assertEquals(0xFFBF4040.toInt(), CorCarro.propria(0))
        assertEquals(0xFF4040BF.toInt(), CorCarro.propria(240))
    }

    /** A cor entra só pela imagem da pintura: o que falta nela, como lanterna, vidro e placa, não muda. */
    @Test
    fun `cada posicao do giro tem o carro e a pintura`() {
        val pasta = File("src/main/assets/carro")
        val esperados = (0 until RegrasGiro.QUADROS).flatMap { listOf("%02d.webp".format(it), "%02dp.webp".format(it)) } + "freio.webp"
        assertEquals(esperados.toSet(), pasta.list()!!.toSet())
        assertTrue(pasta.listFiles()!!.all { it.length() > 500 })
    }
}
