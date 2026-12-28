package br.painelcentral

import android.graphics.Color
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.ImageView

/** A música sobre o mapa: um botão com a capa e, ao tocar, um cartão com o nome, os comandos e o volume. */
class MusicaGps(private val d: Desenho, cores: CoresGps, private val acoes: AcoesGps, abrir: () -> Unit) {
    val botao: ImageView = d.capa().apply {
        background = d.forma(cores.placa, LADO / 2)
        foreground = d.forma(Color.TRANSPARENT, LADO / 2).apply { setStroke(d.px(2), cores.contorno) }
        contentDescription = "Música"
        setOnClickListener { abrir() }
    }
    private val capa = d.capa()
    private val nome = d.texto(28, 600)
    private val artista = d.texto(22, 400, d.tema.apoio)
    private val controles = ControlesMusica(d, ::comandar, 216, 72, 40, alto = 84, iconeLados = 40)
    private val nivel = d.texto(24, 600, alinhar = Gravity.CENTER)
    val cartao = FrameLayout(d.contexto).apply {
        background = d.placa(cores, 16)
        // O toque entre os botões não pode mexer no mapa atrás.
        isClickable = true
        d.por(this, capa, 16, 12, 72, 72, 0f, 0f)
        d.por(this, nome, 100, 12, 300, 38, 0f, 0f)
        d.por(this, artista, 100, 50, 300, 32, 0f, 0f)
        d.por(this, controles.vista, 8, 96, 216, 84, 0f, 0f)
        d.por(this, d.botao(R.drawable.menos, "Diminuir volume", 36, 84) { mudarVolume(false) }, 224, 96, 72, 84, 0f, 0f)
        d.por(this, d.botao(R.drawable.mais, "Aumentar volume", 36, 84) { mudarVolume(true) }, 336, 96, 72, 84, 0f, 0f)
        // O volume do Xiaomi vai até 150: o número avança sobre a sobra dos botões, em volta do ícone, e o toque ali segue deles.
        d.por(this, nivel, 286, 96, 60, 84, 0f, 0f)
        visivel(false)
    }

    private fun comandar(comando: ComandoMusica) = acoes.comandar(comando)

    private fun mudarVolume(aumentar: Boolean) {
        acoes.mudarVolume(aumentar)
        nivel.mostrar(Volume.atual(d.contexto).toString())
    }

    fun atualizar(aberto: Boolean) {
        val musica = Musica.estado(d.contexto)
        botao.mostrarCapa(musica, d, 18)
        cartao.visivel(aberto)
        if (!aberto) return
        capa.mostrarCapa(musica, d, 14)
        nome.mostrar(musica.nome ?: if (musica.tocando) "Tocando" else "Música")
        artista.mostrar(musica.artista.orEmpty())
        controles.atualizar(musica.tocando)
        nivel.mostrar(Volume.atual(d.contexto).toString())
    }

    companion object {
        const val LADO = 76

        /** Aberto sem uso, o cartão sai da frente dos botões do mapa. */
        const val RECOLHER_MS = 8000L
    }
}
