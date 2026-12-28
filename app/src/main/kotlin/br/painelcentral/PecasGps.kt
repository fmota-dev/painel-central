package br.painelcentral

import android.graphics.drawable.GradientDrawable
import android.os.SystemClock
import android.view.animation.OvershootInterpolator
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/** Cores do GPS que o tema não tem: sobre o mapa, as placas precisam ser opacas. */
class CoresGps(val tema: Tema) {
    val claro = RegrasTema.contraste(tema.topo, 0xFF000000.toInt()) > RegrasTema.contraste(tema.topo, 0xFFFFFFFF.toInt())
    val placa = if (claro) mistura(tema.topo, 0xFFFFFFFF.toInt(), 0.35f) else mistura(tema.topo, tema.base, 0.33f)
    val area = if (claro) mistura(tema.base, tema.texto, 0.05f) else mistura(tema.topo, tema.texto, 0.1f)

    /** O texto menor das caixas: no escuro, o do tema ficaria fraco sobre elas. */
    val apoio = if (claro) tema.apoio else mistura(tema.apoio, tema.texto, 0.5f)

    /** Em volta do que fica sobre o mapa: nos dois tons, a placa é quase da cor dele. */
    val contorno = if (claro) 0xFF8F959E.toInt() else mistura(tema.topo, tema.texto, 0.35f)
    val lento = if (claro) 0xFF7F4000.toInt() else 0xFFFFB84D.toInt()

    companion object {
        fun mistura(a: Int, b: Int, quanto: Float): Int {
            fun canal(casa: Int) = ((a shr casa and 0xFF) + ((b shr casa and 0xFF) - (a shr casa and 0xFF)) * quanto + 0.5f).toInt() shl casa
            return (0xFF shl 24) or canal(16) or canal(8) or canal(0)
        }
    }
}

/** O fundo de uma placa sobre o mapa, com o contorno que a separa dele. */
fun Desenho.placa(cores: CoresGps, raio: Int) = forma(cores.placa, raio).also { it.contorno(this, cores) }

/** Como [placa], para o que se toca. */
fun Desenho.placaToque(cores: CoresGps, raio: Int) = toque(cores.placa, raio).also { (it.getDrawable(0) as GradientDrawable).contorno(this, cores) }

private fun GradientDrawable.contorno(d: Desenho, cores: CoresGps) {
    setStroke(d.px(2), cores.contorno)
}

/** Texto com as linhas mais juntas que o normal da letra, que é alta: [linha] é a distância entre elas no desenho. */
fun Desenho.linhasJuntas(peca: TextView, tamanho: Int, linha: Int, linhas: Int) = peca.apply {
    maxLines = linhas
    setLineSpacing(0f, linha / (tamanho * LETRA))
}

/** Quanto a letra ocupa de alto além do que o desenho dá a cada linha. */
fun Desenho.sobraDaLetra(tamanho: Int, linha: Int) = px(tamanho * LETRA - linha)

private const val LETRA = 1.574f

