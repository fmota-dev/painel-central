package br.painelcentral

/** Quando abrir o USB e quando desistir de uma conexão, sem depender do Android. */
object RegrasCabo {
    /** O Android ainda mostra a central por um instante depois da queda; aberta ali, a conexão nasce morta. */
    const val DESCANSO_MS = 2_000L

    /**
     * Quanto a resposta à central pode esperar pelo ajudante. No carro, em 2026-12-24, nas cinco conexões
     * respondidas depois de 1,18 s ou mais a imagem entrou e nenhum toque chegou; até 1,13 s, chegou.
     */
    const val RESPOSTA_MS = 700L

    /** Teto para ligar o ajudante com o cabo já no lugar: passado ele, a conversa começa, nem que seja com faixas. */
    const val PREPARO_MS = 6_000L

    /** Antes de abrir o USB, e não no meio da conversa: trocar o modo do cabo encerra o ajudante, e religá-lo demora. */
    fun prepararAntes(querTelaVirtual: Boolean, ajudanteVivo: Boolean, jaTentou: Boolean) =
        querTelaVirtual && !ajudanteVivo && !jaTentou

    /** A central fala em cerca de 1 s. */
    private const val SILENCIO_MS = 5_000L
    private const val ENVIO_PRESO_MS = 10_000L
    private const val ENTRE_REINICIOS_MS = 60_000L

    /** [anexada]: o Android avisou de um cabo novo depois da queda. */
    fun podeAbrir(desdeQueda: Long?, anexada: Boolean) = anexada || desdeQueda == null || desdeQueda >= DESCANSO_MS

    /** Aberta, e a central não disse nada. */
    fun muda(abertaHa: Long, recebeu: Boolean) = !recebeu && abertaHa >= SILENCIO_MS

    /** Envio que não termina: a central travou sem derrubar o cabo. Já se recuperou sozinha de paradas de até 6 s. */
    fun presa(enviandoHa: Long?) = enviandoHa != null && enviandoHa >= ENVIO_PRESO_MS

    /** Uma central calada de propósito não pode fazer o app reiniciar sem parar. O relógio zera com o celular. */
    fun podeReiniciar(ultimo: Long?, agora: Long) = ultimo == null || ultimo > agora || agora - ultimo >= ENTRE_REINICIOS_MS
}

/**
 * Ligada há pouco, a central responde rápido, aceita a imagem, não a mostra e para de receber. Recolocar o cabo
 * resolve. No registro de 23 a 28/12, em 60 conexões, só quatro responderam em até 0,55 s e somaram mais de 1,5 s de
 * parada no começo: três vistas sem imagem e uma em que o cabo também foi recolocado.
 */
class InicioDaCentral(private val abertaEm: Long) {
    private var respondeuEm: Long? = null
    private var parado = 0L

    @Synchronized
    fun respondeu(agora: Long) {
        if (respondeuEm == null) respondeuEm = agora
    }

    @Synchronized
    fun enviou(demora: Long) {
        if (demora >= PARADA_MS) parado += demora
    }

    /** [enviandoHa]: há quanto tempo o envio em curso espera. */
    @Synchronized
    fun naoMostra(agora: Long, enviandoHa: Long?): Boolean {
        val resposta = respondeuEm ?: return false
        if (resposta - abertaEm >= RAPIDA_MS || agora - resposta > COMECO_MS) return false
        return parado + (enviandoHa?.takeIf { it >= PARADA_MS } ?: 0) >= SOMA_MS
    }

    private companion object {
        const val RAPIDA_MS = 800L
        const val PARADA_MS = 500L
        const val SOMA_MS = 1_500L
        const val COMECO_MS = 20_000L
    }
}
