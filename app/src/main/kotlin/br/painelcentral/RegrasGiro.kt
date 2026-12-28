package br.painelcentral

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** O carro da tela inicial, que gira com o dedo e volta sozinho para a traseira. Sem Android. */
object RegrasGiro {
    /** Posições prontas em `assets/carro`; a 0 é a traseira, e as seguintes levam para a direita o lado que se vê. */
    const val QUADROS = 72
    const val VOLTA_MS = 5000L

    /** Quanto ele gira com o dedo de uma ponta à outra do desenho. */
    const val GRAUS_POR_LARGURA = 190f

    /** Durante a entrada, ao conectar, ele ainda está aparecendo: girado, ficaria transparente. */
    fun aceitaDedo(entrada: Entrada) = entrada == Entrada.COMPLETA

    fun quadro(angulo: Float) = Math.floorMod((angulo * QUADROS / 360).roundToInt(), QUADROS)

    /**
     * Cor sobre a imagem da pintura, que guarda no vermelho o quanto da cor aparece e no verde o brilho que se soma a ela.
     * No formato de uma `ColorMatrix`: quatro linhas de cinco.
     */
    fun matriz(cor: Int) = FloatArray(20).also {
        for ((linha, desvio) in intArrayOf(16, 8, 0).withIndex()) {
            it[linha * 5] = (cor shr desvio and 0xFF) / 255f
            it[linha * 5 + 1] = 1f
        }
        it[18] = 1f
    }
}

/** Um giro em andamento. O dedo só conta no [passo], para não haver mais imagens do que a central aguenta. */
class GiroDoCarro {
    private var angulo = 0f
    private var dedo: Float? = null
    private var pendente = 0f
    private var soltoEm = 0L

    var quadro = 0
        private set
    val deCostas get() = quadro == 0

    /** [onde] em larguras do carro. */
    fun pegar(onde: Float) {
        dedo = onde
    }

    fun arrastar(onde: Float) {
        val antes = dedo ?: return
        pendente += (onde - antes) * RegrasGiro.GRAUS_POR_LARGURA
        dedo = onde
    }

    fun soltar(agora: Long) {
        if (dedo == null) return
        dedo = null
        soltoEm = agora
    }

    fun recomecar() {
        angulo = 0f
        pendente = 0f
        dedo = null
        quadro = 0
    }

    /** Anda até [agora] e diz em quanto tempo chamar de novo; nulo quando não há mais o que fazer. Sem [anima], volta de uma vez. */
    fun passo(agora: Long, anima: Boolean): Long? {
        angulo = meiaVolta(angulo + pendente)
        pendente = 0f
        val falta = soltoEm + RegrasGiro.VOLTA_MS - agora
        if (dedo == null && falta <= 0) angulo = if (anima) voltar() else 0f
        quadro = RegrasGiro.quadro(angulo)
        return when {
            dedo != null -> RegrasPista.PASSO_MS
            deCostas -> null.also { angulo = 0f }
            else -> max(RegrasPista.PASSO_MS, falta)
        }
    }

    /** Um passo da volta: começa num ritmo só e chega devagar. */
    private fun voltar(): Float {
        val perto = RegrasPista.aproximar(angulo, 0f, RegrasPista.PASSO_MS / 1000f, RAPIDEZ, FOLGA)
        return if (angulo > 0) max(perto, angulo - MAIOR_PASSO) else min(perto, angulo + MAIOR_PASSO)
    }

    /** De -180 a 180: assim, voltar a zero é sempre pelo lado mais curto. */
    private fun meiaVolta(graus: Float) = ((graus + 180) % 360 + 360) % 360 - 180

    private companion object {
        const val RAPIDEZ = 4f
        const val FOLGA = 2.4f
        const val MAIOR_PASSO = 20f
    }
}