/** Botão grande do GPS: ícone e textos ao lado, ou embaixo quando [centro]. Com a [largura], a letra encolhe para a maior palavra não se quebrar. */
class CaixaGps(
    private val d: Desenho, cores: CoresGps, icone: Int?, titulo: String, detalhe: String?, principal: Boolean = false,
    centro: Boolean = false, grande: Boolean = false, tamanhoIcone: Int = 48, direita: String? = null, estreita: Boolean = false, largura: Int? = null, aoTocar: () -> Unit,
) : LinearLayout(d.contexto) {
    private val corTexto = if (principal) d.tema.sobreDestaque else d.tema.texto
    private val corApoio = if (principal) d.tema.sobreDestaque else cores.apoio
    private val detalhe = d.texto(if (grande) 28 else 25, 500, corApoio, if (centro) Gravity.CENTER else Gravity.START)
    private val direita = d.texto(38, 700, corTexto)
    private val abaixo = d.texto(25, 600, corApoio)

    init {
        orientation = if (centro) VERTICAL else HORIZONTAL
        gravity = if (centro) Gravity.CENTER else Gravity.CENTER_VERTICAL
        background = d.toque(if (principal) d.tema.destaque else cores.area, 14)
        contentDescription = titulo
        if (!centro) setPadding(d.px(22), 0, d.px(if (direita != null) 22 else 16), 0)
        if (icone != null) addView(d.icone(icone, null, tamanhoIcone, tamanhoIcone, corTexto), LayoutParams(d.px(tamanhoIcone), d.px(tamanhoIcone)))
        val tamanho = if (grande) 42 else if (estreita) 27 else 32
        val textos = LinearLayout(context).apply {
            orientation = VERTICAL
            if (titulo.isNotEmpty()) addView(d.texto(tamanho, 600, corTexto, if (centro) Gravity.CENTER else Gravity.START).apply { text = titulo }.also {
                if (estreita) d.linhasJuntas(it, tamanho, 30, 2)
                val livre = if (largura == null) null else d.px(largura - 38 - if (icone != null) tamanhoIcone + 18 else 0)
                val palavra = titulo.split(' ').maxOf(it.paint::measureText)
                if (livre != null && palavra > livre) d.letra(it, tamanho * livre / palavra * 0.98f)
            })
            addView(this@CaixaGps.detalhe, LayoutParams(-1, -2).apply { topMargin = -(d.sobraDaLetra(tamanho, tamanho + 4) + d.sobraDaLetra(26, 31)) / 2 })
        }
        if (titulo.isNotEmpty()) addView(textos, LayoutParams(if (centro) -2 else 0, -2, if (centro) 0f else 1f).apply { if (icone != null && !centro) marginStart = d.px(18) })
        if (direita != null) addView(
            LinearLayout(context).apply {
                orientation = VERTICAL
                gravity = Gravity.END
                minimumWidth = d.px(130)
                addView(this@CaixaGps.direita.apply { text = direita }, LayoutParams(-2, -2))
                addView(abaixo, LayoutParams(-2, -2).apply { topMargin = -(d.sobraDaLetra(38, 40) + d.sobraDaLetra(25, 30)) / 2 })
            },
            LayoutParams(-2, -2).apply { marginStart = d.px(16) },
        )
        mudarDetalhe(detalhe)
        setOnClickListener { aoTocar() }
    }

    fun mudarDireita(novo: String, embaixo: String) {
        direita.mostrar(novo)
        abaixo.mostrar(embaixo)
    }

    /** "Toque para definir" não cabe na letra dos minutos. */
    fun apertarDetalhe() = d.letra(detalhe, 23f)

    fun mudarDetalhe(novo: String?, cor: Int? = null) {
        detalhe.visivel(novo != null)
        if (novo == null) return
        detalhe.mostrar(novo)
        detalhe.setTextColor(cor ?: corApoio)
    }
}

/** Botão quadrado sobre o mapa, com o nome embaixo do ícone. */
class BotaoGps(d: Desenho, cores: CoresGps, icone: Int, nome: String, aoTocar: () -> Unit) : LinearLayout(d.contexto) {
    private val figura = d.icone(icone, null, 52, 52)
    private val texto = d.texto(24, 600, alinhar = Gravity.CENTER).apply { text = nome }

    init {
        orientation = VERTICAL
        gravity = Gravity.CENTER
        setPadding(0, d.px(6), 0, 0)
        background = d.placaToque(cores, 16)
        contentDescription = nome
        addView(figura, LayoutParams(d.px(52), d.px(52)))
        addView(texto, LayoutParams(-1, -2).apply { topMargin = -d.px(2) })
        setOnClickListener { aoTocar() }
    }

    fun mudar(icone: Int, nome: String) {
        if (texto.text.toString() == nome) return
        texto.text = nome
        contentDescription = nome
        figura.setImageResource(icone)
    }
}

