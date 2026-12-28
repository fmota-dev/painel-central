package br.painelcentral

/**
 * Quando pedir uma imagem completa ao codificador. O intervalo dele conta quadros, e tela parada quase
 * não gera quadros: um defeito na central ficaria na tela até algo se mexer. Aqui conta o relógio.
 */
class RitmoImagemCompleta {
    private var ultimaEnviada = 0L
    private var ultimoPedido: Long? = null

    fun devePedir(agora: Long, esperando: Boolean, pausada: Boolean): Boolean {
        if (pausada) return false
        val vencida = esperando || agora - ultimaEnviada >= INTERVALO_MS
        val pedido = ultimoPedido
        if (!vencida || (pedido != null && agora - pedido < REPETICAO_MS)) return false
        ultimoPedido = agora
        return true
    }

    fun enviada(agora: Long) {
        ultimaEnviada = agora
        ultimoPedido = null
    }

    /** Esquece o último pedido: o próximo sai sem esperar. */
    fun pedirJa() {
        ultimoPedido = null
    }

    companion object {
        const val INTERVALO_MS = 1000L
        const val REPETICAO_MS = 300L

        /** Envio parado por mais que isto: a central engasgou e o que ficou na fila já é passado. */
        const val ENGASGO_MS = 500L

        fun engasgou(demora: Long) = demora > ENGASGO_MS
    }
}

/** Limita os quadros por segundo sem perder o último, que é o que fica na tela. */
class LimiteQuadros(quadrosPorSegundo: Int) {
    private val intervalo = 1000L / quadrosPorSegundo
    private var ultimo: Long? = null

    /** Quanto falta, em ms, para poder desenhar; 0 é agora. */
    fun espera(agora: Long): Long = ultimo?.let { maxOf(0, it + intervalo - agora) } ?: 0

    fun desenhado(agora: Long) {
        ultimo = agora
    }
}
