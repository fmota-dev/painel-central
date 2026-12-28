package br.painelcentral

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.os.BatteryManager
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout

/** Carga do celular, de 0 a 100. */
data class CargaCelular(val nivel: Int, val carregando: Boolean) {
    /** Hora de se preocupar: pouca carga, e o cabo não está dando conta. */
    val baixa get() = !carregando && nivel <= BAIXA

    companion object {
        private const val BAIXA = 20

        /** Nulo quando o Android não informa a carga. */
        fun de(nivel: Int, escala: Int, carregando: Boolean) =
            if (nivel < 0 || escala <= 0) null else CargaCelular((nivel * 100 / escala).coerceIn(0, 100), carregando)

        fun ler(contexto: Context): CargaCelular? {
            val aviso = contexto.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return null
            val estado = aviso.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
            return de(
                aviso.getIntExtra(BatteryManager.EXTRA_LEVEL, -1), aviso.getIntExtra(BatteryManager.EXTRA_SCALE, -1),
                estado == BatteryManager.BATTERY_STATUS_CHARGING || estado == BatteryManager.BATTERY_STATUS_FULL,
            )
        }
    }
}

/** Bateria do celular no canto da barra que a central não deixa tocar: só informa, por isso é mais apagada que os atalhos. */
class VistaBateria(private val d: Desenho, icone: Int, fonte: Int, deitada: Boolean = false) {
    private val pilha = View(d.contexto)
    private val porcento = d.texto(fonte, 500, d.tema.apoio, Gravity.CENTER)
    private var mostrada: CargaCelular? = null

    val vista = LinearLayout(d.contexto).apply {
        orientation = if (deitada) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
        gravity = if (deitada) Gravity.CENTER_VERTICAL or Gravity.END else Gravity.CENTER
        visibility = View.INVISIBLE
        addView(pilha, LinearLayout.LayoutParams(d.px(icone), d.px(icone)))
        addView(
            porcento,
            LinearLayout.LayoutParams(if (deitada) -2 else -1, d.px(fonte * Desenho.ALTURA_LINHA)).apply { if (deitada) marginStart = d.px(8) },
        )
    }

    fun atualizar(carga: CargaCelular?) {
        if (carga == mostrada) return
        mostrada = carga
        vista.visibility = if (carga == null) View.INVISIBLE else View.VISIBLE
        if (carga == null) return
        val cor = if (carga.baixa) d.tema.destaque else d.tema.apoio
        pilha.background = Pilha(carga, cor, d.tema.texto, d.tema.area)
        porcento.setTextColor(cor)
        porcento.text = "${carga.nivel}%"
        vista.contentDescription = "Bateria do celular: ${carga.nivel}%" + if (carga.carregando) ", carregando" else ""
    }
}

/** Pilha deitada, cheia até o nível, com um raio quando carrega. Desenhada numa grade de 24. */
private class Pilha(private val carga: CargaCelular, private val cor: Int, private val raio: Int, private val fundo: Int) : Drawable() {
    private val pincel = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun draw(tela: Canvas) {
        tela.save()
        tela.translate(bounds.left.toFloat(), bounds.top.toFloat())
        tela.scale(bounds.width() / 24f, bounds.height() / 24f)
        pincel.color = cor
        pincel.strokeWidth = 1.6f
        pincel.style = Paint.Style.STROKE
        tela.drawRoundRect(RectF(1.8f, 5.8f, 20.2f, 18.2f), 2.4f, 2.4f, pincel)
        pincel.style = Paint.Style.FILL
        tela.drawRoundRect(RectF(21.4f, 9.5f, 23.2f, 14.5f), 0.8f, 0.8f, pincel)
        tela.drawRect(4f, 8f, 4f + 14f * carga.nivel / 100, 16f, pincel)
        if (carga.carregando) {
            val desenho = Path().apply { moveTo(12.6f, 3.5f); lineTo(6.8f, 13.2f); lineTo(10.6f, 13.2f); lineTo(9.4f, 20.5f); lineTo(15.4f, 10.6f); lineTo(11.4f, 10.6f); close() }
            // O contorno da cor da barra separa o raio da parte cheia.
            pincel.color = fundo
            pincel.style = Paint.Style.STROKE
            pincel.strokeWidth = 2.4f
            tela.drawPath(desenho, pincel)
            pincel.color = raio
            pincel.style = Paint.Style.FILL
            tela.drawPath(desenho, pincel)
        }
        tela.restore()
    }

    override fun setAlpha(alpha: Int) = Unit
    override fun setColorFilter(filtro: ColorFilter?) = Unit

    @Deprecated("Exigido pela classe base")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}
