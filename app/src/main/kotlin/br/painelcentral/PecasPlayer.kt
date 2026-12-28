package br.painelcentral

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.Shader
import android.graphics.drawable.ClipDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.LayerDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.ProgressBar

/** Visualização escolhida, guardada no celular; vale para o player inteiro e para a tela dividida. */
object PlayerAtual {
    private const val MODO = "modoPlayer"

    fun modo(contexto: Context) =
        preferencias(contexto).getString(MODO, null).let { nome -> ModoPlayer.entries.find { it.name == nome } } ?: ModoPlayer.CAPA_CHEIA

    fun trocar(contexto: Context) {
        val novo = modo(contexto).proximo()
        preferencias(contexto).edit().putString(MODO, novo.name).apply()
        Registro.anotar("Player: visualização $novo")
    }

    private fun preferencias(contexto: Context) = contexto.getSharedPreferences("ajustes", Context.MODE_PRIVATE)
}

/** O que se tira da capa uma vez por música: as cores e a cópia desfocada. */
private class CapaLida(val capa: Bitmap) {
    val tema: Tema
    val borrada: Bitmap

    init {
        // Imagem guardada na placa de vídeo não deixa ler os pontos.
        val legivel = if (capa.config == Bitmap.Config.HARDWARE) capa.copy(Bitmap.Config.ARGB_8888, false) else capa
        val pontos = IntArray(LADO * LADO)
        Bitmap.createScaledBitmap(legivel, LADO, LADO, true).getPixels(pontos, 0, LADO, 0, 0, LADO, LADO)
        tema = RegrasPlayer.tema(RegrasPlayer.matiz(pontos))
        RegrasPlayer.borrar(pontos, LADO, LADO, 5)
        borrada = Bitmap.createBitmap(pontos, LADO, LADO, Bitmap.Config.ARGB_8888)
    }

    companion object {
        private const val LADO = 48
    }
}

