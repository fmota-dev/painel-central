package br.painelcentral

/** Tela dividida: o mapa à esquerda, do lado do motorista, e o painel à direita. Sem depender do Android. */
object RegrasDividida {
    /** Parte da imagem que fica com o mapa, em 1000. */
    const val MAPA = 584

    /** Só os de mapa ganham com ela. */
    private val apps = setOf(Atalho.WAZE, Atalho.MAPS)

    fun largura(tela: Int) = tela * MAPA / 1000

    /** Mais estreito, o app precisa de letras um pouco menores que na tela cheia: 200 no lugar de 244. */
    fun densidade(daTela: Int) = daTela * 82 / 100

    /** Dividir exige uma segunda tela, que só o ajudante cria. */
    fun pode(aberto: Atalho?, telaVirtual: Boolean) = telaVirtual && aberto in apps

    /**
     * Passos do gesto de dois dedos que aproxima ou afasta: em cada um, o lugar dos dois na tela do mapa. Fica no meio
     * livre do Waze e do Maps: sobre um botão deles, o gesto seria do botão.
     */
    fun zoom(aproximar: Boolean, largura: Int, altura: Int): List<Pair<Ponto, Ponto>> {
        val y = altura * 225f / 600
        val afastamentos = (0..PASSOS_ZOOM).map { PERTO + (LONGE - PERTO) * it / PASSOS_ZOOM }
        return (if (aproximar) afastamentos else afastamentos.reversed()).map {
            Ponto((292 - it) * largura / MAPA, y) to Ponto((292 + it) * largura / MAPA, y)
        }
    }

    /** Sobre o mapa, na beirada do motorista: ali o Waze e o Maps não têm botão, e a pinça acima não passa. */
    val MAIS_ZOOM = Caixa(12, 196, 72, 72)
    val MENOS_ZOOM = Caixa(12, 276, 72, 72)

    /** O ponto, em 1000 de largura, é de um dos botões de zoom. */
    fun noZoom(x: Float, y: Float) = listOf(MAIS_ZOOM, MENOS_ZOOM).any { x >= it.x && x < it.x + it.w && y >= it.y && y < it.y + it.h }

    private const val PERTO = 70f
    private const val LONGE = 140f
    private const val PASSOS_ZOOM = 14

    /** O lugar do toque só vai ao registro quando é do painel: num app, diria o que a pessoa digita. */
    fun anotaLugar(painelNaFrente: Boolean, noMapa: Boolean) = painelNaFrente && !noMapa

    /** O app abre como a pessoa o deixou da última vez; quem nunca dividiu, em tela cheia. */
    fun abrirDividido(atalho: Atalho, telaVirtual: Boolean, lembrado: Boolean) = lembrado && pode(atalho, telaVirtual)
}

data class Ponto(val x: Float, val y: Float)

/** De que lado é o gesto: vale o ponto em que o dedo desceu, mesmo que ele atravesse para o outro. */
class LadoDoToque {
    private var noMapa = false

    fun noMapa(desceu: Boolean, x: Float, y: Float, larguraDaTela: Int, dividida: Boolean): Boolean {
        val escala = 1000f / larguraDaTela
        if (desceu) noMapa = dividida && x < RegrasDividida.largura(larguraDaTela) && !RegrasDividida.noZoom(x * escala, y * escala)
        return noMapa
    }
}
