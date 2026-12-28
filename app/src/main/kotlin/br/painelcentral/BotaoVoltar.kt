package br.painelcentral

import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Point
import android.graphics.drawable.GradientDrawable
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Display
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Botão sobre os outros apps. Um toque abre a barra com painel, volume e música; o segundo, no mesmo
 * lugar, volta ao painel. Com um toque fora, ou sem uso, a barra se recolhe para não cobrir o mapa. Enquanto existe, a
 * janela também prende a tela deitada e ligada. Usar só na thread principal.
 */
class BotaoVoltar(private val contexto: Context, private val telaVirtual: Display? = null) {
    private val janelas = contexto.getSystemService(WindowManager::class.java)
    private val preferencias = contexto.getSharedPreferences("ajustes", Context.MODE_PRIVATE)
    private val principal = Handler(Looper.getMainLooper())
    private val lado = dp(76)
    /** Na central, o dedo não pega bem o que fica colado na borda (visto no carro). */
    private val margem = dp(if (telaVirtual != null) 28 else 8)
    private var janela: FrameLayout? = null
    private var barra: Barra? = null
    private val recolherDepois = Runnable { recolher() }
    private var falhou = false
    private var aviso: View? = null
    private val tirarAvisoDepois = Runnable { tirarAviso() }
    private var lugar = LugarBotao(
        naDireita = preferencias.getBoolean(NA_DIREITA, false),
        altura = preferencias.getFloat(ALTURA, 0.5f),
    )

    /** Altura a partir da qual a faixa de ligação ocupa a tela: o botão fica acima dela. */
    var teto: Int? = null
        set(valor) {
            if (field == valor) return
            field = valor
            reposicionar()
        }

    private val medidas = WindowManager.LayoutParams(
        lado, lado, RegrasCelularLivre.tipoDeJanela(telaVirtual?.displayId),
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
        PixelFormat.TRANSLUCENT,
    ).apply {
        gravity = Gravity.TOP or Gravity.LEFT
        screenOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        // As contas usam a tela inteira; sem isto o Android descontaria barras e recorte da câmera.
        if (Build.VERSION.SDK_INT >= 30) {
            fitInsetsTypes = 0
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        }
    }

    fun mostrar() {
        if (janela != null || falhou) return
        val nova = FrameLayout(contexto)
        // O toque de fora também chega ao app; aqui só serve para tirar a barra da frente.
        nova.setOnTouchListener { _, evento ->
            if (evento.actionMasked == MotionEvent.ACTION_OUTSIDE) recolher()
            false
        }
        nova.addView(criar())
        barra = null
        posicionar()
        try {
            janelas.addView(nova, medidas)
            janela = nova
        } catch (e: RuntimeException) {
            falhou = true
            Registro.anotar("Botão de voltar não apareceu: $e")
        }
    }

    fun esconder() {
        falhou = false
        principal.removeCallbacks(recolherDepois)
        barra = null
        janela?.let { janelas.removeView(it) }
        janela = null
        tirarAviso()
    }

    /** A música mudou: a barra aberta acompanha. */
    fun atualizar() {
        barra?.atualizar()
    }

