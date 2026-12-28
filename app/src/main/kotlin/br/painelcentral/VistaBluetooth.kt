package br.painelcentral

import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView

/** Escolha do aparelho de som do carro, entre os já pareados. */
class VistaBluetooth(
    private val d: Desenho,
    altura: Int,
    private val escolher: (AparelhoSom) -> Unit,
    abrirNoAndroid: () -> Unit,
    fechar: () -> Unit,
) : FrameLayout(d.contexto) {
    private val recado = d.texto(24, 500, d.tema.apoio).apply {
        maxLines = 3
        text = "Lendo os aparelhos…"
    }
    private val lista = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private var montada: List<Pair<AparelhoSom, String>>? = null

    init {
        d.por(this, d.texto(36, 600).apply { text = "Som do carro" }, 32, 36, 420, 48, 0f)
        d.por(this, d.botaoTexto("Abrir no Android", aoTocar = abrirNoAndroid), 548, 28, 244, 64, 1f)
        d.por(this, d.botaoTexto("Voltar", principal = true, aoTocar = fechar), 808, 28, 160, 64, 1f)
        d.por(this, recado, 32, 112, 936, 100, 0f)
        val rolagem = ScrollView(context).apply {
            isVerticalScrollBarEnabled = true
            isScrollbarFadingEnabled = false
            addView(lista)
        }
        d.por(this, rolagem, 32, 104, 936, altura - 104 - 16)
    }

    /** [aparelhos] nulo é leitura que falhou. Só remonta quando algo muda, para a rolagem não voltar ao começo. */
    fun atualizar(aparelhos: List<AparelhoSom>?, escolhido: String?, conectando: Boolean) {
        if (aparelhos.isNullOrEmpty()) {
            recado.mostrar(
                if (aparelhos == null) "Não consegui ler os aparelhos. Veja se o Bluetooth do celular está ligado."
                else "Nenhum aparelho de som pareado. Pareie o carro em \"Abrir no Android\".",
            )
            recado.visivel(true)
            lista.removeAllViews()
            montada = null
            return
        }
        recado.visivel(false)
        if (dedo.tocando) return
        val nova = RegrasBluetooth.ordenar(aparelhos, escolhido).map { it to RegrasBluetooth.detalhe(it, escolhido, conectando) }
        if (nova == montada) return
        montada = nova
        lista.removeAllViews()
        for (par in nova.chunked(COLUNAS)) {
            val linha = LinearLayout(context)
            for (i in 0 until COLUNAS) {
                val (aparelho, detalhe) = par.getOrElse(i) { null to "" }
                val peca = if (aparelho == null) View(context) else linhaDe(aparelho, detalhe, aparelho.endereco == escolhido)
                linha.addView(peca, LinearLayout.LayoutParams(0, d.px(88), 1f).apply { if (i > 0) leftMargin = d.px(16) })
            }
            lista.addView(linha, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = d.px(12) })
        }
    }

    private val dedo = DedoNaVista(this) {}

    /** Mudou com o dedo na linha: a leitura seguinte a refaz. */
    override fun dispatchTouchEvent(evento: MotionEvent): Boolean {
        dedo.antesDe(evento)
        return super.dispatchTouchEvent(evento).also { dedo.depoisDe(evento) }
    }

    private fun linhaDe(aparelho: AparelhoSom, detalhe: String, escolhido: Boolean) = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        gravity = android.view.Gravity.CENTER_VERTICAL
        background = d.toque(d.tema.area, 12)
        if (escolhido) foreground = d.forma(0, 12).apply { setStroke(d.px(3), d.tema.destaque) }
        setPadding(d.px(20), 0, d.px(20), 0)
        addView(d.texto(25, 600).apply { text = aparelho.nome })
        if (detalhe.isNotEmpty()) addView(d.texto(20, 500, d.tema.apoio).apply { text = detalhe })
        contentDescription = if (detalhe.isEmpty()) aparelho.nome else "${aparelho.nome}, $detalhe"
        setOnClickListener { escolher(aparelho) }
    }

    private companion object {
        const val COLUNAS = 2
    }
}
