package br.painelcentral

import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** O que a pessoa pode fazer na tela inicial. */
interface AcoesInicio {
    fun abrir(atalho: Atalho)
    fun abrirGps()
    fun abrirAjustes()
    fun abrirPlayer()
    fun tocarNoAviso()
    fun tocarNoVisor()
    fun mudarVolume(aumentar: Boolean)
    fun comandar(comando: ComandoMusica)
}

/** Texto só muda quando é outro: cada mudança na tela vira imagem nova para a central. */
fun TextView.mostrar(novo: String) {
    if (text.toString() != novo) text = novo
}

fun View.visivel(sim: Boolean) {
    val novo = if (sim) View.VISIBLE else View.GONE
    if (visibility != novo) visibility = novo
}

/** Botões e textos da música, iguais na tela inicial e no player. */
class ControlesMusica(
    d: Desenho, comandar: (ComandoMusica) -> Unit, largura: Int, caixa: Int, icone: Int, alto: Int = caixa, iconeLados: Int = icone,
    /** Largura do botão do meio; mais largo que os outros, ele fica com as pontas redondas. */
    principal: Int = caixa,
) {
    private val alternar = d.botao(R.drawable.tocar, "Tocar", icone, alto, principal = true) { comandar(ComandoMusica.ALTERNAR) }
    private var tocando = false

    val vista = FrameLayout(d.contexto).apply {
        if (principal > caixa) alternar.background = d.toque(d.tema.destaque, alto / 2)
        val anterior = d.botao(R.drawable.anterior, "Anterior", iconeLados, alto) { comandar(ComandoMusica.ANTERIOR) }
        val proxima = d.botao(R.drawable.proxima, "Próxima", iconeLados, alto) { comandar(ComandoMusica.PROXIMA) }
        for ((i, peca) in listOf(anterior, alternar, proxima).withIndex()) {
            val largo = if (i == 1) principal else caixa
            addView(peca, FrameLayout.LayoutParams(d.px(largo), d.px(alto)).apply {
                leftMargin = d.px((largura - largo) * i / 2)
            })
        }
    }

    fun atualizar(agora: Boolean) {
        if (agora == tocando) return
        tocando = agora
        alternar.setImageResource(if (agora) R.drawable.pausar else R.drawable.tocar)
        alternar.contentDescription = if (agora) "Pausar" else "Tocar"
    }
}

/** Capa quadrada; sem imagem, uma nota sobre a cor de destaque. */
fun Desenho.capa() = ImageView(contexto).apply {
    background = forma(tema.area, 8)
    clipToOutline = true
}

/** [margem] em volta da nota, quando ela deve crescer com o quadro; sem isso, tem o tamanho de um ícone. */
fun ImageView.mostrarCapa(estado: EstadoMusica, d: Desenho, margem: Int? = null) {
    if (tag === estado.capa && drawable != null) return
    tag = estado.capa
    if (estado.capa != null) {
        scaleType = ImageView.ScaleType.CENTER_CROP
        imageTintList = null
        setPadding(0, 0, 0, 0)
        setImageBitmap(estado.capa)
    } else {
        scaleType = if (margem == null) ImageView.ScaleType.CENTER_INSIDE else ImageView.ScaleType.FIT_CENTER
        val borda = d.px(margem ?: 0)
        setPadding(borda, borda, borda, borda)
        imageTintList = android.content.res.ColorStateList.valueOf(d.tema.destaque)
        setImageResource(R.drawable.nota)
    }
}

/** Tela inicial: hora à esquerda, velocidade e carro no centro, música à direita, atalhos embaixo. */
class VistaInicio(private val d: Desenho, acoes: AcoesInicio, m: MedidasInicio, comPista: Boolean = false) : FrameLayout(d.contexto) {
    private val brasil = Locale.forLanguageTag("pt-BR")
    private val formatoHora = SimpleDateFormat("HH:mm", brasil)
    private val formatoDia = SimpleDateFormat("EEEE", brasil)
    private val formatoData = SimpleDateFormat("d 'de' MMMM", brasil)

    private val hora = d.texto(m.fonteHora, 600)
    private val dia = d.texto(m.fonteDia, 400, d.tema.apoio)
    private val data = d.texto(m.fonteDia, 400, d.tema.apoio)
    private val volume = d.volume(emPe = false, m.volume.h, m.volume.w - 2 * m.volume.h, acoes::mudarVolume)
    private val velocidade = d.texto(m.fonteVelocidade, 600, alinhar = Gravity.CENTER)
    private val unidade = d.texto(m.fonteUnidade, 400, d.tema.apoio, Gravity.CENTER)

    private val luzDoVisor = Visor(d.tema.area, d.tema.destaque)

    /** Só na central, em tela cheia: carro e pista desenhados juntos, no lugar das duas imagens. */
    private val pista = if (comPista) VistaPista(d, m) { luzDoVisor.acesa = it } else null
    private val dedos = mutableListOf<DedoNoCarro>()
    private val carro = carro()

