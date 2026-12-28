package br.painelcentral

import android.content.Context
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Tamanho escolhido de cada grupo de peças, em porcentagem do ideal. */
data class Tamanhos(val velocidade: Int = IDEAL, val carro: Int = IDEAL, val musica: Int = IDEAL, val botoes: Int = IDEAL) {
    fun ajustados() = Tamanhos(limitar(velocidade), limitar(carro), limitar(musica), limitar(botoes))

    companion object {
        const val IDEAL = 100

        /** Como o app começa: o carro em destaque, e a velocidade menor que o ideal do desenho. */
        val PADRAO by lazy { Tamanhos(velocidade = 80, carro = 115) }
        const val MENOR = 70
        const val MAIOR = 125
        const val PASSO = 5
        private fun limitar(valor: Int) = valor.coerceIn(MENOR, MAIOR)
    }
}

/** Lugar de uma peça, nas medidas do desenho. */
data class Caixa(val x: Int, val y: Int, val w: Int, val h: Int) {
    val direita get() = x + w
    val base get() = y + h
    fun contem(px: Float, py: Float) = px >= x && px < direita && py >= y && py < base
    fun cobre(outra: Caixa) = x < outra.direita && outra.x < direita && y < outra.base && outra.y < base
}

/** Onde fica e que tamanho tem cada peça da tela inicial, em 1000 por [altura]. */
data class MedidasInicio(
    val altura: Int,
    val hora: Caixa, val fonteHora: Int,
    val dia: Caixa, val data: Caixa, val fonteDia: Int,
    val volume: Caixa,
    val visor: Caixa, val velocidade: Caixa, val fonteVelocidade: Int, val unidade: Caixa, val fonteUnidade: Int,
    val carro: Caixa,
    /** Com aviso, o carro encolhe para os dois caberem. */
    val carroMenor: Caixa, val aviso: Caixa, val fonteAviso: Int,
    val capa: Caixa, val nome: Caixa, val fonteNome: Int, val artista: Caixa, val fonteArtista: Int, val controles: Caixa,
    val barra: Int, val iconeAtalho: Int, val fonteAtalho: Int,
) {
    val musica get() = Caixa(controles.x, capa.y - 8, controles.w, artista.base - capa.y + 8)
}

/** Medidas do painel, sem depender do Android. */
object RegrasMedidas {
    const val ALTURA_COM_FAIXAS = 450
    const val ALTURA_CHEIA = 600

    /**
     * Botão que a central mantém sobre a imagem, em 1000x600: o toque ali abre o menu dela e não chega ao fim aqui.
     * Medido no carro e conferido no programa de uma central da mesma família, que não tem opção de desligá-lo.
     */
    val BOTAO_DA_CENTRAL = Caixa(25, 437, 102, 103)

    /** Ponta esquerda da barra de baixo, que fica sem atalho por causa dele. */
    val CANTO_LIVRE = BOTAO_DA_CENTRAL.direita + 13

    /** A tela cheia da central é 5:3; a de um celular deitado é bem mais comprida. */
    fun alturaPara(largura: Int, altura: Int) = if (altura >= largura * 0.58f) ALTURA_CHEIA else ALTURA_COM_FAIXAS

    /** O desenho com faixas, para o celular fora do carro. */
    val comFaixas = MedidasInicio(
        altura = ALTURA_COM_FAIXAS,
        hora = Caixa(40, 40, 260, 84), fonteHora = 76,
        dia = Caixa(40, 138, 260, 32), data = Caixa(40, 170, 260, 34), fonteDia = 24,
        volume = Caixa(40, 248, 208, 72),
        visor = Caixa(310, 0, 380, 134), velocidade = Caixa(330, 10, 340, 84), fonteVelocidade = 90,
        unidade = Caixa(340, 96, 320, 28), fonteUnidade = 20,
        carro = Caixa(320, 150, 360, 180), carroMenor = Caixa(370, 144, 260, 130),
        aviso = Caixa(330, 280, 340, 58), fonteAviso = 26,
        capa = Caixa(786, 24, 120, 120), nome = Caixa(716, 158, 260, 36), fonteNome = 26,
        artista = Caixa(716, 194, 260, 30), fonteArtista = 22, controles = Caixa(724, 246, 244, 72),
        barra = 104, iconeAtalho = 36, fonteAtalho = 20,
    )

    // Medidas ideais em 1000x600: as maiores em que as três colunas e a barra cabem juntas.
    private const val VISOR = 222f
    private const val CARRO = 380f
    private const val CAPA = 180f
    private const val NOME = 44f
    private const val ARTISTA = 36f
    private const val BOTAO = 92f
    private const val NIVEL = 72f
    private const val BARRA = 132f
    private const val BORDA = 20
    private const val VAO = 10

