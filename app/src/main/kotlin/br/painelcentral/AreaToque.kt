package br.painelcentral

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.MotionEvent
import android.view.View

/** Marca onde o toque chegou e de qual dispositivo veio; a faixa de cinzas serve para avaliar o brilho. */
class AreaToque(contexto: Context) : View(contexto) {
    private val pincel = Paint(Paint.ANTI_ALIAS_FLAG)
    private var x = -1f
    private var y = -1f
    private var origem = "Toque aqui pela central"

    override fun onTouchEvent(evento: MotionEvent): Boolean {
        x = evento.x
        y = evento.y
        if (evento.actionMasked == MotionEvent.ACTION_DOWN) {
            // A tela de ajustes rola; aqui o arraste é do teste.
            parent.requestDisallowInterceptTouchEvent(true)
            origem = "Toque de: ${evento.device?.name ?: "desconhecido"}"
            anotar(evento)
        }
        if (evento.actionMasked == MotionEvent.ACTION_UP) performClick()
        invalidate()
        return true
    }

    /** Dados para conferir se o toque acerta: onde caiu, onde estão os alvos e a faixa do dispositivo. */
    private fun anotar(evento: MotionEvent) {
        val canto = IntArray(2).also(::getLocationOnScreen)
        val alvos = ALVOS.joinToString("/") { (canto[0] + width * it).toInt().toString() }
        val faixa = evento.device?.let { d ->
            listOf(MotionEvent.AXIS_X, MotionEvent.AXIS_Y).joinToString("x") { d.getMotionRange(it)?.max?.toInt()?.toString() ?: "?" }
        }
        Registro.anotar(
            "$origem caiu em ${evento.rawX.toInt()},${evento.rawY.toInt()}; " +
                "alvos em $alvos,${canto[1] + height / 2}; faixa $faixa",
        )
    }

    override fun onDraw(tela: Canvas) {
        tela.drawColor(Color.WHITE)
        val passo = width / TONS.toFloat()
        val altura = height / 3f
        for (i in 0 until TONS) {
            val tom = 255 * i / (TONS - 1)
            pincel.color = Color.rgb(tom, tom, tom)
            tela.drawRect(i * passo, height - altura, (i + 1) * passo, height.toFloat(), pincel)
        }
        pincel.color = Color.BLACK
        pincel.textSize = 16 * resources.displayMetrics.scaledDensity
        tela.drawText(origem, 24f, pincel.textSize * 1.5f, pincel)
        pincel.color = Color.BLUE
        pincel.strokeWidth = 4f
        for (alvo in ALVOS) {
            val cx = width * alvo
            val cy = height / 2f
            tela.drawLine(cx - 30, cy, cx + 30, cy, pincel)
            tela.drawLine(cx, cy - 30, cx, cy + 30, pincel)
        }
        if (x >= 0) {
            pincel.color = Color.RED
            tela.drawCircle(x, y, 28f, pincel)
        }
    }

    private companion object {
        const val TONS = 11
        val ALVOS = listOf(0.1f, 0.5f, 0.9f)
    }
}