    /** Peças da barra que mudam enquanto ela está aberta. */
    private inner class Barra(d: Desenho) {
        private val nivel = d.texto(24, 600, alinhar = Gravity.CENTER)
        private val nome = d.texto(22, 600)
        private val alternar = d.botao(R.drawable.tocar, "Tocar ou pausar", 34, ITEM) { comandar(ComandoMusica.ALTERNAR) }
        private val texto = FrameLayout(contexto).apply {
            background = d.toque(Color.TRANSPARENT)
            setPadding(d.px(12), 0, d.px(12), 0)
            contentDescription = "Abrir o player"
            addView(nome, FrameLayout.LayoutParams(-1, -1))
            setOnClickListener { voltar(TelaPainel.PLAYER) }
        }
        private val temNome = Musica.estado(contexto).nome != null
        private val pecas: List<Pair<View, Int>>
        val largura: Int
        val vista: View

        init {
            val casa = d.botao(R.drawable.painel, "Voltar ao painel", 38, ITEM) { voltar() }
            val meio = listOfNotNull(
                // Na tela virtual não há gesto nem botão do Android para voltar dentro do app.
                if (telaVirtual != null) d.botao(R.drawable.voltar, "Voltar no app", 34, ITEM) { voltarNoApp() } to ITEM else null,
                if (RegrasDividida.pode(TelaDividida.app, telaVirtual != null)) {
                    d.botao(R.drawable.dividir, "Dividir", 38, ITEM) { voltar(TelaPainel.DIVIDIR) } to ITEM
                } else {
                    null
                },
                d.botao(R.drawable.menos, "Diminuir volume", 32, ITEM) { mudarVolume(false) } to ITEM,
                nivel to 48,
                d.botao(R.drawable.mais, "Aumentar volume", 32, ITEM) { mudarVolume(true) } to ITEM,
                if (temNome) texto to 180 else null,
                alternar to ITEM,
                d.botao(R.drawable.proxima, "Próxima", 34, ITEM) { comandar(ComandoMusica.PROXIMA) } to ITEM,
            )
            // O painel fica onde estava o botão: dois toques no mesmo lugar voltam.
            pecas = if (lugar.naDireita) meio + (casa to ITEM) else listOf(casa to ITEM) + meio
            largura = pecas.sumOf { d.px(it.second) }
            vista = LinearLayout(contexto).apply {
                gravity = Gravity.CENTER_VERTICAL
                background = GradientDrawable(
                    GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(d.tema.topo, d.tema.base),
                ).apply { cornerRadius = d.px(16).toFloat() }
                for ((peca, tamanho) in pecas) addView(peca, LinearLayout.LayoutParams(d.px(tamanho), -1))
            }
            atualizar()
        }

        fun atualizar() {
            val musica = Musica.estado(contexto)
            nivel.mostrar(Volume.atual(contexto).toString())
            nome.mostrar(musica.nome ?: "Nada tocando")
            alternar.setImageResource(if (musica.tocando) R.drawable.pausar else R.drawable.tocar)
        }

        private fun mudarVolume(aumentar: Boolean) {
            Volume.mudar(contexto, aumentar)
            usada()
        }

        private fun comandar(comando: ComandoMusica) {
            Musica.comandar(contexto, comando)
            principal.postDelayed({ barra?.atualizar() }, 300)
            usada()
        }

        private fun voltarNoApp() {
            Ajudante.voltar()
            usada()
        }

        private fun usada() {
            atualizar()
            esperarParaRecolher()
        }
    }

    private fun abrirBarra() {
        val atual = janela ?: return
        val tela = tela()
        TemaAtual.olharHora(contexto)
        val nova = Barra(Desenho(contexto, TemaAtual.cores, tela.x, tela.y))
        barra = nova
        atual.trocarPor(nova.vista)
        reposicionar()
        esperarParaRecolher()
    }

    private fun recolher() {
        principal.removeCallbacks(recolherDepois)
        val atual = janela ?: return
        if (barra == null) return
        barra = null
        atual.trocarPor(criar())
        reposicionar()
    }

    private fun esperarParaRecolher() {
        principal.removeCallbacks(recolherDepois)
        principal.postDelayed(recolherDepois, RECOLHER_MS)
    }

