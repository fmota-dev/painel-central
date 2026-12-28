package br.painelcentral

/** Em que pé está uma chamada do telefone, na ordem em que a faixa as prefere. */
enum class EstadoChamada(val texto: String) {
    TOCANDO("Ligação recebida"),
    CHAMANDO("Chamando"),
    ATIVA("Em ligação"),
    ESPERA("Em espera"),
}

/** Uma chamada como a faixa a vê; sem [numero], quem liga o escondeu. */
data class Chamada(val id: Int, val estado: EstadoChamada, val numero: String?, val nome: String? = null) {
    /**
     * As duas linhas da faixa. Oculta, ela não diz quem é: no carro, os outros também veem a tela. Aberta pelo olho,
     * mostra o nome e o número; sem nome, ou em espera, a segunda linha diz em que pé está.
     */
    fun linhas(aberta: Boolean) = when {
        !aberta -> estado.texto to "Toque no olho"
        nome != null && estado == EstadoChamada.ESPERA -> nome to listOfNotNull(estado.texto, numero).joinToString(" · ")
        nome != null -> nome to (numero ?: estado.texto)
        else -> (numero ?: "Número desconhecido") to estado.texto
    }
}

enum class BotaoLigacao(val texto: String) {
    ATENDER_VIVA_VOZ("Viva-voz"),
    ATENDER_NO_CELULAR("No celular"),
    RECUSAR("Recusar"),
    VIVA_VOZ("Viva-voz"),
    RETOMAR("Retomar"),
    DESLIGAR("Desligar"),
}

/** Lugar da faixa em 1000x600, e o das peças dentro dela. */
data class MedidasFaixa(val lugar: Caixa, val nome: Caixa, val estado: Caixa, val olho: Caixa, val botoes: List<Caixa>, val fonteNome: Int, val fonteBotao: Int)

/** Faixa de ligação sobre o mapa ou o painel. Sem depender do Android. */
object RegrasLigacao {
    /** Só as do telefone: as de outros apps, como o WhatsApp, cada um comanda. Numa conferência, vale a conversa toda. */
    fun conta(deOutroApp: Boolean, dentroDeConferencia: Boolean) = !deOutroApp && !dentroDeConferencia

    /** A chamada que a faixa mostra: quem está tocando espera resposta e vem antes; em espera, só sem outra. */
    fun escolher(chamadas: List<Chamada>) =
        EstadoChamada.entries.firstNotNullOfOrNull { estado -> chamadas.firstOrNull { it.estado == estado } }

    fun botoes(estado: EstadoChamada) = when (estado) {
        EstadoChamada.TOCANDO -> listOf(BotaoLigacao.ATENDER_VIVA_VOZ, BotaoLigacao.ATENDER_NO_CELULAR, BotaoLigacao.RECUSAR)
        EstadoChamada.CHAMANDO, EstadoChamada.ATIVA -> listOf(BotaoLigacao.VIVA_VOZ, BotaoLigacao.DESLIGAR)
        EstadoChamada.ESPERA -> listOf(BotaoLigacao.RETOMAR, BotaoLigacao.DESLIGAR)
    }

    /**
     * Num app em tela cheia, embaixo, longe da próxima curva e do botão da central; na tela dividida, só do lado do
     * painel.
     */
    fun medidas(dividida: Boolean, botoes: Int): MedidasFaixa {
        val lugar = if (dividida) Caixa(596, 426, 392, 170) else Caixa(140, 476, 848, 112)
        val vao = if (dividida) 8 else 12
        // Com dois botões sobra lugar para o texto.
        val inicio = if (dividida) vao else if (botoes == 2) 404 else 344
        val largura = (lugar.w - inicio - vao * botoes) / botoes
        return MedidasFaixa(
            lugar,
            nome = if (dividida) Caixa(16, 1, 288, 42) else Caixa(92, 12, inicio - 98, 48),
            estado = if (dividida) Caixa(16, 44, 288, 34) else Caixa(92, 60, inicio - 98, 34),
            olho = if (dividida) Caixa(308, 3, 76, 76) else Caixa(8, 14, 78, 84),
            botoes = List(botoes) { Caixa(inicio + it * (largura + vao), if (dividida) 82 else 14, largura, if (dividida) 80 else 84) },
            fonteNome = if (dividida) 26 else 30,
            fonteBotao = if (dividida) 22 else 24,
        )
    }

    /** Um dedo que já ia para o mapa não pode atender nem desligar: só vale o que desceu depois de a pessoa ver o botão. */
    fun valeToque(desceu: Long, botoesDesde: Long) = desceu - botoesDesde >= ESPERA_MS

    /** O que vai ao registro: nunca quem é. */
    fun linha(estado: EstadoChamada?) = "Ligação: ${estado?.texto ?: "Encerrada"}"

    /** Nome ou número pode estar na imagem: na faixa, ou na lista e no teclado do Telefone. */
    fun exposto(faixa: Boolean, aberto: Atalho?, painelNaFrente: Boolean) =
        faixa || (aberto == Atalho.TELEFONE && !painelNaFrente)

    /**
     * O Telefone aberto na central faz a tela de chamada dele abrir ali, por cima do mapa e com quem liga à mostra. Ele
     * sai logo que a chamada chega ou muda, e ao se voltar dele ao painel; aberto depois, fica: a pessoa pode precisar
     * do teclado durante a ligação.
     */
    fun tirarTelefone(desdeMudanca: Long?, voltouDele: Boolean) =
        voltouDele || (desdeMudanca != null && desdeMudanca <= TELEFONE_SE_ABRINDO_MS)

    /** Modo do som do celular, em AudioManager.MODE_*: qualquer um que não seja o normal é toque ou conversa. */
    fun emChamada(modoDoSom: Int) = modoDoSom != 0

    private const val TELEFONE_SE_ABRINDO_MS = 5000L
    private const val ESPERA_MS = 1000L
}

/** Segura a cópia da imagem para o diagnóstico enquanto ela mostrar quem liga, e um pouco depois, até a troca de tela acabar. */
class Sigilo {
    private var exposto = false
    private var desde: Long? = null

    @Synchronized
    fun mudar(agora: Long, expostoAgora: Boolean) {
        if (exposto && !expostoAgora) desde = agora
        exposto = expostoAgora
    }

    @Synchronized
    fun podeCopiar(agora: Long) = !exposto && desde.let { it == null || agora - it >= SOBRA_MS }

    private companion object {
        const val SOBRA_MS = 1000L
    }
}
