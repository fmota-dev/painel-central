package br.painelcentral

import kotlin.math.roundToInt

/** Visualizações do player, na ordem em que o botão as troca. */
enum class ModoPlayer(val capaNoFundo: Boolean) {
    CAPA_CHEIA(true),
    CLASSICO(false),
    CAPA_E_FUNDO(true);

    fun proximo() = entries[(ordinal + 1) % entries.size]
}

/** Onde fica cada peça. A [capa] é o espaço máximo dela; nula quando a imagem é só o fundo. */
data class LugaresPlayer(
    val capa: Caixa?, val nome: Caixa, val artista: Caixa, val progresso: Caixa, val controles: Caixa, val volume: Caixa, val troca: Caixa,
    val fonteNome: Int, val linhasNome: Int, val centrado: Boolean = false,
    /** Até onde o toque vale como o da [troca]; nulo quando ela não fica no canto. */
    val canto: Caixa? = null,
)

/** Decisões do player, sem depender do Android. */
object RegrasPlayer {
    /** Nesta quina a central entrega o toque mais para fora: no carro, quem mirou 962,36 caiu em 990,16. */
    private val CANTO = Caixa(866, 0, 134, 86)
    private val CANTO_AO_LADO = Caixa(888, 0, 112, 98)

    /**
     * A barra de status do Android, quando não sai da tela do celular, fica com o toque até aqui: 93 pontos de 1080 no Xiaomi.
     */
    const val BARRA_DO_ANDROID = 52

    /** Hora, bateria e troca, ao lado do mapa. */
    val ALTO_AO_LADO = Caixa(604, 22, 380, 76)

    /** Quase preto, por cima da capa. */
    const val VEU = 0x080A0E

    /** Quanto o véu cobre ao longo da peça, de 0 a 1: o bastante para o texto claro se ler até numa capa branca. */
    val VEU_AO_LADO = listOf(0f to 0.74f, 0.14f to 0.67f, 0.21f to 0.42f, 0.25f to 0.42f, 0.32f to 0.70f, 0.50f to 0.76f, 0.70f to 0.86f, 1f to 0.86f)

    /** No player inteiro, da esquerda, onde fica o texto, para a direita. */
    val VEU_INTEIRO = listOf(0f to 0.82f, 0.38f to 0.78f, 0.60f to 0.70f, 0.86f to 0.12f, 1f to 0.12f)

    /** E de cima para baixo, por causa da barra. */
    val VEU_BASE = listOf(0f to 0f, 0.66f to 0f, 0.82f to 0.60f, 1f to 0.60f)
    val VEU_BORRADO = listOf(0f to 0.70f, 1f to 0.70f)

    fun veu(paradas: List<Pair<Float, Float>>, onde: Float): Float {
        val (a, b) = paradas.zipWithNext().firstOrNull { onde <= it.second.first } ?: return paradas.last().second
        return a.second + (b.second - a.second) * ((onde - a.first) / (b.first - a.first))
    }

    /** Fora da capa cheia, tudo fica no mesmo lugar nos dois modos: trocar não tira os botões de baixo do dedo. */
    fun inteiro(modo: ModoPlayer, cheia: Boolean): LugaresPlayer = when {
        cheia && modo == ModoPlayer.CAPA_CHEIA -> LugaresPlayer(
            null, Caixa(40, 56, 560, 132), Caixa(40, 188, 560, 50), Caixa(40, 256, 480, 10), Caixa(40, 324, 480, 104),
            Caixa(890, 88, 92, 250), Caixa(890, 22, 92, 64), 52, 2, canto = CANTO,
        )
        cheia -> LugaresPlayer(
            Caixa(40, 46, 400, 400), Caixa(472, 40, 392, 114), Caixa(472, 154, 392, 48), Caixa(472, 220, 392, 10), Caixa(472, 324, 392, 104),
            Caixa(890, 88, 92, 250), Caixa(890, 22, 92, 64), 46, 2, canto = CANTO,
        )
        modo == ModoPlayer.CAPA_CHEIA -> LugaresPlayer(
            null, Caixa(40, 20, 560, 110), Caixa(40, 130, 560, 40), Caixa(40, 180, 480, 8), Caixa(40, 248, 480, 96),
            Caixa(896, 32, 72, 196), Caixa(796, 32, 72, 72), 44, 2,
        )
        else -> LugaresPlayer(
            Caixa(40, 32, 304, 304), Caixa(380, 20, 404, 110), Caixa(380, 130, 480, 40), Caixa(380, 180, 480, 8), Caixa(380, 248, 480, 96),
            Caixa(896, 32, 72, 196), Caixa(796, 32, 72, 72), 44, 2,
        )
    }

