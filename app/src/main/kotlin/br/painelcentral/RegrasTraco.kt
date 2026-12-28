package br.painelcentral

import kotlin.math.abs

/** Um caminho redesenhado sobre as ruas do celular. [marcas] liga cada metro do [original] ao metro dele no [caminho]. */
class Encaixe(val original: Caminho, val caminho: Caminho, private val marcas: List<Pair<Double, Double>>) {
    fun novo(metros: Double) = ligar(metros, { it.first }, { it.second })

    /** O caminho de volta: onde, no traço de quem fez a rota, fica este metro. */
    fun antigo(metros: Double) = ligar(metros, { it.second }, { it.first })

    private fun ligar(metros: Double, de: (Pair<Double, Double>) -> Double, para: (Pair<Double, Double>) -> Double): Double {
        val i = marcas.binarySearch { de(it).compareTo(metros) }.let { if (it >= 0) it else -it - 1 }.coerceIn(1, marcas.size - 1)
        val a = marcas[i - 1]
        val b = marcas[i]
        val vao = de(b) - de(a)
        val f = if (vao <= 0) 1.0 else ((metros - de(a)) / vao).coerceIn(0.0, 1.0)
        return para(a) + (para(b) - para(a)) * f
    }
}

/**
 * A HERE e o mapa desenhado não põem as ruas no mesmo lugar, e nas avenidas de duas pistas o traço dela cai às vezes sobre a
 * pista contrária: 241 de 3.493 pontos, em 8 trajetos medidos. Aqui a rota passa para as ruas do mapa, na mão
 * em que se anda. Onde as ruas não a acompanham, fica o traço dela. Sem Android.
 */
object RegrasTraco {
    private const val PASSO_M = 20.0
    private const val PROCURA_M = 3.0
    private const val LONGE_M = 20.0
    private const val VIRADO = 60.0

    /** Sem par por mais que isto, os dois mapas foram por ruas diferentes. */
    private const val VAO_M = 120.0

    /** O Valhalla recusa traço de mais de 200 km. */
    const val MAXIMO_M = 150_000.0

    /** [ruas] é o [original] encaixado nas ruas do celular. Nulo quando nada combina. */
    fun encaixar(original: Caminho, ruas: Caminho): Encaixe? {
        val pares = pares(original, ruas)
        val pontos = mutableListOf<Lugar>()
        val marcas = mutableListOf<Pair<Double, Int>>()
        fun por(trecho: List<Lugar>, de: Double, ate: Double) {
            // Onde se passa de um desenho para o outro há um salto para o lado: o começo também é marcado, para ele ficar ali.
            for ((i, p) in trecho.withIndex()) {
                if (pontos.lastOrNull() != p) pontos += p
                if (i == 0) marcas += de to pontos.size - 1
            }
            marcas += ate to pontos.size - 1
        }
        var combinou = false
        var em = 0.0
        for ((a, b) in pares.zipWithNext()) {
            val (de, naRua) = a
            val (ate, ateNaRua) = b
            val anda = ate - de
            if (anda > VAO_M || ateNaRua <= naRua || abs(ateNaRua - naRua - anda) > 15 + anda * 0.2) continue
            if (de > em) por(original.parte(em, de), em, de)
            por(ruas.parte(naRua, ateNaRua), de, ate)
            em = ate
            combinou = true
        }
        if (!combinou) return null
        if (em < original.total) por(original.parte(em, original.total), em, original.total)
        val caminho = Caminho(pontos)
        return Encaixe(original, caminho, marcas.map { (metros, ponto) -> metros to caminho.ate(ponto) })
    }

    /** De tantos em tantos metros do [original], o lugar das [ruas] que vai para o mesmo lado, sempre para a frente. */
    private fun pares(original: Caminho, ruas: Caminho): List<Pair<Double, Double>> {
        val pares = mutableListOf<Pair<Double, Double>>()
        val quantos = (original.total / PASSO_M).toInt().coerceAtLeast(1)
        for (i in 0..quantos) {
            val metros = original.total * i / quantos
            val aqui = original.em(metros)
            val rumo = original.rumo(metros, 10.0, 10.0)
            val (antes, antesNaRua) = pares.lastOrNull() ?: (0.0 to 0.0)
            val folga = 40 + (metros - antes) * 0.3
            var x = antesNaRua
            val fim = minOf(ruas.total, antesNaRua + (metros - antes) + folga)
            var melhor: Double? = null
            var menor = LONGE_M
            while (x <= fim) {
                val longe = Terra.metros(aqui, ruas.em(x))
                if (longe < menor && abs(Terra.virada(ruas.rumo(x, 10.0, 10.0), rumo)) <= VIRADO) {
                    menor = longe
                    melhor = x
                }
                x = if (x < fim) minOf(x + PROCURA_M, fim) else fim + 1
            }
            melhor?.let { pares += metros to it }
        }
        return pares
    }
}
