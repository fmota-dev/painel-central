package br.painelcentral

data class PedidoVideo(val largura: Int, val altura: Int, val bitrate: Int)

/** Conversa com a central, sem depender do Android: recebe bytes, responde bytes e avisa eventos. */
class Dialogo(
    private val informar: (PedidoVideo) -> TelaInformada,
    private val enviar: (ByteArray) -> Unit,
    private val eventos: Eventos,
) {
    interface Eventos {
        fun aoPedirVideo(pedido: PedidoVideo)
        fun aoPausar(pausado: Boolean)
        fun aoRegistrar(texto: String)
    }

    private val jaVistos = mutableSetOf<String>()

    /** Trata uma leitura do cabo, que pode trazer mais de uma mensagem. */
    fun receber(dados: ByteArray, quantidade: Int) {
        var i = 0
        while (quantidade - i >= 4) {
            val tamanho = tamanhoEm(dados, i)
            if (tamanho == 0) {
                enviar(ByteArray(4))
                i += 4
                continue
            }
            val mensagem = Protocolo.ler(dados, i, quantidade - i)
            if (mensagem == null) {
                registrarUmaVez("Leitura não reconhecida: ${hexadecimal(dados, i, quantidade)}")
                return
            }
            tratar(mensagem)
            if (tamanho < Protocolo.TAMANHO_MINIMO || tamanho > quantidade - i) return
            i += tamanho
        }
    }

    private fun tratar(m: Protocolo.Mensagem) {
        when (m.comando) {
            "SYNC" -> {
                enviar(Protocolo.montar("SYNC", m.seq, 4) { putInt(VERSAO_SYNC) })
                eventos.aoRegistrar("SYNC respondido")
            }

            "STAR" -> {
                val pedido = lerPedido(m)
                val tela = informar(pedido)
                enviar(
                    Protocolo.montar("STAR", tamanhoCampos = 20) {
                        putShort(pedido.largura.toShort())
                        putShort(pedido.altura.toShort())
                        putInt(pedido.bitrate)
                        putShort(tela.maior.toShort())
                        putShort(tela.menor.toShort())
                        putInt(0)
                        putInt(0)
                    },
                )
                eventos.aoRegistrar("Tela informada: ${tela.maior}x${tela.menor}")
                eventos.aoPedirVideo(pedido)
            }

            "VCTL" -> eventos.aoPausar(m.byte(0) != 0)

            "LIVE" -> enviar(Protocolo.montar("LIVE", m.seq, 2) { putShort(0) })

            else -> registrarUmaVez("Comando sem tratamento: ${m.comando}")
        }
    }

    private fun lerPedido(m: Protocolo.Mensagem): PedidoVideo {
        val largura = m.curto(0)
        val altura = m.curto(2)
        val bitrate = m.inteiro(4)
        eventos.aoRegistrar("STAR: a central pediu ${largura}x$altura a $bitrate bps")
        val valido = largura in 160..1920 && altura in 120..1080
        return PedidoVideo(
            // O codificador H.264 exige dimensões pares.
            largura = if (valido) largura and 1.inv() else LARGURA_PADRAO,
            altura = if (valido) altura and 1.inv() else ALTURA_PADRAO,
            bitrate = if (bitrate > 0) minOf(bitrate, BITRATE_MAXIMO) else BITRATE_MAXIMO,
        )
    }

    private fun registrarUmaVez(texto: String) {
        if (jaVistos.size < 30 && jaVistos.add(texto)) eventos.aoRegistrar(texto)
    }

    private fun hexadecimal(b: ByteArray, inicio: Int, fim: Int) =
        b.slice(inicio until minOf(fim, inicio + 32)).joinToString(" ") { "%02x".format(it) }

    private fun tamanhoEm(b: ByteArray, i: Int) =
        (b[i].toInt() and 0xFF) or ((b[i + 1].toInt() and 0xFF) shl 8) or
            ((b[i + 2].toInt() and 0xFF) shl 16) or ((b[i + 3].toInt() and 0xFF) shl 24)

    companion object {
        private const val VERSAO_SYNC = 2
        const val LARGURA_PADRAO = 800
        const val ALTURA_PADRAO = 480

        /** Acima disso os quadros-chave podem estourar a memória da central. */
        const val BITRATE_MAXIMO = 6_000_000
    }
}
