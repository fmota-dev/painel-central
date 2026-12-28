package br.painelcentral

/** Como a imagem enche a central. */
enum class Cheia {
    /** Tela do celular inteira, com faixas. */
    NAO,

    /** Só a parte esquerda da tela do celular. */
    JANELA,

    /** Tela virtual do tamanho da central, criada pelo ajudante. */
    VIRTUAL,
}

/** O que faz um toque no cartão Tela cheia. */
enum class ToqueTelaCheia { LIGAR_AJUDANTE, PERGUNTAR, MUDAR }

/** Tela cheia: só a parte esquerda da tela, na proporção da central, vai para ela. Sem depender do Android. */
object RegrasJanela {
    /** Largura, em pontos da tela deitada, da parte enviada; nula se a tela não for mais comprida que a central. */
    fun largura(tela: TelaInformada, pedido: PedidoVideo): Int? {
        val largura = (tela.menor.toLong() * pedido.largura / pedido.altura).toInt()
        return largura.takeIf { it in 1 until tela.maior }
    }

    /** Só com a prova de que a central manda o toque em pontos: em fração, tudo que não fosse a ponta esquerda erraria. */
    fun usar(modo: ModoToque?, permitida: Boolean, ligada: Boolean) = modo == ModoToque.PONTOS && permitida && ligada

    /** Cada jeito só serve ao tipo de toque com que acerta; sem a medida, faixas. */
    fun escolher(modo: ModoToque?, ajudante: Boolean, permitida: Boolean, ligada: Boolean) = when {
        ligada && modo == ModoToque.FRACAO && ajudante -> Cheia.VIRTUAL
        usar(modo, permitida, ligada) -> Cheia.JANELA
        else -> Cheia.NAO
    }

    /** Quanto multiplicar o toque na tela [real] para cair no mesmo lugar da tela virtual de [pedido]. */
    fun escalaDoToque(real: TelaInformada, pedido: PedidoVideo) =
        pedido.largura / real.maior.toFloat() to pedido.altura / real.menor.toFloat()

    /** Botão de volta ao painel sobre as telas do Android, em 1000x600; à direita, longe do botão da central. */
    val SAIDA = Caixa(836, 250, 144, 100)

    /** [SAIDA] nas medidas da tela virtual de [pedido]. */
    fun saida(pedido: PedidoVideo) = Caixa(
        SAIDA.x * pedido.largura / 1000, SAIDA.y * pedido.altura / 600,
        SAIDA.w * pedido.largura / 1000, SAIDA.h * pedido.altura / 600,
    )

    /** [jaUsou]: o ajudante já funcionou neste celular; [falhou]: tentou desde que a tela abriu, e nada. */
    fun toqueTelaCheia(querTelaVirtual: Boolean, ajudanteVivo: Boolean, jaUsou: Boolean, falhou: Boolean) = when {
        !querTelaVirtual || ajudanteVivo -> ToqueTelaCheia.MUDAR
        !falhou -> ToqueTelaCheia.LIGAR_AJUDANTE
        jaUsou -> ToqueTelaCheia.PERGUNTAR
        else -> ToqueTelaCheia.MUDAR
    }

    /** Densidade em que os apps ficam, na tela virtual, do mesmo tamanho que teriam na altura do celular. */
    fun densidadeVirtual(densidade: Int, real: TelaInformada, pedido: PedidoVideo) = densidade * pedido.altura / real.menor

    /** Janela só serve com imagem indo para a central; sem isso, ninguém devolveria as opções do Android. */
    fun emUso(parte: Int?, capturando: Boolean) = parte != null && capturando

    /** Toque da central além da parte enviada só existe se ela manda fração: a medida estava errada. */
    fun desmentida(x: Float, parte: Int) = x > parte + 2

    /** Largura da tela virtual que, cortada na parte enviada, dá exatamente a imagem pedida. */
    fun larguraCaptura(pedido: PedidoVideo, tela: Int, parte: Int?): Int =
        if (parte == null) pedido.largura else (pedido.largura.toLong() * tela / parte).toInt()

    /**
     * Número da tarefa de [pacote] no texto de `dumpsys activity recents`; a primeira é a mais recente.
     * Tarefa sem nenhuma tela viva não conta: trazê-la para a frente não abre o app.
     */
    fun tarefa(texto: String, pacote: String): Int? {
        val dono = Regex("""Task\{\S+ #(\d+) [^\n]*A=\d+:${Regex.escape(pacote)}[ :}]""")
        return texto.split("* Recent #").drop(1).firstNotNullOfOrNull { bloco ->
            dono.find(bloco.substringBefore('\n'))?.takeIf { "Activities=[" in bloco && "Activities=[]" !in bloco }
        }?.groupValues?.get(1)?.toInt()
    }

    /** Tarefa que está na frente, a primeira da lista; nula se for a do próprio [painel]. */
    fun naFrente(texto: String, painel: String): Int? {
        val cabecalho = texto.split("* Recent #").getOrNull(1)?.substringBefore('\n') ?: return null
        if (":$painel}" in cabecalho || ":$painel " in cabecalho) return null
        return Regex("""Task\{\S+ #(\d+) """).find(cabecalho)?.groupValues?.get(1)?.toInt()
    }
}
