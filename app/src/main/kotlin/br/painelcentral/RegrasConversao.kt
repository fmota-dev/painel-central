package br.painelcentral

import kotlin.math.abs

/**
 * Um pedacinho da rota em volta de uma conversão: de onde se vem, para onde se vai, e os [metros] que ela tem ali.
 * [exata] quando as pontas estão sobre as ruas do celular, e não sobre o traço da HERE.
 */
data class Sonda(val de: Lugar, val rumoDe: Double, val ate: Lugar, val rumoAte: Double, val metros: Double, val exata: Boolean = false)

/**
 * A HERE não conhece muitas conversões proibidas, e o mapa do celular conhece (visto andando numa capital brasileira). Cada conversão dela é refeita no celular: a proibida só cabe ignorando placas e mãos.
 *
 * O traço da HERE corre às vezes mais perto da pista contrária que da certa. Por isso a rota é antes encaixada nas ruas do
 * celular, e a conversão é medida sobre elas ([proibidaNasRuas]). Onde o encaixe foge do traço, como numa contramão, resta
 * medir pelo próprio traço, com folga ([proibida]).
 */
object RegrasConversao {
    /** Mais que isto a mais que a rota, e o celular teve de dar a volta. */
    private const val VOLTA_M = 100.0
    private const val CABE_M = 40.0

    /** Os dois mapas não desenham as ruas no mesmo lugar: só vale o que se repete nas três distâncias. */
    private val DISTANCIAS = listOf(45.0, 25.0, 70.0)

    fun sondas(caminho: Caminho, em: Double) = DISTANCIAS.map { d ->
        val de = (em - d).coerceAtLeast(0.0)
        val ate = (em + d).coerceAtMost(caminho.total)
        Sonda(caminho.em(de), caminho.rumo(de, 5.0, 5.0), caminho.em(ate), caminho.rumo(ate, 5.0, 5.0), ate - de)
    }

    /** [medir] diz quantos metros o celular anda para fazer a sonda, respeitando as placas ou não; nulo se não há como. */
    fun proibida(caminho: Caminho, em: Double, medir: (Sonda, Boolean) -> Double?): Boolean = sondas(caminho, em).all { s ->
        val respeitando = medir(s, true)
        (respeitando == null || respeitando - s.metros > VOLTA_M) && medir(s, false)?.let { it - s.metros <= CABE_M } == true
    }

    /**
     * O mesmo, sobre as ruas do celular: ali a conta é exata, e basta um desvio curto, em qualquer das distâncias. Quase toda
     * conversão se resolve na primeira conta: se o trecho maior cabe exato respeitando as placas, ela é permitida.
     */
    fun proibidaNasRuas(ruas: Caminho, em: Double, medir: (Sonda, Boolean) -> Double?): Boolean {
        for ((i, d) in PERTO.withIndex()) {
            val de = (em - d).coerceAtLeast(0.0)
            val ate = (em + d).coerceAtMost(ruas.total)
            val s = Sonda(ruas.em(de), ruas.rumo(de, 1.0, 1.0), ruas.em(ate), ruas.rumo(ate, 1.0, 1.0), ate - de, exata = true)
            val aMais = medir(s, true)?.minus(s.metros)
            if (i == 0 && aMais != null && abs(aMais) <= EXATO_M) return false
            if (aMais != null && aMais <= DESVIO_M) continue
            if (medir(s, false)?.let { abs(it - s.metros) <= IGUAL_M } == true) return true
        }
        return false
    }

    /** Onde a conversão cai nas [ruas]; nulo se, em volta dela, elas não acompanham o [caminho]. */
    fun nasRuas(caminho: Caminho, ruas: Caminho, em: Double): Double? {
        val (antes, ali, depois) = listOf(-VOLTA_DELA_M, 0.0, VOLTA_DELA_M).map { maisPerto(ruas, caminho.em(em + it), em + it) ?: return null }
        return ali.takeIf { antes < ali && ali < depois && abs(depois - antes - 2 * VOLTA_DELA_M) <= 20 }
    }

    /** Só perto de onde se espera: a rota pode passar duas vezes no mesmo lugar. */
    private fun maisPerto(ruas: Caminho, lugar: Lugar, esperado: Double): Double? {
        val folga = 80 + 0.03 * esperado.coerceAtLeast(0.0)
        var melhor: Double? = null
        var menor = LONGE_M
        var x = (esperado - folga).coerceAtLeast(0.0)
        while (x < minOf(ruas.total, esperado + folga)) {
            val metros = Terra.metros(lugar, ruas.em(x))
            if (metros <= menor) {
                menor = metros
                melhor = x
            }
            x += 3
        }
        return melhor
    }

    /** [ruas] é a rota encaixada nas ruas do celular; nula se não encaixou. */
    fun permitida(rota: Rota, ruas: Caminho?, medir: (Sonda, Boolean) -> Double?) = rota.curvas.none { c ->
        if (c.giro in SEM_CONVERSAO) return@none false
        val ali = ruas?.let { nasRuas(rota.caminho, it, c.em) }
        if (ali == null) proibida(rota.caminho, c.em, medir) else proibidaNasRuas(ruas, ali, medir)
    }

    private const val EXATO_M = 1.0
    private const val IGUAL_M = 8.0
    private const val DESVIO_M = 15.0
    private const val LONGE_M = 15.0
    private const val VOLTA_DELA_M = 30.0
    private val PERTO = listOf(50.0, 15.0, 30.0)

    private val SEM_CONVERSAO = setOf(Giro.CHEGADA, Giro.PARADA, Giro.ROTATORIA, Giro.RETO)
}