    /**
     * Tela cheia com os [pedidos] do usuário. O espaço é um só: onde a soma não cabe, as peças que o
     * disputam encolhem juntas, na mesma proporção. Quem foi aumentado ainda fica maior que antes.
     */
    fun cheia(pedidos: Tamanhos): MedidasInicio {
        val p = pedidos.ajustados()
        var v = p.velocidade / 100f
        var c = p.carro / 100f
        var m = p.musica / 100f
        var b = p.botoes / 100f

        fun folga(espaco: Float, ocupado: Float) = min(1f, espaco / ocupado)
        // Metade da largura: carro com a música, e carro com o volume.
        val lado = 500f - BORDA - VAO
        folga(lado, CARRO / 2 * c + 3 * BOTAO * m).let { c *= it; m *= it }
        folga(lado, CARRO / 2 * c + (2 * BOTAO + NIVEL) * b).let { c *= it; b *= it }
        // Altura: visor, carro e barra no centro; capa, textos, botões e barra à direita.
        folga(ALTURA_CHEIA - 2.4f * VAO, VISOR * v + CARRO / 2 * c + BARRA * b).let { v *= it; c *= it; b *= it }
        folga(ALTURA_CHEIA - 5.4f * VAO, (CAPA + NOME + ARTISTA + BOTAO) * m + BARRA * b).let { m *= it; b *= it }

        fun n(valor: Float) = valor.toInt()
        val barra = n(BARRA * b)
        val chao = ALTURA_CHEIA - barra

        val botaoVolume = n(BOTAO * b)
        val volume = Caixa(BORDA, min(chao - 16 - botaoVolume, BOTAO_DA_CENTRAL.y - botaoVolume * 2 / 3), 2 * botaoVolume + n(NIVEL * b), botaoVolume)

        val visor = Caixa(310, 0, 380, n(VISOR * v))
        val carroAlto = n(CARRO / 2 * c)
        val carro = Caixa(500 - carroAlto, visor.base + (chao - visor.base - carroAlto) / 2, 2 * carroAlto, carroAlto)

        val botaoMusica = n(BOTAO * m)
        val controles = Caixa(1000 - BORDA - 3 * botaoMusica, chao - 16 - botaoMusica, 3 * botaoMusica, botaoMusica)
        val meio = controles.x + controles.w / 2
        // O nome não passa da borda direita nem entra no visor.
        val metade = min(controles.w / 2, meio - visor.direita - 4)
        val capaLado = n(CAPA * m)
        val textos = n(NOME * m) + n(ARTISTA * m)
        val topo = max(12, (controles.y - capaLado - VAO - textos) / 2)
        val nome = Caixa(meio - metade, topo + capaLado + VAO, 2 * metade, n(NOME * m))

        val metadeAviso = min(187, min(500 - volume.direita, controles.x - 500) - VAO)
        val aviso = Caixa(500 - metadeAviso, chao - 72 - VAO, 2 * metadeAviso, 72)
        val menorAlto = min(carroAlto, min(metadeAviso, aviso.y - visor.base - 16))

        return MedidasInicio(
            altura = ALTURA_CHEIA,
            hora = Caixa(24, 28, 266, 100), fonteHora = 92,
            dia = Caixa(24, 136, 236, 38), data = Caixa(24, 174, 236, 38), fonteDia = 28,
            volume = volume,
            visor = visor,
            velocidade = Caixa(320, n(19 * v), 360, n(139 * v)), fonteVelocidade = (150 * v).roundToInt(),
            unidade = Caixa(340, n(161 * v), 320, n(40 * v)), fonteUnidade = (29 * v).roundToInt(),
            carro = carro,
            carroMenor = Caixa(500 - menorAlto, visor.base + 8, 2 * menorAlto, menorAlto),
            aviso = aviso, fonteAviso = 29 * metadeAviso / 187,
            capa = Caixa(meio - capaLado / 2, topo, capaLado, capaLado),
            nome = nome, fonteNome = (32 * m).roundToInt(),
            artista = Caixa(nome.x, nome.base, nome.w, n(ARTISTA * m)), fonteArtista = (27 * m).roundToInt(),
            controles = controles,
            barra = barra, iconeAtalho = n(48 * b), fonteAtalho = (25 * b).roundToInt(),
        )
    }
}

/** Tamanhos em uso, guardados no celular. */
object TamanhosAtuais {
    var valor = Tamanhos.PADRAO
        private set

    fun carregar(contexto: Context) {
        val salvo = preferencias(contexto)
        val padrao = Tamanhos.PADRAO
        valor = Tamanhos(
            salvo.getInt(VELOCIDADE, padrao.velocidade), salvo.getInt(CARRO, padrao.carro),
            salvo.getInt(MUSICA, padrao.musica), salvo.getInt(BOTOES, padrao.botoes),
        ).ajustados()
    }

    fun mudar(contexto: Context, novo: Tamanhos) {
        valor = novo.ajustados()
        preferencias(contexto).edit().putInt(VELOCIDADE, valor.velocidade).putInt(CARRO, valor.carro)
            .putInt(MUSICA, valor.musica).putInt(BOTOES, valor.botoes).apply()
    }

    private fun preferencias(contexto: Context) = contexto.getSharedPreferences("ajustes", Context.MODE_PRIVATE)
    private const val VELOCIDADE = "tamanhoVelocidade"
    private const val CARRO = "tamanhoCarro"
    private const val MUSICA = "tamanhoMusica"
    private const val BOTOES = "tamanhoBotoes"
}