    /** Ao lado do mapa, na tela dividida. */
    fun aoLado(modo: ModoPlayer): LugaresPlayer {
        val progresso = Caixa(604, 328, 376, 8)
        val controles = Caixa(604, 350, 376, 84)
        val volume = Caixa(604, 446, 376, 64)
        val troca = Caixa(908, ALTO_AO_LADO.y, 76, ALTO_AO_LADO.h)
        return if (modo == ModoPlayer.CAPA_CHEIA) {
            LugaresPlayer(null, Caixa(604, 196, 376, 84), Caixa(604, 280, 376, 40), progresso, controles, volume, troca, 32, 2, canto = CANTO_AO_LADO)
        } else {
            LugaresPlayer(
                Caixa(604, 100, 376, 146), Caixa(604, 248, 376, 40), Caixa(604, 288, 376, 36), progresso, controles, volume, troca, 28, 1, centrado = true, canto = CANTO_AO_LADO,
            )
        }
    }

    /** A capa inteira, sem cortar nem esticar, no meio do [espaco]. */
    fun encaixar(largura: Int, altura: Int, espaco: Caixa): Caixa {
        if (largura <= 0 || altura <= 0) return espaco
        val escala = minOf(espaco.w / largura.toFloat(), espaco.h / altura.toFloat())
        val w = (largura * escala).roundToInt().coerceAtLeast(1)
        val h = (altura * escala).roundToInt().coerceAtLeast(1)
        return Caixa(espaco.x + (espaco.w - w) / 2, espaco.y + (espaco.h - h) / 2, w, h)
    }

    /** Matiz que mais pesa na capa, de 0 a 359; nulo quando ela é cinza. */
    fun matiz(pontos: IntArray): Int? {
        val pesos = FloatArray(24)
        for (ponto in pontos) {
            val r = (ponto shr 16 and 0xFF) / 255f
            val g = (ponto shr 8 and 0xFF) / 255f
            val b = (ponto and 0xFF) / 255f
            val maior = maxOf(r, g, b)
            val vao = maior - minOf(r, g, b)
            if (vao < 0.12f) continue
            val setor = when (maior) {
                r -> ((g - b) / vao + 6) % 6
                g -> (b - r) / vao + 2
                else -> (r - g) / vao + 4
            }
            pesos[(setor * 4).toInt() % 24] += vao
        }
        if (pesos.sum() < pontos.size * 0.025f) return null
        return pesos.indices.maxBy { pesos[it] } * 15 + 7
    }

    /** Cores sobre a capa: texto sempre claro, e o botão principal num tom claro dela, com letra escura. */
    fun tema(matiz: Int?) = Tema(
        topo = VEU or OPACO,
        base = VEU or OPACO,
        destaque = matiz?.let { RegrasTema.hsl(it, 0.80f, 0.77f) } ?: 0xFFE8EAED.toInt(),
        texto = 0xFFF6F7F9.toInt(),
        apoio = 0xFFD8DBE0.toInt(),
        sobreDestaque = matiz?.let { RegrasTema.hsl(it, 0.60f, 0.09f) } ?: 0xFF15171A.toInt(),
        areaPropria = VEU or 0x6B000000,
    )

    private const val OPACO = 0xFF shl 24

    /** Desfoque por médias, em três passadas. Muda [pontos]. */
    fun borrar(pontos: IntArray, largura: Int, altura: Int, raio: Int) {
        repeat(3) {
            for (y in 0 until altura) media(pontos, y * largura, 1, largura, raio)
            for (x in 0 until largura) media(pontos, x, largura, altura, raio)
        }
    }

    private fun media(pontos: IntArray, inicio: Int, passo: Int, quantos: Int, raio: Int) {
        val linha = IntArray(quantos) { pontos[inicio + it * passo] }
        for (i in 0 until quantos) {
            var r = 0
            var g = 0
            var b = 0
            for (j in i - raio..i + raio) {
                val ponto = linha[j.coerceIn(0, quantos - 1)]
                r += ponto shr 16 and 0xFF
                g += ponto shr 8 and 0xFF
                b += ponto and 0xFF
            }
            val n = 2 * raio + 1
            pontos[inicio + i * passo] = OPACO or (r / n shl 16) or (g / n shl 8) or b / n
        }
    }
}
