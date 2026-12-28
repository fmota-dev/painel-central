package br.painelcentral

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Point
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.SystemClock
import android.view.Display
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView

/** Quem está ligando, com os botões, sobre o que estiver na tela da central. Usar só na thread principal. */
class FaixaLigacao(private val contexto: Context, private val tela: Display) {
    /** Trocada qualquer uma destas, os botões são outros, e o toque espera de novo. */
    private data class Montagem(val id: Int, val estado: EstadoChamada, val dividida: Boolean, val tema: Tema)

    private val janelas = contexto.getSystemService(WindowManager::class.java)
    private var janela: QuadroDeToque? = null
    private var montagem: Montagem? = null
    private var nome: TextView? = null
    private var estado: TextView? = null
    private var olho: ImageView? = null

    /** A chamada cujo nome a pessoa pediu para ver: a seguinte começa oculta. */
    private var aberta: Int? = null
    private var mostrada: Chamada? = null
    private var vivaVoz: TextView? = null

    val aVista get() = janela != null

    /** Onde a faixa começa, em pontos da tela; nulo sem ela. */
    var topo: Int? = null
        private set

    fun mostrar(chamada: Chamada, comVivaVoz: Boolean, dividida: Boolean) {
        val nova = Montagem(chamada.id, chamada.estado, dividida, TemaAtual.cores)
        if (nova != montagem) montar(nova)
        mostrada = chamada
        escrever()
        vivaVoz?.mostrar(if (comVivaVoz) "Viva-voz\nligado" else "Viva-voz\ndesligado")
    }

    private fun escrever() {
        val chamada = mostrada ?: return
        val visivel = aberta == chamada.id
        val (primeira, segunda) = chamada.linhas(visivel)
        nome?.mostrar(primeira)
        estado?.mostrar(segunda)
        val descricao = if (visivel) "Ocultar quem liga" else "Mostrar quem liga"
        // Trocar o ícone redesenha a faixa, e cada desenho vira imagem para a central.
        if (olho?.contentDescription == descricao) return
        olho?.setImageResource(if (visivel) R.drawable.olho_fechado else R.drawable.olho)
        olho?.contentDescription = descricao
    }

    private fun alternarOlho(id: Int) {
        aberta = if (aberta == id) null else id
        escrever()
    }

    fun esconder() {
        janela?.let { runCatching { janelas.removeViewImmediate(it) } }
        janela = null
        montagem = null
        mostrada = null
        topo = null
    }

    private fun montar(nova: Montagem) {
        val real = Point()
        @Suppress("DEPRECATION")
        tela.getRealSize(real)
        val d = Desenho(contexto, nova.tema, real.x, real.y, RegrasMedidas.ALTURA_CHEIA)
        val botoes = RegrasLigacao.botoes(nova.estado)
        val medidas = RegrasLigacao.medidas(nova.dividida, botoes.size)
        val quadro = janela ?: QuadroDeToque(contexto)
        quadro.removeAllViews()
        quadro.background = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(nova.tema.topo, nova.tema.base),
        ).apply {
            cornerRadius = d.px(18).toFloat()
            setStroke(d.px(2), nova.tema.destaque)
        }
        fun por(peca: View, onde: Caixa) = quadro.addView(
            peca,
            FrameLayout.LayoutParams(d.px(onde.w), d.px(onde.h)).apply {
                leftMargin = d.px(onde.x)
                topMargin = d.px(onde.y)
            },
        )
        nome = d.texto(medidas.fonteNome, 600).also { por(it, medidas.nome) }
        estado = d.texto(21, 500, nova.tema.apoio).also { por(it, medidas.estado) }
        olho = d.botao(R.drawable.olho, "", 44, medidas.olho.h) { alternarOlho(nova.id) }.also { por(it, medidas.olho) }
        for (texto in listOf(nome, estado)) texto?.setOnClickListener { alternarOlho(nova.id) }
        vivaVoz = null
        for ((botao, onde) in botoes.zip(medidas.botoes)) {
            val peca = d.botaoTexto(botao.texto, botao == BotaoLigacao.ATENDER_VIVA_VOZ) { Ligacoes.agir(nova.id, botao) }
            peca.maxLines = 2
            d.letra(peca, medidas.fonteBotao.toFloat())
            if (botao == BotaoLigacao.RECUSAR || botao == BotaoLigacao.DESLIGAR) {
                peca.background = d.toque(VERMELHO, 12)
                peca.setTextColor(Color.WHITE)
            }
            if (botao == BotaoLigacao.VIVA_VOZ) vivaVoz = peca
            por(peca, onde)
        }
        val lugar = medidas.lugar
        val janelaNova = WindowManager.LayoutParams(
            d.px(lugar.w), d.px(lugar.h), RegrasCelularLivre.tipoDeJanela(tela.displayId),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.LEFT
            x = d.px(lugar.x)
            y = d.px(lugar.y)
            if (Build.VERSION.SDK_INT >= 30) fitInsetsTypes = 0
        }
        try {
            if (janela == null) janelas.addView(quadro, janelaNova) else janelas.updateViewLayout(quadro, janelaNova)
        } catch (_: RuntimeException) {
            return
        }
        janela = quadro
        montagem = nova
        topo = janelaNova.y
        quadro.botoesDesde = SystemClock.uptimeMillis()
    }

    private companion object {
        val VERMELHO = 0xFFC62828.toInt()
    }
}
