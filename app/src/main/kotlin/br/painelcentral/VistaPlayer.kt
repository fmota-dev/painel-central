package br.painelcentral

import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView

/** Player do painel, em três visualizações: comanda o app que está tocando. [cheia] usa o desenho de 1000x600. */
class VistaPlayer(d: Desenho, private val acoes: AcoesInicio, private val cheia: Boolean, private val voltar: () -> Unit) : FrameLayout(d.contexto) {
    private val roupa = RoupaPlayer(d, aoLado = false)
    private var pecas: Pecas? = null

    private inner class Pecas(d: Desenho) {
        val musica = PecasMusica(
            d, this@VistaPlayer, RegrasPlayer.inteiro(roupa.modo, cheia), roupa, acoes::comandar, if (cheia) 54 else 48, 0f,
        ) { trocar() }
        val passou = d.texto(if (cheia) 26 else 22, 400, d.tema.apoio)
        val total = d.texto(if (cheia) 26 else 22, 400, d.tema.apoio, Gravity.END)
        val volume: Pair<View, TextView> = if (cheia) d.volume(emPe = true, 92, 66, acoes::mudarVolume) else d.volume(emPe = true, 72, 52, acoes::mudarVolume)
        val velocidade = d.texto(if (cheia) 48 else 46, 600, alinhar = Gravity.CENTER)
        val unidade = d.texto(if (cheia) 24 else 20, 400, d.tema.apoio, Gravity.CENTER)
        val fundoVelocidade = View(d.contexto)
        val bateria = if (cheia) VistaBateria(d, 44, 24) else VistaBateria(d, 32, 20)

        init {
            val lugares = RegrasPlayer.inteiro(roupa.modo, cheia)
            val barra = lugares.progresso
            val altura = if (cheia) 38 else 32
            d.por(this@VistaPlayer, passou, barra.x, barra.y + 14, 180, altura, 0f)
            d.por(this@VistaPlayer, total, barra.x + barra.w - 180, barra.y + 14, 180, altura, 0f)
            d.por(this@VistaPlayer, volume.first, lugares.volume, 1f)
            // Sobre a parte da capa sem véu, só um fundo próprio garante a leitura.
            val placa = roupa.sobreCapa && lugares.capa == null
            if (placa) for (peca in listOf(volume.first, fundoVelocidade)) peca.background = d.forma(PecasMusica.PLACA, 12)
            if (cheia) {
                d.por(this@VistaPlayer, fundoVelocidade, 890, 346, 92, 100, 1f)
                d.por(this@VistaPlayer, velocidade, 886, 350, 100, 56, 1f)
                d.por(this@VistaPlayer, unidade, 890, 404, 92, 34, 1f)
            } else {
                d.por(this@VistaPlayer, fundoVelocidade, 876, 244, 112, 100, 1f)
                d.por(this@VistaPlayer, velocidade, 876, 252, 112, 52, 1f)
                d.por(this@VistaPlayer, unidade, 876, 304, 112, 28, 1f)
            }
            d.porNaBase(
                this@VistaPlayer,
                d.barra(
                    bateria.vista,
                    d.atalhoDeitado(R.drawable.casa, "Painel", aoTocar = voltar),
                    d.atalhoDeitado(R.drawable.waze, "Waze") { acoes.abrir(Atalho.WAZE) },
                    d.atalhoDeitado(R.drawable.youtube, "YouTube") { acoes.abrir(Atalho.YOUTUBE) },
                ),
                if (cheia) 108 else 80,
            )
        }
    }

    private var ultimo: Triple<EstadoMusica, String, String>? = null
    private val dedo = DedoNaVista(this, ::refazer)

    override fun dispatchTouchEvent(evento: MotionEvent): Boolean {
        dedo.antesDe(evento)
        return super.dispatchTouchEvent(evento).also { dedo.depoisDe(evento) }
    }

    private fun trocar() {
        PlayerAtual.trocar(context)
        refazer()
    }

    private fun refazer() {
        ultimo?.let { (musica, kmh, legenda) -> atualizar(musica, kmh, legenda) }
    }

    fun atualizar(musica: EstadoMusica, kmh: String, legenda: String) {
        ultimo = Triple(musica, kmh, legenda)
        if (roupa.mudou(musica, dedo.tocando)) {
            removeAllViews()
            background = roupa.fundo()
            pecas = Pecas(roupa.desenho)
        }
        val p = pecas ?: return
        val temDuracao = p.musica.atualizar(musica)
        for (peca in listOf(p.passou, p.total)) peca.visivel(temDuracao)
        if (temDuracao) {
            p.passou.mostrar(RegrasMusica.relogio(musica.posicaoMs))
            p.total.mostrar(RegrasMusica.relogio(musica.duracaoMs))
        }
        p.bateria.atualizar(CargaCelular.ler(context))
        p.volume.second.mostrar(Volume.atual(context).toString())
        // Sem permissão ou GPS, quem oferece ligar é o visor da tela inicial.
        for (peca in listOf(p.velocidade, p.unidade, p.fundoVelocidade)) peca.visivel(legenda == "km/h")
        p.velocidade.mostrar(kmh)
        p.unidade.mostrar(legenda)
    }
}
