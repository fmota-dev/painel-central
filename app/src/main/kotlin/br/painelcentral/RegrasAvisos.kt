package br.painelcentral

import android.content.Context
import android.os.Handler
import android.os.Looper
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

enum class TipoDeAviso(val nome: String) { RADAR("Radar"), LOMBADA("Lombada") }

/** Um radar fixo ou uma lombada do OpenStreetMap. Sem [rumos], não se sabe em que rua está: é um radar marcado na calçada. */
class AvisoNaVia(val tipo: TipoDeAviso, val lugar: Lugar, val limite: Int?, val rumos: List<Int>) {
    fun vale(rumo: Double) = rumos.isEmpty() || rumos.any { abs(Terra.virada(it.toDouble(), rumo)) <= MESMO_RUMO }

    /** Quanto ele pode ficar fora do meio da pista. */
    val folga get() = if (rumos.isEmpty()) 25.0 else 15.0

    private companion object {
        const val MESMO_RUMO = 35
    }
}

/** O que está à frente do carro e a quantos metros. */
data class AvisoAFrente(val aviso: AvisoNaVia, val falta: Double)

/** Sem Android. A lista sai de `ferramentas/gps/gerar-avisos.py`. */
object RegrasAvisos {
    private const val RADAR_S = 12
    private const val RADAR_MINIMO_M = 300.0
    private const val RADAR_MAXIMO_M = 500.0
    private const val LOMBADA_M = 150.0
    private const val REPETIDO_M = 40.0
    private const val PEDACO = 40
    private const val AO_LADO_M = 20.0
    private const val VELHA_MS = 3_000L

    /** Passar um pouco do limite é erro da medida. */
    private const val TOLERANCIA_KMH = 3

    fun ler(linhas: Sequence<String>) = linhas.mapNotNull { linha ->
        val c = linha.split('\t')
        if (c.size != 5) return@mapNotNull null
        AvisoNaVia(
            if (c[0] == "R") TipoDeAviso.RADAR else TipoDeAviso.LOMBADA, Lugar(c[1].toDouble(), c[2].toDouble()), c[3].toIntOrNull(),
            if (c[4].isEmpty()) emptyList() else c[4].split(',').map(String::toInt),
        )
    }.toList()

    /**
     * Os que ficam no [caminho], em ordem, cada um com o metro em que está. O caminho é visto em pedaços: assim a volta pela
     * mesma avenida conta de novo, e uma viagem longa não compara cada aviso com cada ponto.
     */
    fun noCaminho(caminho: Caminho, avisos: List<AvisoNaVia>): List<Pair<Double, AvisoNaVia>> {
        val pontos = caminho.pontos
        val trechos = mutableMapOf<AvisoNaVia, MutableList<Pair<Double, Double>>>()
        for (inicio in 0 until pontos.size - 1 step PEDACO) {
            val pedaco = pontos.subList(inicio, minOf(inicio + PEDACO + 1, pontos.size))
            val sul = pedaco.minOf { it.latitude } - BEIRA
            val norte = pedaco.maxOf { it.latitude } + BEIRA
            val oeste = pedaco.minOf { it.longitude } - BEIRA
            val leste = pedaco.maxOf { it.longitude } + BEIRA
            val perto = avisos.filter { it.lugar.latitude in sul..norte && it.lugar.longitude in oeste..leste }
            for (a in perto) for (i in 1 until pedaco.size) noTrecho(caminho, inicio + i, a)?.let { trechos.getOrPut(a) { mutableListOf() } += it }
        }
        // Trechos vizinhos são a mesma passagem; longe dali, é a volta pela mesma rua.
        val achados = trechos.flatMap { (a, dele) ->
            val passagens = mutableListOf<Pair<Double, Double>>()
            var ultimo = Double.NEGATIVE_INFINITY
            for (t in dele.sortedBy { it.second }) {
                if (t.second - ultimo > REPETIDO_M) passagens += t else if (t.first < passagens.last().first) passagens[passagens.lastIndex] = t
                ultimo = t.second
            }
            passagens.map { it.second to a }
        }.sortedBy { it.first }
        // Um radar por faixa é um radar só.
        return achados.filterIndexed { i, (em, a) -> achados.take(i).none { (antes, b) -> a.tipo == b.tipo && em - antes < if (a.tipo == TipoDeAviso.RADAR) REPETIDO_M else 5.0 } }
    }

    /** A distância ao trecho que acaba no ponto [i] e o metro do caminho, se o aviso é dele e vale naquele sentido. */
    private fun noTrecho(caminho: Caminho, i: Int, aviso: AvisoNaVia): Pair<Double, Double>? {
        val a = caminho.pontos[i - 1]
        val b = caminho.pontos[i]
        val porLongitude = cos(Math.toRadians(a.latitude)) * Terra.METROS_POR_GRAU
        val dx = (b.longitude - a.longitude) * porLongitude
        val dy = (b.latitude - a.latitude) * Terra.METROS_POR_GRAU
        val x = (aviso.lugar.longitude - a.longitude) * porLongitude
        val y = (aviso.lugar.latitude - a.latitude) * Terra.METROS_POR_GRAU
        val quadrado = dx * dx + dy * dy
        if (quadrado == 0.0) return null
        val f = ((x * dx + y * dy) / quadrado).coerceIn(0.0, 1.0)
        val longe = Math.hypot(x - f * dx, y - f * dy)
        if (longe > aviso.folga || !aviso.vale(Terra.rumo(a, b))) return null
        return longe to caminho.ate(i - 1) + f * (caminho.ate(i) - caminho.ate(i - 1))
    }

