package br.painelcentral

/** Decisões da música, sem depender do Android. */
object RegrasMusica {
    data class Sessao(val tocando: Boolean, val temNome: Boolean)

    /** Índice da sessão a mostrar, na ordem de importância do Android; nulo quando nenhuma tem música. */
    fun escolher(sessoes: List<Sessao>): Int? =
        sessoes.indexOfFirst { it.tocando && it.temNome }.takeIf { it >= 0 }
            ?: sessoes.indexOfFirst { it.temNome }.takeIf { it >= 0 }

    fun posicao(posicao: Long, medidaEm: Long, agora: Long, ritmo: Float, tocando: Boolean, duracao: Long): Long {
        val atual = if (tocando) posicao + ((agora - medidaEm) * ritmo).toLong() else posicao
        return if (duracao > 0) atual.coerceIn(0, duracao) else maxOf(0, atual)
    }

    fun relogio(ms: Long): String {
        val s = ms / 1000
        val fim = "%02d".format(s % 60)
        return if (s >= 3600) "%d:%02d:%s".format(s / 3600, s / 60 % 60, fim) else "${s / 60}:$fim"
    }
}

/** Percebe quando a música começa de verdade, e não quando só volta de uma pausa curta ou de um toque no painel. */
class InicioMusica {
    private var tocava: Boolean? = null
    private var parouEm: Long? = null

    fun comecou(agora: Long, tocando: Boolean, ultimoComando: Long?): Boolean {
        val antes = tocava
        tocava = tocando
        if (antes == true && !tocando) parouEm = agora
        // Na primeira leitura não dá para saber se começou agora.
        if (antes != false || !tocando) return false
        val pausaCurta = parouEm?.let { agora - it < PAUSA_CURTA_MS } == true
        val pedidoAqui = ultimoComando?.let { agora - it < DO_PAINEL_MS } == true
        return !pausaCurta && !pedidoAqui
    }

    private companion object {
        const val PAUSA_CURTA_MS = 30_000L
        const val DO_PAINEL_MS = 5_000L
    }
}