/** A próxima curva: seta, distância, rua, e a curva seguinte embaixo. */
class CartaoCurva(private val d: Desenho, private val cores: CoresGps) : FrameLayout(d.contexto) {
    private val seta = figura(96)
    private val distancia = d.texto(84, 700, d.tema.sobreDestaque)
    private val unidade = d.texto(42, 600, d.tema.sobreDestaque)
    private val aviso = d.linhasJuntas(d.texto(46, 700, d.tema.sobreDestaque), 46, 52, 1)
    private val satelite = Satelite(d, d.tema.sobreDestaque)
    private val semSinal = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_VERTICAL
        addView(d.linhasJuntas(d.texto(36, 700, d.tema.sobreDestaque), 36, 40, 2).apply { text = "Sem sinal de GPS" })
        addView(d.linhasJuntas(d.texto(26, 500, d.tema.sobreDestaque), 26, 30, 1).apply { text = "Esta é a última posição" })
        visivel(false)
    }
    private var curvaMostrada: Curva? = null
    private val rua = d.linhasJuntas(d.texto(34, 600, d.tema.sobreDestaque), 34, 40, 2)
    private val depois = LinearLayout(context)
    private val setaDepois = figura(38, d.tema.texto)
    private val textoDepois = d.texto(27, 600)
    private val numeros = LinearLayout(context)
    private var mostrado: List<Any?>? = null

    init {
        background = d.forma(d.tema.destaque, 14)
        clipToOutline = true
        // Só a faixa "Depois" se confundiria com o mapa, mas o contorno abraça o cartão todo.
        foreground = d.forma(0, 14).apply { setStroke(d.px(2), cores.contorno) }
        por(seta, 16, 12, 96, 96)
        numeros.apply {
            // Só com o alinhamento pelo alto a unidade apoia na linha do número.
            gravity = Gravity.TOP
            addView(distancia)
            addView(unidade, LinearLayout.LayoutParams(-2, -2).apply { marginStart = d.px(8) })
        }
        por(FrameLayout(context).apply { addView(numeros, LayoutParams(-1, -2, Gravity.CENTER_VERTICAL)) }, 130, 60 - 66, 300, 132)
        por(aviso, 28, 60 - 40, 400, 80)
        por(satelite, 18, 27, 96, 96)
        por(semSinal, 130, 0, 296, ALTURA_SEM_SINAL)
        rua.gravity = Gravity.TOP
        depois.apply {
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(cores.placa)
            setPadding(d.px(18), 0, d.px(18), 0)
            addView(d.texto(27, 600).apply { text = "Depois" })
            addView(setaDepois, LinearLayout.LayoutParams(d.px(38), d.px(38)).apply { marginStart = d.px(12); marginEnd = d.px(12) })
            addView(textoDepois)
        }
        addView(rua)
        addView(depois)
    }

    private fun figura(tamanho: Int, cor: Int = d.tema.sobreDestaque) = d.icone(R.drawable.giro_reta, null, tamanho, tamanho, cor)

    private fun por(peca: View, x: Int, y: Int, w: Int, h: Int) =
        addView(peca, LayoutParams(d.px(w), d.px(h)).apply { leftMargin = d.px(x); topMargin = d.px(y) })

    /** No lugar da curva, [recado]: sem saber onde o carro está, curva nenhuma é de confiar. */
    fun avisar(recado: String, explica: String?) = montar(listOf(recado, explica)) {
        curvaMostrada = null
        satelite.visivel(false)
        semSinal.visivel(false)
        aviso.mostrar(recado)
        seta.visivel(false)
        numeros.visivel(false)
        aviso.visivel(true)
        depois.visivel(false)
        explica.orEmpty()
    }

    /** Sem posição, com o satélite no lugar da seta; a curva some, porque pode já ter passado. */
    fun semSinal(anima: Boolean) {
        montar(listOf(SEM_SINAL), ALTURA_SEM_SINAL) {
            curvaMostrada = null
            for (peca in listOf(seta, numeros, aviso, depois)) peca.visivel(false)
            for (peca in listOf(satelite, semSinal)) peca.visivel(true)
            ""
        }
        satelite.pulsar(anima)
    }

    fun mostrar(curva: Curva, metros: Double, seguinte: Curva?, destino: String, anima: Boolean) {
        val outra = curvaMostrada != null && curvaMostrada != curva
        satelite.visivel(false)
        semSinal.visivel(false)
        val (numero, unid) = TextosGps.distancia(metros)
        montar(listOf(numero, unid, curva, seguinte)) {
            seta.virar(curva.giro)
            distancia.mostrar(numero)
            unidade.mostrar(unid)
            seta.visivel(true)
            numeros.visivel(true)
            aviso.visivel(false)
            depois.visivel(seguinte != null)
            if (seguinte != null) {
                setaDepois.virar(seguinte.giro)
                textoDepois.mostrar(TextosGps.distancia(seguinte.em - curva.em).let { "${it.first} ${it.second}" })
            }
            curva.texto(destino)
        }
        curvaMostrada = curva
        if (outra && anima) for (peca in (0 until childCount).map(::getChildAt)) {
            peca.translationX = d.px(70).toFloat()
            peca.alpha = 0f
            peca.animate().translationX(0f).alpha(1f).setDuration(ENTRADA_MS)
        }
    }

    private fun montar(novo: List<Any?>, fixa: Int? = null, preencher: () -> String) {
        if (novo == mostrado) return
        mostrado = novo
        val texto = preencher()
        rua.mostrar(texto)
        val linhas = when {
            texto.isEmpty() -> 0
            rua.paint.measureText(texto) > d.px(396) -> 2
            else -> 1
        }
        val fimDaRua = 118 + 40 * linhas + 14
        rua.layoutParams = LayoutParams(d.px(400), -2).apply { leftMargin = d.px(20); topMargin = d.px(118) - d.sobraDaLetra(34, 40) / 2 }
        depois.layoutParams = LayoutParams(-1, d.px(52)).apply { topMargin = d.px(fimDaRua) }
        val altura = d.px(fixa ?: (fimDaRua + if (depois.visibility == View.VISIBLE) 52 else 0))
        if (layoutParams != null && layoutParams.height != altura) layoutParams = layoutParams.apply { height = altura }
        for (peca in listOf(seta, numeros, aviso)) peca.requestLayout()
    }

    private companion object {
        const val SEM_SINAL = "sem sinal"
        const val ALTURA_SEM_SINAL = 150
    }
}