    /** Com aviso, o carro encolhe para os dois caberem. */
    private val carroMenor = carro()
    private val aviso = d.texto(m.fonteAviso, 600, d.tema.sobreDestaque, Gravity.CENTER).apply {
        setOnClickListener { acoes.tocarNoAviso() }
    }
    private val capa = d.capa()
    private val nome = d.texto(m.fonteNome, 600, alinhar = Gravity.CENTER)
    private val artista = d.texto(m.fonteArtista, 400, d.tema.apoio, Gravity.CENTER)
    private val controles = ControlesMusica(d, acoes::comandar, m.controles.w, m.controles.h, icone = m.controles.h / 2)
    private val bateria = VistaBateria(d, m.iconeAtalho, m.fonteAtalho)
    private val atalhos: Map<Atalho, View>
    private val fonteAviso = m.fonteAviso
    private var avisoForte: Boolean? = null

    init {
        d.por(this, hora, m.hora, 0f)
        d.por(this, dia, m.dia, 0f)
        d.por(this, data, m.data, 0f)
        if (pista != null) d.por(this, pista, VistaPista.lugar(m), ancoraY = 1f)
        d.por(this, volume.first, m.volume, 0f)

        val visor = FrameLayout(d.contexto).apply {
            background = luzDoVisor
            contentDescription = "Velocidade"
            setOnClickListener { acoes.tocarNoVisor() }
        }
        d.por(this, visor, m.visor, ancoraY = 0f)
        d.por(this, velocidade, m.velocidade, ancoraY = 0f)
        d.por(this, unidade, m.unidade, ancoraY = 0f)
        d.por(this, carro, m.carro)
        d.por(this, carroMenor, m.carroMenor)
        d.por(this, aviso, m.aviso)

        val musica = View(d.contexto).apply {
            contentDescription = "Abrir o player"
            setOnClickListener { acoes.abrirPlayer() }
        }
        d.por(this, musica, m.musica, 1f)
        d.por(this, capa, m.capa, 1f)
        d.por(this, nome, m.nome, 1f)
        d.por(this, artista, m.artista, 1f)
        d.por(this, controles.vista, m.controles, 1f)

        val itens = Atalho.entries.associateWith { d.atalho(it.icone, it.nome, m.iconeAtalho, m.fonteAtalho) { acoes.abrir(it) } }
        atalhos = itens
        val gps = d.atalho(R.drawable.gps, "GPS", m.iconeAtalho, m.fonteAtalho, acoes::abrirGps)
        val ajustes = d.atalho(R.drawable.ajustes, "Ajustes", m.iconeAtalho, m.fonteAtalho, acoes::abrirAjustes)
        d.porNaBase(this, d.barra(bateria.vista, gps, *itens.values.toTypedArray(), ajustes), m.barra)
    }

    private fun carro() = ImageView(d.contexto).apply {
        val desenho = CarroAtual.desenho(context)
        setImageDrawable(desenho)
        contentDescription = "Carro"
        dedos += DedoNoCarro(this, { width.toFloat() }) { desenho.quadro = it }
    }

    fun instalados(quais: Set<Atalho>) = atalhos.forEach { (atalho, peca) -> peca.alpha = if (atalho in quais) 1f else 0.35f }

    /** [novoAviso] aparece embaixo do carro, destacado como botão quando pede toque. */
    fun atualizar(
        novoAviso: Aviso?, kmh: String, legenda: String, musica: EstadoMusica, semNome: String, medida: Int? = null, medidaEm: Long = 0,
    ) {
        val agora = Date()
        hora.mostrar(formatoHora.format(agora))
        dia.mostrar(formatoDia.format(agora).replaceFirstChar { it.titlecase(brasil) })
        data.mostrar(formatoData.format(agora))
        volume.second.mostrar(Volume.atual(context).toString())
        velocidade.mostrar(kmh)
        unidade.mostrar(legenda)
        pista?.atualizar(medida, medidaEm, novoAviso != null)
        carro.visivel(pista == null && novoAviso == null)
        carroMenor.visivel(pista == null && novoAviso != null)
        aviso.visivel(novoAviso != null)
        if (novoAviso != null) mostrarAviso(novoAviso)
        capa.mostrarCapa(musica, d)
        nome.mostrar(musica.nome ?: if (musica.tocando) "Tocando" else "Música")
        artista.mostrar(if (musica.nome != null) musica.artista.orEmpty() else semNome)
        controles.atualizar(musica.tocando)
        bateria.atualizar(CargaCelular.ler(context))
    }

    /** Outra coisa entrou na frente do painel. */
    fun parar() {
        pista?.parar()
        dedos.forEach(DedoNoCarro::parar)
    }

    private fun mostrarAviso(novo: Aviso) {
        if (aviso.text.toString() != novo.texto) {
            // Duas linhas só cabem na mesma caixa com letra menor e mais juntas.
            val linhas = novo.texto.lines().size
            aviso.maxLines = linhas
            d.letra(aviso, if (linhas > 1) fonteAviso * 0.76f else fonteAviso.toFloat())
            aviso.setLineSpacing(0f, if (linhas > 1) 0.7f else 1f)
            aviso.text = novo.texto
        }
        val pedeToque = novo.toque != null
        if (avisoForte != pedeToque) {
            avisoForte = pedeToque
            aviso.background = if (pedeToque) d.toque(d.tema.destaque, 12) else d.forma(d.tema.area, 12)
            aviso.setTextColor(if (pedeToque) d.tema.sobreDestaque else d.tema.texto)
            aviso.isClickable = pedeToque
        }
    }
}

/** Tira a vista de onde estiver, para montar outra no lugar. */
fun ViewGroup.trocarPor(nova: View) {
    removeAllViews()
    addView(nova, FrameLayout.LayoutParams(-1, -1))
}
