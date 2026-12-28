package br.painelcentral

import android.content.Context
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.text.format.DateFormat
import android.view.Gravity
import android.view.InputDevice
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout

/** O que está dividido agora. Usar só na thread principal. */
object TelaDividida {
    private const val LEMBRADA = "dividida"

    /** Último app aberto pelo painel. */
    var app: Atalho? = null

    /** O mapa está à mostra: os toques da esquerda são dele. */
    var mapaNaTela = false
        set(valor) {
            field = valor
            aoMudar?.invoke()
        }

    /** A faixa de ligação sai de cima do mapa na hora. */
    var aoMudar: (() -> Unit)? = null

    fun lembrada(contexto: Context) = preferencias(contexto).getBoolean(LEMBRADA, false)

    fun lembrar(contexto: Context, sim: Boolean) = preferencias(contexto).edit().putBoolean(LEMBRADA, sim).apply()

    private fun preferencias(contexto: Context) = contexto.getSharedPreferences("ajustes", Context.MODE_PRIVATE)
}

/** Pinça feita pelo app: a central só manda um dedo. */
private object Zoom {
    private const val ENTRE_PASSOS_MS = 16L
    private const val PARADO_NO_FIM_MS = 60L
    private val dedos = Array(2) { i ->
        MotionEvent.PointerProperties().apply { id = i; toolType = MotionEvent.TOOL_TYPE_FINGER }
    }

    /** Uma thread só: o toque seguinte espera o gesto acabar. */
    private val fila by lazy { Handler(HandlerThread("zoom").apply { start() }.looper) }

    fun fazer(aproximar: Boolean, largura: Int, altura: Int) {
        fila.post {
            val passos = RegrasDividida.zoom(aproximar, largura, altura)
            val inicio = SystemClock.uptimeMillis()
            val segundo = 1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT
            enviar(inicio, MotionEvent.ACTION_DOWN, passos.first(), 1)
            enviar(inicio, MotionEvent.ACTION_POINTER_DOWN or segundo, passos.first(), 2)
            for (passo in passos.drop(1)) {
                SystemClock.sleep(ENTRE_PASSOS_MS)
                enviar(inicio, MotionEvent.ACTION_MOVE, passo, 2)
            }
            // Solto em movimento, o mapa seguiria deslizando.
            SystemClock.sleep(PARADO_NO_FIM_MS)
            enviar(inicio, MotionEvent.ACTION_POINTER_UP or segundo, passos.last(), 2)
            enviar(inicio, MotionEvent.ACTION_UP, passos.last(), 1)
        }
    }

    private fun enviar(inicio: Long, acao: Int, onde: Pair<Ponto, Ponto>, quantos: Int) {
        val pontos = listOf(onde.first, onde.second).map {
            MotionEvent.PointerCoords().apply { x = it.x; y = it.y; pressure = 1f; size = 1f }
        }
        val evento = MotionEvent.obtain(
            inicio, SystemClock.uptimeMillis(), acao, quantos, dedos, pontos.toTypedArray(), 0, 0, 1f, 1f, 0, 0,
            InputDevice.SOURCE_TOUCHSCREEN, 0,
        )
        Ajudante.tocar(evento, noMapa = true)
        evento.recycle()
    }
}

/** Lugar do mapa: o ajudante cria nele uma tela só para o app, que segue aberto quando a vista sai. */
private class LugarDoMapa(contexto: Context, private val densidade: Int, private val aoAbrir: (Int?) -> Unit) :
    SurfaceView(contexto), SurfaceHolder.Callback {
    init {
        holder.addCallback(this)
    }

    override fun surfaceCreated(lugar: SurfaceHolder) = Unit

    override fun surfaceChanged(lugar: SurfaceHolder, formato: Int, largura: Int, altura: Int) {
        val tela = Ajudante.mapa(largura, altura, densidade, lugar.surface)
        TelaDividida.mapaNaTela = tela != null
        aoAbrir(tela)
    }

    override fun surfaceDestroyed(lugar: SurfaceHolder) {
        TelaDividida.mapaNaTela = false
        Ajudante.mapa(0, 0, 0, null)
    }
}

