package br.painelcentral

/** Apps do painel, na ordem em que aparecem. Sem pacote, vale o discador padrão do celular. */
enum class Atalho(val nome: String, val pacote: String?, val icone: Int) {
    WAZE("Waze", "com.waze", R.drawable.waze),
    MAPS("Maps", "com.google.android.apps.maps", R.drawable.maps),
    YOUTUBE("YouTube", "com.google.android.youtube", R.drawable.youtube),
    YT_MUSIC("YT Music", "com.google.android.apps.youtube.music", R.drawable.ytmusic),
    TELEFONE("Telefone", null, R.drawable.telefone),
}

enum class AcaoAtalho { ABRIR, CONFIRMAR, AVISAR_AUSENTE }

enum class EstadoPainel(val texto: String) {
    SEM_CABO("Conecte o cabo"),
    SEM_CAPTURA("Toque para autorizar"),
    ESPERANDO("Esperando a central"),
    PAUSADO("Pausado pela central"),
    ENVIANDO("Conectado"),

    /** A central não responde, ou espera a tela virtual, e quem a fazia parou: só uma conexão nova resolve. */
    RECOLOCAR("Tire e recoloque o cabo"),
}

/** O que o aviso da tela inicial faz ao ser tocado. */
enum class ToqueAviso { AUTORIZAR, ATIVAR_BOTAO, BLUETOOTH, CONECTAR_SOM, ESCOLHER_SOM, TELA_CHEIA, MENSAGENS, GPS }

/** Aviso embaixo do carro; sem [toque], só informa. */
data class Aviso(val texto: String, val toque: ToqueAviso? = null)

/** Onde o botão de voltar fica: numa das bordas, em [altura] de 0 (topo) a 1 (base). */
data class LugarBotao(val naDireita: Boolean, val altura: Float)

/** Decisões do painel, sem depender do Android. */
object RegrasPainel {
    /** Vídeo só com o carro parado: o YouTube nunca abre com um toque só. */
    fun aoTocar(atalho: Atalho, instalado: Boolean) = when {
        !instalado -> AcaoAtalho.AVISAR_AUSENTE
        atalho == Atalho.YOUTUBE -> AcaoAtalho.CONFIRMAR
        else -> AcaoAtalho.ABRIR
    }

    /** Quartos de volta do celular; em pé é só o meio do giro, porque o painel fica sempre deitado: vale o [anterior]. */
    fun giroDeitado(lido: Int, anterior: Int) = if (lido % 2 == 1) lido else anterior

    fun estado(
        conectada: Boolean, capturando: Boolean, pediuVideo: Boolean, pausada: Boolean, recolocar: Boolean = false,
    ) = when {
        !conectada -> EstadoPainel.SEM_CABO
        recolocar -> EstadoPainel.RECOLOCAR
        !capturando -> EstadoPainel.SEM_CAPTURA
        !pediuVideo -> EstadoPainel.ESPERANDO
        pausada -> EstadoPainel.PAUSADO
        else -> EstadoPainel.ENVIANDO
    }

    /** Um aviso por vez: sem imagem nada mais importa, e sem o botão não se volta dos apps. */
    fun aviso(
        estado: EstadoPainel, semBotao: Boolean, som: SituacaoSom?, semTelaCheia: Boolean = false, camera: Boolean = false, mensagens: Int = 0,
        vistas: Boolean = false, emRota: Boolean = false,
    ) = when {
        estado == EstadoPainel.SEM_CAPTURA -> Aviso(estado.texto, ToqueAviso.AUTORIZAR)
        // Só antes do cabo: com ele, já não dá tempo de ligar.
        estado == EstadoPainel.SEM_CABO && semTelaCheia -> Aviso("Tela cheia parada\nToque para ligar", ToqueAviso.TELA_CHEIA)
        estado != EstadoPainel.ENVIANDO -> Aviso(estado.texto)
        camera -> Aviso("Câmera aberta no celular")
        semBotao -> Aviso("Ativar botão sobre os apps", ToqueAviso.ATIVAR_BOTAO)
        // Antes do som, cujo aviso pode ficar a viagem toda; vista a mensagem, ele volta.
        mensagens > 0 -> RegrasMensagens.naTelaInicial(mensagens)?.let { Aviso(it, ToqueAviso.MENSAGENS) }
        else -> when (som) {
            SituacaoSom.SEM_AJUDANTE -> Aviso("Bluetooth desconectado\nToque para conectar", ToqueAviso.BLUETOOTH)
            SituacaoSom.SEM_CARRO -> Aviso("Escolher o som do carro", ToqueAviso.ESCOLHER_SOM)
            SituacaoSom.CONECTANDO -> Aviso("Conectando o som…")
            SituacaoSom.NAO_CONECTOU -> Aviso("Som do carro não conectou\nToque para tentar", ToqueAviso.CONECTAR_SOM)
            null -> when {
                emRota -> Aviso("Em rota\nToque para voltar", ToqueAviso.GPS)
                vistas -> Aviso("Mensagens\nToque para rever", ToqueAviso.MENSAGENS)
                else -> null
            }
        }
    }

    /** Pede a captura sozinho uma vez por conexão; recusada, só volta a pedir por toque. */
    fun pedirCapturaSozinho(conectada: Boolean, capturando: Boolean, jaPedida: Boolean) =
        conectada && !capturando && !jaPedida

    /** Sem central o botão sai na hora, mesmo com a captura esperando o cabo voltar: ele prende a tela deitada. */
    fun mostrarBotao(capturando: Boolean, conectada: Boolean, permitido: Boolean, painelNaFrente: Boolean) =
        capturando && conectada && permitido && !painelNaFrente

    /** Só o painel aberto antes conta: trocar de app logo depois de voltar não é bloqueio do celular. */
    fun voltaFalhou(aberturasAntes: Int, aberturasAgora: Int) = aberturasAgora == aberturasAntes

    /** Cabo retirado com o painel na frente: ele sai, para não deixar o celular deitado. Sem cabo desde o início, fica. */
    fun sairDaFrente(conectadaAntes: Boolean, conectada: Boolean) = conectadaAntes && !conectada

    fun ehArraste(dx: Float, dy: Float, minimo: Int) = dx * dx + dy * dy > minimo.toFloat() * minimo

    /** Borda mais próxima de onde o botão, de lado [lado], foi solto. */
    fun encostar(x: Int, y: Int, lado: Int, margem: Int, largura: Int, altura: Int): LugarBotao {
        val curso = altura - lado - 2 * margem
        return LugarBotao(
            naDireita = x + lado / 2 >= largura / 2,
            altura = if (curso <= 0) 0f else ((y - margem).toFloat() / curso).coerceIn(0f, 1f),
        )
    }

    /** Canto superior esquerdo do botão, ou da barra de [comprimento] que abre dele, sempre dentro da tela. */
    fun posicao(
        lugar: LugarBotao, lado: Int, margem: Int, largura: Int, altura: Int, comprimento: Int = lado,
    ): Pair<Int, Int> {
        val curso = maxOf(0, altura - lado - 2 * margem)
        val x = if (lugar.naDireita) largura - comprimento - margem else margem
        return x to margem + (lugar.altura.coerceIn(0f, 1f) * curso).toInt()
    }
}