/** A capa de fora a fora, sem esticar, com o véu que deixa o texto legível. O véu corre [deLado] e [deCima]. */
private class FundoCapa(
    private val imagem: Bitmap, private val deLado: List<Pair<Float, Float>>?, private val deCima: List<Pair<Float, Float>>?,
) : Drawable() {
    private val foto = Paint(Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
    private val veus = mutableListOf<Paint>()
    private val lugar = Matrix()

    override fun onBoundsChange(area: Rect) {
        val escala = maxOf(area.width() / imagem.width.toFloat(), area.height() / imagem.height.toFloat())
        lugar.setScale(escala, escala)
        // Rosto costuma ficar na metade de cima.
        lugar.postTranslate((area.width() - imagem.width * escala) / 2, (area.height() - imagem.height * escala) * 0.3f)
        veus.clear()
        deLado?.let { veus += veu(it, area.width().toFloat(), 0f) }
        deCima?.let { veus += veu(it, 0f, area.height().toFloat()) }
    }

    private fun veu(paradas: List<Pair<Float, Float>>, x: Float, y: Float) = Paint(Paint.DITHER_FLAG).apply {
        shader = LinearGradient(
            0f, 0f, x, y, paradas.map { ((it.second * 255).toInt() shl 24) or RegrasPlayer.VEU }.toIntArray(),
            paradas.map { it.first }.toFloatArray(), Shader.TileMode.CLAMP,
        )
    }

    override fun draw(tela: Canvas) {
        tela.save()
        tela.clipRect(bounds)
        tela.translate(bounds.left.toFloat(), bounds.top.toFloat())
        tela.drawBitmap(imagem, lugar, foto)
        for (veu in veus) tela.drawRect(0f, 0f, bounds.width().toFloat(), bounds.height().toFloat(), veu)
        tela.restore()
    }

    override fun setAlpha(alpha: Int) = Unit
    override fun setColorFilter(filtro: ColorFilter?) = Unit

    @Deprecated("Exigido pela classe base")
    override fun getOpacity() = PixelFormat.OPAQUE
}

/** Refazer os botões com o dedo neles perderia o toque: o que mudou espera [solto], já depois do clique. */
class DedoNaVista(private val vista: View, solto: () -> Unit) {
    var tocando = false
        private set
    private val soltou = Runnable {
        tocando = false
        solto()
    }

    /** Depois de a vista tratar o toque: o clique vai para a fila antes de [soltou]. */
    fun depoisDe(evento: MotionEvent) {
        when (evento.actionMasked) {
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> vista.post(soltou)
        }
    }

    fun antesDe(evento: MotionEvent) {
        if (evento.actionMasked != MotionEvent.ACTION_DOWN) return
        vista.removeCallbacks(soltou)
        tocando = true
    }
}

/** Diz quando remontar o player, com que cores e com que fundo. */
class RoupaPlayer(private val d: Desenho, private val aoLado: Boolean) {
    private var vestida = false
    private var capa: Bitmap? = null
    private var lida: CapaLida? = null
    var modo = ModoPlayer.CAPA_CHEIA
        private set

    /** A capa está no fundo, e as cores são as dela. */
    val sobreCapa get() = modo.capaNoFundo && lida != null
    val desenho get() = lida?.takeIf { sobreCapa }?.let { d.com(it.tema) } ?: d

    fun mudou(musica: EstadoMusica, tocando: Boolean): Boolean {
        if (vestida && tocando) return false
        val agora = PlayerAtual.modo(d.contexto)
        if (vestida && agora == modo && musica.capa === capa) return false
        if (musica.capa !== capa || !vestida) {
            capa = musica.capa
            lida = musica.capa?.let(::CapaLida)
        }
        vestida = true
        modo = agora
        return true
    }

    fun fundo(): Drawable? {
        val atual = lida ?: return null
        return when (modo) {
            ModoPlayer.CLASSICO -> null
            ModoPlayer.CAPA_E_FUNDO -> FundoCapa(atual.borrada, null, RegrasPlayer.VEU_BORRADO)
            ModoPlayer.CAPA_CHEIA ->
                if (aoLado) FundoCapa(atual.capa, null, RegrasPlayer.VEU_AO_LADO) else FundoCapa(atual.capa, RegrasPlayer.VEU_INTEIRO, RegrasPlayer.VEU_BASE)
        }
    }
}

/** Capa, nome, progresso e botões, iguais no player inteiro e ao lado do mapa. Refeitas quando a capa ou o modo muda. */
class PecasMusica(
    private val d: Desenho, pai: FrameLayout, lugares: LugaresPlayer, roupa: RoupaPlayer, comandar: (ComandoMusica) -> Unit, icones: Int,
    ancoraX: Float, trocar: () -> Unit,
) {
    private val alinhar = if (lugares.centrado) Gravity.CENTER_HORIZONTAL else Gravity.START
    private val capa: ImageView?
    private val margemNota: Int
    private val nome = d.texto(lugares.fonteNome, 600).apply {
        maxLines = lugares.linhasNome
        gravity = alinhar or if (lugares.linhasNome > 1) Gravity.BOTTOM else Gravity.CENTER_VERTICAL
        // A linha desta fonte é alta demais para duas caberem.
        if (lugares.linhasNome > 1) setLineSpacing(0f, 0.775f)
    }
    private val artista = d.texto(lugares.fonteNome * 7 / 10 + 2, 400, d.tema.apoio, alinhar)
    val progresso = ProgressBar(d.contexto, null, android.R.attr.progressBarStyleHorizontal).apply {
        max = 1000
        progressDrawable = LayerDrawable(
            arrayOf(d.forma(TRILHO, 4), ClipDrawable(d.forma(d.tema.destaque, 4), Gravity.START, ClipDrawable.HORIZONTAL)),
        ).apply {
            setId(0, android.R.id.background)
            setId(1, android.R.id.progress)
        }
    }
    private val controles = lugares.controles.let {
        ControlesMusica(d, comandar, it.w, it.w * 5 / 18, icones, alto = it.h, iconeLados = icones - 4, principal = it.w * 7 / 16)
    }

    init {
        val imagem = Musica.estado(d.contexto).capa
        // Sem imagem, a capa cheia ao lado do mapa ganha a nota no lugar que sobraria vazio.
        val espaco = lugares.capa ?: NOTA_AO_LADO.takeIf { imagem == null && lugares.volume.w > lugares.volume.h }
        capa = espaco?.let { onde ->
            val quadro = if (lugares.capa != null) imagem?.let { RegrasPlayer.encaixar(it.width, it.height, onde) } ?: RegrasPlayer.encaixar(1, 1, onde) else onde
            d.capa().also { d.por(pai, it, quadro, ancoraX) }
        }
        margemNota = (minOf(espaco?.w ?: 0, espaco?.h ?: 0)) / 4
        d.por(pai, nome, lugares.nome, ancoraX)
        d.por(pai, artista, lugares.artista, ancoraX)
        d.por(pai, progresso, lugares.progresso, ancoraX)
        d.por(pai, controles.vista, lugares.controles, ancoraX)
        // Embaixo do botão, que segue com o tamanho e o realce dele.
        lugares.canto?.let { canto ->
            val folga = View(d.contexto).apply {
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                setOnClickListener { trocar() }
            }
            d.por(pai, folga, canto, 1f)
        }
        val botao = d.botao(R.drawable.visualizacao, "Trocar a visualização do player", 38, lugares.troca.h, aoTocar = trocar)
        if (roupa.sobreCapa && lugares.capa == null && lugares.volume.h > lugares.volume.w) botao.background = d.toque(PLACA, 12)
        d.por(pai, botao, lugares.troca, 1f)
    }

    /** Verdadeiro se há duração para mostrar. */
    fun atualizar(musica: EstadoMusica): Boolean {
        capa?.mostrarCapa(musica, d, margemNota)
        nome.mostrar(musica.nome ?: "Nada tocando")
        artista.mostrar(musica.artista.orEmpty())
        controles.atualizar(musica.tocando)
        val temDuracao = musica.nome != null && musica.duracaoMs > 0
        progresso.visivel(temDuracao)
        if (temDuracao) progresso.progress = (musica.posicaoMs * 1000 / musica.duracaoMs).toInt()
        return temDuracao
    }

    companion object {
        /** Atrás do que fica sobre a parte da capa sem véu. */
        const val PLACA = 0xA8080A0E.toInt()
        private const val TRILHO = 0x737F8794
        private val NOTA_AO_LADO = Caixa(604, 104, 88, 88)
    }
}