    private fun alcance(tipo: TipoDeAviso, velocidade: Float?) =
        if (tipo == TipoDeAviso.LOMBADA) LOMBADA_M else ((velocidade ?: 0f) * RADAR_S.toDouble()).coerceIn(RADAR_MINIMO_M, RADAR_MAXIMO_M)

    /** O próximo de cada tipo, do mais perto para o mais longe: uma lombada antes do radar não o esconde. */
    private fun umDeCada(aFrente: Sequence<AvisoAFrente>) = aFrente.sortedBy { it.falta }.distinctBy { it.aviso.tipo }.toList()

    /** Os próximos da rota, com o carro no metro [metros]. */
    fun naRota(doCaminho: List<Pair<Double, AvisoNaVia>>, metros: Double, velocidade: Float?) =
        umDeCada(doCaminho.asSequence().filter { (em, a) -> em > metros && em - metros <= alcance(a.tipo, velocidade) }.map { (em, a) -> AvisoAFrente(a, em - metros) })

    /** Sem rota, o que está na linha em que o carro anda; parado ou sem posição recente, nada. */
    fun semRota(avisos: List<AvisoNaVia>, posicao: Posicao?, agora: Long): List<AvisoAFrente> {
        val rumo = posicao?.rumoFirme ?: return emptyList()
        if (agora - posicao.quando > VELHA_MS) return emptyList()
        val aqui = posicao.lugar
        return umDeCada(avisos.asSequence().filter { abs(it.lugar.latitude - aqui.latitude) < PERTO_GRAUS && abs(it.lugar.longitude - aqui.longitude) < PERTO_GRAUS && it.vale(rumo) }
            .mapNotNull { a ->
                val metros = Terra.metros(aqui, a.lugar)
                val desvio = Math.toRadians(Terra.virada(rumo, Terra.rumo(aqui, a.lugar)))
                AvisoAFrente(a, metros).takeIf { metros <= alcance(a.tipo, posicao.velocidade) && cos(desvio) > 0 && abs(metros * sin(desvio)) <= AO_LADO_M }
            })
    }

    fun passou(kmh: Int?, limite: Int?) = kmh != null && limite != null && kmh > limite + TOLERANCIA_KMH

    private const val BEIRA = 0.0003
    private const val PERTO_GRAUS = 0.005
}

/** Diz cada radar uma vez. Sem Android. */
class LocutorDeRadar {
    private val ditos = mutableMapOf<AvisoNaVia, Long>()

    /**
     * A frase desta hora, ou nula. Só fala com a voz [livre], e não quando a curva está a [faltaDaCurva] metros e a frase dela
     * viria em seguida: a curva vale mais.
     */
    fun passo(agora: Long, frente: AvisoAFrente?, velocidade: Float?, faltaDaCurva: Double?, livre: Boolean, duracao: (String) -> Double?): String? {
        val (radar, falta) = frente ?: return null
        if (radar.tipo != TipoDeAviso.RADAR || !livre || ditos[radar]?.let { agora - it < DE_NOVO_MS } == true) return null
        val v = (velocidade ?: 0f).toDouble()
        val frase = Frases.radar(radar.limite, Frases.distancias(falta).firstOrNull())
        val dura = duracao(frase) ?: return null
        if (v * dura >= falta) return null
        if (faltaDaCurva != null) {
            val noFim = faltaDaCurva - v * (dura + FOLGA_S)
            val primeiroAviso = Locutor.longe(v)
            if (noFim <= v * ANTES_DA_CURVA_S + 50 || faltaDaCurva > primeiroAviso && noFim <= primeiroAviso) return null
        }
        ditos[radar] = agora
        return frase
    }

    private companion object {
        /** Quem passa de novo no mesmo radar, na volta, ouve outra vez. */
        const val DE_NOVO_MS = 120_000L
        const val ANTES_DA_CURVA_S = 7
        const val FOLGA_S = 0.5
    }
}

/** A lista fica no próprio app e é lida ao abrir o GPS. [pronto] vem na thread principal. */
object AvisosDoMapa {
    fun ler(contexto: Context, pronto: (List<AvisoNaVia>) -> Unit) {
        val fila = Executors.newSingleThreadExecutor { Thread(it, "gps-avisos") }
        fila.execute {
            val lista = contexto.assets.open("avisos.tsv").bufferedReader().useLines { RegrasAvisos.ler(it) }
            Handler(Looper.getMainLooper()).post { pronto(lista) }
        }
        fila.shutdown()
    }
}