/** A mesma figura serve aos dois lados, virada. */
fun ImageView.virar(giro: Giro) {
    setImageResource(
        when (giro) {
            Giro.RETO -> R.drawable.giro_reta
            Giro.DIREITA, Giro.ESQUERDA -> R.drawable.giro_direita
            Giro.LEVE_DIREITA, Giro.LEVE_ESQUERDA -> R.drawable.giro_leve
            Giro.RETORNO -> R.drawable.giro_retorno
            Giro.ROTATORIA -> R.drawable.giro_rotatoria
            Giro.CHEGADA, Giro.PARADA -> R.drawable.giro_chegada
        },
    )
    scaleX = if (giro.paraEsquerda) -1f else 1f
}

/** A placa de velocidade máxima, como a da rua: preto no branco com aro vermelho, em qualquer tema. */
class PlacaLimite(private val d: Desenho, private val lado: Int) : TextView(d.contexto) {
    init {
        typeface = resources.getFont(R.font.saira)
        fontVariationSettings = "'wght' 700"
        includeFontPadding = false
        gravity = Gravity.CENTER
        setTextColor(0xFF000000.toInt())
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(0xFFFFFFFF.toInt())
            setStroke(d.px(lado / 9), 0xFFD32F2F.toInt())
        }
    }

    fun mostrar(limite: Int?) {
        visivel(limite != null)
        if (limite == null || text.toString() == limite.toString()) return
        text = limite.toString()
        contentDescription = "Limite $limite"
        d.letra(this, lado * if (limite >= 100) 0.38f else 0.48f)
    }
}

/** Radar ou lombada à frente, sobre o mapa. */
class CartaoDeAviso(private val d: Desenho, cores: CoresGps) : LinearLayout(d.contexto) {
    private val figura = ImageView(context)
    private val nome = d.texto(34, 700)
    private val placa = PlacaLimite(d, 60)
    private val distancia = d.texto(34, 700, alinhar = Gravity.END)

    init {
        gravity = Gravity.CENTER_VERTICAL
        background = d.placa(cores, 14)
        setPadding(d.px(12), 0, d.px(18), 0)
        addView(figura, LayoutParams(d.px(56), d.px(56)))
        addView(nome, LayoutParams(-2, -2).apply { marginStart = d.px(12) })
        addView(placa, LayoutParams(d.px(60), d.px(60)).apply { marginStart = d.px(12) })
        addView(distancia, LayoutParams(0, -2, 1f))
    }