/** Mapa à esquerda, com o zoom sobre ele; à direita, hora, música e volume. [aoAbrir] recebe a tela do mapa, ou nulo se não deu. */
class VistaDividida(
    d: Desenho, private val acoes: AcoesInicio, larguraMapa: Int, densidade: Int, private val painel: () -> Unit, private val telaCheia: () -> Unit,
    aoAbrir: (Int?) -> Unit,
) : FrameLayout(d.contexto) {
    private val roupa = RoupaPlayer(d, aoLado = true)
    private val fundo = View(d.contexto)

    /** Só esta camada é refeita: refazer o mapa fecharia a tela dele. */
    private val camada = FrameLayout(d.contexto)
    private var pecas: Pecas? = null
    private var ultima: EstadoMusica? = null
    private val dedo = DedoNaVista(this, ::refazer)

    init {
        val mapa = LugarDoMapa(context, densidade, aoAbrir)
        addView(mapa, LayoutParams(larguraMapa, LayoutParams.MATCH_PARENT))
        addView(fundo, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT).apply { leftMargin = larguraMapa })
        addView(camada, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        val sobreMapa = d.com(RegrasPlayer.tema(null))
        for ((lugar, aproximar) in listOf(RegrasDividida.MAIS_ZOOM to true, RegrasDividida.MENOS_ZOOM to false)) {
            val botao = sobreMapa.botao(
                if (aproximar) R.drawable.mais else R.drawable.menos, if (aproximar) "Aproximar o mapa" else "Afastar o mapa", 34, lugar.h,
            ) { if (TelaDividida.mapaNaTela) Zoom.fazer(aproximar, mapa.width, mapa.height) }
            botao.background = sobreMapa.toque(PecasMusica.PLACA, lugar.h / 2)
            d.por(this, botao, lugar, 0f, 0f)
        }
    }

    private inner class Pecas(d: Desenho) {
        val hora = d.texto(38, 600)
        val bateria = VistaBateria(d, 38, 24, deitada = true)
        val musica = PecasMusica(d, camada, RegrasPlayer.aoLado(roupa.modo), roupa, acoes::comandar, 48, 1f) { trocar() }
        val nivel = d.texto(28, 600)

        init {
            val alto = RegrasPlayer.ALTO_AO_LADO
            d.por(camada, hora, 604, alto.y, 124, alto.h, 1f)
            d.por(camada, bateria.vista, 736, alto.y, 150, alto.h, 1f)
            val rotulo = d.texto(24, 500, d.tema.apoio).apply { text = "Volume " }
            d.por(camada, volume(d, rotulo, nivel), RegrasPlayer.aoLado(roupa.modo).volume, 1f)
            val base = LinearLayout(context).apply {
                setBackgroundColor(d.tema.area)
                addView(d.atalhoDeitado(R.drawable.casa, "Painel", 42, 24, 10, painel), LinearLayout.LayoutParams(0, -1, 1f))
                addView(d.atalhoDeitado(R.drawable.telacheia, "Tela cheia", 42, 24, 10, telaCheia), LinearLayout.LayoutParams(0, -1, 1f))
            }
            d.por(camada, base, 584, 520, 416, 80, 1f, 1f)
        }
    }

    /** Menos à esquerda, mais à direita, e o nível no meio. */
    private fun volume(d: Desenho, vararg meio: View) = LinearLayout(context).apply {
        background = d.forma(d.tema.area, 12)
        gravity = Gravity.CENTER_VERTICAL
        addView(d.botao(R.drawable.menos, "Diminuir volume", 36, 64) { acoes.mudarVolume(false) }, LinearLayout.LayoutParams(d.px(120), -1))
        addView(
            LinearLayout(context).apply {
                // Centralizado aqui, na vertical, o nome e o número não ficariam na mesma linha de base.
                gravity = Gravity.CENTER_HORIZONTAL
                for (peca in meio) addView(peca)
            },
            // O volume do Xiaomi vai até 100: o texto avança sobre a sobra dos botões, em volta do ícone.
            LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = -d.px(24); marginEnd = -d.px(24) },
        )
        addView(d.botao(R.drawable.mais, "Aumentar volume", 36, 64) { acoes.mudarVolume(true) }, LinearLayout.LayoutParams(d.px(120), -1))
    }

    override fun dispatchTouchEvent(evento: MotionEvent): Boolean {
        dedo.antesDe(evento)
        return super.dispatchTouchEvent(evento).also { dedo.depoisDe(evento) }
    }

    private fun trocar() {
        PlayerAtual.trocar(context)
        refazer()
    }

    private fun refazer() {
        ultima?.let(::atualizar)
    }

    fun atualizar(musica: EstadoMusica) {
        ultima = musica
        if (roupa.mudou(musica, dedo.tocando)) {
            camada.removeAllViews()
            fundo.background = roupa.fundo()
            pecas = Pecas(roupa.desenho)
        }
        val p = pecas ?: return
        p.hora.mostrar(DateFormat.format("HH:mm", System.currentTimeMillis()).toString())
        p.bateria.atualizar(CargaCelular.ler(context))
        p.musica.atualizar(musica)
        p.nivel.mostrar(Volume.atual(context).toString())
    }
}
