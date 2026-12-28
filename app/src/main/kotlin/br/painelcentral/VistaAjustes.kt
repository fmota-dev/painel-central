package br.painelcentral

import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView

/** Menu de ajustes: situação no alto e um cartão grande por opção. */
class VistaAjustes(
    private val d: Desenho,
    altura: Int,
    cartoes: List<CartaoAjuste>,
    private val detalhe: (CartaoAjuste) -> String,
    private val abrir: (CartaoAjuste) -> Unit,
    comecarOuParar: () -> Unit,
    fechar: () -> Unit,
) : FrameLayout(d.contexto) {
    private val situacao = d.texto(24, 500, d.tema.apoio)
    private val botao = d.botaoTexto("Começar", aoTocar = comecarOuParar)
    private val detalhes = mutableMapOf<CartaoAjuste, TextView>()

    init {
        d.por(this, d.texto(36, 600).apply { text = "Ajustes" }, 32, 36, 160, 48, 0f)
        d.por(this, situacao, 208, 40, 404, 40, 0f)
        d.por(this, botao, 632, 28, 160, 64, 1f)
        d.por(this, d.botaoTexto("Voltar", principal = true, aoTocar = fechar), 808, 28, 160, 64, 1f)
        val lugares = RegrasAjustes.lugares(cartoes.size, altura)
        cartoes.forEachIndexed { i, cartao ->
            val c = lugares[i]
            d.por(this, cartao(cartao, RegrasAjustes.deitado(c.h)), c.x, c.y, c.w, c.h, (c.x - 32f) / (936 - c.w))
        }
    }

    private fun cartao(cartao: CartaoAjuste, deitado: Boolean) = LinearLayout(context).apply {
        orientation = if (deitado) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
        gravity = if (deitado) Gravity.CENTER_VERTICAL else Gravity.CENTER
        background = d.toque(d.tema.area, 16)
        contentDescription = cartao.nome
        val alinhar = if (deitado) Gravity.START else Gravity.CENTER
        val nome = d.texto(25, 600, alinhar = alinhar).apply { text = cartao.nome }
        val valor = d.texto(20, 500, d.tema.apoio, alinhar)
        detalhes[cartao] = valor
        addView(d.icone(cartao.icone, null, 48, 48, d.tema.destaque), LinearLayout.LayoutParams(d.px(48), d.px(48)))
        if (deitado) {
            setPadding(d.px(16), 0, d.px(12), 0)
            val textos = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                addView(nome, LinearLayout.LayoutParams(-1, d.px(40)))
                addView(valor, LinearLayout.LayoutParams(-1, d.px(32)))
            }
            addView(textos, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = d.px(14) })
        } else {
            addView(nome, LinearLayout.LayoutParams(-1, d.px(40)).apply { topMargin = d.px(6) })
            addView(valor, LinearLayout.LayoutParams(-1, d.px(32)))
        }
        setOnClickListener { abrir(cartao) }
    }

    fun atualizar(estado: EstadoPainel, capturando: Boolean, conectada: Boolean) {
        situacao.mostrar(RegrasAjustes.situacao(estado))
        botao.mostrar(if (capturando) "Parar" else "Começar")
        val pode = RegrasAjustes.podeUsarBotao(capturando, conectada)
        if (botao.isEnabled != pode || botao.alpha == 1f != pode) {
            botao.isEnabled = pode
            botao.alpha = if (pode) 1f else 0.4f
        }
        for ((cartao, valor) in detalhes) {
            val texto = detalhe(cartao)
            valor.mostrar(texto)
            valor.visibility = if (texto.isEmpty()) View.GONE else View.VISIBLE
        }
    }
}

/** Brilho, contraste e cor da imagem enviada, com tons e cores para comparar na própria central. */
class VistaBrilho(private val d: Desenho, fechar: () -> Unit) : FrameLayout(d.contexto) {
    private val barras = mutableMapOf<AjusteImagem, Pair<SeekBar, TextView>>()

    init {
        d.por(this, d.texto(36, 600).apply { text = "Imagem na central" }, 32, 36, 480, 48, 0f)
        d.por(this, d.botaoTexto("Original", aoTocar = ::voltarAoOriginal), 632, 28, 160, 64, 1f)
        d.por(this, d.botaoTexto("Voltar", principal = true, aoTocar = fechar), 808, 28, 160, 64, 1f)
        AjusteImagem.entries.forEachIndexed { i, ajuste -> linha(ajuste, 108 + 76 * i) }
        val cinzas = List(TONS) { val tom = 255 * it / (TONS - 1); Color.rgb(tom, tom, tom) }
        d.por(this, amostra(cinzas), 224, 344, 616, 32)
        d.por(this, amostra(List(TONS) { RegrasTema.hsl(it * 360 / TONS, 0.5f, 0.5f) }), 224, 376, 616, 32)
        d.por(
            this,
            d.texto(22, 400, d.tema.apoio, Gravity.CENTER).apply { text = "Olhe a tela do carro: o celular não muda. Vale também para os outros apps." },
            32, 412, 936, 34,
        )
    }

    private fun linha(ajuste: AjusteImagem, y: Int) {
        d.por(this, d.texto(28, 600).apply { text = ajuste.nome }, 32, y, 168, 72, 0f)
        val valor = d.texto(28, 600, alinhar = Gravity.CENTER)
        val barra = d.arrastar(
            maximo = ajuste.maximo - ajuste.minimo,
            inicial = Clareamento.nivel(ajuste) - ajuste.minimo,
            nome = "${ajuste.nome} da imagem na central",
            trilho = d.forma(d.tema.area, 6),
            aoArrastar = {
                Clareamento.mudar(context, ajuste, it + ajuste.minimo)
                mostrar(ajuste)
            },
            aoSoltar = { anotar() },
        )
        barras[ajuste] = barra to valor
        d.por(this, barra, 200, y, 664, 72)
        d.por(this, valor, 880, y, 88, 72, 1f)
        mostrar(ajuste)
    }

    private fun mostrar(ajuste: AjusteImagem) {
        barras.getValue(ajuste).second.mostrar(Clareamento.texto(ajuste, Clareamento.nivel(ajuste)))
    }

    private fun voltarAoOriginal() {
        for ((ajuste, pecas) in barras) {
            Clareamento.mudar(context, ajuste, 0)
            pecas.first.progress = -ajuste.minimo
            mostrar(ajuste)
        }
        anotar()
    }

    private fun anotar() = Registro.anotar("Imagem na central, brilho · contraste · cor: ${Clareamento.resumo()}")

    private fun amostra(cores: List<Int>) = LinearLayout(context).apply {
        for (cor in cores) addView(View(context).apply { setBackgroundColor(cor) }, LinearLayout.LayoutParams(0, -1, 1f))
    }

    private companion object {
        const val TONS = 11
    }
}