    fun mostrar(frente: AvisoAFrente?) {
        visivel(frente != null)
        val (aviso, falta) = frente ?: return
        figura.setImageResource(if (aviso.tipo == TipoDeAviso.RADAR) R.drawable.gps_radar else R.drawable.gps_lombada)
        nome.mostrar(aviso.tipo.nome)
        placa.mostrar(aviso.limite)
        distancia.mostrar(TextosGps.distancia(falta).let { (n, u) -> "$n $u" })
    }
}

/** Velocidade e, em rota, o que falta e a hora da chegada. */
class BaseGps(private val d: Desenho, cores: CoresGps, private val aoEncerrar: () -> Unit) : FrameLayout(d.contexto) {
    private val kmh = numero()
    private val minutos = numero()
    private val km = numero()
    private val hora = numero(d.tema.destaque)
    private val bandeira = d.icone(R.drawable.giro_chegada, "Chegada", 36, 36, d.tema.apoio)
    private var mostrado: Any? = null
    private val soEmRota: List<View>
    private val unidadeKm = unidade("km")
    private val unidadeKmh = unidade("km/h")
    private val placaLimite = PlacaLimite(d, 72)
    private val corDoKmh = d.tema.texto
    private val corAcima = if (cores.claro) VERMELHO else 0xFFFF8A80.toInt()
    private val linha = LinearLayout(context).apply { gravity = Gravity.TOP }
    private var letra = 56

    /** O X pergunta antes: um esbarrão não pode acabar com a rota. */
    private val encerrar = FrameLayout(d.contexto)
    private val x = d.icone(R.drawable.gps_fechar, null, 50, 50)
    private val pergunta = d.texto(32, 700, 0xFFFFFFFF.toInt(), Gravity.CENTER).apply { text = "Encerrar?" }
    private val risco = View(context).apply { setBackgroundColor(cores.area) }
    private val desistir = Runnable { perguntar(false) }
    private var perguntando = false

    init {
        background = d.placa(cores, 14)
        clipToOutline = true
        addView(linha, LayoutParams(-1, -2, Gravity.CENTER_VERTICAL).apply { marginStart = d.px(24); marginEnd = d.px(24) })
        encerrar.apply {
            addView(risco, LayoutParams(d.px(3), -1))
            addView(this@BaseGps.x, LayoutParams(d.px(50), d.px(50), Gravity.CENTER))
            addView(pergunta, LayoutParams(-1, -2, Gravity.CENTER))
            setOnClickListener {
                if (!perguntando) return@setOnClickListener perguntar(true)
                perguntar(false)
                aoEncerrar()
            }
        }
        addView(encerrar, LayoutParams(d.px(X_LARGO), -1, Gravity.END))
        linha.addView(kmh)
        linha.addView(unidadeKmh, afastado(8))
        linha.addView(placaLimite, LinearLayout.LayoutParams(d.px(72), d.px(72)).apply { marginStart = d.px(12); gravity = Gravity.CENTER_VERTICAL })
        placaLimite.visivel(false)
        val folga = View(context)
        soEmRota = listOf(minutos, unidade("min"), km, unidadeKm, folga, bandeira, hora)
        for ((peca, vao) in soEmRota.zip(listOf(30, 8, 30, 8, 0, 12, 8))) {
            linha.addView(peca, if (peca === folga) LinearLayout.LayoutParams(0, 1, 1f) else afastado(vao))
        }
        bandeira.layoutParams = LinearLayout.LayoutParams(d.px(36), d.px(36)).apply { marginStart = d.px(12); gravity = Gravity.CENTER_VERTICAL }
        perguntar(false)
    }

    private fun perguntar(sim: Boolean) {
        perguntando = sim
        removeCallbacks(desistir)
        if (sim) postDelayed(desistir, PERGUNTA_MS)
        encerrar.contentDescription = if (sim) "Encerrar? Toque de novo" else "Encerrar a rota"
        encerrar.background = d.toque(if (sim) VERMELHO else 0)
        x.visivel(!sim)
        risco.visivel(!sim)
        pergunta.visivel(sim)
        encerrar.layoutParams = encerrar.layoutParams.apply { width = d.px(if (sim) X_PERGUNTA else X_LARGO) }
        val emRota = encerrar.visibility == View.VISIBLE
        km.visivel(emRota && !sim)
        unidadeKm.visivel(emRota && !sim)
        acertar()
    }

