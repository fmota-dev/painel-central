package br.painelcentral

enum class TipoMensagem { TEXTO, FOTO, AUDIO }

/** O que reconhece a mensagem quando a notificação volta: a hora e, na mesma hora, a ordem. */
data class Marca(val hora: Long, val ordem: Int)

/** Uma mensagem como o cartão a mostra. [duracaoS] só em áudio, quando o aviso a traz; [foto] é o endereço da imagem. */
data class Mensagem(val texto: String, val hora: Long, val tipo: TipoMensagem, val duracaoS: Int? = null, val marca: Marca, val foto: String? = null)

/** Uma linha da notificação de conversa; sem [quem], é do próprio usuário. */
data class LinhaLida(val quem: String?, val texto: String, val hora: Long, val mime: String? = null, val endereco: String? = null)

/** O que a notificação diz, já sem nada do Android. [grupo] nulo é notificação que não informa. */
data class AvisoLido(
    val chave: String,
    val pacote: String,
    val grupo: Boolean?,
    val tituloDaConversa: String?,
    val resumo: Boolean,
    val continua: Boolean,
    val linhas: List<LinhaLida>,
)

/** [inteira] é a aberta pela lista, com tudo o que a pessoa mandou na viagem. */
data class Conversa(val chave: String, val nome: String, val mensagens: List<Mensagem>, val inteira: Boolean = false)

/** Uma pessoa na lista: a [hora] da última mensagem, [quantas] mandou na viagem e quantas delas são [novas]. */
data class LinhaDaLista(val chave: String, val nome: String, val hora: Long, val quantas: Int, val novas: Int)

/** Áudio que o celular baixou, visto pelo ajudante. */
data class ArquivoZap(val caminho: String, val modificado: Long, val duracaoMs: Long = 0)

/** Que mensagem chega à central e o que se pode fazer com ela. Sem depender do Android. */
object RegrasMensagens {
    const val PACOTE = "com.whatsapp"
    const val AVISO_MS = 15_000L
    const val CARTAO_MS = 30_000L
    const val NO_CARTAO = 3
    const val NO_CARTAO_INTEIRO = 20

    /** Quanto a lista espera o cabo voltar: uma queda curta, como a da partida, não apaga nada. */
    const val QUEDA_MS = 120_000L
    val FRASES = listOf("Estou dirigindo, já te respondo", "Chego já", "Te ligo daqui a pouco")

    /** O arquivo pode ser gravado um pouco antes ou depois do aviso: baixar leva tempo. */
    private const val ANTES_MS = 5_000L
    private const val DEPOIS_MS = 90_000L
    /** Só a etiqueta do WhatsApp: um texto que apenas começa com o microfone é texto. */
    private val ETIQUETA_AUDIO = Regex("""🎤\s*(Mensagem de voz|Áudio)?\s*(\(?\d{1,2}:\d{2}\)?)?""", RegexOption.IGNORE_CASE)
    private val DURACAO = Regex("""\b(\d{1,2}):(\d{2})\b""")

    /**
     * A conversa de uma pessoa só, com as mensagens que [contam]; nula para grupo, resumo, chamada, número não
     * salvo e outro app. Na dúvida é nula: mostrar uma mensagem de grupo é pior que não mostrar.
     */
    fun conversa(aviso: AvisoLido, contam: (Marca) -> Boolean): Conversa? {
        if (aviso.pacote != PACOTE || aviso.resumo || aviso.continua) return null
        if (aviso.grupo != false) return null
        val nome = aviso.linhas.mapNotNull { it.quem }.distinct().singleOrNull()?.trim() ?: return null
        if (!salvo(nome)) return null
        val titulo = aviso.tituloDaConversa?.trim()
        if (!titulo.isNullOrEmpty() && titulo != nome) return null
        // A última linha ser do usuário é a resposta dele, e não mensagem nova.
        if (aviso.linhas.maxByOrNull { it.hora }?.quem == null) return null
        val novas = marcadas(aviso).filter { (linha, marca) -> linha.quem != null && contam(marca) }
        return if (novas.isEmpty()) null else Conversa(aviso.chave, nome, novas.map { (linha, marca) -> mensagem(linha, marca) })
    }

