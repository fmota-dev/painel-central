package br.painelcentral

import android.annotation.SuppressLint
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.os.SystemClock
import android.view.View
import kotlin.math.max
import kotlin.math.min

/**
 * O carro da tela inicial sobre a pista, que corre com a velocidade. Ao conectar, ele entra com as lanternas acendendo;
 * [aoAcender] acompanha a pista na linha do visor. O dedo gira o carro; fora da traseira, a pista para e o freio apaga.
 * É a única coisa que anima no painel.
 */
@SuppressLint("ViewConstructor")
class VistaPista(private val d: Desenho, private val m: MedidasInicio, private val aoAcender: (Float) -> Unit) : View(d.contexto) {
    private val pincel = Paint(Paint.ANTI_ALIAS_FLAG)
    private val caminho = Path()
    private val carro = CarroAtual.desenho(context)
    private val lanternas = CarroGirado.lanternas(context)
    private val dedo = DedoNoCarro(
        this, { onde().w * width / LARGURA },
        dentro = { x, y ->
            val u = width / LARGURA
            RegrasGiro.aceitaDedo(entrada) && onde().let { x / u + X in it.x.toFloat()..it.direita.toFloat() && y / u in it.y.toFloat()..it.base.toFloat() }
        },
    ) {
        carro.quadro = it
        if (it == 0) agendar() else frear()
        invalidate()
    }
    private val brilho = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = RadialGradient(0f, 0f, 1f, 0xD9FF3B30.toInt(), 0x00FF3B30, Shader.TileMode.CLAMP)
    }

    private var naFrente = false
    private var comAviso = false
    private var medidas = RegrasPista.medidas(m, false)
    private val medidor = RegrasPista.Freio()
    private var alvo = 0f
    private var kmh = 0f
    private var freio = 0f
    private var fase = 0f
    private var ultimo = 0L
    private var agendado = false
    private var entrada = Entrada.COMPLETA

    init {
        medirEntrada()
        contentDescription = "Carro"
    }

    /** [medidaEm] diz de quando é a velocidade; sem ela, a pista para. */
    fun atualizar(novo: Int?, medidaEm: Long, aviso: Boolean) {
        naFrente = true
        medidor.medir(novo, medidaEm)
        alvo = (novo ?: 0).toFloat()
        if (novo == null) frear()
        if (aviso != comAviso) {
            comAviso = aviso
            medidas = RegrasPista.medidas(m, aviso)
            invalidate()
        }
        agendar()
    }

    /** Sem saber a velocidade, a pista para na hora, sem desacelerar. */
    private fun frear() {
        if (kmh == 0f && freio == 0f) return
        kmh = 0f
        freio = 0f
        invalidate()
    }

    fun parar() {
        dedo.parar()
        naFrente = false
        alvo = 0f
        frear()
        removeCallbacks(passo)
        agendado = false
        if (entrada == Entrada.COMPLETA || !AnimacaoCarro.mostrando(Central.conexoes)) return
        // Coberta no meio da entrada, a tela voltaria por um instante sem o carro.
        entrada = Entrada.COMPLETA
        aoAcender(1f)
        invalidate()
    }

    override fun onDetachedFromWindow() {
        parar()
        super.onDetachedFromWindow()
    }

    private fun pode() = RegrasPista.anima(
        naFrente && dedo.deCostas, AnimacaoCarro.mostrando(Central.conexoes), Central.pausada, AnimacaoCarro.engasgada(Central.conexoes),
    )

    private fun segundosDeEntrada() = AnimacaoCarro.segundosDeEntrada(Central.conexoes, SystemClock.elapsedRealtime())

    private fun medirEntrada() {
        entrada = RegrasPista.entrada(segundosDeEntrada())
        aoAcender(entrada.pista)
    }

    private fun falta() = entrada != Entrada.COMPLETA || kmh != alvo || kmh > 0 || freio != acender()
    private fun acender() = if (medidor.aceso) 1f else 0f

    private fun agendar() {
        if (agendado || !falta() || !dedo.deCostas) return
        agendado = true
        ultimo = SystemClock.elapsedRealtime()
        postDelayed(passo, RegrasPista.PASSO_MS)
    }

    private val passo = object : Runnable {
        override fun run() {
            val agora = SystemClock.elapsedRealtime()
            val segundos = min(MAIOR_PASSO, (agora - ultimo) / 1000f)
            ultimo = agora
            if (naFrente && segundosDeEntrada() < 0) {
                // A central ainda não mostra o painel: esperar sem desenhar.
                if (entrada.distancia < 1) {
                    medirEntrada()
                    invalidate()
                }
                postDelayed(this, RegrasPista.PASSO_MS)
                return
            }
            medirEntrada()
            if (pode()) {
                AnimacaoCarro.moveu(agora)
                kmh = RegrasPista.aproximar(kmh, alvo, segundos, RAPIDEZ, 0.4f)
                freio = RegrasPista.aproximar(freio, acender(), segundos, RAPIDEZ_FREIO, 0.02f)
                fase = (fase + RegrasPista.avanco(kmh, segundos)) % 1
            } else {
                kmh = 0f
                freio = 0f
            }
            invalidate()
            if (pode() && falta()) {
                postDelayed(this, RegrasPista.PASSO_MS)
            } else {
                agendado = false
            }
        }
    }

    override fun onDraw(tela: Canvas) {
        tela.save()
        // A vista fica no meio do desenho: a partir daqui valem as medidas dele.
        val u = width / LARGURA
        tela.scale(u, u)
        tela.translate(-X, 0f)
        desenharPista(tela)
        val onde = onde()
        tela.translate(0f, DESCIDA * entrada.distancia)
        val perto = 1 + APROXIMACAO * entrada.distancia
        tela.scale(perto, perto, 500f, onde.y + onde.h * 0.92f)
        desenharCarro(tela, onde)
        tela.restore()
    }

    private fun onde() = if (comAviso) m.carroMenor else m.carro

    private fun desenharPista(tela: Canvas) {
        val cor = d.tema.texto and 0xFFFFFF
        pincel.color = cor or ((ALFA_PISTA * entrada.pista).toInt() shl 24)
        trapezio(tela, 0f, medidas.topo, medidas.fim) { medidas.lado(it) }
        pincel.color = cor or ((ALFA_FAIXA * entrada.pista).toInt() shl 24)
        for ((cima, baixo) in RegrasPista.faixas(medidas, fase)) for (sinal in LADOS) {
            trapezio(tela, sinal * medidas.abertura, cima, baixo) { medidas.meiaLinha(it) }
        }
    }

    /** Peça que acompanha a perspectiva: [abertura] é o quanto o centro dela se afasta do meio. */
    private inline fun trapezio(tela: Canvas, abertura: Float, cima: Float, baixo: Float, metade: (Float) -> Float) {
        val meioCima = 500 + abertura * (cima - medidas.horizonte)
        val meioBaixo = 500 + abertura * (baixo - medidas.horizonte)
        caminho.rewind()
        caminho.moveTo(meioCima - metade(cima), cima)
        caminho.lineTo(meioCima + metade(cima), cima)
        caminho.lineTo(meioBaixo + metade(baixo), baixo)
        caminho.lineTo(meioBaixo - metade(baixo), baixo)
        caminho.close()
        tela.drawPath(caminho, pincel)
    }

    private fun desenharCarro(tela: Canvas, onde: Caixa) {
        if (entrada.carro < 1) {
            // Juntas numa camada só: transparentes uma a uma, as peças do carro apareceriam umas através das outras.
            tela.saveLayerAlpha(null, (255 * entrada.carro).toInt())
            carro.em(onde).draw(tela)
            tela.restore()
        } else {
            carro.em(onde).draw(tela)
        }
        val luz = if (dedo.deCostas) max(freio, entrada.lanternas) else 0f
        if (luz <= 0) return
        brilho.alpha = (255 * luz).toInt()
        for (x in LANTERNAS_X) {
            tela.save()
            tela.translate(onde.x + onde.w * x, onde.y + onde.h * LANTERNAS_Y)
            tela.scale(onde.w * 0.13f, onde.h * 0.17f)
            tela.drawCircle(0f, 0f, 1f, brilho)
            tela.restore()
        }
        lanternas.alpha = (255 * luz).toInt()
        lanternas.em(onde).draw(tela)
    }

    private fun Drawable.em(c: Caixa) = apply { setBounds(c.x, c.y, c.direita, c.base) }

    companion object {
        /** Sobra dos lados para o brilho das lanternas; o que passar fica atrás dos botões. */
        private const val X = 240f
        private const val LARGURA = 520f
        fun lugar(m: MedidasInicio) = Caixa(X.toInt(), 0, LARGURA.toInt(), m.altura - m.barra)

        private const val ALFA_PISTA = 18
        private const val ALFA_FAIXA = 158
        private const val DESCIDA = 26f
        private const val APROXIMACAO = 0.16f
        private const val MAIOR_PASSO = 0.2f
        private const val RAPIDEZ = 3.2f
        private const val RAPIDEZ_FREIO = 8f
        private val LADOS = floatArrayOf(-1f, 1f)
        private val LANTERNAS_X = floatArrayOf(0.273f, 0.727f)
        private const val LANTERNAS_Y = 0.567f
    }
}
