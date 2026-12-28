package br.painelcentral

import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout

/** Escolha dos tamanhos da tela cheia: a prévia à esquerda acompanha os quatro controles. */
class VistaTamanhos(
    private val d: Desenho,
    private val acoes: AcoesInicio,
    private val guardar: (Tamanhos) -> Unit,
    voltarAoPadrao: () -> Unit,
    fechar: () -> Unit,
) : FrameLayout(d.contexto) {
    private var tamanhos = TamanhosAtuais.valor
    private val previa = FrameLayout(d.contexto).apply {
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(d.tema.topo, d.tema.base))
        foreground = d.forma(0).apply { setStroke(d.px(2), d.tema.apoio) }
    }

    init {
        d.por(this, d.texto(36, 600).apply { text = "Tamanhos" }, 32, 36, 400, 48, 0f)
        d.por(this, d.botaoTexto("Voltar ao padrão", aoTocar = voltarAoPadrao), 580, 28, 212, 64, 1f)
        d.por(this, d.botaoTexto("Pronto", principal = true, aoTocar = fechar), 808, 28, 160, 64, 1f)
        d.por(this, previa, 32, 100, PREVIA_L, PREVIA_A, 0f)
        d.por(
            this,
            d.texto(20, 400, d.tema.apoio).apply { text = "O que não couber junto encolhe por igual." },
            32, 408, 500, 32, 0f,
        )
        controle(0, "Velocidade", tamanhos.velocidade) { tamanhos.copy(velocidade = it) }
        controle(1, "Carro", tamanhos.carro) { tamanhos.copy(carro = it) }
        controle(2, "Música", tamanhos.musica) { tamanhos.copy(musica = it) }
        controle(3, "Volume e atalhos", tamanhos.botoes) { tamanhos.copy(botoes = it) }
        mostrarPrevia()
    }

    private fun controle(linha: Int, nome: String, inicial: Int, mudar: (Int) -> Tamanhos) {
        val y = 96 + linha * 84
        val valor = d.texto(22, 600, alinhar = Gravity.END).apply { text = "$inicial%" }
        d.por(this, d.texto(22, 600).apply { text = nome }, 580, y, 280, 32, 1f)
        d.por(this, valor, 868, y, 100, 32, 1f)
        val barra = d.arrastar(
            maximo = (Tamanhos.MAIOR - Tamanhos.MENOR) / Tamanhos.PASSO,
            inicial = (inicial - Tamanhos.MENOR) / Tamanhos.PASSO,
            nome = nome,
            trilho = d.forma(d.tema.area, 6),
            aoArrastar = {
                val novo = Tamanhos.MENOR + it * Tamanhos.PASSO
                tamanhos = mudar(novo)
                valor.mostrar("$novo%")
                mostrarPrevia()
            },
            aoSoltar = { guardar(tamanhos) },
        )
        d.por(this, barra, 572, y + 32, 404, 48, 1f)
    }

    /** A própria tela inicial, em miniatura e com valores de exemplo; não responde a toque. */
    private fun mostrarPrevia() {
        val medidas = RegrasMedidas.cheia(tamanhos)
        val mini = Desenho(context, d.tema, d.px(PREVIA_L), d.px(PREVIA_A), medidas.altura)
        previa.trocarPor(
            VistaInicio(mini, acoes, medidas).apply { atualizar(null, "108", "km/h", EstadoMusica(), "Artista") },
        )
        previa.addView(View(context).apply { isClickable = true }, LayoutParams(-1, -1))
    }

    private companion object {
        const val PREVIA_L = 500
        const val PREVIA_A = 300
    }
}
