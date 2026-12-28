package br.painelcentral

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock

/** O GPS em uso: a viagem vive aqui, e não na tela, que é refeita a cada troca de tema. Usar só na thread principal. */
@SuppressLint("StaticFieldLeak") // Só o contexto do aplicativo, que dura tanto quanto ele.
object Gps : LocationListener {
    private var contexto: Context? = null
    private var ligado = false
    lateinit var lugares: LugaresGuardados
        private set
    lateinit var dados: DadosGps
        private set

    /** Nula até os dados estarem no celular. */
    var sessao: SessaoGps? = null
        private set

    /** Última posição, mesmo sem os dados do mapa: salvar Casa não precisa deles. */
    var posicao: Posicao? = null
        private set
    var aoAcontecer: ((EventoGps) -> Unit)? = null

    lateinit var voz: VozGps
        private set

    /** A voz está calada por escolha da pessoa. */
    val mudo get() = voz.mudo

    fun preparar(qualquer: Context) {
        if (contexto != null) return
        val app = qualquer.applicationContext
        contexto = app
        lugares = LugaresGuardados(app)
        dados = DadosGps(app)
        voz = VozGps(app) { dados.pastaDaVoz() }
        voz.mudo = preferencias(app).getBoolean(MUDO, false)
    }

    /** Falso se faltam o mapa ou as rotas. */
    fun abrir(): Boolean {
        val app = contexto ?: return false
        val pasta = dados.pasta
        if (pasta == null || !dados.conferir().mapaERotas) return false
        if (sessao == null) {
            val rotas = RotasCelular.de(app, pasta).also { it.aquecer() }
            val here = ServicoHere(app)
            sessao = SessaoGps(RotasComTransito(rotas, here), BuscaComMapa(BuscaHere(here), NomesDoMapa(app)), lugares, agora = SystemClock::elapsedRealtime).also { nova ->
                nova.aoAcontecer = {
                    if (it == EventoGps.COMECOU || it == EventoGps.COMECOU_HERE) {
                        // Começada no celular, com o cabo já fora: não há cabo a esperar.
                        if (voltando) espera.retomando() else if (!Central.conectada) espera.esquecer()
                        voltando = false
                    }
                    aoAcontecer?.invoke(it)
                    if (nova.navegador != null) seguirRota()
                }
                // Sem o cabo, a voz fica calada; o fim da rota ela sempre precisa saber.
                nova.aoPassar = {
                    if (it == null || !espera.emPausa) {
                        val agora = SystemClock.elapsedRealtime()
                        voz.passo(it, agora)
                        voz.radar(nova.avisosAFrente().find { a -> a.aviso.tipo == TipoDeAviso.RADAR }, it, nova.posicao?.velocidade, agora)
                    }
                }
                AvisosDoMapa.ler(app) { lista -> nova.avisos = lista }
                nova.aoExpor = ::guardarSegredo
                nova.comMapa = { mapas.isNotEmpty() }
            }
        }
        return true
    }

    private val principal = Handler(Looper.getMainLooper())
    private val espera = EsperaCabo()
    private var servindo = false

    /** A próxima rota a começar é a de antes de o app se reiniciar. */
    private var voltando = false
    private var guardouEm = 0L
    private var paradasGuardadas = emptyList<Destino>()

    /** Telas que precisam da posição agora, e as que mostram lugares; a do celular e a da central existem ao mesmo tempo. */
    private val telas = mutableSetOf<Any>()
    private val mapas = mutableSetOf<Any>()
    private val listas = mutableSetOf<Any>()

    /** Chamar antes de a tela aparecer: [lugares] é a que mostra nomes de lugar sempre, e [mapa], só com uma folha aberta. */
    fun mostrar(quem: Any, mapa: Boolean, lugares: Boolean) {
        fun por(onde: MutableSet<Any>, sim: Boolean) = if (sim) onde.add(quem) else onde.remove(quem)
        por(telas, mapa || lugares)
        por(mapas, mapa)
        por(listas, lugares)
        guardarSegredo()
        ligarSePreciso()
    }

    private fun guardarSegredo() =
        DiagnosticoAoVivo.sigiloGps.mudar(SystemClock.uptimeMillis(), listas.isNotEmpty() || mapas.isNotEmpty() && sessao?.expoe == true)

    private fun ligarSePreciso() = if (telas.isNotEmpty() || emViagem) ligar() else desligar()

    /** Há uma rota em andamento, ou voltando. */
    val emViagem get() = sessao?.let { it.navegador != null || it.retomando != null } == true

    private val acompanhar = Runnable { seguirRota() }

