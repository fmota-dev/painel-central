package br.painelcentral

import android.annotation.SuppressLint
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.os.SystemClock
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.ScrollView
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.hypot
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.gestures.MoveGestureDetector
import org.maplibre.android.gestures.StandardScaleGestureDetector
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Point

/** O que a tela do GPS pede a quem a mostra. */
interface AcoesGps {
    fun sairDoGps()
    fun abrirAjustesGps()
    fun ligarLocalizacao()
    fun alternarVoz()
    fun comandar(comando: ComandoMusica)
    fun mudarVolume(aumentar: Boolean)
    val mudo: Boolean
    val temMicrofone: Boolean

    /** A resposta vai a [VistaGps.microfone]. */
    fun pedirMicrofone()

    /** Nulo com a localização pronta para usar; senão, o que falta. */
    val semLocalizacao: String?
}

/** O mapa com a rota e, por cima, a próxima curva, os botões e as escolhas. Medidas do desenho de 1000x600. */
@SuppressLint("ViewConstructor")
class VistaGps(
    private val d: Desenho, private val sessao: SessaoGps, private val acoes: AcoesGps, private val arquivo: File, escala: Float, private val quadrosPorSegundo: () -> Int,
) : FrameLayout(d.contexto) {
    private val cores = CoresGps(d.tema)
    private val camera = CameraGps()
    private val peca: MapView
    private var mapaPronto: MapLibreMap? = null
    private var estilo: Style? = null

    private val curva = CartaoCurva(d, cores)
    private val base = BaseGps(d, cores) {
        sessao.encerrar()
        atualizar()
    }
    private val aviso = AvisoGps(d, cores)
    private val naVia = List(2) { CartaoDeAviso(d, cores) }
    private val carro = ImageView(context).apply {
        setImageDrawable(CarroAtual.desenho(context))
        contentDescription = "Carro"
    }
    private val voz = BotaoGps(d, cores, R.drawable.gps_voz, "Voz") {
        acoes.alternarVoz()
        atualizar()
    }
    private val terceiro = BotaoGps(d, cores, R.drawable.gps_lupa, "Destino", ::tocarNoTerceiro)

    /** Sempre à vista sobre o mapa; na cor de destaque quando ele não segue o carro. */
    private val mira = d.icone(R.drawable.gps_mira, "Ir para onde estou", 44, 44).apply {
        scaleType = ImageView.ScaleType.CENTER_INSIDE
        val borda = d.px(16)
        setPadding(borda, borda, borda, borda)
        setOnClickListener {
            camera.semAjuste()
            seguir()
        }
    }
    private var miraSeguindo: Boolean? = null
    private val fonte = d.texto(13, 500, alinhar = Gravity.END).apply {
        text = "© OpenStreetMap"
        alpha = 0.75f
    }
    private val parada = redondo(R.drawable.gps_parada, "Pôr uma parada") {
        paradaTocada = null
        sessao.novaParada()
        atualizar()
    }
    private val legenda = LegendaGuardada(context)
    private val camadas = redondo(R.drawable.gps_camadas, "Escolher o que aparece no mapa") {
        sessao.abrirLegenda()
        atualizar()
    }
    private val musica = MusicaGps(d, cores, acoes) {
        musicaAberta = true
        atualizar()
    }
    private var musicaAberta = false
    private var lugaresNoMapa: Set<TipoNoMapa> = emptySet()
    private val sobreMapa: List<View>
    private val folha = FrameLayout(context)

    private var seguindo = true
    private var tocadoEm = 0L
    private var folhaMontada: Any? = null
    private var linhaEm = -1.0
    private var linhaDe: Any? = null
    private var quadrosEmUso = 0
    private var ativa = false
    private val hora = SimpleDateFormat("HH:mm", Locale.forLanguageTag("pt-BR"))

    init {
        MapLibre.getInstance(context.applicationContext)
        peca = MapView(
            context,
            MapLibreMapOptions.createFromAttributes(context).pixelRatio(escala)
                // Numa superfície à parte, como é o padrão, o mapa ficava preto na tela virtual com o carro parado (emulador, 2026-12-26).
                .textureMode(true).attributionEnabled(false).logoEnabled(false).compassEnabled(false)
                .rotateGesturesEnabled(false).tiltGesturesEnabled(false).doubleTapGesturesEnabled(false),
        )
        // Depois do teclado, o Android põe um véu claro sobre a peça que ficou com o foco, e o mapa inteiro desbotava.
        peca.defaultFocusHighlightEnabled = false
        peca.onCreate(null)
        addView(peca, LayoutParams(-1, -1))
        // O ponto em que ele está fica em y 417, entre as rodas: com o desenho acima dele, o carro parecia fora da rua.
        d.por(this, carro, 440, 377, 120, 60)
        d.por(this, fonte, 640, 464, 340, 22, 1f)
        d.por(this, curva, 16, 16, 436, 214, 0f, 0f)
        d.por(this, BotaoGps(d, cores, R.drawable.gps_casa, "Painel") { acoes.sairDoGps() }, 876, 16, 108, 108, 1f)
        d.por(this, voz, 876, 142, 108, 108, 1f)
        d.por(this, terceiro, 876, 268, 108, 108, 1f)
        d.por(this, aviso, 16, 300, 412, 124, 0f)
        naVia.forEachIndexed { i, cartao -> d.por(this, cartao, 468, 16 + i * 92, 392, 84, 1f) }
        d.por(this, base, 142, 488, 842, 96)
        d.por(this, mira, 892, 384, 76, 76, 1f)
        d.por(this, zoom(R.drawable.mais, "Aproximar o mapa", true), 804, 384, 76, 76, 1f)
        d.por(this, zoom(R.drawable.menos, "Afastar o mapa", false), 716, 384, 76, 76, 1f)
        d.por(this, parada, 628, 384, 76, 76, 1f)
        d.por(this, camadas, 628, 384, 76, 76, 1f)
        d.por(this, musica.botao, 788, 284, MusicaGps.LADO, MusicaGps.LADO, 1f)
        sobreMapa = (1 until childCount).map(::getChildAt)
        d.por(this, musica.cartao, 568, 266, 416, 198, 1f)
        addView(folha, LayoutParams(-1, -1))
        sessao.aoDefinir = acoes::abrirAjustesGps
        peca.getMapAsync(::prepararMapa)
    }

    /** A central só manda um dedo: lá, a pinça não existe. */
    private fun zoom(icone: Int, nome: String, mais: Boolean) = redondo(icone, nome) {
        if (seguindo) camera.aproximar(mais) else mapaPronto?.let { m ->
            val alvo = CameraGps.dentro(m.cameraPosition.zoom + if (mais) CameraGps.PASSO_ZOOM else -CameraGps.PASSO_ZOOM)
            m.cameraPosition = CameraPosition.Builder(m.cameraPosition).zoom(alvo).build()
        }
    }

    private fun redondo(icone: Int, nome: String, aoTocar: () -> Unit) = d.icone(icone, nome, 44, 44).apply {
        scaleType = ImageView.ScaleType.CENTER_INSIDE
        val borda = d.px(16)
        setPadding(borda, borda, borda, borda)
        background = d.placaToque(cores, 38)
        setOnClickListener { aoTocar() }
    }

    /** Depois de um engasgo da central, nada se mexe além do mapa. */
    private val anima get() = CarroAtual.animado && quadrosPorSegundo() == RitmoMapa.NORMAL

    private fun prepararMapa(m: MapLibreMap) {
        mapaPronto = m
        m.addOnMoveListener(object : MapLibreMap.OnMoveListener {
            override fun onMoveBegin(detector: MoveGestureDetector) = soltarDoCarro()
            override fun onMove(detector: MoveGestureDetector) = Unit
            override fun onMoveEnd(detector: MoveGestureDetector) = Unit
        })
        m.addOnScaleListener(object : MapLibreMap.OnScaleListener {
            override fun onScaleBegin(detector: StandardScaleGestureDetector) = soltarDoCarro()
            override fun onScale(detector: StandardScaleGestureDetector) = Unit
            override fun onScaleEnd(detector: StandardScaleGestureDetector) = Unit
        })
        m.addOnMapClickListener(::tocarNoMapa)
        m.addOnMapLongClickListener(::segurarNoMapa)
        m.setMinZoomPreference(CameraGps.dentro(0.0))
        m.setMaxZoomPreference(CameraGps.dentro(99.0))
        m.setStyle(Style.Builder().fromJson(EstiloMapa.json(arquivo, cores.claro, d.tema.destaque, d.tema.texto, cores.placa)).withImage(EstiloMapa.CHEGADA, alfinete())
            .withImage(EstiloMapa.RADAR, figura(R.drawable.gps_radar, 44)).withImage(EstiloMapa.LOMBADA, figura(R.drawable.gps_lombada, 38))
            .apply { for (t in TipoNoMapa.entries) withImage(t.imagem, icone(t)) }) {
            avisosNoMapa = null
            estilo = it
            lugaresNoMapa = emptySet()
            pontoNoMapa = null
            camera.recomecar()
            linhaDe = null
            atualizar()
        }
    }

    private val laco = object : Runnable {
        private var ultimaTela = 0L
        override fun run() {
            if (!ativa) return
            val agora = SystemClock.elapsedRealtime()
            val quadros = quadrosPorSegundo()
            if (agora - ultimaTela >= TELA_MS) {
                ultimaTela = agora
                sessao.passo()
                atualizar()
            }
            moverMapa(agora, quadros)
            postDelayed(this, 1000L / quadros)
        }
    }

    fun ligar() {
        if (ativa) return
        ativa = true
        peca.onStart()
        peca.onResume()
        camera.recomecar()
        repintura.recomecar(SystemClock.elapsedRealtime())
        laco.run()
    }

    fun desligar() {
        if (!ativa) return
        ativa = false
        removeCallbacks(laco)
        if (fala.ouvindo) {
            fala.cancelar()
            sessao.falhou("Não entendi")
        }
        peca.onPause()
        peca.onStop()
    }

    /** A tela vai ser desmontada: o mapa guarda memória fora do alcance do coletor. */
    override fun onDetachedFromWindow() {
        desligar()
        estilo = null
        mapaPronto = null
        super.onDetachedFromWindow()
        peca.onDestroy()
    }

    override fun dispatchTouchEvent(evento: MotionEvent): Boolean {
        tocadoEm = SystemClock.elapsedRealtime()
        if (musicaAberta && evento.actionMasked == MotionEvent.ACTION_DOWN && !dentro(musica.cartao, evento)) {
            musicaAberta = false
            atualizar()
        }
        dedo.antesDe(evento)
        return super.dispatchTouchEvent(evento).also { dedo.depoisDe(evento) }
    }

    private val dedo = DedoNaVista(this, ::atualizar)

    private fun dentro(peca: View, evento: MotionEvent) =
        evento.x >= peca.left && evento.x < peca.right && evento.y >= peca.top && evento.y < peca.bottom

    private fun soltarDoCarro() {
        if (sessao.tela != TelaGps.MAPA) return
        seguindo = false
        atualizar()
    }

    private fun seguir() {
        seguindo = true
        camera.recomecar()
        atualizar()
    }

    private fun tocarNoTerceiro() {
        if (sessao.emRota) sessao.verRota() else sessao.abrirDestino()
        atualizar()
    }

    /** Um passo para trás dentro do GPS; falso quando já se está no mapa. */
    fun voltar(): Boolean {
        if (sessao.tela == TelaGps.MAPA) return false
        sessao.fecharFolha()
        atualizar()
        return true
    }

    private val repintura = Repintura()

    private fun moverMapa(agora: Long, quadros: Int) {
        val m = mapaPronto ?: return
        val s = estilo ?: return
        if (quadros != quadrosEmUso) {
            quadrosEmUso = quadros
            peca.setMaximumFps(quadros)
        }
        if (repintura.hora(agora, (Ligacoes.daFaixa() != null) to Mensagens.pendentes.size)) m.triggerRepaint()
        if (sessao.tela != TelaGps.MAPA) return
        s.marcarPonto()
        s.marcarAvisos()
        val posicao = sessao.noMapa ?: return
        val nav = sessao.navegador
        porCarro(m, posicao.lugar)
        if (!seguindo) return desenharRota(s, nav, nav?.metros ?: 0.0)
        val quadro = camera.passo(agora, posicao, nav) ?: return
        m.cameraPosition = CameraPosition.Builder().target(LatLng(quadro.lugar.latitude, quadro.lugar.longitude)).bearing(quadro.rumo)
            .zoom(quadro.zoom).tilt(INCLINADO).padding(0.0, d.px(FOLGA_DO_ALTO).toDouble(), 0.0, 0.0).build()
        desenharRota(s, nav, (camera.naRota ?: 0.0) + CameraGps.sobOCarro(quadro.zoom))
    }

    /** Seguindo, o carro fica parado e o mapa corre; com o mapa solto, ele acompanha o ponto do mapa em que está. */
    private fun porCarro(m: MapLibreMap, onde: Lugar) {
        if (seguindo) {
            carro.translationX = 0f
            carro.translationY = 0f
            return
        }
        val naTela = m.projection.toScreenLocation(LatLng(onde.latitude, onde.longitude))
        carro.translationX = naTela.x - peca.width / 2f
        // O ponto que o mapa segue fica no meio da área abaixo da folga do alto.
        carro.translationY = naTela.y - (peca.height + d.px(FOLGA_DO_ALTO)) / 2f
    }

    /** A linha começa em [metros], cortada de 8 em 8: refazê-la a cada desenho pesaria. */
    private fun desenharRota(s: Style, nav: Navegador?, metros: Double) {
        val rota = nav?.rota.takeIf { nav?.fase != Fase.CHEGOU }
        val paradas = if (rota == null) emptyList() else nav?.metrosDasParadas.orEmpty()
        if (rota === linhaDe && paradas == paradasNoMapa && abs(metros - linhaEm) < 8) return
        linhaDe = rota
        linhaEm = metros
        s.rota(rota, metros, emptyList())
        s.pontos(null, rota, paradas)
    }

    private fun Style.rota(rota: Rota?, metros: Double, outras: List<Rota>) {
        fonte(EstiloMapa.ROTA, if (rota == null) emptyList() else listOf(rota.caminho.parte(metros, rota.caminho.total) to null))
        fonte(EstiloMapa.LENTO, rota?.lentos.orEmpty().filter { it.ate > metros }.map { rota!!.caminho.parte(maxOf(metros, it.de), it.ate) to if (it.parado) EstiloMapa.COR_PARADO else EstiloMapa.COR_LENTO })
        fonte(EstiloMapa.OUTRA, outras.map { it.caminho.pontos to null })
    }

    /** A bandeira no fim da rota e, só ao escolher o caminho, de onde se sai: em viagem, quem marca isso é o carro. */
    private var paradasNoMapa = emptyList<Double>()

    private fun Style.pontos(partida: Lugar?, rota: Rota?, paradas: List<Double>) {
        paradasNoMapa = paradas
        getSourceAs<GeoJsonSource>(EstiloMapa.PARADAS)?.setGeoJson(EstiloMapa.paradas(if (rota == null) emptyList() else paradas.map(rota.caminho::em)))
        getSourceAs<GeoJsonSource>(EstiloMapa.PARTIDA)?.setGeoJson(EstiloMapa.ponto(partida))
        getSourceAs<GeoJsonSource>(EstiloMapa.CHEGADA)?.setGeoJson(EstiloMapa.ponto(rota?.caminho?.pontos?.last() ?: pontoSegurado()))
    }

    /** Os lugares da legenda, só sem rota: em viagem o mapa fica limpo. */
    private fun mostrarLugares(sim: Boolean) {
        val quais = if (sim) legenda.quais else emptySet()
        val camada = estilo?.getLayerAs<SymbolLayer>(EstiloMapa.LUGARES) ?: return
        if (quais == lugaresNoMapa) return
        lugaresNoMapa = quais
        if (quais.isNotEmpty()) camada.setFilter(Expression.raw(EstiloMapa.quais(quais)))
        camada.setProperties(PropertyFactory.visibility(if (quais.isEmpty()) Property.NONE else Property.VISIBLE))
    }

    /** O dedo é maior que o ícone: vale o mais perto do toque, até [DEDO] dele. */
    private fun tocarNoMapa(onde: LatLng): Boolean {
        val m = mapaPronto ?: return false
        if (sessao.tela != TelaGps.MAPA || lugaresNoMapa.isEmpty()) return false
        val toque = m.projection.toScreenLocation(onde)
        val folga = d.px(DEDO).toFloat()
        val perto = m.queryRenderedFeatures(RectF(toque.x - folga, toque.y - folga, toque.x + folga, toque.y + folga), EstiloMapa.LUGARES).mapNotNull { f ->
            val nome = if (f.hasNonNullValueForProperty("name")) f.getStringProperty("name") else null
            val tipo = TipoNoMapa.de(f.getStringProperty("kind"), nome) ?: return@mapNotNull null
            val ponto = f.geometry() as? Point ?: return@mapNotNull null
            LugarNoMapa(tipo, nome ?: tipo.um, Lugar(ponto.latitude(), ponto.longitude()))
        }.minByOrNull { l -> m.projection.toScreenLocation(LatLng(l.lugar.latitude, l.lugar.longitude)).let { hypot(it.x - toque.x, it.y - toque.y) } }
        sessao.tocar(perto)
        atualizar()
        return perto != null
    }

    /** Segurar o dedo escolhe aquele ponto, com o nome da rua dele: serve ao que a busca não tem ou põe no lugar errado. */
    private fun segurarNoMapa(onde: LatLng): Boolean {
        val m = mapaPronto ?: return false
        // Ao chegar, o cartão da chegada esconderia o do ponto; sem posição, não há de onde sair.
        if (sessao.tela != TelaGps.MAPA || sessao.navegador != null || sessao.posicao == null) return false
        val toque = m.projection.toScreenLocation(onde)
        val rua = listOf(16, 60).firstNotNullOfOrNull { medida ->
            val folga = d.px(medida).toFloat()
            m.queryRenderedFeatures(RectF(toque.x - folga, toque.y - folga, toque.x + folga, toque.y + folga), "rua", "avenida")
                .firstNotNullOfOrNull { f -> if (f.hasNonNullValueForProperty("name")) f.getStringProperty("name") else null }
        }
        sessao.tocar(LugarNoMapa(null, rua ?: "Este ponto", Lugar(onde.latitude, onde.longitude)))
        atualizar()
        return true
    }

    /** O alfinete no ponto em que a pessoa segurou o dedo. */
    private var pontoNoMapa: Lugar? = null
    private fun pontoSegurado() = sessao.tocado?.takeIf { it.tipo == null }?.lugar

    private fun Style.marcarPonto() {
        val ponto = pontoSegurado()
        if (ponto == pontoNoMapa) return
        pontoNoMapa = ponto
        getSourceAs<GeoJsonSource>(EstiloMapa.CHEGADA)?.setGeoJson(EstiloMapa.ponto(ponto))
    }

    private fun montarLegenda() {
        titulo("O que mostrar no mapa")
        fecharFolha()
        for ((i, tipo) in TipoNoMapa.entries.withIndex()) {
            val marcado = tipo in legenda.quais
            val caixa = CaixaGps(d, cores, tipo.icone, tipo.nome, if (marcado) "aparece" else "escondido", principal = marcado, tamanhoIcone = 44) {
                legenda.alternar(tipo)
                atualizar()
            }
            d.por(folha, caixa, 28 + i % 3 * 319, 128 + i / 3 * 118, 305, 104)
        }
        d.por(folha, d.texto(27, 500, d.tema.apoio).apply { text = "Só aparecem sem rota e com o mapa aproximado." }, 142, 500, 830, 40)
    }

    private fun imagem(medida: Int): Bitmap {
        val lado = d.px(medida)
        // O mapa mede em pontos do desenho, e é a densidade que diz a ele quantos pixels da imagem cabem em cada um.
        return Bitmap.createBitmap(lado, lado, Bitmap.Config.ARGB_8888).apply { density = 160 * lado / medida }
    }

    private fun icone(tipo: TipoNoMapa) = imagem(48).also { desenho ->
        val tela = Canvas(desenho)
        val meio = desenho.width / 2f
        val tinta = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
        tela.drawCircle(meio, meio, meio, tinta)
        tela.drawCircle(meio, meio, meio - d.px(3), tinta.apply { color = tipo.cor })
        val borda = d.px(12)
        context.getDrawable(tipo.icone)?.apply {
            setBounds(borda, borda, desenho.width - borda, desenho.height - borda)
            draw(tela)
        }
    }

    private fun figura(qual: Int, medida: Int) = imagem(medida).also { desenho ->
        context.getDrawable(qual)?.apply {
            setBounds(0, 0, desenho.width, desenho.height)
            draw(Canvas(desenho))
        }
    }

    private var avisosNoMapa: Any? = null

    /** Em rota, só os do caminho; sem ela, todos. */
    private fun Style.marcarAvisos() {
        val quais: Any = if (sessao.emRota) sessao.avisosDaRota() else sessao.avisos
        if (quais === avisosNoMapa) return
        avisosNoMapa = quais
        getSourceAs<GeoJsonSource>(EstiloMapa.AVISOS)?.setGeoJson(EstiloMapa.avisos(if (sessao.emRota) sessao.avisosDaRota().map { it.second } else sessao.avisos))
    }

    private fun alfinete(): Bitmap {
        val desenho = imagem(72)
        val lado = desenho.width
        val tela = Canvas(desenho)
        for ((figura, cor) in listOf(R.drawable.gps_alfinete to d.tema.texto, R.drawable.gps_bandeira to cores.placa)) {
            context.getDrawable(figura)?.mutate()?.apply {
                setTint(cor)
                setBounds(0, 0, lado, lado)
                draw(tela)
            }
        }
        return desenho
    }

    private fun Style.fonte(nome: String, linhas: List<Pair<List<Lugar>, String?>>) = getSourceAs<GeoJsonSource>(nome)?.setGeoJson(EstiloMapa.linhas(linhas))

    /** Textos e peças; só mexe no que mudou. */
    fun atualizar() {
        val agora = SystemClock.elapsedRealtime()
        val nav = sessao.navegador
        val posicao = sessao.posicao
        val velocidade = RegrasVelocidade.kmh(posicao?.velocidade, agora - (posicao?.quando ?: 0))
        val noMapa = sessao.tela == TelaGps.MAPA
        if (!seguindo && noMapa && (velocidade ?: 0) > 0 && agora - tocadoEm >= SOLTO_MS) seguir()

        val chegou = nav?.fase == Fase.CHEGOU
        val emRota = nav != null && !chegou
        curva.visivel(noMapa && emRota)
        for (outra in sobreMapa) if (outra !== curva && outra !== aviso && outra !== carro && outra !in naVia) outra.visivel(noMapa)
        fonte.visivel(noMapa || sessao.tela == TelaGps.CAMINHOS)
        val comHere = if (noMapa) nav?.rota?.transito == true else sessao.caminhos.any { it.transito }
        fonte.mostrar(if (comHere) "© OpenStreetMap · HERE" else "© OpenStreetMap")
        // Embaixo do botão Encerrar, que a cobriria: o crédito do mapa tem de estar à vista.
        fonte.translationY = if (sessao.tela == TelaGps.CAMINHOS && sessao.emRota) d.px(114).toFloat() else 0f
        parada.visivel(noMapa && sessao.cabeNovaParada)
        camadas.visivel(noMapa && !emRota)
        if (!noMapa || agora - tocadoEm >= MusicaGps.RECOLHER_MS) musicaAberta = false
        musica.atualizar(musicaAberta)
        mostrarLugares(noMapa && !emRota)
        carro.visivel(noMapa && posicao != null)
        val perdido = nav?.fase == Fase.SEM_SINAL || posicao != null && agora - posicao.quando >= Navegador.SEM_SINAL_MS
        carro.alpha = if (perdido) 0.55f else 1f
        if (miraSeguindo != seguindo) {
            miraSeguindo = seguindo
            mira.background = if (seguindo) d.placaToque(cores, 38) else d.toque(d.tema.destaque, 38)
            mira.imageTintList = ColorStateList.valueOf(if (seguindo) d.tema.texto else d.tema.sobreDestaque)
        }
        voz.mudar(if (acoes.mudo) R.drawable.gps_mudo else R.drawable.gps_voz, if (acoes.mudo) "Mudo" else "Voz")
        terceiro.mudar(if (emRota) R.drawable.gps_rota else R.drawable.gps_lupa, if (emRota) "Rota" else "Destino")

        if (nav != null && emRota) mostrarCurva(nav, agora)
        val limite = sessao.limite()
        base.atualizar(
            velocidade?.toString() ?: "–",
            if (nav == null || chegou) null else Triple(
                TextosGps.minutos(nav.segundos).toString(), TextosGps.quilometros(nav.restante),
                hora.format(Date(System.currentTimeMillis() + (nav.segundos * 1000).toLong())),
            ),
            limite, RegrasAvisos.passou(velocidade, limite),
        )
        val aFrente = if (noMapa) sessao.avisosAFrente() else emptyList()
        naVia.forEachIndexed { i, cartao -> cartao.mostrar(aFrente.getOrNull(i)) }
        val larguraDaBase = if (nav == null || chegou) LayoutParams.WRAP_CONTENT else d.px(BaseGps.LARGURA)
        if (base.layoutParams.width != larguraDaBase) base.layoutParams = base.layoutParams.apply { width = larguraDaBase }

        mostrarAviso(noMapa, nav, posicao, agora)
        montarFolha()
    }

    private fun mostrarCurva(nav: Navegador, agora: Long) {
        val proxima = nav.curva(agora)
        when {
            proxima != null -> curva.mostrar(proxima.first, proxima.second, nav.proximas.second, (if (proxima.first.giro == Giro.PARADA) nav.alvo else nav.destino).nome, anima)
            nav.fase == Fase.RECALCULANDO -> curva.avisar("Recalculando", null)
            nav.fase == Fase.SEM_ROTA -> curva.avisar("Sem rota daqui", "Siga até uma rua do mapa")
            nav.fase == Fase.SEM_SINAL -> curva.semSinal(anima)
        }
    }

    private fun mostrarAviso(noMapa: Boolean, nav: Navegador?, posicao: Posicao?, agora: Long) {
        val falta = acoes.semLocalizacao
        when {
            !noMapa -> aviso.sair(false)
            falta != null -> aviso.mostrar("Localização desligada", falta, "Ligar", anima) { acoes.ligarLocalizacao() }
            nav?.fase == Fase.CHEGOU -> aviso.mostrar("Você chegou", TextosGps.chegou(nav.destino.nome, nav.lado()), "Fechar", anima, AvisoGps.Figura.BANDEIRA) {
                sessao.encerrar()
                atualizar()
            }
            nav?.parada != null -> aviso.mostrar("Você chegou à parada", TextosGps.chegou(nav.parada?.nome.orEmpty(), nav.lado()), null, anima, AvisoGps.Figura.BANDEIRA)
            sessao.oferta != null -> sessao.oferta?.let { o ->
                aviso.mostrar("Outro caminho livre", "chega ${o.minutosAntes} min antes", "Trocar", anima) {
                    sessao.trocar()
                    atualizar()
                }
            }
            nav != null && sessao.aviso != null -> sessao.aviso?.let { aviso.mostrar(it.titulo, it.detalhe, null, anima) }
            nav == null && sessao.tocado != null -> sessao.tocado?.let {
                aviso.mostrar(it.nome, it.detalhe(posicao?.lugar), "Ir", anima) {
                    sessao.irAoTocado()
                    atualizar()
                }
            }
            nav == null && sessao.retomando != null -> aviso.mostrar("Voltando à rota", "O destino é o mesmo de antes", null, anima)
            nav == null && (posicao == null || agora - posicao.quando >= Navegador.SEM_SINAL_MS) ->
                aviso.mostrar("Sem sinal de GPS", if (posicao == null) "Procurando o carro" else "Esta é a última posição", null, anima, AvisoGps.Figura.SATELITE)
            else -> aviso.sair(anima)
        }
    }

    // As telas de escolha.

    private fun montarFolha() {
        if (sessao.tela != TelaGps.OUVINDO) fala.cancelar() else onda.forEachIndexed { i, barra -> barra.scaleY = 0.25f + fala.volume * FORMA[i] }
        conferirTeclado()
        val chave: Any = when (sessao.tela) {
            TelaGps.MAPA, TelaGps.DIGITANDO -> sessao.tela
            TelaGps.DESTINO -> listOf(sessao.tela, sessao.pondoParada, sessao.minutos.toMap(), soParado())
            TelaGps.OUVINDO -> listOf(sessao.tela, sessao.ouvido, sessao.recado)
            TelaGps.ACHADOS -> listOf(sessao.tela, sessao.pondoParada, sessao.achados, sessao.buscando, sessao.recado)
            TelaGps.LEGENDA -> listOf(sessao.tela, legenda.quais)
            TelaGps.CAMINHOS -> listOf(sessao.escolha, sessao.paradasEscolhidas, paradaTocada, sessao.caminhos, sessao.marcado, sessao.semCaminho, sessao.posicao == null)
        }
        if (chave == folhaMontada) {
            // Remontada a cada conta que chega, a lista voltaria ao começo.
            if (sessao.tela == TelaGps.ACHADOS) mostrarMinutos()
            return
        }
        // Os minutos de cada lugar chegam um a um, e cada um refaz a folha.
        if (dedo.tocando) return
        folhaMontada = chave
        teclado?.fechar()
        teclado = null
        onda = emptyList()
        folha.removeAllViews()
        val inteira = sessao.tela != TelaGps.MAPA && sessao.tela != TelaGps.CAMINHOS
        folha.isClickable = inteira
        // Lisa: no degradê do tema, os botões de baixo ficavam da cor do fundo.
        folha.background = if (inteira) ColorDrawable(cores.placa) else null
        when (sessao.tela) {
            TelaGps.MAPA -> if (mapaDeCima) {
                mapaDeCima = false
                linhaDe = this
                seguir()
            }
            TelaGps.DESTINO -> montarDestino()
            TelaGps.OUVINDO -> montarOuvindo()
            TelaGps.DIGITANDO -> montarTeclado()
            TelaGps.ACHADOS -> montarAchados()
            TelaGps.CAMINHOS -> montarCaminhos()
            TelaGps.LEGENDA -> montarLegenda()
        }
    }

    /** O mapa mostra os caminhos inteiros, e não o carro. */
    private var mapaDeCima = false
    private val fala = FalaGps(context, { sessao.ouviu(it); atualizar() }) { texto ->
        if (sessao.tela == TelaGps.OUVINDO) {
            if (texto == null) sessao.falhou("Não entendi") else sessao.procurar(texto)
            atualizar()
        }
    }
    private var onda: List<View> = emptyList()

    private fun falar() {
        sessao.ouvir()
        if (acoes.temMicrofone) fala.ouvir() else acoes.pedirMicrofone()
        atualizar()
    }

    /** O que a pessoa respondeu ao Android. */
    fun microfone(permitido: Boolean) {
        if (sessao.tela != TelaGps.OUVINDO) return
        if (permitido) fala.ouvir() else sessao.falhou(SEM_MICROFONE)
        atualizar()
    }

    private fun montarOuvindo() {
        titulo("Fale o lugar")
        fecharFolha()
        val recado = sessao.recado
        if (recado == null) {
            onda = FORMA.mapIndexed { i, _ ->
                View(context).apply { background = d.forma(d.tema.destaque, 7) }.also { d.por(folha, it, 415 + i * 26, 170, 14, 110) }
            }
            val texto = if (sessao.ouvido.isEmpty()) "Ouvindo" else "“${sessao.ouvido}”"
            d.por(folha, d.linhasJuntas(d.texto(44, 600, alinhar = Gravity.CENTER), 44, 52, 2).apply { text = texto }, 40, 300, 920, 116)
            d.por(folha, CaixaGps(d, cores, null, "Cancelar", null, centro = true) { sessao.abrirDestino(); atualizar() }, 340, 430, 320, 104)
        } else {
            mostrarRecado(recado)
            if (recado != SEM_MICROFONE) falarDeNovo(340, 430, 320)
        }
    }

    private fun mostrarRecado(recado: String) =
        d.por(folha, d.linhasJuntas(d.texto(44, 600, alinhar = Gravity.CENTER), 44, 52, 3).apply { text = recado }, 60, 190, 880, 170)

    private fun falarDeNovo(x: Int, y: Int, w: Int, h: Int = 104) = d.por(folha, CaixaGps(d, cores, null, "Falar de novo", null, centro = true) { falar() }, x, y, w, h)

    private fun montarAchados() {
        titulo(if (sessao.achados.isEmpty()) (if (sessao.pondoParada) "Parar onde?" else "Para onde?") else "Qual destes?")
        fecharFolha()
        when {
            sessao.buscando -> mostrarRecado("Procurando")
            sessao.recado != null -> mostrarRecado(sessao.recado.orEmpty())
        }
        val linhas = FrameLayout(context)
        // Até três terminam acima do botão da central; mais que isso, a lista fica ao lado dele.
        val x = if (sessao.achados.size > 3) 142 else 28
        linhasAchadas = sessao.achados.mapIndexed { i, a ->
            a.codigo to CaixaGps(d, cores, null, a.nome, a.detalhe, principal = i == 0, direita = "") { sessao.escolher(a); atualizar() }
                .also { d.por(linhas, it, 0, i * 106, 984 - x, 94) }
        }
        mostrarMinutos()
        // Até o fim da tela, ao lado do botão da central: o quinto aparece só com o nome, e é o sinal de que a lista rola.
        val rola = sessao.achados.size > 4
        if (sessao.achados.isNotEmpty()) {
            val lista = ScrollView(context).apply {
                isVerticalScrollBarEnabled = rola
                isScrollbarFadingEnabled = false
                scrollBarStyle = View.SCROLLBARS_OUTSIDE_OVERLAY
                if (Build.VERSION.SDK_INT >= 29) verticalScrollbarThumbDrawable = d.forma(d.tema.apoio, 3)
                scrollBarSize = d.px(6)
                clipToPadding = false
                addView(linhas)
            }
            linhas.setPadding(0, 0, 0, d.px(16))
            d.por(folha, lista, x, 128, 1000 - x, 472)
        }
        if (sessao.achados.isNotEmpty()) falarDeNovo(590, 16, 270, 96) else if (!sessao.buscando) falarDeNovo(340, 430, 320)
        sessao.semHere?.let { d.por(folha, d.texto(24, 500, d.tema.apoio).apply { text = "$it · só o mapa" }, 28, 80, 550, 36) }
    }

    private var linhasAchadas: List<Pair<String, CaixaGps>> = emptyList()

    private fun mostrarMinutos() = linhasAchadas.forEach { (codigo, linha) ->
        linha.mudarDireita(
            sessao.minutosDosAchados[codigo]?.let { "$it min" }.orEmpty(),
            sessao.metrosDosAchados[codigo]?.let { TextosGps.distancia(it).let { (n, u) -> "$n $u" } }.orEmpty(),
        )
    }

    private var teclado: TecladoGps? = null
    private var rascunho = ""
    private var soParadoAte = 0L
    private fun soParado() = SystemClock.elapsedRealtime() < soParadoAte
    private fun podeDigitar() = RegrasLugares.podeDigitar(sessao.posicao, SystemClock.elapsedRealtime())

    private fun digitar() {
        if (podeDigitar()) sessao.digitar() else soParadoAte = SystemClock.elapsedRealtime() + RECADO_MS
        atualizar()
    }

    /** O carro começou a andar com o teclado aberto: ele fecha, e o texto fica para quando parar. */
    private fun conferirTeclado() {
        if (sessao.tela != TelaGps.DIGITANDO || podeDigitar()) return
        rascunho = teclado?.texto ?: rascunho
        soParadoAte = SystemClock.elapsedRealtime() + RECADO_MS
        sessao.abrirDestino()
    }

    private fun montarTeclado() {
        val novo = TecladoGps(d, cores, "Digite o lugar", rascunho) { texto ->
            rascunho = ""
            if (texto.isNullOrBlank()) sessao.abrirDestino() else sessao.procurar(texto)
            atualizar()
        }
        teclado = novo
        folha.addView(novo, LayoutParams(-1, -1))
        novo.abrir()
    }

    private fun fecharFolha() = d.por(
        folha, CaixaGps(d, cores, R.drawable.gps_fechar, "", null, centro = true, tamanhoIcone = 52) { voltar() }.apply { contentDescription = "Fechar" },
        876, 16, 108, 96,
    )

    private fun titulo(texto: String, tamanho: Int = 44, largura: Int = 830) = d.por(folha, d.texto(tamanho, 700).apply { text = texto }, 28, 18, largura, 60)

    private fun montarDestino() {
        titulo(if (sessao.pondoParada) "Parar onde?" else "Para onde?")
        fecharFolha()
        fun lugar(salvo: LugarSalvo?, nome: String, icone: Int, x: Int, y: Int, w: Int, h: Int) {
            val grande = h == 150
            val minutos = salvo?.let { sessao.minutos[it] }
            val detalhe = if (salvo == null) "Toque para definir" else minutos?.let { "${it.valor} min" + if (it.lento) ", lento" else "" } ?: " "
            val comIcone = w >= 300
            val cabe = grande || comIcone && d.texto(32, 600).paint.measureText(nome) <= d.px(w - 104)
            d.por(
                folha,
                CaixaGps(d, cores, icone.takeIf { comIcone }, nome, detalhe, grande = grande, tamanhoIcone = if (grande) 64 else 48, estreita = !cabe, largura = w) {
                    if (salvo == null) acoes.abrirAjustesGps() else {
                        sessao.usar(salvo)
                        atualizar()
                    }
                }.apply {
                    if (salvo == null) apertarDetalhe()
                    if (minutos?.lento == true) mudarDetalhe(detalhe, cores.lento)
                },
                x, y, w, h,
            )
        }
        lugar(sessao.lugares.em(Vaga.CASA), "Casa", Vaga.CASA.icone, 28, 128, 330, 150)
        lugar(sessao.lugares.em(Vaga.TRABALHO), "Trabalho", Vaga.TRABALHO.icone, 374, 128, 330, 150)
        // Favorito ou recente que não existe não aparece.
        val outros = listOf(Vaga.FAVORITO_1, Vaga.FAVORITO_2).mapNotNull { v -> sessao.lugares.em(v)?.let { it to v.icone } } +
            sessao.lugares.recentes.take(2).map { it to R.drawable.gps_hora }
        // O lugar estreito, ao lado do botão da central, é o último a ser usado.
        val vagos = listOf(Triple(28, 294, 330), Triple(374, 294, 330), Triple(374, 414, 330), Triple(142, 414, 216))
        for ((o, onde) in outros.zip(vagos)) lugar(o.first, o.first.nome, o.second, onde.first, onde.second, onde.third, 104)
        d.por(folha, CaixaGps(d, cores, R.drawable.gps_microfone, "Falar", null, principal = true, centro = true, grande = true, tamanhoIcone = 112) { falar() }, 720, 128, 264, 270)
        val digitar = CaixaGps(d, cores, R.drawable.gps_teclado, "Digitar", "só parado") { digitar() }
        if (soParado()) digitar.mudarDetalhe("só parado", cores.lento)
        d.por(folha, digitar, 720, 414, 264, 104)
        if (soParado()) d.por(folha, d.texto(30, 600, cores.lento).apply { text = TecladoGps.SO_PARADO }, 300, 26, 560, 48)
    }

    private fun montarCaminhos() {
        val destino = sessao.escolha ?: return
        // No celular, mais largo que a central, a placa vai até a borda.
        folha.addView(View(context).apply { setBackgroundColor(cores.placa); isClickable = true }, LayoutParams(d.px(440) + d.lado, -1))
        folha.addView(View(context).apply { setBackgroundColor(cores.contorno) }, LayoutParams(d.px(2), -1).apply { leftMargin = d.px(440) + d.lado })
        val nome = d.texto(38, 700).apply { text = if (sessao.paradasEscolhidas.isEmpty()) destino.nome else "Rota com paradas" }
        // Nome que não cabe em uma linha fica menor, em duas.
        if (nome.paint.measureText(nome.text.toString()) > d.px(396)) {
            d.letra(nome, 28f)
            d.linhasJuntas(nome, 28, 33, 2)
        }
        d.por(folha, nome, 28, 12, 396, 72)
        fecharFolha()
        val rota = sessao.caminhos.firstOrNull()
        if (rota == null) {
            val texto = if (sessao.semCaminho) "Sem rota daqui" else if (sessao.posicao == null) "Esperando o sinal de GPS" else "Calculando"
            d.por(folha, d.texto(32, 600, d.tema.apoio).apply { text = texto }, 28, 110, 396, 48)
        } else {
            val quantos = sessao.caminhos.size
            if (sessao.paradasEscolhidas.isEmpty()) for ((i, um) in sessao.caminhos.withIndex()) {
                if (quantos == 3) d.por(folha, caminho(um, i, baixo = true), 16, 92 + i * 122, 408, 112) else d.por(folha, caminho(um, i, baixo = false), 16, 92 + i * 166, 408, 150)
            }
            d.por(
                folha, CaixaGps(d, cores, null, "Ir", null, principal = true, centro = true, grande = true) { sessao.ir(); atualizar() }, 142, 466, 282, 112,
            )
        }
        if (sessao.paradasEscolhidas.isNotEmpty()) montarParadas(destino, rota)
        if (sessao.emRota) d.por(folha, CaixaGps(d, cores, null, "Encerrar", null, centro = true) { sessao.encerrar(); atualizar() }, 704, 472, 280, 104)
        if (sessao.cabeParada) d.por(folha, CaixaGps(d, cores, null, "Parada", null, centro = true) { paradaTocada = null; sessao.porParada(); atualizar() }, 456, 472, 232, 104)
        estilo?.let { mostrarCaminhos(it) }
    }

    /** Um dos caminhos; [baixo] quando são três, e os detalhes dividem a linha dos minutos. */
    /** A parada em que a pessoa tocou: ao lado dela aparecem "Ir antes" e "Tirar". */
    private var paradaTocada: Int? = null

    /** O total e, embaixo, as paradas em ordem e o destino. */
    private fun montarParadas(destino: Destino, rota: Rota?) {
        if (rota != null) d.por(folha, d.texto(34, 700).apply { text = "${TextosGps.minutos(rota.segundos)} min · ${TextosGps.quilometros(rota.caminho.total)} km" }, 28, 92, 396, 46)
        val paradas = sessao.paradasEscolhidas
        for ((i, p) in paradas.withIndex()) {
            val y = 150 + i * 78
            d.por(folha, linhaDaParada("${i + 1}", p.nome, i == paradaTocada) { paradaTocada = if (paradaTocada == i) null else i; atualizar() }, 16, y, 408, 70)
            if (i != paradaTocada) continue
            fun mudar(como: () -> Unit) {
                paradaTocada = null
                como()
                atualizar()
            }
            d.por(folha, CaixaGps(d, cores, null, "Tirar", null, centro = true) { mudar { sessao.tirarParada(i) } }, 456, y - 10, 160, 90)
            if (i > 0) d.por(folha, CaixaGps(d, cores, null, "Ir antes", null, centro = true) { mudar { sessao.adiantarParada(i) } }, 632, y - 10, 200, 90)
        }
        d.por(folha, linhaDaParada(null, destino.nome, false, null), 16, 150 + paradas.size * 78, 408, 70)
    }

    private fun linhaDaParada(numero: String?, nome: String, marcada: Boolean, aoTocar: (() -> Unit)?) = FrameLayout(context).apply {
        val cor = if (marcada) d.tema.sobreDestaque else d.tema.texto
        background = if (aoTocar == null) null else d.toque(if (marcada) d.tema.destaque else cores.area, 14)
        contentDescription = if (numero == null) "Destino: $nome" else "Parada $numero: $nome"
        if (numero != null) d.por(this, d.texto(32, 700, cor, Gravity.CENTER).apply { text = numero }, 12, 12, 44, 46, 0f, 0f)
        else d.por(this, d.icone(R.drawable.giro_chegada, null, 38, 38), 15, 16, 38, 38, 0f, 0f)
        d.por(this, d.texto(30, 600, cor).apply { text = nome }, 68, 14, 326, 42, 0f, 0f)
        aoTocar?.let { acao -> setOnClickListener { acao() } }
    }

    private fun caminho(rota: Rota, qual: Int, baixo: Boolean) = FrameLayout(context).apply {
        val meu = qual == sessao.marcado
        background = d.toque(if (meu) d.tema.destaque else cores.area, 14)
        val cor = if (meu) d.tema.sobreDestaque else d.tema.texto
        val apoio = if (meu) d.tema.sobreDestaque else cores.apoio
        val minutos = "${TextosGps.minutos(rota.segundos)} min"
        val detalhe = listOfNotNull("${TextosGps.quilometros(rota.caminho.total)} km", rota.principal?.let(TextosGps::semAvenida)).joinToString(" · ")
        val transito = RegrasTransito.texto(rota)
        contentDescription = "$minutos, $detalhe, $transito"
        if (baixo) {
            d.por(this, d.texto(46, 700, cor).apply { text = minutos }, 22, 6, 150, 52, 0f, 0f)
            d.por(this, d.texto(23, 500, apoio, Gravity.END).apply { text = transito.removePrefix("sem dados de ").let { if (it == "trânsito") "" else it } }, 172, 20, 214, 30, 0f, 0f)
            d.por(this, d.texto(25, 500, apoio).apply { text = detalhe }, 22, 66, 370, 32, 0f, 0f)
        } else {
            d.por(this, d.texto(58, 700, cor).apply { text = minutos }, 22, 11, 370, 64, 0f, 0f)
            d.por(this, d.texto(25, 500, apoio).apply { text = detalhe }, 22, 75, 370, 30, 0f, 0f)
            d.por(this, d.texto(25, 500, apoio).apply { text = transito }, 22, 105, 370, 30, 0f, 0f)
        }
        setOnClickListener {
            sessao.marcar(qual)
            atualizar()
        }
    }

    /** O caminho inteiro, visto de cima, no espaço à direita das escolhas. */
    private fun mostrarCaminhos(s: Style) {
        val m = mapaPronto ?: return
        mapaDeCima = true
        val rotas = sessao.caminhos
        val marcada = rotas.getOrNull(sessao.marcado)
        s.rota(marcada, 0.0, rotas - listOfNotNull(marcada).toSet())
        s.pontos(marcada?.caminho?.pontos?.first(), marcada, marcada?.paradas.orEmpty())
        if (rotas.isEmpty()) return
        val limites = LatLngBounds.Builder().includes(rotas.flatMap { r -> r.caminho.pontos.map { LatLng(it.latitude, it.longitude) } }).build()
        // A folga da câmera fica guardada nela, e somaria com a deste enquadramento.
        m.cameraPosition = CameraPosition.Builder(m.cameraPosition).padding(0.0, 0.0, 0.0, 0.0).build()
        // Em rota, o botão Encerrar fica em cima do mapa e esconderia a chegada.
        val embaixo = d.px(if (sessao.emRota) 144 else 40)
        m.getCameraForLatLngBounds(limites, intArrayOf(d.px(480) + d.lado, d.px(40), d.px(140) + d.lado, embaixo), 0.0, 0.0)?.let { m.cameraPosition = it }
    }

    private companion object {
        const val TELA_MS = 250L
        const val SOLTO_MS = 15_000L
        const val RECADO_MS = 4_000L
        const val SEM_MICROFONE = "Sem o microfone. Permita em Ajustes > Permissões"

        /** A altura de cada barra da fala, no desenho. */
        val FORMA = listOf(0.36f, 0.73f, 1f, 0.64f, 0.91f, 0.45f, 0.27f)
        const val INCLINADO = 50.0
        const val DEDO = 36
        const val FOLGA_DO_ALTO = 235
    }
}
