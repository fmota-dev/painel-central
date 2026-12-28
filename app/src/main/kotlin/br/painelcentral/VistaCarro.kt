package br.painelcentral

import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView

/** Escolha da cor do carro: as prontas e a própria, por matiz. */
class VistaCarro(
    private val d: Desenho,
    private val escolher: (CorCarro?) -> Unit,
    criar: (matiz: Int) -> Unit,
    fechar: () -> Unit,
) : FrameLayout(d.contexto) {
    private val desenho = CarroAtual.desenho(context)
    private val carro = ImageView(d.contexto).apply {
        setImageDrawable(desenho)
        contentDescription = "Carro"
    }

    init {
        d.por(this, d.texto(36, 600).apply { text = "Cor do carro" }, 32, 36, 500, 48, 0f)
        d.por(this, d.botaoTexto("Pronto", principal = true, aoTocar = fechar), 808, 28, 160, 64, 1f)
        d.por(this, carro, 32, 128, 380, 190, 0f)

        // A licença do modelo pede o crédito.
        d.por(this, d.texto(16, 400, d.tema.apoio).apply { text = "Modelo 3D de geraballz (CC BY 4.0), modificado" }, 32, 330, 400, 24, 0f)

        val opcoes: List<CorCarro?> = CorCarro.entries + null
        opcoes.forEachIndexed { i, opcao -> d.por(this, amostra(opcao), 448 + i % 4 * 131, 100 + i / 4 * 116, 124, 108, 1f) }

        d.por(this, d.texto(22, 400, d.tema.apoio).apply { text = "Arraste para criar a sua cor." }, 448, 340, 520, 32, 1f)
        val matiz = d.matiz(
            CarroAtual.matiz, "Cor do carro",
            aoArrastar = { desenho.cor = CorCarro.propria(it) },
            aoSoltar = criar,
        )
        d.por(this, matiz, 440, 372, 536, 72, 1f)
    }

    private fun amostra(opcao: CorCarro?): View {
        val nome = opcao?.nome ?: "Sua cor"
        val escolhida = CarroAtual.pronta == opcao
        return FrameLayout(d.contexto).apply {
            contentDescription = if (escolhida) "$nome, em uso" else nome
            background = d.toque(d.tema.area, 12)
            if (escolhida) foreground = d.forma(0, 12).apply { setStroke(d.px(3), d.tema.texto) }
            val bola = View(context).apply {
                background = d.forma(opcao?.cor ?: CorCarro.propria(CarroAtual.matiz), 26).apply { setStroke(d.px(2), d.tema.apoio) }
            }
            addView(bola, LayoutParams(d.px(52), d.px(52), Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = d.px(14) })
            addView(
                d.texto(15, 600, alinhar = Gravity.CENTER).apply { text = nome },
                LayoutParams(-1, d.px(28), Gravity.BOTTOM).apply { bottomMargin = d.px(8) },
            )
            setOnClickListener { escolher(opcao) }
        }
    }
}