    /** Um Toast não serve: sem permissão de notificações, o Android o suprime com outro app na frente. */
    private fun avisar(texto: String) {
        tirarAviso()
        val novo = TextView(contexto).apply {
            text = texto
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 20f)
            setPadding(dp(24), dp(16), dp(24), dp(16))
            background = GradientDrawable().apply {
                cornerRadius = dp(16).toFloat()
                setColor(0xFF39424E.toInt())
            }
        }
        val embaixo = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
            RegrasCelularLivre.tipoDeJanela(telaVirtual?.displayId),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = dp(24)
            Central.parte?.let { x = (it - Central.telaReal.maior) / 2 }
        }
        try {
            janelas.addView(novo, embaixo)
            aviso = novo
            principal.postDelayed(tirarAvisoDepois, 6000)
        } catch (e: RuntimeException) {
            Registro.anotar("Aviso não apareceu: $e")
        }
    }

    private fun tirarAviso() {
        principal.removeCallbacks(tirarAvisoDepois)
        aviso?.let { janelas.removeView(it) }
        aviso = null
    }

    /** A tela girou: as medidas mudaram. */
    fun reposicionar() {
        val atual = janela ?: return
        posicionar()
        janelas.updateViewLayout(atual, medidas)
    }

    private fun posicionar() {
        val tela = tela()
        val (x, y) = RegrasPainel.posicao(lugar, lado, margem, tela.x, tela.y, barra?.largura ?: lado)
        medidas.width = barra?.largura ?: lado
        medidas.x = x
        medidas.y = teto?.let { minOf(y, it - lado - margem) } ?: y
    }

    private fun tela() = Point().also {
        @Suppress("DEPRECATION")
        (telaVirtual ?: contexto.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)).getRealSize(it)
        // Na tela cheia a central só mostra a esquerda da tela: botão, barra e avisos ficam nela.
        Central.parte?.let { parte -> if (it.x > parte) it.x = parte }
    }

    private fun criar() = ImageView(contexto).apply {
        setImageResource(R.drawable.painel)
        contentDescription = "Abrir a barra do painel"
        val borda = dp(16)
        setPadding(borda, borda, borda, borda)
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(0xE6101418.toInt())
            setStroke(dp(2), Color.WHITE)
        }
        setOnClickListener { abrirBarra() }
        setOnTouchListener(Arraste())
    }

    private inner class Arraste : View.OnTouchListener {
        private val minimo = ViewConfiguration.get(contexto).scaledTouchSlop
        private var dedoX = 0f
        private var dedoY = 0f
        private var inicioX = 0
        private var inicioY = 0
        private var arrastando = false

        override fun onTouch(v: View, evento: MotionEvent): Boolean {
            val dx = evento.rawX - dedoX
            val dy = evento.rawY - dedoY
            when (evento.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    dedoX = evento.rawX
                    dedoY = evento.rawY
                    inicioX = medidas.x
                    inicioY = medidas.y
                    arrastando = false
                }

                MotionEvent.ACTION_MOVE -> {
                    if (RegrasPainel.ehArraste(dx, dy, minimo)) arrastando = true
                    if (arrastando) {
                        medidas.x = inicioX + dx.toInt()
                        medidas.y = inicioY + dy.toInt()
                        janela?.let { janelas.updateViewLayout(it, medidas) }
                    }
                }

                MotionEvent.ACTION_UP -> if (arrastando) soltar() else v.performClick()

                MotionEvent.ACTION_CANCEL -> if (arrastando) soltar()
            }
            return true
        }
    }

    private fun soltar() {
        val tela = tela()
        lugar = RegrasPainel.encostar(medidas.x, medidas.y, lado, margem, tela.x, tela.y)
        preferencias.edit().putBoolean(NA_DIREITA, lugar.naDireita).putFloat(ALTURA, lugar.altura).apply()
        reposicionar()
    }

    private fun voltar(acao: String? = null) {
        val aberturas = TelaPainel.aberturas
        try {
            if (telaVirtual != null) {
                TelaCentral.abrir(contexto, telaVirtual.displayId, acao)
            } else {
                contexto.startActivity(
                    Intent(contexto, TelaPainel::class.java).setAction(acao)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION),
                )
            }
        } catch (e: RuntimeException) {
            Registro.anotar("Erro ao voltar ao painel: $e")
        }
        // O Xiaomi pode negar a abertura sem avisar o app: só dá para saber contando se o painel apareceu.
        principal.postDelayed({
            if (janela != null && RegrasPainel.voltaFalhou(aberturas, TelaPainel.aberturas)) {
                Registro.anotar("O celular não deixou o botão abrir o painel")
                avisar(AVISO_BLOQUEIO)
            }
        }, 2000)
    }

    private fun dp(valor: Int) = (valor * contexto.resources.displayMetrics.density).toInt()

    private companion object {
        const val NA_DIREITA = "botaoNaDireita"
        const val ALTURA = "botaoAltura"
        const val RECOLHER_MS = 8000L

        /** Lado de cada botão da barra, na medida do desenho. */
        const val ITEM = 84
        const val AVISO_BLOQUEIO = "Libere 'abrir janelas em segundo plano' nos ajustes do painel"
    }
}
