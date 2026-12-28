package br.painelcentral

import java.io.DataInputStream
import java.io.IOException
import java.io.InputStream
import java.math.BigInteger
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Base64

/** Mensagem da depuração do Android: cabeçalho de 24 bytes e o conteúdo. Formato: protocol.md do adb, na AOSP. */
class MensagemAdb(val comando: Int, val arg0: Int, val arg1: Int, val conteudo: ByteArray = ByteArray(0)) {
    fun bytes(): ByteArray = ByteBuffer.allocate(CABECALHO + conteudo.size).order(ByteOrder.LITTLE_ENDIAN)
        .putInt(comando).putInt(arg0).putInt(arg1).putInt(conteudo.size)
        // Apesar do nome no protocolo, é a soma dos bytes.
        .putInt(conteudo.sumOf { it.toInt() and 0xFF }).putInt(comando.inv())
        .put(conteudo).array()

    companion object {
        const val CABECALHO = 24
        const val MAXIMO = 256 * 1024

        const val CONECTAR = 0x4e584e43
        const val AUTENTICAR = 0x48545541
        const val CIFRAR = 0x534c5453
        const val ABRIR = 0x4e45504f
        const val PRONTO = 0x59414b4f
        const val FECHAR = 0x45534c43
        const val ESCREVER = 0x45545257

        fun ler(entrada: InputStream): MensagemAdb {
            val dados = DataInputStream(entrada)
            val cabecalho = ByteBuffer.wrap(ByteArray(CABECALHO).also(dados::readFully)).order(ByteOrder.LITTLE_ENDIAN)
            val comando = cabecalho.int
            val arg0 = cabecalho.int
            val arg1 = cabecalho.int
            val tamanho = cabecalho.int
            cabecalho.int
            if (cabecalho.int != comando.inv() || tamanho !in 0..MAXIMO) throw IOException("não é a depuração do Android")
            return MensagemAdb(comando, arg0, arg1, ByteArray(tamanho).also(dados::readFully))
        }
    }
}

object RegrasAdb {
    private const val BITS = 2048

    /** Começo de uma assinatura PKCS#1 de SHA-1: o desafio de 20 bytes entra no lugar do resumo. */
    private val SHA1 = byteArrayOf(0x30, 0x21, 0x30, 0x09, 0x06, 0x05, 0x2b, 0x0e, 0x03, 0x02, 0x1a, 0x05, 0x00, 0x04, 0x14)

    fun paraAssinar(desafio: ByteArray): ByteArray {
        if (desafio.size != 20) throw IOException("desafio de ${desafio.size} bytes")
        return SHA1 + desafio
    }

    /** Chave pública no formato que a depuração guarda, em uma linha, terminada em zero. */
    fun chavePublica(modulo: BigInteger, expoente: BigInteger, nome: String): ByteArray {
        val palavra = BigInteger.ONE.shiftLeft(32)
        val dados = ByteBuffer.allocate(4 + 4 + BITS / 8 * 2 + 4).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(BITS / 32)
            .putInt(palavra.subtract(modulo.modInverse(palavra)).toInt())
            .put(invertido(modulo))
            .put(invertido(BigInteger.ONE.shiftLeft(BITS * 2).mod(modulo)))
            .putInt(expoente.toInt())
        return "${Base64.getEncoder().encodeToString(dados.array())} $nome\u0000".toByteArray()
    }

    private fun invertido(numero: BigInteger): ByteArray {
        val direto = numero.toByteArray().reversedArray()
        return direto.copyOf(BITS / 8)
    }

    /** A porta some por um instante quando a depuração reinicia, e demora a atender com o celular ocupado, como ao atualizar o app. */
    fun valeInsistir(falha: java.io.IOException) = falha is java.net.ConnectException || falha is java.net.SocketTimeoutException

    /** Liga o ajudante a partir do APK instalado; o mesmo que `ferramentas/ligar-ajudante.ps1` faz pelo PC. */
    fun comandoLigar(apk: String): String {
        require(Regex("[\\w/.=~+-]+").matches(apk)) { "caminho inesperado" }
        return "pkill -f '^painel-ajudante'; CLASSPATH=$apk setsid app_process /system/bin --nice-name=painel-ajudante " +
            "br.painelcentral.ProcessoAjudante >/data/local/tmp/painel-ajudante.log 2>&1 </dev/null & sleep 0.2"
    }
}
