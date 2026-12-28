package br.painelcentral

/** Vistas do painel. [volta] é para onde se vai ao voltar um passo; nula na tela inicial. */
enum class Vista(val volta: Vista?) {
    INICIO(null),
    PLAYER(INICIO),
    DIVIDIDA(INICIO),
    MENSAGENS(INICIO),
    GPS(INICIO),
    AJUSTES(INICIO),
    TEMAS(AJUSTES),
    CARRO(AJUSTES),
    TAMANHOS(AJUSTES),
    BRILHO(AJUSTES),
    DIAGNOSTICO(AJUSTES),
    BLUETOOTH(AJUSTES),
    ALVOS(DIAGNOSTICO),
    SIMULACAO(DIAGNOSTICO),
    AJUSTES_GPS(AJUSTES),
    VIAGEM(DIAGNOSTICO),
}

/** Cartões do menu de ajustes, na ordem em que aparecem. */
enum class CartaoAjuste(val nome: String, val icone: Int) {
    TEMA("Tema do painel", R.drawable.tema),
    CARRO("Cor do carro", R.drawable.carro),
    ANIMACOES("Animações", R.drawable.animacoes),
    BRILHO("Imagem", R.drawable.brilho),
    BLUETOOTH("Bluetooth", R.drawable.bluetooth),
    MENSAGENS("Mensagens", R.drawable.mensagem),
    GPS("GPS", R.drawable.gps),
    PERMISSOES("Permissões", R.drawable.permissoes),
    DIAGNOSTICO("Diagnóstico", R.drawable.diagnostico),
    TELA_CHEIA("Tela cheia", R.drawable.telacheia),
    DEPURACAO("Depuração USB", R.drawable.depuracao),
    TAMANHOS("Tamanhos", R.drawable.tamanhos),
}

/** Menu de ajustes, sem depender do Android. Medidas do desenho, de 1000 de largura. */
object RegrasAjustes {
    private const val BORDA = 32
    private const val TOPO = 104
    private const val VAO = 16
    private const val POR_LINHA = 4

    /** Os ajustes do GPS abertos por "Toque para definir" voltam ao GPS, e não ao menu. */
    fun volta(vista: Vista, veioDoGps: Boolean) = if (vista == Vista.AJUSTES_GPS && veioDoGps) Vista.GPS else vista.volta

    fun detalheBluetooth(conectado: Boolean, nome: String?) = when {
        !conectado -> "Toque para conectar"
        nome == null -> "Conectado"
        else -> "Conectado: $nome"
    }

    /**
     * Lugar de cada um dos [quantos] cartões, em duas linhas, ou três quando duas não bastam, numa tela de [altura]. Na do
     * celular, mais baixa, o texto vai ao lado do ícone e precisa de largura: mais de nove pedem a quarta linha.
     */
    fun lugares(quantos: Int, altura: Int): List<Caixa> {
        val linhas = if (quantos <= 2 * POR_LINHA) 2 else if (quantos <= 9 || altura >= RegrasMedidas.ALTURA_CHEIA) 3 else 4
        val vao = if (linhas == 4) 10 else VAO
        val colunas = (quantos + linhas - 1) / linhas
        val w = (1000 - 2 * BORDA - (colunas - 1) * VAO) / colunas
        val h = (altura - TOPO - (if (linhas == 4) 14 else 24) - (linhas - 1) * vao) / linhas
        return List(quantos) { Caixa(BORDA + it % colunas * (w + VAO), TOPO + it / colunas * (h + vao), w, h) }
    }

    /** Altura que o ícone sobre o nome e o detalhe ocupam. */
    const val ALTURA_EM_PE = 126

    /** Três linhas na tela do celular, mais baixa que a da central: o ícone vai ao lado do texto, senão sairia cortado. */
    fun deitado(alturaDoCartao: Int) = alturaDoCartao < ALTURA_EM_PE

    /** A tela cheia só aparece quando dá para usar; a depuração, que serve a ela, com a permissão do PC; os tamanhos, em uso. */
    fun cartoes(podeTelaCheia: Boolean, emTelaCheia: Boolean, podeDepuracao: Boolean = false) = CartaoAjuste.entries.filter {
        when (it) {
            CartaoAjuste.TELA_CHEIA -> podeTelaCheia
            CartaoAjuste.DEPURACAO -> podeTelaCheia && podeDepuracao
            CartaoAjuste.TAMANHOS -> emTelaCheia
            else -> true
        }
    }

    fun situacao(estado: EstadoPainel) = when (estado) {
        EstadoPainel.SEM_CABO -> "Conecte o cabo na central"
        EstadoPainel.SEM_CAPTURA -> "Toque em Começar"
        EstadoPainel.ENVIANDO -> "Enviando a tela"
        else -> estado.texto
    }

    /** O botão do alto: para o que está em andamento, ou começa se houver central. */
    fun podeUsarBotao(capturando: Boolean, conectada: Boolean) = capturando || conectada
}