    fun marcadas(aviso: AvisoLido) = aviso.linhas.groupBy { it.hora }.toSortedMap()
        .flatMap { (hora, juntas) -> juntas.mapIndexed { i, linha -> linha to Marca(hora, i) } }

    /** O cartão aberto acompanha a notificação: o que mudou, como a mensagem apagada, troca; o que ela não traz mais, fica. */
    fun atualizar(aberta: Conversa, aviso: AvisoLido): Conversa {
        val agora = marcadas(aviso).filter { it.first.quem != null }.associate { (linha, marca) -> marca to mensagem(linha, marca) }
        return aberta.copy(mensagens = aberta.mensagens.map { agora[it.marca] ?: it })
    }

    /** A notificação voltou com a resposta do usuário no fim: o WhatsApp a mandou. */
    fun confirma(aviso: AvisoLido, frase: String) =
        aviso.linhas.maxByOrNull { it.hora }?.let { it.quem == null && it.texto.trim() == frase } == true

    /** Quem não está nos contatos aparece como número, ou com "~" antes do nome que ele mesmo escolheu. */
    fun salvo(nome: String) = nome.any(Char::isLetter) && !nome.startsWith("~") && !nome.startsWith("+")

    private fun mensagem(linha: LinhaLida, marca: Marca): Mensagem {
        val tipo = when {
            linha.mime?.startsWith("image/") == true || linha.texto.startsWith("📷") -> TipoMensagem.FOTO
            linha.mime?.startsWith("audio/") == true || ETIQUETA_AUDIO.matches(linha.texto.trim()) -> TipoMensagem.AUDIO
            else -> TipoMensagem.TEXTO
        }
        val duracao = if (tipo == TipoMensagem.AUDIO) {
            DURACAO.find(linha.texto)?.destructured?.let { (m, s) -> m.toInt() * 60 + s.toInt() }
        } else {
            null
        }
        return Mensagem(linha.texto, linha.hora, tipo, duracao, marca, linha.endereco.takeIf { tipo == TipoMensagem.FOTO })
    }

    fun noHorario(modificado: Long, hora: Long) = modificado in hora - ANTES_MS..hora + DEPOIS_MS

    /**
     * O arquivo não diz de quem é, e o de um grupo cai na mesma pasta: só serve o único com o horário e a duração do
     * aviso, que vem arredondada. Sem a duração, nenhum; com um arquivo ilegível no horário, também: pode ser o certo.
     */
    fun audio(candidatos: List<ArquivoZap>, mensagem: Mensagem): ArquivoZap? {
        val segundos = mensagem.duracaoS ?: return null
        val perto = candidatos.filter { noHorario(it.modificado, mensagem.hora) }
        if (perto.any { it.duracaoMs <= 0 }) return null
        return perto.singleOrNull { it.duracaoMs in segundos * 1000L - 500..segundos * 1000L + 999 }
    }

    /**
     * O que volta a esperar quando algo tira o cartão da frente, ou ele fecha sozinho: só as que chegaram depois do último
     * toque nele ([semVer]). O resto foi visto, e a lista o guarda.
     */
    fun voltam(aberta: Conversa, semVer: Set<Marca>) = aberta.mensagens.filter { it.marca in semVer }

    /** O cabo saiu em [saiu] e volta em [agora], horas que contam também com o celular dormindo. */
    fun quedaCurta(saiu: Long, agora: Long) = agora - saiu < QUEDA_MS

    /** Quanto o Android tem para ligar o leitor sozinho, ou depois de um pedido, antes do próximo. */
    private const val RELIGAR_MS = 3_000L
    private const val RELIGAR_VEZES = 5

    /** O leitor está parado desde [desde], e já houve [pedidos] nesta conexão. */
    fun religar(agora: Long, desde: Long, pedidos: Int) = pedidos < RELIGAR_VEZES && agora - desde >= RELIGAR_MS

    /** Sem medida recente não se sabe se o carro está parado, e a foto não abre. */
    fun podeVerFoto(kmh: Int?) = kmh == 0

