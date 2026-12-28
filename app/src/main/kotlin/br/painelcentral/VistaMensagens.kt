package br.painelcentral

import android.graphics.Color
import android.os.SystemClock
import android.view.Gravity
import android.view.MotionEvent
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Quem escreveu na viagem, uma linha por pessoa. Os nomes começam ocultos. [rotulo] fica embaixo do título, à vista mesmo com o cartão aberto. */
class VistaMensagens(
    private val d: Desenho, altura: Int, private val abrir: (chave: String) -> Unit, fechar: () -> Unit, rotulo: String? = null,
) : FrameLayout(d.contexto) {
    private val vazia = d.texto(26, 500, d.tema.apoio).apply { text = "Nenhuma mensagem por enquanto" }
    private val linhas = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private val quadro = QuadroDeToque(context)
    private val lugarDoOlho = FrameLayout(context)
    private val formatoHora = SimpleDateFormat("HH:mm", Locale.forLanguageTag("pt-BR"))
    private var montada: List<LinhaDaLista>? = null
    private var aMostra = false

    init {
        d.por(this, d.texto(36, 600).apply { text = "Mensagens" }, 32, if (rotulo == null) 36 else 12, 420, 48, 0f)
        if (rotulo != null) d.por(this, d.texto(24, 600, d.tema.destaque).apply { text = rotulo }, 32, 62, 300, 32, 0f)
        d.por(this, lugarDoOlho, 676, 28, 116, 64, 1f)
        d.por(this, d.botaoTexto("Voltar", principal = true, aoTocar = fechar), 808, 28, 160, 64, 1f)
        d.por(this, vazia, 32, 112, 936, 60, 0f)
        quadro.addView(
            ScrollView(context).apply {
                isVerticalScrollBarEnabled = true
                isScrollbarFadingEnabled = false
                addView(linhas)
            },
        )
        d.por(this, quadro, 32, 104, 936, altura - 104 - 16)
        porOlho()
    }

    /** Só remonta quando algo muda, para a rolagem não voltar ao começo. */
    fun atualizar(lista: List<LinhaDaLista>) {
        if (dedo.tocando) {
            pendente = lista
            return
        }
        if (lista == montada) return
        val antes = montada
        montada = lista
        // Trocadas de lugar, a linha sob o dedo é de outra pessoa.
        if (antes != null && antes.map { it.chave } != lista.map { it.chave }) quadro.botoesDesde = SystemClock.uptimeMillis()
        montar(lista)
    }

    /** Refeita com o dedo na linha, ela perderia o toque: a lista nova espera. */
    private var pendente: List<LinhaDaLista>? = null
    private val dedo = DedoNaVista(this) {
        pendente?.let { pendente = null; atualizar(it) }
    }

    override fun dispatchTouchEvent(evento: MotionEvent): Boolean {
        dedo.antesDe(evento)
        return super.dispatchTouchEvent(evento).also { dedo.depoisDe(evento) }
    }

    fun ocultar() = mudarNomes(false)

    private fun mudarNomes(mostrar: Boolean) {
        if (aMostra == mostrar) return
        aMostra = mostrar
        porOlho()
        montar(montada.orEmpty())
    }

    private fun porOlho() = lugarDoOlho.trocarPor(
        d.botao(if (aMostra) R.drawable.olho_fechado else R.drawable.olho, if (aMostra) "Ocultar os nomes" else "Mostrar os nomes", 44, 64) {
            mudarNomes(!aMostra)
        },
    )

    private fun montar(lista: List<LinhaDaLista>) {
        vazia.visivel(lista.isEmpty())
        lugarDoOlho.visivel(lista.isNotEmpty())
        linhas.removeAllViews()
        for (linha in lista) {
            linhas.addView(linhaDe(linha), LinearLayout.LayoutParams(-1, d.px(92)).apply { bottomMargin = d.px(12) })
        }
    }

    private fun linhaDe(linha: LinhaDaLista) = LinearLayout(context).apply {
        val nova = linha.novas > 0
        gravity = Gravity.CENTER_VERTICAL
        background = d.toque(d.tema.area, 12)
        if (nova) foreground = d.forma(Color.TRANSPARENT, 12).apply { setStroke(d.px(3), d.tema.destaque) }
        setPadding(d.px(20), 0, d.px(20), 0)
        addView(d.icone(R.drawable.mensagem, null, 40, 40, if (nova) d.tema.destaque else d.tema.apoio), LinearLayout.LayoutParams(d.px(40), d.px(40)))
        val titulo = RegrasMensagens.naLista(linha.nome, aMostra)
        val detalhe = RegrasMensagens.detalheNaLista(formatoHora.format(Date(linha.hora)), linha.quantas, linha.novas)
        addView(
            LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                addView(d.texto(27, if (nova) 700 else 500).apply { text = titulo })
                addView(d.texto(21, 500, d.tema.apoio).apply { text = detalhe })
            },
            LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = d.px(20) },
        )
        contentDescription = "$titulo, $detalhe"
        setOnClickListener { abrir(linha.chave) }
    }
}
