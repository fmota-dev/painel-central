package br.painelcentral

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import kotlin.math.abs
import kotlin.math.max

/** O que a voz do GPS diz. As frases sem nome de rua vêm gravadas no app; as outras, o celular prepara antes da hora. */
object Frases {
    /** Distâncias que a voz sabe dizer, em metros. */
    private val DISTANCIAS = linkedMapOf(
        100 to "cem metros", 150 to "cento e cinquenta metros", 200 to "duzentos metros", 250 to "duzentos e cinquenta metros",
        300 to "trezentos metros", 400 to "quatrocentos metros", 500 to "quinhentos metros", 600 to "seiscentos metros",
        800 to "oitocentos metros", 1000 to "um quilômetro",
    )
    private val SAIDAS = listOf("primeira", "segunda", "terceira", "quarta", "quinta", "sexta")
    const val CHEGOU = "Você chegou ao destino."
    const val CHEGOU_PARADA = "Você chegou à parada."

    /** As distâncias que podem ser ditas a [metros] da curva, a mais certa primeiro: erram no máximo 20%. */
    fun distancias(metros: Double) = DISTANCIAS.keys.filter { abs(it - metros) <= metros * 0.2 }.sortedBy { abs(it - metros) }

    private fun acao(giro: Giro, saida: Int?) = when (giro) {
        Giro.RETO -> "siga em frente"
        Giro.DIREITA -> "vire à direita"
        Giro.ESQUERDA -> "vire à esquerda"
        Giro.LEVE_DIREITA -> "mantenha-se à direita"
        Giro.LEVE_ESQUERDA -> "mantenha-se à esquerda"
        Giro.RETORNO -> "faça o retorno"
        Giro.ROTATORIA -> SAIDAS.getOrNull((saida ?: 0) - 1)?.let { "na rotatória, pegue a $it saída" } ?: "entre na rotatória"
        Giro.PARADA -> "você chega à parada"
        Giro.CHEGADA -> "você chega ao destino"
    }

    private fun frase(distancia: Int?, resto: String) =
        if (distancia == null) resto.replaceFirstChar { it.uppercase() } + "." else "Em ${DISTANCIAS.getValue(distancia)}, $resto."

    fun curva(curva: Curva, distancia: Int? = null) = frase(distancia, acao(curva.giro, curva.saida))

    /** Com o nome da rua; nula quando não há o que dizer dele. */
    fun comRua(curva: Curva, distancia: Int): String? {
        val rua = curva.rua ?: return null
        val ligacao = when (curva.giro) {
            Giro.DIREITA, Giro.ESQUERDA, Giro.LEVE_DIREITA, Giro.LEVE_ESQUERDA -> "em"
            Giro.ROTATORIA -> "para"
            else -> return null
        }
        return frase(distancia, "${acao(curva.giro, curva.saida)} ${comArtigo(ligacao, rua)}")
    }

    private fun comArtigo(ligacao: String, rua: String): String {
        val tipo = rua.substringBefore(' ').substringBefore('-').lowercase()
        val junta = when {
            tipo in FEMININOS -> if (ligacao == "em") "na" else "para a"
            tipo in MASCULINOS -> if (ligacao == "em") "no" else "para o"
            else -> ligacao
        }
        // "BR-101" sairia como uma palavra só.
        return "$junta ${rua.replace(RODOVIA, "$1 $2")}"
    }

    private val ESTADOS = "ac al am ap ba ce df es go ma mg ms mt pa pb pe pi pr rj rn ro rr rs sc se sp to".split(' ')
    private val RODOVIA = Regex("""\b(BR|${ESTADOS.joinToString("|") { it.uppercase() }})-(\d+)""")
    private val FEMININOS = setOf("avenida", "rua", "rodovia", "travessa", "estrada", "praça", "via", "marginal", "ponte", "alameda", "ladeira", "vila", "br") + ESTADOS
    private val MASCULINOS = setOf("viaduto", "largo", "beco", "contorno", "corredor", "acesso", "anel", "túnel")