    /** "110 km/h, 125 min, 102,5 km" não cabe na letra do desenho: ela diminui até caber. */
    private fun acertar() {
        val emRota = encerrar.visibility == View.VISIBLE
        val direita = if (!emRota) 24 else (if (perguntando) X_PERGUNTA else X_LARGO) + 14
        // Atribuída de novo: só assim o Android refaz a conta da margem.
        linha.layoutParams = (linha.layoutParams as LayoutParams).apply { marginEnd = d.px(direita) }
        for (tamanho in listOf(56, 50, 44, 38)) {
            if (tamanho != letra) {
                letra = tamanho
                for (n in listOf(kmh, minutos, km, hora)) d.letra(n, tamanho.toFloat())
            }
            if (!emRota) break
            linha.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
            if (linha.measuredWidth <= d.px(LARGURA - 24 - direita)) break
        }
    }

    private fun numero(cor: Int = d.tema.texto) = d.texto(56, 700, cor)
    private fun unidade(nome: String) = d.texto(27, 600, d.tema.apoio).apply { text = nome }
    private fun afastado(vao: Int) = LinearLayout.LayoutParams(-2, -2).apply { marginStart = d.px(vao) }

    /** Com a placa à vista, o "km/h" sai: ela já diz do que se trata, e o espaço é dela. */
    fun atualizar(velocidade: String, falta: Triple<String, String, String>?, limite: Int?, acima: Boolean) {
        val novo = listOf(velocidade, falta, limite, acima)
        if (novo == mostrado) return
        mostrado = novo
        kmh.mostrar(velocidade)
        kmh.setTextColor(if (acima) corAcima else corDoKmh)
        placaLimite.mostrar(limite)
        unidadeKmh.visivel(limite == null)
        for (peca in soEmRota) peca.visivel(falta != null)
        encerrar.visivel(falta != null)
        if (falta == null) return perguntar(false)
        if (perguntando) for (peca in listOf(km, unidadeKm)) peca.visivel(false)
        minutos.mostrar(falta.first)
        km.mostrar(falta.second)
        hora.mostrar(falta.third)
        acertar()
    }

    companion object {
        /** A barra inteira, em rota. */
        const val LARGURA = 842
        private const val X_LARGO = 92
        private const val X_PERGUNTA = 236
        private const val PERGUNTA_MS = 5_000L
        private val VERMELHO = 0xFFC62828.toInt()
    }
}

/** Um satélite com três ondas que acendem uma depois da outra, em degraus: cada mudança é uma imagem a mais para a central. */
class Satelite(d: Desenho, cor: Int) : FrameLayout(d.contexto) {
    private val ondas = listOf(R.drawable.gps_onda_1, R.drawable.gps_onda_2, R.drawable.gps_onda_3).map { d.icone(it, null, 96, 96, cor) }

    init {
        for (figura in listOf(d.icone(R.drawable.gps_satelite, null, 96, 96, cor)) + ondas) addView(figura, LayoutParams(-1, -1))
    }

    /** Chamar a cada quarto de segundo. */
    fun pulsar(anima: Boolean) {
        val passo = (SystemClock.elapsedRealtime() / 250 % 6).toInt()
        for ((i, onda) in ondas.withIndex()) onda.alpha = if (!anima) 0.9f else if (passo in i + 1..i + 2) 1f else 0.25f
    }
}

/** Recado sobre o mapa, com um botão ao lado quando há o que fazer. */
class AvisoGps(private val d: Desenho, cores: CoresGps) : LinearLayout(d.contexto) {
    private val titulo = d.linhasJuntas(d.texto(26, 600), 26, 30, 2)
    private val detalhe = d.linhasJuntas(d.texto(26, 600, d.tema.apoio), 26, 30, 3)
    private val botao = d.texto(32, 700, d.tema.sobreDestaque, Gravity.CENTER)
    private var mostrado: List<Any?>? = null
    private val satelite = Satelite(d, d.tema.texto)
    private val bandeira = d.icone(R.drawable.gps_bandeirada, null, 64, 64, d.tema.destaque)
    private var saindo = false
    private val textos = LinearLayout(context)

