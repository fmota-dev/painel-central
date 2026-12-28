package br.painelcentral

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.random.Random

/**
 * Formato das mensagens da central (inteiros em little-endian):
 * tamanho(4) comando(4, letras invertidas) seq(4) resposta(4) chave(4) campos...
 *
 * Os bytes 4 a 63 passam por XOR com a chave. Como o lugar da chave vale zero antes do XOR,
 * ela aparece aberta nos bytes 16 a 19. Nenhuma mensagem tem menos de 64 bytes.
 */
object Protocolo {
    const val TAMANHO_MINIMO = 64
    const val INICIO_CAMPOS = 20
    private const val INICIO_EMBARALHADO = 4
    private const val POSICAO_CHAVE = 16

    class Mensagem(val comando: String, val seq: Int, private val bytes: ByteBuffer) {
        fun curto(posicao: Int): Int = bytes.getShort(INICIO_CAMPOS + posicao).toInt()
        fun inteiro(posicao: Int): Int = bytes.getInt(INICIO_CAMPOS + posicao)
        fun byte(posicao: Int): Int = bytes.get(INICIO_CAMPOS + posicao).toInt() and 0xFF
    }

    /** Lê o cabeçalho e os campos curtos. Devolve null se não parecer uma mensagem da central. */
    fun ler(origem: ByteArray, inicio: Int, disponivel: Int): Mensagem? {
        if (disponivel < TAMANHO_MINIMO) return null
        val b = origem.copyOfRange(inicio, inicio + TAMANHO_MINIMO)
        embaralhar(b, b.copyOfRange(POSICAO_CHAVE, POSICAO_CHAVE + 4))
        val comando = String(byteArrayOf(b[7], b[6], b[5], b[4]), Charsets.ISO_8859_1)
        if (!comando.all { it in 'A'..'Z' }) return null
        val buffer = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN)
        return Mensagem(comando, buffer.getInt(8), buffer)
    }

    fun montar(
        comando: String,
        resposta: Int = 0,
        tamanhoCampos: Int,
        chave: ByteArray = Random.nextBytes(4),
        campos: ByteBuffer.() -> Unit,
    ): ByteArray {
        require(comando.length == 4 && chave.size == 4)
        val total = maxOf(TAMANHO_MINIMO, INICIO_CAMPOS + tamanhoCampos)
        val b = ByteBuffer.allocate(total).order(ByteOrder.LITTLE_ENDIAN)
        b.putInt(total)
        for (letra in comando.reversed()) b.put(letra.code.toByte())
        b.putInt(Random.nextInt())
        b.putInt(resposta)
        b.putInt(0)
        b.campos()
        return b.array().also { embaralhar(it, chave) }
    }

    private fun embaralhar(b: ByteArray, chave: ByteArray) {
        for (i in INICIO_EMBARALHADO until TAMANHO_MINIMO) {
            b[i] = (b[i].toInt() xor chave[(i - INICIO_EMBARALHADO) and 3].toInt()).toByte()
        }
    }
}