    private val EMENDAVEIS = setOf(Giro.DIREITA, Giro.ESQUERDA, Giro.LEVE_DIREITA, Giro.LEVE_ESQUERDA)

    /** "Vire à direita e depois à esquerda"; nula quando as duas não se emendam. */
    fun duas(primeira: Curva, segunda: Curva): String? {
        if (segunda.giro !in EMENDAVEIS || primeira.giro !in EMENDAVEIS && primeira.giro != Giro.RETORNO) return null
        val vira = setOf(Giro.DIREITA, Giro.ESQUERDA)
        val depois = acao(segunda.giro, null).let { if (primeira.giro in vira && segunda.giro in vira) it.removePrefix("vire ") else it }
        return frase(null, "${acao(primeira.giro, null)} e depois $depois")
    }

    private val LIMITES = linkedMapOf(30 to "trinta", 40 to "quarenta", 50 to "cinquenta", 60 to "sessenta", 80 to "oitenta", 100 to "cem", 110 to "cento e dez")
    private const val RADAR_LONGE_M = 600

    /** O limite que não está gravado não é dito. */
    fun radar(limite: Int?, distancia: Int?) = frase(distancia?.coerceAtMost(RADAR_LONGE_M), "radar" + LIMITES[limite]?.let { " de $it" }.orEmpty())

    /** Todas as que o app traz gravadas. */
    fun gravadas(): List<String> {
        val curvas = Giro.entries.filter { it != Giro.ROTATORIA }.map { Curva(0.0, it) } +
            (listOf(null) + (1..SAIDAS.size)).map { Curva(0.0, Giro.ROTATORIA, saida = it) }
        val duplas = Giro.entries.flatMap { a -> Giro.entries.mapNotNull { b -> duas(Curva(0.0, a), Curva(1.0, b)) } }
        val radares = (listOf<Int?>(null) + LIMITES.keys).flatMap { l -> (listOf<Int?>(null) + DISTANCIAS.keys.filter { it <= RADAR_LONGE_M }).map { radar(l, it) } }
        return radares + curvas.flatMap { c -> listOf(curva(c)) + DISTANCIAS.keys.map { curva(c, it) } } + duplas + CHEGOU + CHEGOU_PARADA
    }

    /** Nome do arquivo de uma frase: não diz a rua a quem olhar a pasta. */
    fun arquivo(frase: String) = MessageDigest.getInstance("SHA-256").digest(frase.toByteArray()).take(12).joinToString("") { "%02x".format(it) }
}

/** Decide o que falar e quando, uma vez cada coisa. Sem Android. */
class Locutor {
    private var caminho: Caminho? = null
    private val primeiro = mutableSetOf<Double>()
    private val segundo = mutableSetOf<Double>()
    private var chegou = false
    private var parada: Destino? = null

    /**
     * A frase desta hora, ou nula. [duracao] diz quantos segundos uma frase leva, e é nula para a que não está pronta: aí vai
     * a gravada, sem a rua. O que acabaria depois da curva não é dito.
     */
    fun passo(agora: Long, navegador: Navegador, duracao: (String) -> Double?): String? {
        // O trânsito novo troca a rota por outra igual: o que já foi dito continua dito.
        if (navegador.rota.caminho !== caminho) {
            caminho = navegador.rota.caminho
            primeiro.clear()
            segundo.clear()
        }
        if (navegador.fase == Fase.CHEGOU) return if (chegou) null else Frases.CHEGOU.also { chegou = true }
        if (navegador.parada !== parada) {
            parada = navegador.parada
            if (parada != null) return Frases.CHEGOU_PARADA
        }
        val (curva, falta) = navegador.curva(agora) ?: return null
        val velocidade = (navegador.posicao?.velocidade ?: 0f).toDouble()
        val perto = max(velocidade * ANTES_S, MINIMO_M)
        val longe = longe(velocidade)
        if (falta < MINIMO_M || curva.em in segundo) return null

        val frase = if (falta <= perto) {
            val estreia = curva.em !in primeiro
            segundo += curva.em
            if (curva.giro == Giro.CHEGADA || curva.giro == Giro.PARADA) return null
            val seguinte = navegador.proximas.second?.takeIf { it.em - curva.em <= EMENDA_M }
            val dupla = seguinte?.let { Frases.duas(curva, it) }
            if (dupla != null) {
                primeiro += seguinte.em
                segundo += seguinte.em
                dupla
            } else {
                Frases.curva(curva, if (estreia) Frases.distancias(falta).firstOrNull() else null)
            }
        } else if (falta <= longe && curva.em !in primeiro) {
            primeiro += curva.em
            // Quase na hora do segundo aviso: este já basta, ou a voz diria a mesma coisa duas vezes seguidas.
            if (falta - perto < velocidade * JUNTO_S) segundo += curva.em
            val distancias = Frases.distancias(falta)
            distancias.firstNotNullOfOrNull { d -> Frases.comRua(curva, d)?.takeIf { duracao(it) != null } }
                ?: Frases.curva(curva, distancias.firstOrNull())
        } else {
            return null
        }
        return frase.takeIf { (duracao(it) ?: 0.0) * velocidade < falta }
    }

