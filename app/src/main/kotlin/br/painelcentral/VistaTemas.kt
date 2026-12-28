package br.painelcentral

import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout

/** Escolha do tema: cinco prontos e a cor própria, por matiz. No automático, um para o dia e outro para a noite. */
class VistaTemas(
    private val d: Desenho,
    private val quando: Quando,
    private val escolher: (TemaPronto?) -> Unit,
    private val experimentar: (fundo: Int, destaque: Int) -> Unit,
    private val criar: (fundo: Int, destaque: Int) -> Unit,
    mudarAutomatico: (Boolean) -> Unit,
    verOutro: (Quando) -> Unit,
    fechar: () -> Unit,
) : FrameLayout(d.contexto) {
    private var fundo = TemaAtual.matizFundo
    private var destaque = TemaAtual.matizDestaque

    init {
        d.por(this, d.texto(36, 600).apply { text = "Tema do painel" }, 32, 36, 260, 48, 0f)
        val automatico = quando != Quando.SEMPRE
        d.por(
            this,
            opcao(if (automatico) "Automático: ligado" else "Automático: desligado", false) { mudarAutomatico(!automatico) },
            300, 28, 256, 64,
        )
        if (automatico) {
            d.por(this, opcao("De dia", quando == Quando.DIA) { verOutro(Quando.DIA) }, 568, 28, 108, 64, 1f)
            d.por(this, opcao("À noite", quando == Quando.NOITE) { verOutro(Quando.NOITE) }, 684, 28, 112, 64, 1f)
        }
        d.por(this, d.botaoTexto("Pronto", principal = true, aoTocar = fechar), 808, 28, 160, 64, 1f)

        val opcoes: List<TemaPronto?> = TemaPronto.entries + null
        opcoes.forEachIndexed { i, opcao -> d.por(this, amostra(opcao), 32 + i * 158, 104, 146, 144, i / 5f) }

        d.por(this, d.texto(24, 600).apply { text = "Cor do fundo" }, 32, 276, 440, 36, 0f)
        d.por(this, matiz(fundo, "Cor do fundo") { fundo = it }, 24, 316, 456, 72, 0f)
        d.por(this, d.texto(24, 600).apply { text = "Cor do destaque" }, 528, 276, 440, 36, 1f)
        d.por(this, matiz(destaque, "Cor do destaque") { destaque = it }, 520, 316, 456, 72, 1f)
        d.por(this, d.texto(22, 400, d.tema.apoio).apply { 
            text = if (automatico) "Troca sozinho quando o sol nasce e quando se põe. Arraste para criar a sua cor." else "Arraste para criar a sua cor."
        }, 32, 396, 936, 36, 0f)
    }

    private fun opcao(nome: String, escolhida: Boolean, aoTocar: () -> Unit) = d.texto(22, 600, alinhar = Gravity.CENTER).apply {
        text = nome
        contentDescription = if (escolhida) "$nome, à mostra" else nome
        background = d.toque(d.tema.area, 12)
        if (escolhida) foreground = d.forma(0, 12).apply { setStroke(d.px(3), d.tema.texto) }
        setOnClickListener { aoTocar() }
    }

    private fun amostra(opcao: TemaPronto?): View {
        val cores = opcao?.tema ?: RegrasTema.proprio(TemaAtual.matizFundo, TemaAtual.matizDestaque)
        val nome = opcao?.nome ?: "Sua cor"
        val dentro = FrameLayout(d.contexto).apply {
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(cores.topo, cores.base)).apply {
                cornerRadius = d.px(10).toFloat()
            }
            addView(View(context).apply { background = Visor(cores.area, cores.destaque) },
                LayoutParams(d.px(92), d.px(50), Gravity.TOP or Gravity.CENTER_HORIZONTAL))
            addView(d.texto(21, 600, cores.texto, Gravity.CENTER).apply { text = nome },
                LayoutParams(-1, d.px(32), Gravity.BOTTOM).apply { bottomMargin = d.px(12) })
        }
        val escolhido = TemaAtual.pronto(quando) == opcao
        return FrameLayout(d.contexto).apply {
            contentDescription = if (escolhido) "$nome, em uso" else nome
            val borda = d.px(6)
            setPadding(borda, borda, borda, borda)
            if (escolhido) background = d.forma(0, 14).apply { setStroke(d.px(3), d.tema.texto) }
            addView(dentro)
            setOnClickListener { escolher(opcao) }
        }
    }

    private fun matiz(inicial: Int, nome: String, guardar: (Int) -> Unit) = d.matiz(
        inicial, nome,
        aoArrastar = {
            guardar(it)
            experimentar(fundo, destaque)
        },
        aoSoltar = { criar(fundo, destaque) },
    )
}
