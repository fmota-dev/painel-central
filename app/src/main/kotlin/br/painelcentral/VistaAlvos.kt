package br.painelcentral

import android.annotation.SuppressLint
import android.graphics.Canvas
import android.graphics.Paint
import android.view.MotionEvent
import android.view.View
import kotlin.math.hypot

/** Teste de toque nas beiradas: um alvo por vez, e o registro guarda onde cada toque caiu e quanto o dedo andou. */
@SuppressLint("ViewConstructor")
class VistaAlvos(private val d: Desenho, private val fechar: () -> Unit) : View(d.contexto) {
    private var vez = 0
    private var desceuX = 0f
    private var desceuY = 0f
    private var ultimo: Pair<Float, Float>? = null
    private val tinta = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }

    override fun onDraw(tela: Canvas) {
        val texto = RegrasToque.ALVOS.getOrNull(vez)?.let { "Toque no centro do alvo ${vez + 1} de ${RegrasToque.ALVOS.size}" }
            ?: "Pronto. Toque para voltar"
        tinta.style = Paint.Style.FILL
        tinta.color = d.tema.texto
        tinta.textSize = d.px(30).toFloat()
        tela.drawText(texto, width / 2f, height / 2f, tinta)
        ultimo?.let { (x, y) ->
            tinta.color = d.tema.apoio
            tela.drawCircle(x, y, d.px(6).toFloat(), tinta)
        }
        val alvo = RegrasToque.ALVOS.getOrNull(vez) ?: return
        val x = alvo.first * width / 1000f
        val y = alvo.second * height / 600f
        tinta.color = d.tema.destaque
        tela.drawCircle(x, y, d.px(5).toFloat(), tinta)
        tinta.style = Paint.Style.STROKE
        tinta.strokeWidth = d.px(3).toFloat()
        tela.drawCircle(x, y, d.px(22).toFloat(), tinta)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(evento: MotionEvent): Boolean {
        if (evento.actionMasked == MotionEvent.ACTION_DOWN) {
            desceuX = evento.x
            desceuY = evento.y
        }
        if (evento.actionMasked != MotionEvent.ACTION_UP) return true
        val alvo = RegrasToque.ALVOS.getOrNull(vez)
        if (alvo == null) {
            fechar()
            return true
        }
        Registro.anotar(
            RegrasToque.linhaDoAlvo(
                alvo, (desceuX * 1000 / width).toInt() to (desceuY * 600 / height).toInt(),
                hypot(evento.x - desceuX, evento.y - desceuY).toInt(),
            ),
        )
        ultimo = desceuX to desceuY
        vez++
        invalidate()
        return true
    }
}
