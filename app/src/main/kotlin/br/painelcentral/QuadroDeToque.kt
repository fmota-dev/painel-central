package br.painelcentral

import android.annotation.SuppressLint
import android.content.Context
import android.view.MotionEvent
import android.widget.FrameLayout

/** Fundo das faixas. Guarda os botões do toque que chega cedo demais: ele acaba aqui, sem ir ao que está embaixo. */
class QuadroDeToque(contexto: Context, private val aoTocar: () -> Unit = {}) : FrameLayout(contexto) {
    var botoesDesde = 0L

    override fun onInterceptTouchEvent(evento: MotionEvent): Boolean {
        aoTocar()
        return evento.actionMasked == MotionEvent.ACTION_DOWN && !RegrasLigacao.valeToque(evento.downTime, botoesDesde)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(evento: MotionEvent) = true
}
