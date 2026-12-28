package br.painelcentral

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BateriaTest {
    @Test
    fun `carga vira porcentagem`() {
        assertEquals(CargaCelular(82, true), CargaCelular.de(nivel = 82, escala = 100, carregando = true))
        assertEquals(CargaCelular(50, false), CargaCelular.de(nivel = 100, escala = 200, carregando = false))
    }

    @Test
    fun `sem informacao nao mostra nada`() {
        assertNull(CargaCelular.de(nivel = -1, escala = 100, carregando = false))
        assertNull(CargaCelular.de(nivel = 50, escala = -1, carregando = false))
    }

    @Test
    fun `so avisa carga baixa quando nao esta carregando`() {
        assertTrue(CargaCelular(20, carregando = false).baixa)
        assertFalse(CargaCelular(21, carregando = false).baixa)
        assertFalse(CargaCelular(5, carregando = true).baixa)
    }
}
