package br.painelcentral

import android.content.Context

/** O que dá para mudar na imagem enviada. Zero mantém a original. */
enum class AjusteImagem(val nome: String, val chave: String, val minimo: Int, val maximo: Int, val padrao: Int) {
    BRILHO("Brilho", "clareamento", -10, 10, 4),
    CONTRASTE("Contraste", "contraste", 0, 10, 0),
    COR("Cor", "cor", 0, 10, 0),
}

/** A imagem que vai para a central, com qualquer app nela. A tela do celular não muda. */
object Clareamento {
    private val niveis = java.util.concurrent.ConcurrentHashMap(AjusteImagem.entries.associateWith { it.padrao })

    /** Chamado quando um nível muda, para redesenhar mesmo com a tela parada. */
    @Volatile
    var aoMudar: (() -> Unit)? = null

    fun nivel(ajuste: AjusteImagem) = niveis.getValue(ajuste)

    /**
     * Expoente de cada cor entre 0 e 1. Abaixo de 1 clareia os tons do meio, sem estourar o branco. Acima, que é o
     * contraste, separa entre si os tons claros, os que a tela da central junta quando está muito acesa.
     */
    fun expoente(brilho: Int, contraste: Int) =
        (1f + 0.1f * AjusteImagem.CONTRASTE.limitar(contraste)) / (1f + 0.12f * AjusteImagem.BRILHO.limitar(brilho).coerceAtLeast(0))

    /** Quanto da luz fica. Só o brilho negativo a reduz, e com ela o branco. */
    fun luz(brilho: Int) = 1f + 0.05f * AjusteImagem.BRILHO.limitar(brilho).coerceAtMost(0)

    /** Vezes que a cor se afasta do cinza. */
    fun saturacao(cor: Int) = 1f + 0.1f * AjusteImagem.COR.limitar(cor)

    fun texto(ajuste: AjusteImagem, nivel: Int) = if (ajuste.minimo < 0 && nivel > 0) "+$nivel" else "$nivel".replace('-', '−')

    fun resumo() = AjusteImagem.entries.joinToString(" · ") { texto(it, nivel(it)) }

    fun carregar(contexto: Context) {
        val salvos = preferencias(contexto)
        for (a in AjusteImagem.entries) niveis[a] = a.limitar(salvos.getInt(a.chave, a.padrao))
    }

    fun mudar(contexto: Context, ajuste: AjusteImagem, novo: Int) {
        niveis[ajuste] = ajuste.limitar(novo)
        preferencias(contexto).edit().putInt(ajuste.chave, nivel(ajuste)).apply()
        aoMudar?.invoke()
    }

    private fun AjusteImagem.limitar(n: Int) = n.coerceIn(minimo, maximo)

    private fun preferencias(contexto: Context) = contexto.getSharedPreferences("ajustes", Context.MODE_PRIVATE)
}