    /** O que vai à esquerda do texto. */
    enum class Figura { NENHUMA, SATELITE, BANDEIRA }

    init {
        gravity = Gravity.CENTER_VERTICAL
        background = d.placa(cores, 14)
        clipToOutline = true
        textos.apply {
            orientation = VERTICAL
            addView(titulo)
            addView(detalhe, LayoutParams(-1, -2).apply { topMargin = -d.sobraDaLetra(26, 30) })
        }
        for (figura in listOf(satelite, bandeira)) addView(figura, LayoutParams(d.px(64), d.px(64)).apply { marginStart = d.px(16) })
        addView(textos, LayoutParams(0, -2, 1f))
        addView(botao, LayoutParams(d.px(128), -1))
    }

    /** Sai pela esquerda, por onde entrou; sem [anima], some. */
    fun sair(anima: Boolean) {
        if (visibility != View.VISIBLE || saindo && anima) return
        mostrado = null
        animate().cancel()
        saindo = anima
        if (!anima) return sumir()
        animate().translationX(-fora()).setDuration(ENTRADA_MS).withEndAction(::sumir)
    }

    private fun sumir() {
        saindo = false
        translationX = 0f
        visivel(false)
        // Para pousar de novo na próxima chegada.
        bandeira.visivel(false)
    }

    private fun fora() = (left + width).coerceAtLeast(d.px(428)).toFloat()

    fun mostrar(novoTitulo: String, novoDetalhe: String, nomeBotao: String?, anima: Boolean, figura: Figura = Figura.NENHUMA, aoTocar: () -> Unit = {}) {
        val entra = visibility != View.VISIBLE || saindo
        if (entra) {
            animate().cancel()
            saindo = false
            visivel(true)
            translationX = if (anima) -fora() else 0f
            if (anima) animate().translationX(0f).setDuration(ENTRADA_MS).withEndAction(null)
        }
        satelite.visivel(figura == Figura.SATELITE)
        if (figura == Figura.SATELITE) satelite.pulsar(anima)
        if (figura == Figura.BANDEIRA && bandeira.visibility != View.VISIBLE && anima) {
            bandeira.translationY = -d.px(70).toFloat()
            bandeira.animate().translationY(0f).setStartDelay(ENTRADA_MS).setDuration(500).setInterpolator(OvershootInterpolator(2f))
        }
        bandeira.visivel(figura == Figura.BANDEIRA)
        textos.setPadding(d.px(if (figura == Figura.NENHUMA) 34 else 18), 0, d.px(8), 0)
        val novo = listOf(novoTitulo, novoDetalhe, nomeBotao)
        if (novo == mostrado) return
        mostrado = novo
        titulo.mostrar(novoTitulo)
        detalhe.mostrar(novoDetalhe)
        botao.visivel(nomeBotao != null)
        layoutParams = layoutParams.apply { height = d.px(if (nomeBotao != null) 124 else 113) }
        botao.mostrar(nomeBotao.orEmpty())
        botao.background = d.toque(d.tema.destaque)
        botao.setOnClickListener { aoTocar() }
    }
}

/** Quanto dura cada entrada: curta, porque cada quadro dela vai à central. */
private const val ENTRADA_MS = 280L

/** Fundo inteiro de uma tela do GPS sem mapa. */
fun Tema.folha() = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(topo, base))

/** Pergunta com dois botões grandes, por cima de tudo; o toque fora não faz nada. */
fun Desenho.pergunta(cores: CoresGps, texto: String, sim: String, aoResponder: (Boolean) -> Unit) = FrameLayout(contexto).apply {
    setBackgroundColor(0xB0000000.toInt())
    isClickable = true
    val caixa = FrameLayout(context).apply { background = forma(cores.placa, 16) }
    por(this, caixa, 200, 110, 600, 230)
    por(this, texto(32, 600, alinhar = Gravity.CENTER).apply { this.text = texto }, 220, 140, 560, 50)
    por(this, CaixaGps(this@pergunta, cores, null, "Cancelar", null, centro = true) { aoResponder(false) }, 224, 220, 268, 96)
    por(this, CaixaGps(this@pergunta, cores, null, sim, null, principal = true, centro = true) { aoResponder(true) }, 508, 220, 268, 96)
}
