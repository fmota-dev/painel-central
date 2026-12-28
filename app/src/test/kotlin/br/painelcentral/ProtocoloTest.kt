package br.painelcentral

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ProtocoloTest {
    private val chave = byteArrayOf(0x11, 0x22, 0x33, 0x44)

    @Test
    fun `monta o SYNC byte a byte como o protocolo documentado`() {
        val b = Protocolo.montar("SYNC", resposta = 0x01020304, tamanhoCampos = 4, chave = chave) { putInt(2) }

        assertEquals(64, b.size)
        assertArrayEquals(byteArrayOf(64, 0, 0, 0), b.copyOfRange(0, 4))
        // "CNYS" (43 4E 59 53) XOR 11 22 33 44
        assertArrayEquals(byteArrayOf(0x52, 0x6C, 0x6A, 0x17), b.copyOfRange(4, 8))
        // 04 03 02 01 XOR chave
        assertArrayEquals(byteArrayOf(0x15, 0x21, 0x31, 0x45), b.copyOfRange(12, 16))
        assertArrayEquals(chave, b.copyOfRange(16, 20))
        // 02 00 00 00 XOR chave
        assertArrayEquals(byteArrayOf(0x13, 0x22, 0x33, 0x44), b.copyOfRange(20, 24))
    }

    @Test
    fun `mensagem longa declara o tamanho e so embaralha ate o byte 63`() {
        val video = ByteArray(1000) { it.toByte() }
        val b = Protocolo.montar("VDAT", tamanhoCampos = 12 + video.size, chave = chave) {
            putInt(1); putInt(90); putInt(video.size); put(video)
        }

        assertEquals(1032, b.size)
        assertArrayEquals(byteArrayOf(0x08, 0x04, 0, 0), b.copyOfRange(0, 4))
        assertArrayEquals(video.copyOfRange(32, 1000), b.copyOfRange(64, 1032))
        val lida = Protocolo.ler(b, 0, b.size)!!
        assertEquals("VDAT", lida.comando)
        assertEquals(90, lida.inteiro(4))
        assertEquals(1000, lida.inteiro(8))
    }

    @Test
    fun `ignora leitura curta ou sem comando valido`() {
        assertNull(Protocolo.ler(ByteArray(63), 0, 63))
        assertNull(Protocolo.ler(ByteArray(64) { 0x7F }, 0, 64))
    }
}
