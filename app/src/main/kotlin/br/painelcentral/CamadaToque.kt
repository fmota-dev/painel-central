package br.painelcentral

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.ActivityInfo
import android.graphics.PixelFormat
import android.os.Build
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager

/**
 * Janela transparente sobre a tela inteira do celular enquanto a central mostra a tela virtual. O toque da central
 * chega ao celular: sem ela, cairia no app, ou na ligação, que estivesse na frente aqui e que a central não mostra.
 * Sai quando o ajudante lê o toque direto da central ([CelularLivre]).
 */
class CamadaToque(private val contexto: Context) {
    private val janelas = contexto.getSystemService(WindowManager::class.java)
    private var janela: View? = null

    fun mostrar() {
        if (janela != null) return
        val medidas = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
            PixelFormat.TRANSPARENT,
        )
        // A conta do toque é da tela deitada e inteira.
        medidas.screenOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        if (Build.VERSION.SDK_INT >= 30) {
            medidas.fitInsetsTypes = 0
            medidas.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        }
        val nova = Superficie(contexto)
        try {
            janelas.addView(nova, medidas)
            janela = nova
        } catch (e: RuntimeException) {
            Registro.anotar("A camada do toque não apareceu: $e")
        }
    }

    fun esconder() {
        janela?.let { runCatching { janelas.removeViewImmediate(it) } }
        janela = null
    }

    @SuppressLint("ViewConstructor")
    private class Superficie(contexto: Context) : View(contexto) {
        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(evento: MotionEvent): Boolean {
            if (foiNaCamera(evento)) return true
            Central.virtual?.let { repassar(evento, it) }
            return true
        }
    }

    companion object {
        private fun anotar(evento: MotionEvent, escalaX: Float, escalaY: Float, noMapa: Boolean, lido: Boolean) {
            val comLugar = RegrasDividida.anotaLugar(TelaPainel.naFrente, noMapa)
            val lugar = if (comLugar) " em ${(evento.x * escalaX).toInt()},${(evento.y * escalaY).toInt()}" else ""
            Registro.anotar("Toque ${if (lido || daCentral(evento)) "da central" else "no celular"}$lugar")
        }

        private fun daCentral(evento: MotionEvent) = Build.VERSION.SDK_INT >= 29 && evento.device?.isExternal == true

        /** Onde a tela do celular desenha o botão da câmera; nulo quando não desenha. */
        var botaoCamera: Caixa? = null
        var aoTocarCamera: (() -> Unit)? = null
        private var naCamera = false

        /** O toque que começa no botão da câmera não passa para o painel. */
        private fun foiNaCamera(evento: MotionEvent): Boolean {
            val dentro = RegrasCamera.noBotao(daCentral(evento), botaoCamera, evento.rawX, evento.rawY)
            if (evento.actionMasked == MotionEvent.ACTION_DOWN) naCamera = dentro
            if (!naCamera) return false
            if (evento.actionMasked == MotionEvent.ACTION_UP && dentro) aoTocarCamera?.invoke()
            return true
        }

        /** Volta ao painel; quem mostra a imagem diz como. */
        var aoSair: (() -> Unit)? = null
        private var saindo = false
        private val lado = LadoDoToque()

        /** O toque que começa no botão de volta não passa para a tela do Android embaixo dele. */
        private fun foiNaSaida(evento: MotionEvent, pedido: PedidoVideo, escalaX: Float, escalaY: Float): Boolean {
            val dentro = RegrasJanela.saida(pedido).contem(evento.x * escalaX, evento.y * escalaY)
            if (evento.actionMasked == MotionEvent.ACTION_DOWN) saindo = Ajudante.comSaida && dentro
            if (!saindo) return false
            if (evento.actionMasked == MotionEvent.ACTION_UP && dentro) aoSair?.invoke()
            return true
        }

        private var gesto: MotionEvent? = null

        /** Há um dedo na central, ou no celular, comandando o painel. */
        val tocando get() = gesto != null

        /** Quem lê o toque mudou no meio de um gesto: o fim dele não virá. */
        fun cancelar() {
            val pedido = Central.virtual
            val inicio = gesto ?: return
            gesto = null
            if (pedido != null) {
                val fim = MotionEvent.obtain(inicio.downTime, SystemClock.uptimeMillis(), MotionEvent.ACTION_CANCEL, inicio.x, inicio.y, 0)
                repassar(fim, pedido)
                fim.recycle()
            }
            inicio.recycle()
        }

        private var desceuEm = 0L

        /** O dedo lido direto da central, em partes da imagem. */
        fun daCentral(acao: AcaoDoDedo, x: Float, y: Float, pedido: PedidoVideo) {
            val agora = SystemClock.uptimeMillis()
            if (acao == AcaoDoDedo.DESCEU) desceuEm = agora
            val tipo = when (acao) {
                AcaoDoDedo.DESCEU -> MotionEvent.ACTION_DOWN
                AcaoDoDedo.MOVEU -> MotionEvent.ACTION_MOVE
                AcaoDoDedo.SUBIU -> MotionEvent.ACTION_UP
                AcaoDoDedo.CANCELOU -> MotionEvent.ACTION_CANCEL
            }
            val evento = MotionEvent.obtain(desceuEm, agora, tipo, x * Central.telaReal.maior, y * Central.telaReal.menor, 0)
            repassar(evento, pedido, lido = true)
            evento.recycle()
        }

        private fun acompanhar(evento: MotionEvent) {
            when (evento.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    gesto?.recycle()
                    gesto = MotionEvent.obtain(evento)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    gesto?.recycle()
                    gesto = null
                }
            }
        }

        /** Entrega na tela virtual o toque na tela inteira do celular, ou o [lido] direto da central. */
        fun repassar(evento: MotionEvent, pedido: PedidoVideo, lido: Boolean = false) {
            acompanhar(evento)
            val (escalaX, escalaY) = RegrasJanela.escalaDoToque(Central.telaReal, pedido)
            val desceu = evento.actionMasked == MotionEvent.ACTION_DOWN
            val dividida = TelaDividida.mapaNaTela && TelaPainel.naFrente
            // O mapa começa no canto da imagem: o ponto é o mesmo nas duas telas.
            val noMapa = lado.noMapa(desceu, evento.x * escalaX, evento.y * escalaY, pedido.largura, dividida)
            if (desceu && DiagnosticoAoVivo.ligado) anotar(evento, escalaX, escalaY, noMapa, lido)
            if (foiNaSaida(evento, pedido, escalaX, escalaY)) return
            val dedos = Array(evento.pointerCount) { i ->
                MotionEvent.PointerProperties().also { evento.getPointerProperties(i, it) }
            }
            val pontos = Array(evento.pointerCount) { i ->
                MotionEvent.PointerCoords().also {
                    evento.getPointerCoords(i, it)
                    it.x *= escalaX
                    it.y *= escalaY
                }
            }
            val convertido = MotionEvent.obtain(
                evento.downTime, evento.eventTime, evento.action, evento.pointerCount, dedos, pontos,
                0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0,
            )
            Ajudante.tocar(convertido, noMapa)
            convertido.recycle()
        }
    }
}