    /** Enquanto há rota: mantém a localização e a voz, com qualquer app na frente, e espera o cabo que caiu. */
    private fun seguirRota() {
        principal.removeCallbacks(acompanhar)
        val app = contexto ?: return
        val s = sessao ?: return
        if (s.navegador != null) {
            val agora = SystemClock.elapsedRealtime()
            when (espera.passo(Central.conectada, agora)) {
                EsperaCabo.Passo.SEGUE -> {
                    s.passo()
                    // Parada cumprida é gravada na hora: o app reiniciado não pode voltar a ela.
                    if (agora - guardouEm >= GUARDAR_MS || s.navegador?.paradas.orEmpty() != paradasGuardadas) guardar(app, s, agora)
                }
                EsperaCabo.Passo.CAIU -> {
                    voz.calar()
                    guardar(app, s, agora)
                }
                EsperaCabo.Passo.ESPERA -> Unit
                EsperaCabo.Passo.ACABOU -> s.encerrar()
            }
        }
        if (s.navegador == null) {
            espera.esquecer()
            guardouEm = 0
            preferencias(app).edit().remove(VIAGEM).apply()
            if (servindo) ServicoGps.parar(app)
            servindo = false
            return ligarSePreciso()
        }
        if (!servindo) ServicoGps.iniciar(app)
        servindo = true
        ligar()
        principal.postDelayed(acompanhar, PASSO_MS)
    }

    private fun guardar(app: Context, s: SessaoGps, agora: Long) {
        guardouEm = agora
        val nav = s.navegador ?: return
        paradasGuardadas = nav.paradas
        val alvos = (nav.paradas + nav.destino).map(ViagemGuardada::alvo)
        preferencias(app).edit().putString(VIAGEM, ViagemGuardada(alvos, System.currentTimeMillis()).texto()).apply()
    }

    /** O painel acabou de abrir na central: verdadeiro se deve abrir já no GPS, na rota de antes. */
    fun retomar(): Boolean {
        val app = contexto ?: return false
        if (emViagem) return true
        val guardada = ViagemGuardada.ler(preferencias(app).getString(VIAGEM, null)) ?: return false
        preferencias(app).edit().remove(VIAGEM).apply()
        if (!guardada.vale(System.currentTimeMillis()) || !abrir()) return false
        voltando = true
        sessao?.retomar(guardada.alvos)
        return true
    }

    fun permitido() = contexto?.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    private fun ligar() {
        val gerente = contexto?.getSystemService(LocationManager::class.java) ?: return
        if (ligado || !permitido() || LocationManager.GPS_PROVIDER !in gerente.allProviders) return
        try {
            gerente.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, this, Looper.getMainLooper())
            ligado = true
        } catch (_: SecurityException) {
            // Permissão retirada entre a conferência e o pedido.
        }
    }

    private fun desligar() {
        contexto?.getSystemService(LocationManager::class.java)?.removeUpdates(this)
        ligado = false
    }

    override fun onLocationChanged(lida: Location) {
        val nova = Posicao(
            Lugar(lida.latitude, lida.longitude),
            if (lida.hasAccuracy()) lida.accuracy else Float.MAX_VALUE,
            if (lida.hasSpeed()) lida.speed else null,
            if (lida.hasBearing()) lida.bearing else null,
            lida.elapsedRealtimeNanos / 1_000_000,
        )
        posicao = nova
        if (espera.emPausa) seguirRota()
        // Com o cabo fora, andar a pé até a loja não é sair da rota; com o mapa aberto no celular, a pessoa o está seguindo.
        if (!espera.emPausa || mapas.isNotEmpty()) sessao?.chegou(nova)
        if (!emViagem) {
            voltando = false
            ligarSePreciso()
        }
    }

    fun alternarVoz() {
        voz.mudo = !mudo
        contexto?.let { preferencias(it).edit().putBoolean(MUDO, mudo).apply() }
    }

    private fun preferencias(contexto: Context) = contexto.getSharedPreferences("gps", Context.MODE_PRIVATE)
    private const val MUDO = "mudo"
    private const val VIAGEM = "viagem"
    private const val PASSO_MS = 500L
    private const val GUARDAR_MS = 30_000L

    // Antes do Android 11 estes métodos não têm corpo padrão, e faltar um derruba o app.
    override fun onProviderEnabled(provedor: String) = Unit
    override fun onProviderDisabled(provedor: String) = Unit

    @Deprecated("Chamado só até o Android 9")
    override fun onStatusChanged(provedor: String?, estado: Int, extras: Bundle?) = Unit
}
