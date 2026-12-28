package br.painelcentral

import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min

/** Onde a pista fica, nas medidas do desenho: nasce no visor e se abre até [fim]. */
data class MedidasPista(val topo: Float, val fim: Float, val horizonte: Float, val chao: Float, val abertura: Float) {
    /** Distância do centro até a linha, na altura [y]. */
    fun lado(y: Float) = abertura * (y - horizonte)
    fun meiaLinha(y: Float) = RegrasPista.LINHA * (y - horizonte)
}

/** Quanto de cada peça já apareceu na entrada, de 0 a 1. [distancia] cai de 1 a 0 enquanto o carro chega ao lugar. */
data class Entrada(val lanternas: Float, val carro: Float, val pista: Float, val distancia: Float) {
    companion object {
        val COMPLETA = Entrada(0f, 1f, 1f, 0f)
    }
}

/** A pista embaixo do carro da tela inicial: quando anda, com que rapidez e onde cabe. Sem Android. */
object RegrasPista {
    /** Cada desenho vira uma imagem para a central, que já engasgou por excesso. */
    const val PASSO_MS = 67L
    const val LINHA = 0.022f

    /** Mais que meio vão por imagem e as faixas pareceriam andar para trás. */
    const val MAIOR_AVANCO = 0.4f
    private const val ABERTURA = 0.56f
    private const val CARRO_IDEAL = 380f
    private const val ACIMA_DO_VISOR = 122
    private const val VAO = 0.34f
    private const val TRACO = 0.17f
    private const val QUEDA_KMH = 3

    fun anima(naFrente: Boolean, enviando: Boolean, pausada: Boolean, engasgou: Boolean) = naFrente && enviando && !pausada && !engasgou

    /** Quanto a pista anda, em vãos entre faixas, em [segundos]. */
    fun avanco(kmh: Float, segundos: Float) = if (kmh <= 0) 0f else min(MAIOR_AVANCO, (0.35f + kmh / 42) * segundos)

    /** Chega aos poucos à velocidade medida, que só vem uma vez por segundo. */
    fun aproximar(atual: Float, alvo: Float, segundos: Float, rapidez: Float, folga: Float): Float {
        val novo = alvo + (atual - alvo) * exp(-rapidez * segundos)
        return if (novo - alvo in -folga..folga) alvo else novo
    }

    /** As lanternas acendem no escuro, o carro aparece vindo de perto, e a pista por último. */
    fun entrada(segundos: Float): Entrada {
        if (segundos >= ENTRADA_S) return Entrada.COMPLETA
        return Entrada(
            lanternas = suave(segundos / 0.25f) * (1 - suave((segundos - 1) / 0.5f)),
            carro = suave((segundos - 0.35f) / 0.7f),
            pista = suave((segundos - 0.8f) / 0.8f),
            distancia = 1 - suave(segundos / 1.2f),
        )
    }

    private fun suave(x: Float) = x.coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }

    const val ENTRADA_S = 1.6f

    fun medidas(m: MedidasInicio, comAviso: Boolean): MedidasPista {
        val chao = m.altura - m.barra
        val horizonte = (m.visor.base - ACIMA_DO_VISOR).toFloat()
        // Volume e música ficam dos lados: a linha não pode entrar neles.
        val livre = min(500 - m.volume.direita, m.controles.x - 500)
        val cabe = livre / (max(m.volume.base, m.controles.base) - horizonte) - LINHA
        return MedidasPista(
            topo = m.visor.base + 2f,
            fim = if (comAviso) m.aviso.y - 4f else chao - 2f,
            horizonte = horizonte,
            chao = chao - 2f,
            abertura = min(ABERTURA * m.carro.w / CARRO_IDEAL, cabe),
        )
    }

    /** Começo e fim de cada faixa, de cima para baixo da tela; com a [fase] crescendo, elas vêm na direção de quem olha. */
    fun faixas(m: MedidasPista, fase: Float): List<Pair<Float, Float>> {
        val alcance = m.chao - m.horizonte
        return (-1..8).mapNotNull { n ->
            val perto = 1 + (n + 1 - fase) * VAO
            val longe = perto + TRACO
            if (longe <= PERTO_DEMAIS) return@mapNotNull null
            val cima = max(m.topo, m.horizonte + alcance / longe)
            val baixo = min(m.fim, m.horizonte + alcance / max(perto, PERTO_DEMAIS))
            if (baixo > cima) cima to baixo else null
        }
    }

    private const val PERTO_DEMAIS = 0.9f

    /** Compara uma medida do GPS com a anterior: a mesma medida lida de novo não muda nada. */
    class Freio {
        private var kmh: Int? = null
        private var em = -1L
        var aceso = false
            private set

        fun medir(novo: Int?, quando: Long) {
            val antes = kmh
            if (novo == null) aceso = false
            else if (quando == em) return
            else aceso = antes != null && antes - novo >= QUEDA_KMH
            kmh = novo
            em = quando
        }
    }
}

/** Situação da animação nesta conexão; quem envia a imagem, em outra linha de execução, conta como foi cada envio. */
object AnimacaoCarro {
    /** Hora do último movimento: num envio preso, a pista pode já ter parado quando ele acaba. */
    @Volatile
    private var moveuEm = -1L

    fun moveu(agora: Long) {
        moveuEm = agora
    }

    /** Conexão em que a pessoa saiu da tela inicial: ao voltar, o carro já está inteiro. */
    @Volatile
    private var saiuNa = -1

    fun saiu(conexao: Int) {
        if (mostrando(conexao)) saiuNa = conexao
    }

    @Volatile
    private var engasgouNa = -1

    /** Conexão e hora em que as imagens começaram a chegar à central. */
    @Volatile
    private var chegada: Pair<Int, Long>? = null

    /**
     * Um envio acabou. Preso no começo da conexão, só adia a entrada; depois, para a animação até a próxima conexão.
     * Verdadeiro se a parou agora.
     */
    fun enviou(conexao: Int, inicio: Long, fim: Long, engasgou: Boolean): Boolean {
        val desde = chegada?.takeIf { it.first == conexao }?.second
        if (desde == null || engasgou && inicio < desde + ESPERA_MS) {
            chegada = conexao to fim
            return false
        }
        if (!engasgou || moveuEm < inicio || engasgada(conexao)) return false
        engasgouNa = conexao
        return true
    }

    fun engasgada(conexao: Int) = engasgouNa == conexao

    fun mostrando(conexao: Int) = chegada?.first == conexao

    /**
     * Segundos desde o começo da entrada; negativo enquanto ela espera. Conta da chegada da imagem, e não da abertura
     * do app, e a central não avisa quando a mostra: por isso a [ESPERA_MS]. Interrompida, vale como acabada.
     */
    fun segundosDeEntrada(conexao: Int, agora: Long): Float {
        if (engasgada(conexao) || saiuNa == conexao) return RegrasPista.ENTRADA_S
        val (qual, desde) = chegada ?: return -1f
        return if (qual == conexao) (agora - desde - ESPERA_MS) / 1000f else -1f
    }

    const val ESPERA_MS = 1000L
}