    /** O aviso fica onde fica a faixa de ligação; o cartão deixa à mostra a esquerda do mapa e o botão da central. */
    fun lugar(cartao: Boolean, dividida: Boolean) = when {
        !cartao -> RegrasLigacao.medidas(dividida, 2).lugar
        dividida -> Caixa(596, 12, 392, 576)
        else -> Caixa(348, 12, 640, 576)
    }

    /** As frases, dentro do cartão: lado a lado, ou uma embaixo da outra na metade da tela. */
    fun botoes(dividida: Boolean) = List(FRASES.size) {
        if (dividida) Caixa(12, 360 + it * 70, 368, 62) else Caixa(12 + it * 208, 452, 200, 112)
    }

    /** Quem mandou começa oculto; [revelada] é a conversa cujo nome a pessoa pediu para ver, e só ela o mostra. */
    fun noAviso(chave: String, nome: String, revelada: String?) = if (chave == revelada) "Mensagem de $nome" else "Mensagem no WhatsApp"

    /** Passou outra pessoa pelo aviso: a de antes, se voltar, volta oculta. */
    fun segueRevelada(revelada: String?, naFrente: String) = revelada.takeIf { it == naFrente }

    /** O olho e o "Fechar" do aviso: lado a lado, ou um sobre o outro na metade da tela, onde o texto precisa da largura. */
    fun botoesDoAviso(dividida: Boolean): List<Caixa> {
        val aviso = lugar(cartao = false, dividida)
        val x = aviso.w - 108
        return if (dividida) listOf(Caixa(x, 8, 96, 74), Caixa(x, 88, 96, 74)) else listOf(Caixa(x - 104, 14, 96, 84), Caixa(x, 14, 96, 84))
    }

    /** Na lista, o olho vale para todos de uma vez. */
    fun naLista(nome: String, nomesAMostra: Boolean) = if (nomesAMostra) nome else "Mensagem no WhatsApp"

    fun detalheNaLista(hora: String, quantas: Int, novas: Int) = buildString {
        append(hora).append(" · ").append(if (quantas == 1) "1 mensagem" else "$quantas mensagens")
        if (novas == 0) return@buildString
        append(if (novas < quantas) " · $novas " else " ").append(if (novas == 1) "nova" else "novas")
    }

    /** O que o cartão mostra: as últimas, sem passar do que ele comporta. */
    fun noCartao(conversa: Conversa) = conversa.mensagens.takeLast(if (conversa.inteira) NO_CARTAO_INTEIRO else NO_CARTAO)

    /** Sem nome: a tela inicial fica à mostra o tempo todo. */
    fun naTelaInicial(pessoas: Int) = when (pessoas) {
        0 -> null
        1 -> "Mensagem no WhatsApp\nToque para ver"
        else -> "Mensagens de $pessoas pessoas\nToque para ver"
    }
}

/**
 * As conversas da viagem, só na memória: as que esperam ser vistas e as já vistas no painel. [conectou] é a hora do cabo:
 * a mensagem pode ter sido mandada antes e só chegar agora, por falta de sinal, e por isso há folga. Usar numa thread só.
 */
class CaixaMensagens(private val conectou: Long) {
    /** [esperam] são as que faltam ver; [chegada] e [vez] dizem quem vem primeiro na lista e no aviso. */
    private class Guardada(val nome: String, var mensagens: List<Mensagem>, var esperam: Set<Marca>, var chegada: Int, var vez: Int)

    private val conversas = mutableMapOf<String, Guardada>()
    private val vistas = mutableMapOf<String, MutableSet<Marca>>()
    private var conta = 0

    /** Só o que falta ver. A que chegou por último vem primeiro. */
    val pendentes
        get() = conversas.entries.filter { it.value.esperam.isNotEmpty() }.sortedByDescending { it.value.vez }
            .map { (chave, guardada) -> Conversa(chave, guardada.nome, guardada.mensagens.filter { it.marca in guardada.esperam }) }

    /** Uma linha por pessoa, vista ou não. Ver uma conversa não a tira do lugar. */
    val lista
        get() = conversas.entries.sortedByDescending { it.value.chegada }.map { (chave, guardada) ->
            LinhaDaLista(chave, guardada.nome, guardada.mensagens.maxOf { it.hora }, guardada.mensagens.size, guardada.esperam.size)
        }

