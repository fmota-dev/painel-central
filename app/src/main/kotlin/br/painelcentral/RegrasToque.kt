package br.painelcentral

import kotlin.math.abs

/** Medidas da tela deitada informadas à central, que as usa para posicionar o toque. */
data class TelaInformada(val maior: Int, val menor: Int)

/** Como a central manda a posição do dedo. */
enum class ModoToque(val texto: String) {
    /** Em pontos da largura informada, contados da borda esquerda: dá para enviar só parte da tela. */
    PONTOS("pontos"),

    /** Como parte da tela inteira: a imagem precisa mostrar a tela toda para o toque acertar. */
    FRACAO("fração da tela"),
}

/** O que a faixa declarada pela central significa, sem depender do Android. */
object RegrasToque {
    private const val FOLGA = 10
    private const val TOLERANCIA = 2

    /**
     * Pontos do teste das beiradas, em 1000x600. Os dois primeiros são os do YouTube que não pegaram no carro em
     * 2026-12-24: o X da lista e a seta que minimiza o vídeo. O meio serve de comparação.
     */
    val ALVOS = listOf(
        962 to 36, 36 to 32, 500 to 300, 985 to 250, 930 to 285, 15 to 250, 500 to 18, 750 to 36, 500 to 585, 980 to 580,
    )

    fun linhaDoAlvo(alvo: Pair<Int, Int>, caiu: Pair<Int, Int>, andou: Int) =
        "Alvo ${alvo.first},${alvo.second}: caiu em ${caiu.first},${caiu.second}, dedo andou $andou"

    /** Um pouco menor que a real: só assim a faixa declarada mostra se acompanha o que foi informado. */
    fun larguraInformada(real: Int) = real - FOLGA

    /** Medidas respondidas à central: só a [parte] enviada, ou a tela inteira com a folga da medida. */
    fun informada(real: TelaInformada, parte: Int?) = TelaInformada(parte ?: larguraInformada(real.maior), real.menor)

    /** Faixas de X e Y do dispositivo [id] no texto de `dumpsys input`; nulo se não estiverem lá. */
    fun faixa(texto: String, id: Int): Pair<Int, Int>? {
        val leitor = texto.indexOf("Input Reader State")
        if (leitor < 0) return null
        val inicio = Regex("""\n  Device $id: """).find(texto, leitor)?.range?.last ?: return null
        val fim = Regex("""\n  Device -?\d+: """).find(texto, inicio)?.range?.first ?: texto.length
        val eixos = Regex("""Raw Touch Axes:\s*\n\s*X: min=-?\d+, max=(\d+)[^\n]*\n\s*Y: min=-?\d+, max=(\d+)""")
            .find(texto.substring(inicio, fim)) ?: return null
        return eixos.groupValues[1].toInt() to eixos.groupValues[2].toInt()
    }

    /** O que gravar: provado uma vez que a central manda fração, a faixa declarada não convence do contrário. */
    fun aGravar(medido: ModoToque, desmentido: Boolean) = if (desmentido) ModoToque.FRACAO else medido

    /** O celular conta o toque em pé ou deitado; o lado maior da faixa é sempre o comprido da tela. */
    fun modo(faixa: Pair<Int, Int>, informada: Int, real: Int): ModoToque {
        val maior = maxOf(faixa.first, faixa.second)
        return when {
            abs(maior - informada) <= TOLERANCIA -> ModoToque.FRACAO
            abs(maior - real) <= TOLERANCIA -> ModoToque.PONTOS
            else -> ModoToque.FRACAO
        }
    }
}
