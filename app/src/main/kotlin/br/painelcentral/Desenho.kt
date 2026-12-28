package br.painelcentral

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView

/**
 * Peças visuais do painel. As medidas são as do desenho, de 1000 por [base], a área que aparece na central;
 * [u] converte para pixels do celular, e a sobra da tela afasta os lados.
 */
class Desenho(
    val contexto: Context, val tema: Tema, private val largura: Int, private val altura: Int, private val base: Int = 450,
) {
    private val u = minOf(largura / 1000f, altura / base.toFloat())
    private val folgaX = largura - 1000 * u
    private val folgaY = altura - base * u

    /** As mesmas medidas, com outras cores. */
    fun com(outro: Tema) = Desenho(contexto, outro, largura, altura, base)

    /** O que sobra de cada lado da largura do desenho. */
    val lado get() = (folgaX / 2).toInt()

    fun px(valor: Number) = (valor.toFloat() * u + 0.5f).toInt()

    /** [ancoraX] e [ancoraY] dizem que parte da sobra fica antes da peça: 0 esquerda ou topo, 1 direita ou base. */
    fun por(pai: FrameLayout, peca: View, x: Int, y: Int, w: Int, h: Int, ancoraX: Float = 0.5f, ancoraY: Float = 0.5f) {
        // A linha da fonte é mais alta que o desenho das letras: sem crescer a caixa, a base sairia cortada.
        val altura = if (peca is TextView) maxOf(px(h), (peca.textSize * ALTURA_LINHA).toInt()) else px(h)
        pai.addView(peca, FrameLayout.LayoutParams(px(w), altura).apply {
            leftMargin = px(x) + (folgaX * ancoraX).toInt()
            topMargin = px(y) + (folgaY * ancoraY).toInt() - (altura - px(h)) / 2
        })
    }

    fun por(pai: FrameLayout, peca: View, onde: Caixa, ancoraX: Float = 0.5f, ancoraY: Float = 0.5f) =
        por(pai, peca, onde.x, onde.y, onde.w, onde.h, ancoraX, ancoraY)

    /** Barra de fora a fora na base. */
    fun porNaBase(pai: FrameLayout, peca: View, h: Int) =
        pai.addView(peca, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, px(h), Gravity.BOTTOM))

    fun letra(texto: TextView, tamanho: Float) = texto.setTextSize(TypedValue.COMPLEX_UNIT_PX, tamanho * u)

    fun texto(tamanho: Int, peso: Int = 500, cor: Int = tema.texto, alinhar: Int = Gravity.START) = TextView(contexto).apply {
        letra(this, tamanho.toFloat())
        setTextColor(cor)
        typeface = resources.getFont(R.font.saira)
        fontVariationSettings = "'wght' $peso"
        fontFeatureSettings = "tnum"
        includeFontPadding = false
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
        gravity = alinhar or Gravity.CENTER_VERTICAL
    }

    fun icone(qual: Int, descricao: String?, tamanho: Int, caixa: Int, cor: Int = tema.texto) = ImageView(contexto).apply {
        setImageResource(qual)
        imageTintList = ColorStateList.valueOf(cor)
        contentDescription = descricao
        scaleType = ImageView.ScaleType.FIT_CENTER
        val sobra = px((caixa - tamanho) / 2f)
        setPadding(0, sobra, 0, sobra)
    }

    fun botao(qual: Int, descricao: String, tamanho: Int, caixa: Int, principal: Boolean = false, aoTocar: () -> Unit) =
        icone(qual, descricao, tamanho, caixa, if (principal) tema.sobreDestaque else tema.texto).apply {
            background = toque(if (principal) tema.destaque else Color.TRANSPARENT, 12)
            setOnClickListener { aoTocar() }
        }

    fun botaoTexto(nome: String, principal: Boolean = false, aoTocar: () -> Unit) =
        texto(24, 600, if (principal) tema.sobreDestaque else tema.texto, Gravity.CENTER).apply {
            text = nome
            background = toque(if (principal) tema.destaque else tema.area, 12)
            setOnClickListener { aoTocar() }
        }

    /** Barra de arrastar que escolhe um matiz, de 0 a 360. */
    fun matiz(inicial: Int, nome: String, aoArrastar: (Int) -> Unit, aoSoltar: (Int) -> Unit) = arrastar(
        360, inicial, nome,
        // As cores do arco-íris no trilho mostram o que cada posição dá.
        trilho = GradientDrawable(
            GradientDrawable.Orientation.LEFT_RIGHT, IntArray(13) { RegrasTema.hsl(it * 30, 0.7f, 0.5f) },
        ).apply { cornerRadius = px(6).toFloat() },
        aoArrastar, aoSoltar,
    )

    /** Barra de arrastar com bola grande, para o dedo na central. */
    fun arrastar(
        maximo: Int, inicial: Int, nome: String, trilho: GradientDrawable, aoArrastar: (Int) -> Unit, aoSoltar: (Int) -> Unit,
    ) = SeekBar(contexto).apply {
        max = maximo
        progress = inicial
        contentDescription = nome
        progressDrawable = trilho.apply { setSize(-1, px(12)) }
        thumb = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setSize(px(40), px(40))
            setColor(0xFFFFFFFF.toInt())
            setStroke(px(4), 0xFF20262B.toInt())
        }
        if (Build.VERSION.SDK_INT >= 29) maxHeight = px(12)
        splitTrack = false
        backgroundTintList = ColorStateList.valueOf(0)
        setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(barra: SeekBar, valor: Int, peloUsuario: Boolean) {
                if (peloUsuario) aoArrastar(valor)
            }

            override fun onStartTrackingTouch(barra: SeekBar) = Unit
            override fun onStopTrackingTouch(barra: SeekBar) = aoSoltar(barra.progress)
        })
    }

    /** Fundo de [cor] que clareia ao toque. */
    fun toque(cor: Int, raio: Int = 0) = RippleDrawable(
        ColorStateList.valueOf((tema.texto and 0xFFFFFF) or 0x40000000), forma(cor, raio), forma(Color.WHITE, raio),
    )

    fun forma(cor: Int, raio: Int = 0) = GradientDrawable().apply {
        setColor(cor)
        cornerRadius = raio * u
    }

    /** Menos, nível e mais. Devolve o texto do nível para quem atualiza a tela. */
    fun volume(emPe: Boolean, lado: Int, doNivel: Int, aoMudar: (Boolean) -> Unit): Pair<View, TextView> {
        val nivel = texto(lado / 3, 600, alinhar = Gravity.CENTER)
        val icone = lado * 5 / 12
        val menos = botao(R.drawable.menos, "Diminuir volume", icone, lado) { aoMudar(false) }
        val mais = botao(R.drawable.mais, "Aumentar volume", icone, lado) { aoMudar(true) }
        val caixa = LinearLayout(contexto).apply {
            orientation = if (emPe) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
            background = forma(tema.area, 12)
            for (peca in if (emPe) listOf(mais, nivel, menos) else listOf(menos, nivel, mais)) {
                val comprido = px(if (peca === nivel) doNivel else lado)
                addView(peca, if (emPe) LinearLayout.LayoutParams(px(lado), comprido) else LinearLayout.LayoutParams(comprido, px(lado)))
            }
        }
        return caixa to nivel
    }

    /** Item da barra de baixo: ícone com nome embaixo. */
    fun atalho(qual: Int, nome: String, tamanho: Int, fonte: Int, aoTocar: () -> Unit) = LinearLayout(contexto).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER
        background = toque(Color.TRANSPARENT)
        contentDescription = nome
        addView(icone(qual, null, tamanho, tamanho), LinearLayout.LayoutParams(px(tamanho), px(tamanho)))
        addView(texto(fonte, 500, alinhar = Gravity.CENTER).apply { text = nome }, LinearLayout.LayoutParams(-1, px(fonte * ALTURA_LINHA)))
        setOnClickListener { aoTocar() }
    }

    /** Atalho com o nome ao lado, para a barra mais baixa do player. */
    fun atalhoDeitado(qual: Int, nome: String, tamanho: Int = 32, fonte: Int = 22, folga: Int = 14, aoTocar: () -> Unit) = LinearLayout(contexto).apply {
        gravity = Gravity.CENTER
        background = toque(Color.TRANSPARENT)
        contentDescription = nome
        addView(icone(qual, null, tamanho, tamanho), LinearLayout.LayoutParams(px(tamanho), px(tamanho)))
        addView(texto(fonte).apply { text = nome }, LinearLayout.LayoutParams(-2, px(40)).apply { marginStart = px(folga) })
        setOnClickListener { aoTocar() }
    }

    /** Barra de baixo. O [canto] só informa: ali a central fica com o toque. */
    fun barra(canto: View, vararg itens: View) = LinearLayout(contexto).apply {
        setBackgroundColor(tema.area)
        addView(canto, LinearLayout.LayoutParams(px(RegrasMedidas.CANTO_LIVRE), -1))
        for (item in itens) addView(item, LinearLayout.LayoutParams(0, -1, 1f))
    }

    companion object {
        const val ALTURA_LINHA = 1.6f
    }
}

/** Visor da velocidade: o andar de cima do painel do Civic G8, mais largo no topo e com a luz na base. */
class Visor(private val area: Int, private val luz: Int) : Drawable() {
    /** Quanto da linha de luz aparece, a partir do meio, de 0 a 1. */
    var acesa = 1f
        set(valor) {
            if (field == valor) return
            field = valor
            invalidateSelf()
        }

    private val pincel = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun draw(tela: Canvas) {
        val w = bounds.width().toFloat()
        val h = bounds.height().toFloat()
        val recuo = w * 0.12f
        pincel.color = area
        tela.drawPath(
            Path().apply { moveTo(0f, 0f); lineTo(w, 0f); lineTo(w - recuo, h); lineTo(recuo, h); close() },
            pincel,
        )
        pincel.color = luz
        val metade = (w / 2 - recuo) * acesa
        tela.drawRect(w / 2 - metade, h * 0.976f, w / 2 + metade, h, pincel)
    }

    override fun setAlpha(alpha: Int) = Unit
    override fun setColorFilter(filtro: ColorFilter?) = Unit

    @Deprecated("Exigido pela classe base")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}
