package br.painelcentral

/** Aparelho pareado que recebe som. O endereço não muda quando a pessoa troca o nome. */
data class AparelhoSom(val endereco: String, val nome: String, val conectado: Boolean)

/** O que falta para o som sair no carro. */
enum class SituacaoSom { SEM_AJUDANTE, SEM_CARRO, CONECTANDO, NAO_CONECTOU }

/** O que já aconteceu neste cabo. */
data class ContaDoSom(val pedidos: Int, val firmou: Boolean)

/** Quando pedir ao Android que conecte o som do carro, sem depender dele. Horas em milissegundos. */
class TentativasSom {
    private var conexao = -1
    private var somDesde: Long? = null
    private var semSomDesde: Long? = null
    private var pedidos = 0
    private var proximo: Long? = null
    private var tocouEm: Long? = null

    /** O som já ficou firme nesta conexão do cabo: se cair, foi a pessoa ou o carro que desligou. */
    private var firmou = false

    /** O Bluetooth do celular já estava desligado quando a imagem chegou. */
    private var desligadoNoComeco = false

    /** Hora do pedido que espera o Bluetooth terminar de ligar. */
    private var depoisDeLigar: Long? = null
    private var herdada: ContaDoSom? = null

    /** O app pode ligar o Bluetooth no primeiro pedido, e só nele: desligado depois, foi a pessoa. */
    val podeLigar get() = desligadoNoComeco && pedidos == 1

    /** O que vale guardar quando o app se reinicia com o cabo no lugar. */
    val conta get() = ContaDoSom(pedidos, firmou)

    /** O próximo cabo é, na verdade, o mesmo de antes do reinício: a conta continua. */
    fun retomar(antes: ContaDoSom) {
        herdada = antes
    }

    /** Chamado a cada segundo com a imagem na central. Verdadeiro quando é hora de pedir. */
    fun passo(
        agora: Long, conexao: Int, temSom: Boolean, temCarro: Boolean, comAjudante: Boolean, radioLigado: Boolean = true,
    ): Boolean {
        if (this.conexao != conexao) {
            this.conexao = conexao
            somDesde = null
            semSomDesde = null
            pedidos = herdada?.pedidos ?: 0
            proximo = null
            tocouEm = null
            firmou = herdada?.firmou ?: false
            herdada = null
            desligadoNoComeco = !radioLigado
            depoisDeLigar = null
        }
        if (temSom) {
            val desde = somDesde ?: agora.also { somDesde = it }
            semSomDesde = null
            tocouEm = null
            depoisDeLigar = null
            if (agora - desde >= FIRME_MS) firmou = true
            return false
        }
        somDesde = null
        if (semSomDesde == null) semSomDesde = agora
        // Já foi pedido, ou pela conta ou pela pessoa: só faltava o Bluetooth ligar.
        if (depoisDeLigar?.let { agora >= it } == true && temCarro && comAjudante) {
            depoisDeLigar = null
            return true
        }
        if (firmou || !temCarro || !comAjudante) return false
        val quando = proximo ?: (agora + ESPERA_MS).also { proximo = it }
        if (pedidos >= PEDIDOS || agora < quando) return false
        pedidos++
        proximo = agora + INTERVALO_MS
        return true
    }

    /** O Bluetooth estava desligado e está ligando: o pedido sai depois de [ESPERA_MS], e o seguinte espera por ele. */
    fun ligando(agora: Long) {
        depoisDeLigar = agora + ESPERA_MS
        proximo = agora + ESPERA_MS + INTERVALO_MS
        if (tocouEm != null) tocouEm = agora + ESPERA_MS
    }

    fun conectando(agora: Long) = tocouEm?.let { agora - it < INTERVALO_MS } == true

    /** A pessoa pediu, pelo aviso ou pela lista. */
    fun tocou(agora: Long) {
        tocouEm = agora
        proximo = agora + INTERVALO_MS
    }

    /** O que avisar; nulo quando há som ou quando ainda se tenta. */
    fun situacao(agora: Long, temCarro: Boolean, comAjudante: Boolean): SituacaoSom? {
        val desde = semSomDesde ?: return null
        if (conectando(agora)) return SituacaoSom.CONECTANDO
        val demorou = agora - desde >= AVISO_MS
        return when {
            !comAjudante -> SituacaoSom.SEM_AJUDANTE.takeIf { demorou }
            !temCarro -> SituacaoSom.SEM_CARRO.takeIf { demorou }
            firmou -> SituacaoSom.NAO_CONECTOU.takeIf { demorou }
            else -> SituacaoSom.NAO_CONECTOU.takeIf { pedidos >= PEDIDOS && agora >= (proximo ?: agora) }
        }
    }

    companion object {
        const val PEDIDOS = 4
        const val ESPERA_MS = 3_000L
        const val INTERVALO_MS = 8_000L
        const val FIRME_MS = 5_000L

        /** Ao ligar o carro, o som costuma conectar pouco depois da imagem: o aviso espera por ele. */
        const val AVISO_MS = 15_000L
    }
}

object RegrasBluetooth {
    /** O escolhido, depois os conectados, depois os outros por nome. */
    fun ordenar(aparelhos: List<AparelhoSom>, escolhido: String?) = aparelhos.sortedWith(
        compareBy<AparelhoSom> { it.endereco != escolhido }.thenBy { !it.conectado }
            .thenBy(String.CASE_INSENSITIVE_ORDER) { it.nome }.thenBy { it.endereco },
    )

    fun detalhe(aparelho: AparelhoSom, escolhido: String?, conectando: Boolean) = when {
        aparelho.endereco != escolhido -> if (aparelho.conectado) "Conectado" else ""
        aparelho.conectado -> "Som do carro, conectado"
        conectando -> "Som do carro, conectando…"
        else -> "Som do carro"
    }
}