    companion object {
        private const val ANTES_S = 7
        private const val MINIMO_M = 50.0
        private const val LONGE_M = 300.0
        private const val LONGE_RAPIDO_M = 1000.0
        private const val RAPIDO_KMH = 80
        private const val EMENDA_M = 150.0
        private const val JUNTO_S = 5

        /** A quantos metros da curva sai o primeiro aviso, com [velocidade] em metros por segundo. */
        fun longe(velocidade: Double) = if (velocidade * 3.6 > RAPIDO_KMH) LONGE_RAPIDO_M else LONGE_M

        /** As frases com rua que esta rota vai pedir, da curva mais próxima para a mais distante. */
        fun preparar(rota: Rota, metros: Double): List<String> {
            var antes = metros
            return rota.curvas.filter { it.em > metros }.mapNotNull { curva ->
                val espaco = curva.em - antes
                antes = curva.em
                val inicio = max(0.0, curva.em - LONGE_RAPIDO_M)
                val segundos = rota.faltam(inicio) - rota.faltam(curva.em)
                val rapido = segundos > 0 && (curva.em - inicio) / segundos * 3.6 > RAPIDO_KMH
                Frases.distancias(minOf(espaco, if (rapido) LONGE_RAPIDO_M else LONGE_M)).firstOrNull()?.let { Frases.comRua(curva, it) }
            }.distinct()
        }
    }
}

/** Uma frase guardada no celular. */
data class FraseGuardada(val arquivo: String, val bytes: Long, val feita: Long)

object RegrasFrases {
    private const val VALIDADE_MS = 30 * 24 * 3_600_000L
    private const val TETO_BYTES = 50_000_000L

    /** As que devem sair: as de mais de 30 dias e, passando de 50 MB, as mais antigas. */
    fun vencidas(guardadas: List<FraseGuardada>, agora: Long): List<String> {
        var soma = 0L
        return guardadas.sortedByDescending { it.feita }.filter { f ->
            val velha = agora - f.feita > VALIDADE_MS
            if (!velha) soma += f.bytes
            velha || soma > TETO_BYTES
        }.map { it.arquivo }
    }
}

/** Som sem compressão, de um canal e 16 bits. */
object Onda {
    fun wav(amostras: FloatArray, taxa: Int): ByteArray {
        val bytes = amostras.size * 2
        val b = ByteBuffer.allocate(44 + bytes).order(ByteOrder.LITTLE_ENDIAN)
        b.put("RIFF".toByteArray()).putInt(36 + bytes).put("WAVEfmt ".toByteArray()).putInt(16).putShort(1).putShort(1)
        b.putInt(taxa).putInt(taxa * 2).putShort(2).putShort(16).put("data".toByteArray()).putInt(bytes)
        for (a in amostras) b.putShort((a.coerceIn(-1f, 1f) * Short.MAX_VALUE).toInt().toShort())
        return b.array()
    }
}