    /**
     * Já estava no celular quando o cabo entrou. A [postada] depois dele com uma linha só foi mandada antes e chegou
     * agora; com várias, não dá para saber quais já estavam, e nenhuma antiga avisa.
     */
    fun jaEstava(aviso: AvisoLido, postada: Long) {
        if (postada > conectou && aviso.linhas.size == 1) return
        marcar(aviso.chave, RegrasMensagens.marcadas(aviso).map { it.second }.filter { it.hora <= conectou })
    }

    /**
     * Verdadeiro quando há mensagem que ainda não estava aqui. O WhatsApp repete a notificação com as antigas dentro, e a
     * lista nova vale no lugar do que esperava: a apagada e a respondida no celular saem. As já vistas ficam.
     */
    fun chegou(aviso: AvisoLido): Boolean {
        val jaVistas = vistas[aviso.chave].orEmpty()
        val conversa = RegrasMensagens.conversa(aviso) { it.hora > conectou - FOLGA_MS && it !in jaVistas }
        if (conversa == null) {
            saiu(aviso.chave)
            return false
        }
        // A mesma notificação com outro nome é de outra pessoa: não junta com a anterior.
        val antes = conversas[aviso.chave]?.takeIf { it.nome == conversa.nome }
        val nova = conversa.mensagens.any { it.marca !in antes?.esperam.orEmpty() }
        val ficam = antes?.let { guardada ->
            RegrasMensagens.atualizar(Conversa(aviso.chave, guardada.nome, guardada.mensagens.filter { it.marca !in guardada.esperam }), aviso).mensagens
        }.orEmpty()
        val chegada = if (nova || antes == null) ++conta else antes.chegada
        conversas[aviso.chave] = Guardada(
            conversa.nome, ficam + conversa.mensagens, conversa.mensagens.map { it.marca }.toSet(), chegada, if (nova || antes == null) chegada else antes.vez,
        )
        return nova
    }

    /** Lida, respondida ou apagada no celular, que não diz qual: o que não foi visto aqui sai. Verdadeiro se algo saiu. */
    fun saiu(chave: String): Boolean {
        val guardada = conversas[chave] ?: return false
        if (guardada.esperam.isEmpty()) return false
        guardada.mensagens = guardada.mensagens.filter { it.marca !in guardada.esperam }
        guardada.esperam = emptySet()
        if (guardada.mensagens.isEmpty()) conversas.remove(chave)
        return true
    }

    /** Aberta no cartão: não volta a avisar pelo que já tinha, e continua na lista. Pelo aviso, vem só o que faltava ver. */
    fun ver(chave: String, inteira: Boolean = false): Conversa? {
        val guardada = conversas[chave] ?: return null
        val esperavam = guardada.esperam
        val mostra = guardada.mensagens.filter { inteira || it.marca in esperavam }
        if (mostra.isEmpty()) return null
        guardada.esperam = emptySet()
        marcar(chave, esperavam)
        return Conversa(chave, guardada.nome, mostra, inteira)
    }

    /** O cartão foi tirado da frente: estas voltam a esperar. */
    fun devolver(conversa: Conversa) {
        val guardada = conversas[conversa.chave] ?: return
        val voltam = conversa.mensagens.map { it.marca }.toSet() intersect guardada.mensagens.map { it.marca }.toSet()
        if (voltam.isEmpty()) return
        vistas[conversa.chave]?.removeAll(voltam)
        guardada.esperam += voltam
        guardada.vez = ++conta
    }

    private fun marcar(chave: String, marcas: Collection<Marca>) {
        vistas.getOrPut(chave, ::mutableSetOf) += marcas
    }

    private companion object {
        const val FOLGA_MS = 30 * 60_000L
    }
}

/** Uma resposta que ainda pode ser cancelada. Sai uma vez só. */
class RespostaPendente(val chave: String, val frase: String, private val tocada: Long) {
    private var acabou = false

    fun cancelar() {
        acabou = true
    }

    /** Verdadeiro uma única vez, quando o tempo de cancelar acabou. */
    fun sair(agora: Long): Boolean {
        if (acabou || agora - tocada < ESPERA_MS) return false
        acabou = true
        return true
    }

    companion object {
        const val ESPERA_MS = 3_000L
    }
}
