package br.painelcentral

/**
 * Conversas inventadas, para experimentar a lista e o cartão no celular, sem o cabo. A caixa é só dela, onde o leitor do
 * WhatsApp nunca escreve, e daqui não há caminho para enviar nada. Sem depender do Android. [relogio] é a hora do dia;
 * as outras horas contam desde que o celular ligou.
 */
class Simulacao(relogio: Long, comecou: Long) {
    private val caixa = CaixaMensagens(relogio - 60 * MINUTO)
    private var avisarAte = comecou + RegrasMensagens.AVISO_MS
    private var usado = comecou
    private var pendente: RespostaPendente? = null

    var revelada: String? = null
        private set
    var aberta: Conversa? = null
        private set
    var resposta: String? = null
        private set
    val enviando get() = pendente?.frase
    val lista get() = caixa.lista

    /** A conversa do aviso, enquanto ele aparece. */
    var noAviso: Conversa? = caixa.pendentes.firstOrNull()
        private set

    init {
        fun chega(quem: String, vararg mensagens: Pair<Int, String>) = caixa.chegou(
            AvisoLido(quem, RegrasMensagens.PACOTE, false, null, resumo = false, continua = false, mensagens.map { (minutos, texto) ->
                LinhaLida(quem, texto, relogio - minutos * MINUTO)
            }),
        )
        chega("Davi", 21 to "Consegui os ingressos!")
        caixa.ver("Davi")
        chega("Carla", 14 to "📷 Foto", 13 to "🎤 Mensagem de voz")
        chega("Bruno", 9 to "Pode trazer pão quando voltar? Se der, passa também na farmácia e vê se chegou o remédio que eu encomendei ontem.")
        chega("Ana", 4 to "Oi! Já saiu de casa?", 3 to "Estou te esperando na portaria", 0 to "Me avisa quando chegar")
        noAviso = caixa.pendentes.first()
    }

    /** Nula, a do aviso. */
    fun abrir(chave: String?, agora: Long) {
        val qual = chave ?: noAviso?.chave ?: return
        fechar()
        aberta = caixa.ver(qual, inteira = chave != null)
        avisarAte = 0
        noAviso = null
        revelada = null
        usado = agora
    }

    fun fechar() {
        cancelar()
        aberta = null
        resposta = null
    }

    fun alternarNome(chave: String, agora: Long) {
        revelada = if (revelada == chave) null else chave
        avisarAte = agora + RegrasMensagens.AVISO_MS
    }

    fun fecharAviso() {
        noAviso = null
    }

    fun tocado(agora: Long) {
        usado = agora
    }

    fun responder(frase: String, agora: Long) {
        val conversa = aberta ?: return
        if (pendente != null) return
        resposta = null
        pendente = RespostaPendente(conversa.chave, frase, agora)
    }

    fun cancelar() {
        pendente?.cancelar()
        pendente = null
    }

    fun passo(agora: Long) {
        if (agora >= avisarAte) noAviso = null
        if (pendente?.sair(agora) == true) {
            pendente = null
            resposta = NADA_ENVIADO
        }
        if (aberta != null && pendente == null && agora - usado >= RegrasMensagens.CARTAO_MS) fechar()
    }

    companion object {
        const val NADA_ENVIADO = "Simulação: nada foi enviado"
        private const val MINUTO = 60_000L
    }
}
