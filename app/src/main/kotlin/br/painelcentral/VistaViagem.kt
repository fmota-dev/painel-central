package br.painelcentral

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import java.io.File

/** O GPS na tela do celular, na proporção da central, com um carro de mentira. */
@SuppressLint("ViewConstructor")
class VistaViagem(contexto: Context, tema: Tema, largura: Int, altura: Int, rotas: Rotas, mapa: File, private val voz: VozGps, private val painel: AcoesGps, private val fechar: () -> Unit) :
    FrameLayout(contexto), AcoesGps {
    private val w = minOf(largura, altura * 1000 / RegrasMedidas.ALTURA_CHEIA)
    private val h = w * RegrasMedidas.ALTURA_CHEIA / 1000
    private val d = Desenho(contexto, tema, w, h, RegrasMedidas.ALTURA_CHEIA)
    private val viagem = ViagemSimulada(rotas)
    override val mudo get() = voz.mudo
    override val semLocalizacao: String? get() = null
    val gps = VistaGps(d, viagem.sessao, this, mapa, w / 1000f) { RitmoMapa.NORMAL }

    /** Só com o mapa à mostra: nas folhas, cobririam o desenho. */
    private val botoes: List<View>

    init {
        setBackgroundColor(Color.BLACK)
        val central = FrameLayout(contexto)
        central.addView(gps, LayoutParams(-1, -1))
        val cores = CoresGps(tema)
        d.por(central, d.texto(26, 700, cores.lento, Gravity.CENTER).apply { text = "Simulação" }, 468, 8, 392, 36)
        val sinal = d.botaoTexto("Perder o sinal") {}
        val sair = d.botaoTexto("Sair da rota") { viagem.sairDaRota() }
        val adiantar = d.botaoTexto("Adiantar") { viagem.adiantar() }
        botoes = listOf(sair, sinal, adiantar)
        for (botao in botoes) botao.background = d.placaToque(cores, 12)
        d.por(central, sair, 468, 48, 190, 60)
        d.por(central, sinal, 670, 48, 190, 60)
        d.por(central, adiantar, 468, 116, 190, 60)
        sinal.setOnClickListener {
            viagem.alternarSinal()
            sinal.mostrar(if (viagem.semSinal) "Devolver o sinal" else "Perder o sinal")
        }
        addView(central, LayoutParams(w, h, Gravity.CENTER))
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        viagem.sessao.aoPassar = {
            voz.passo(it, SystemClock.elapsedRealtime())
            for (botao in botoes) botao.visivel(viagem.sessao.tela == TelaGps.MAPA)
        }
        viagem.comecar()
        gps.ligar()
    }

    override fun onDetachedFromWindow() {
        viagem.parar()
        viagem.sessao.aoPassar = null
        voz.encerrar()
        super.onDetachedFromWindow()
    }

    override fun sairDoGps() = fechar()
    override fun abrirAjustesGps() = Unit
    override fun ligarLocalizacao() = Unit
    override fun comandar(comando: ComandoMusica) = painel.comandar(comando)
    override fun mudarVolume(aumentar: Boolean) = painel.mudarVolume(aumentar)
    override fun alternarVoz() = painel.alternarVoz()
    override val temMicrofone get() = painel.temMicrofone
    override fun pedirMicrofone() = painel.pedirMicrofone()
}
