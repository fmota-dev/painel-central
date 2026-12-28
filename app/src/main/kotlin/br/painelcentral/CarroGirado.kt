package br.painelcentral

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View

/** O carro numa das posições do giro, com a lataria na cor pedida. As imagens saem de `ferramentas/carro/gerar-giro.py`. */
class CarroGirado(contexto: Context, cor: Int) : Drawable() {
    private val arquivos = contexto.applicationContext.assets
    private val liso = Paint(Paint.FILTER_BITMAP_FLAG)
    private val tinta = Paint(Paint.FILTER_BITMAP_FLAG)
    private var lido: Pair<Int, Int>? = null
    private var carro: Bitmap? = null
    private var pintura: Bitmap? = null

    var cor = cor
        set(valor) {
            field = valor
            pintar()
            invalidateSelf()
        }

    var quadro = 0
        set(valor) {
            if (field == valor) return
            field = valor
            invalidateSelf()
        }

    init {
        pintar()
    }

    private fun pintar() {
        tinta.colorFilter = ColorMatrixColorFilter(RegrasGiro.matriz(cor))
    }

    override fun draw(tela: Canvas) {
        // Na central o carro cabe na metade do tamanho: ler menos deixa o giro mais leve.
        val reducao = if (bounds.width() <= LARGURA / 2) 2 else 1
        if (lido != quadro to reducao) {
            val nome = "%02d".format(quadro)
            carro = ler(nome, reducao)
            pintura = ler(nome + "p", reducao)
            lido = quadro to reducao
        }
        carro?.let { tela.drawBitmap(it, null, bounds, liso) }
        pintura?.let { tela.drawBitmap(it, null, bounds, tinta) }
    }

    private fun ler(nome: String, reducao: Int) = arquivos.open("$PASTA/$nome.webp").use {
        BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = reducao })
    }

    override fun getIntrinsicWidth() = LARGURA
    override fun getIntrinsicHeight() = LARGURA / 2
    override fun setAlpha(alfa: Int) = Unit
    override fun setColorFilter(filtro: ColorFilter?) = Unit

    @Deprecated("O Android ainda exige", ReplaceWith("PixelFormat.TRANSLUCENT"))
    override fun getOpacity() = PixelFormat.TRANSLUCENT

    companion object {
        private const val PASTA = "carro"
        private const val LARGURA = 912

        /** As lanternas acesas, para pôr sobre a traseira. */
        fun lanternas(contexto: Context): Drawable =
            contexto.assets.open("$PASTA/freio.webp").use { BitmapDrawable(contexto.resources, BitmapFactory.decodeStream(it)) }
    }
}

/**
 * O dedo que gira o carro desenhado em [vista]. [largura] é a dele em pontos da tela, [dentro] diz se o toque caiu nele e
 * [aoGirar] recebe cada posição nova.
 */
@SuppressLint("ClickableViewAccessibility")
class DedoNoCarro(
    private val vista: View, private val largura: () -> Float, private val dentro: (Float, Float) -> Boolean = { _, _ -> true },
    private val aoGirar: (Int) -> Unit,
) : View.OnTouchListener {
    private val giro = GiroDoCarro()
    val deCostas get() = giro.deCostas

    init {
        vista.setOnTouchListener(this)
    }

    private val passo = object : Runnable {
        override fun run() {
            val agora = SystemClock.elapsedRealtime()
            val antes = giro.quadro
            val espera = giro.passo(agora, CarroAtual.animado && !AnimacaoCarro.engasgada(Central.conexoes))
            if (giro.quadro != antes) {
                AnimacaoCarro.moveu(agora)
                aoGirar(giro.quadro)
            }
            if (espera != null) vista.postDelayed(this, espera)
        }
    }

    override fun onTouch(v: View, evento: MotionEvent): Boolean {
        val onde = evento.x / largura()
        when (evento.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (!dentro(evento.x, evento.y)) return false
                giro.pegar(onde)
                vista.removeCallbacks(passo)
                vista.postDelayed(passo, RegrasPista.PASSO_MS)
            }
            MotionEvent.ACTION_MOVE -> giro.arrastar(onde)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> giro.soltar(SystemClock.elapsedRealtime())
        }
        return true
    }

    /** O painel saiu da frente: na volta, o carro está de costas. */
    fun parar() {
        vista.removeCallbacks(passo)
        val girado = !deCostas
        giro.recomecar()
        if (girado) aoGirar(0)
    }
}
