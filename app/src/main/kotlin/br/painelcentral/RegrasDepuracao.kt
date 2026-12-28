package br.painelcentral

/** Hora que sobrevive ao processo: o relógio do Android recomeça com o celular, e [partida] conta quantas vezes ele ligou. */
data class Instante(val ms: Long, val partida: Int) {
    /** Quanto passou até [agora]; nulo quando o celular reiniciou no meio, e não dá para saber. */
    fun ate(agora: Instante) = (agora.ms - ms).takeIf { partida == agora.partida && it >= 0 }
}

/**
 * O que se guarda do cabo da central. [houve]: ele entrou desde que o automático vale, e a depuração ainda não foi
 * desligada por isso. [saiu]: quando saiu; nulo com ele no lugar. [tentou]: quando o app ligou a depuração por ele.
 * [ligou]: a depuração que está ligada foi o app que ligou.
 */
data class UsoDoCabo(
    val houve: Boolean = false, val saiu: Instante? = null, val tentou: Instante? = null, val ligou: Boolean = false,
)

/** O que fazer agora: o que guardar, se é hora de [desligar] e em quanto tempo olhar de novo. */
data class Conferencia(val uso: UsoDoCabo, val desligar: Boolean = false, val olharEmMs: Long? = null)

/** Quando ligar e desligar a depuração sozinho, sem depender do Android. */
object RegrasDepuracao {
    /** Uma queda rápida do cabo não pode derrubar a tela cheia. */
    const val PRAZO_MS = 2 * 60_000L

    /** Com o cabo no lugar, olhar de vez em quando: se o app morrer, ninguém avisa que ele saiu. */
    const val VIGIA_MS = 15 * 60_000L

    /** Ligar pode derrubar o cabo; se nem assim ela ficar ligada, tentar a cada volta dele seria um laço. */
    const val ENTRE_TENTATIVAS_MS = 10 * 60_000L

    /** Quanto esperar a porta: o que sobra do preparo, menos o que o ajudante leva para subir. */
    const val PORTA_MS = 4_000L

    /** Sem a permissão dada pelo PC nada muda, e o app segue como se o automático não existisse. */
    fun ativa(ligado: Boolean, permitido: Boolean) = ligado && permitido

    /** No lugar da partida em que a porta foi vista: o app ligou a depuração, e a porta não abriu. */
    const val PORTA_FECHADA = -1

    /**
     * A tela cheia volta sozinha no próximo cabo: o app já ligou a depuração neste celular e a porta abriu ([funciona]), a
     * chave dele é aceita, e a porta foi vista aberta desde que o celular ligou, porque reiniciar a fecha.
     */
    fun sabeReligar(funciona: Boolean, autorizado: Boolean, portaVistaNa: Int?, partida: Int) =
        funciona && autorizado && portaVistaNa == partida

    /** O que o app ligou, ele desliga sempre: só volta ao que era. O que a pessoa ligou, só se souber religar. */
    fun podeDesligar(ativa: Boolean, uso: UsoDoCabo, sabeReligar: Boolean) = ativa && (uso.ligou || sabeReligar)

    /** Com a porta fechada, ligar não traz a tela cheia. Nunca vista, vale tentar. */
    fun portaPodeAbrir(portaVistaNa: Int?, partida: Int) = portaVistaNa == null || portaVistaNa == partida

    /** Entre uma tentativa de reabrir a porta sozinho e outra: numa rede nova o Android pergunta, e insistir incomodaria. */
    const val REABRIR_MS = 30 * 60_000L

    /**
     * O celular reiniciou, e isso fecha a porta: reabri-la pelo Wi-Fi sem esperar um toque. Nunca com o cabo, que mexer na
     * depuração pode derrubar.
     */
    fun podeReabrir(
        ativa: Boolean, autorizado: Boolean, querTelaCheia: Boolean, portaVistaNa: Int?, comCabo: Boolean, tentou: Instante?, agora: Instante,
    ) = ativa && autorizado && querTelaCheia && portaVistaNa != agora.partida && !comCabo && (tentou?.ate(agora) ?: REABRIR_MS) >= REABRIR_MS

    /** O Android só respondeu à pergunta da rede depois que o app desistiu: a depuração sem fio que apareceu é dele. */
    fun respostaTardia(perguntaNa: Int?, partida: Int, semFioLigada: Boolean, comCabo: Boolean) =
        perguntaNa == partida && semFioLigada && !comCabo

    /** Só no preparo da conexão, com a central já no cabo e a tela virtual desejada ([RegrasCabo.prepararAntes]). */
    fun podeLigar(ativa: Boolean, autorizado: Boolean, portaPodeAbrir: Boolean, depuracaoLigada: Boolean, uso: UsoDoCabo, agora: Instante) =
        ativa && autorizado && portaPodeAbrir && !depuracaoLigada && (uso.tentou?.ate(agora) ?: ENTRE_TENTATIVAS_MS) >= ENTRE_TENTATIVAS_MS

    /** Ligada agora há pouco, a porta ainda pode estar abrindo, mesmo que o cabo tenha caído e voltado. */
    fun esperarPorta(uso: UsoDoCabo, agora: Instante) = (uso.tentou?.ate(agora) ?: PORTA_MS) < PORTA_MS

    fun chegou(uso: UsoDoCabo) = uso.copy(houve = true, saiu = null)

    /** Sem cabo desde que o automático vale, não há o que desligar. */
    fun saiu(uso: UsoDoCabo, agora: Instante) = if (uso.houve) uso.copy(saiu = agora) else uso

    /** Ligar o automático conta o cabo que já está no lugar; desligar esquece tudo. */
    fun aoMudar(ligado: Boolean, comCabo: Boolean) = UsoDoCabo(houve = ligado && comCabo)

    /** A pessoa pediu a tela cheia: o prazo que corria recomeça, para não desligar em seguida o que ela pediu. */
    fun aoPedir(uso: UsoDoCabo, agora: Instante) = if (uso.saiu == null) uso else uso.copy(saiu = agora)

    /** O pedido ligou a depuração: sem cabo, o prazo corre desde já, ou ela ficaria ligada até a próxima viagem. */
    fun aoLigarPorPedido(uso: UsoDoCabo, comCabo: Boolean, agora: Instante) =
        uso.copy(houve = true, ligou = true, saiu = if (comCabo) null else agora)

    fun conferir(uso: UsoDoCabo, podeDesligar: Boolean, comCabo: Boolean, agora: Instante): Conferencia {
        if (!podeDesligar || !uso.houve) return Conferencia(uso)
        if (comCabo) return Conferencia(chegou(uso), olharEmMs = VIGIA_MS)
        // Saiu sem ninguém ver: o prazo começa agora.
        val saiu = uso.saiu ?: return Conferencia(saiu(uso, agora), olharEmMs = PRAZO_MS)
        // Celular reiniciado no meio: já não é uma queda rápida do cabo.
        val falta = PRAZO_MS - (saiu.ate(agora) ?: PRAZO_MS)
        return if (falta <= 0) Conferencia(UsoDoCabo(), desligar = true) else Conferencia(uso, olharEmMs = falta)
    }

    /** Desligada, com o automático sabendo religá-la, a tela cheia parada é o normal até o cabo entrar. */
    fun avisarParada(ativa: Boolean, sabeReligar: Boolean, depuracaoLigada: Boolean) = !ativa || !sabeReligar || depuracaoLigada
}
