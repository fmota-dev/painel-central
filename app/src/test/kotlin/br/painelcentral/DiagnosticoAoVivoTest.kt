package br.painelcentral

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DiagnosticoAoVivoTest {
    private val chave = "aB3_-".repeat(6)

    @Test
    fun `aceita so o endereco do tunel com chave`() {
        val certo = "https://um-dois-tres.trycloudflare.com/$chave"
        assertEquals(certo, DiagnosticoAoVivo.enderecoValido("  $certo\n"))
        // Formato visto em 2026-12-24, com a região no meio.
        val regiao = "https://um-dois.z1.trycloudflare.com/$chave"
        assertEquals(regiao, DiagnosticoAoVivo.enderecoValido(regiao))
        for (errado in listOf(
            "", "oi", "https://trycloudflare.com/$chave", "https://um.z1.trycloudflare.com.outro.com/$chave", "http://um.trycloudflare.com/$chave", "https://um.trycloudflare.com/curta",
            "https://um.trycloudflare.com.outro.com/$chave", "https://outro.com/$chave", "$certo?x=1",
        )) assertNull(errado, DiagnosticoAoVivo.enderecoValido(errado))
    }

    @Test
    fun `copia uma imagem por vez, a cada dois segundos`() {
        val ritmo = RitmoCopia()
        assertTrue(ritmo.podeCopiar(1000))
        // A primeira ainda está sendo enviada.
        assertFalse(ritmo.podeCopiar(9000))
        ritmo.enviada()
        assertTrue(ritmo.podeCopiar(9000))
        ritmo.enviada()
        assertFalse(ritmo.podeCopiar(10_999))
        assertTrue(ritmo.podeCopiar(11_000))
    }

    @Test
    fun `desligado nao copia nada`() = assertFalse(DiagnosticoAoVivo.querImagem(1000))

    @Test
    fun `linha so sai da fila depois de confirmada`() {
        val fila = FilaDiagnostico()
        listOf("a", "b", "c").forEach(fila::por)
        val lote = fila.lote(2)
        assertEquals(listOf("a", "b"), lote)
        assertEquals(listOf("a", "b", "c"), fila.lote())
        fila.confirmar(lote)
        assertEquals(listOf("c"), fila.lote())
    }

    @Test
    fun `cheia descarta as antigas e confirmar nao tira as novas`() {
        val fila = FilaDiagnostico(maximo = 3)
        listOf("a", "b", "c").forEach(fila::por)
        val lote = fila.lote(2)
        fila.por("d")
        fila.confirmar(lote)
        assertEquals(listOf("c", "d"), fila.lote())
    }
}
