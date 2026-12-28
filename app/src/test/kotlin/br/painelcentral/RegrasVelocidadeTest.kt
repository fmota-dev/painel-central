package br.painelcentral

import org.junit.Assert.assertEquals
import org.junit.Test

class RegrasVelocidadeTest {
    @Test
    fun `mostra km por hora inteiros e zero parado`() {
        assertEquals("62", RegrasVelocidade.texto(17.2f, 0))
        assertEquals("110", RegrasVelocidade.texto(30.56f, 1000))
        assertEquals("0", RegrasVelocidade.texto(0.5f, 0))
        assertEquals("3", RegrasVelocidade.texto(0.84f, 0))
    }

    @Test
    fun `medida velha ou ausente vira traco`() {
        assertEquals("17", RegrasVelocidade.texto(4.72f, 4000))
        assertEquals("–", RegrasVelocidade.texto(4.72f, 4001))
        assertEquals("–", RegrasVelocidade.texto(null, 0))
    }

    @Test
    fun `legenda diz o que falta`() {
        assertEquals("Toque para ligar", RegrasVelocidade.legenda(permitida = false, ligada = true))
        assertEquals("Ligue a localização", RegrasVelocidade.legenda(permitida = true, ligada = false))
        assertEquals("km/h", RegrasVelocidade.legenda(permitida = true, ligada = true))
    }
}
