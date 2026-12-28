package br.painelcentral

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.ActivityManager
import android.app.ActivityOptions
import android.app.AlertDialog
import android.app.PendingIntent
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.ClipboardManager
import android.content.Context
import android.content.DialogInterface
import android.content.Intent
import android.content.pm.PackageManager
import android.content.IntentFilter
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.hardware.display.DisplayManager
import android.hardware.usb.UsbManager
import android.media.projection.MediaProjectionConfig
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.CallLog
import android.provider.Settings
import android.telecom.TelecomManager
import android.util.TypedValue
import android.view.Display
import android.view.Gravity
import android.view.MotionEvent
import android.view.Surface
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import java.io.File
import kotlin.concurrent.thread

/** Sem central, a tela do celular volta a apagar sozinha. */
fun Activity.manterTelaLigada(ligada: Boolean) {
    val marca = WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
    if (ligada) window.addFlags(marca) else window.clearFlags(marca)
}

/**
 * Tela do painel na central: início, player e ajustes. Também abre o USB e pede a captura.
 * Com a tela virtual, o painel é a [TelaCentral], e esta vira só a superfície que recebe o toque da central.
 */
open class TelaPainel : Activity(), AcoesInicio, AcoesGps {
    /** Esta é a que aparece dentro da tela virtual. */
    protected open val naCentral get() = false
    private val soToque get() = !naCentral && Central.virtual != null
    private var eraSoToque = false
    private var eraLivre = false
    private var esperasPeloPedido = 0

    /** Tela inteira com o degradê; [area] é a parte livre de barras e do recorte da câmera. */
    private lateinit var raiz: FrameLayout
    private lateinit var area: FrameLayout
    private var vista = Vista.INICIO
    private var inicio: VistaInicio? = null
    private var player: VistaPlayer? = null
    private var ajustes: VistaAjustes? = null
    private var diagnostico: VistaDiagnostico? = null
    private var bluetooth: VistaBluetooth? = null
    private var mensagens: VistaMensagens? = null
    private var dividida: VistaDividida? = null
    private var gps: VistaGps? = null
    private var ajustesGps: VistaAjustesGps? = null

    /** App a pôr na tela do mapa assim que ela existir; nulo quando ele já está lá. */
    private var abrirNoMapa: Atalho? = null

    /** O app deixou a tela do mapa: quando ele cobrir o painel, a divisão se desfaz atrás dele. */
    private var mapaSaiu = false
    private val velocidade by lazy { Velocidade(this) }
    private val principal = Handler(Looper.getMainLooper())
    private var lembrete: AlertDialog? = null
    private var usbPedido = false
    private var conectadaAntes = false
    private var aviso: Aviso? = null

    private var vigiaDoMapa = VigiaDoMapa()

    /** Aberto no celular, o app sai da tela do mapa: a divisão ficaria com a última imagem dele, parada. */
    private fun vigiarMapa() {
        if (vista != Vista.DIVIDIDA || !TelaDividida.mapaNaTela) return
        val vigia = vigiaDoMapa
        thread(name = "vigia-mapa") {
            val comApp = Ajudante.mapaComApp()
            principal.post {
                if (vigia === vigiaDoMapa && vista == Vista.DIVIDIDA && !isDestroyed && vigia.saiu(comApp)) trocarVista(Vista.INICIO)
            }
        }
    }

    private val aCadaSegundo = object : Runnable {
        override fun run() {
            atualizar()
            vigiarMapa()
            principal.postDelayed(this, 1000)
        }
    }

    /**
     * Com o celular em pé, abrir o painel gira a tela. Um pedido de captura aberto no meio do giro é
     * cancelado pelo Android; por isso espera a tela deitar e o painel ter o foco.
     */
    private val pedirDepoisDoGiro = object : Runnable {
        override fun run() {
            if (soToque || !RegrasPainel.pedirCapturaSozinho(Central.conectada, ServicoEspelho.ativo, capturaPedida)) return
            // Só depois do pedido da central se sabe se a imagem virá da tela virtual, que dispensa autorização.
            // O cabo derruba o ajudante, e o app o religa nesse meio-tempo: começar pela captura faria a imagem piscar.
            val viraVirtual = Ajudante.vivo || querTelaVirtual && Religador.autorizado(this@TelaPainel)
            if (Central.pedido == null && viraVirtual && esperasPeloPedido++ < ESPERAS_PELO_PEDIDO) {
                principal.postDelayed(this, ESPERA_GIRO_MS)
                return
            }
            val deitada = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
            if (deitada && hasWindowFocus()) pedirCaptura() else principal.postDelayed(this, ESPERA_GIRO_MS)
        }
    }

    private val permissaoUsb = object : BroadcastReceiver() {
        override fun onReceive(contexto: Context, intent: Intent) {
            // Recusado, não insiste: recolocar o cabo pede de novo.
            if (intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)) {
                procurarCentral()
            } else {
                Registro.anotar("Acesso ao USB recusado")
            }
        }
    }

    override fun onCreate(estado: Bundle?) {
        super.onCreate(estado)
        if (estado == null) anexada = intent.action == UsbManager.ACTION_USB_ACCESSORY_ATTACHED
        Registro.iniciar(applicationContext)
        Clareamento.carregar(applicationContext)
        DiagnosticoAoVivo.carregar(applicationContext)
        Ligacoes.habilitar(applicationContext)
        TemaAtual.carregar(applicationContext)
        TemaAtual.olharHora(applicationContext)
        CarroAtual.carregar(applicationContext)
        TamanhosAtuais.carregar(applicationContext)
        Gps.preparar(applicationContext)
        Gps.aoAcontecer = { Registro.anotar(it.linha) }
        vista = vistaPedida(intent)
        // Cabo de volta, ou app reiniciado, no meio da rota.
        if (naCentral && estado == null && vista == Vista.INICIO && Gps.retomar()) vista = Vista.GPS
        prepararVoltar()
        if (estado == null) capturaPedida = false
        montarTela()
        if (naCentral) return
        CelularLivre.aoLiberar = sairDaFrente
        if (estado == null && intent.getBooleanExtra(TelaReinicio.REABERTO, false)) {
            sobreOBloqueio(true)
            principal.postDelayed(voltarAoBloqueio, REABERTURA_MS)
        }
        val filtro = IntentFilter(PERMISSAO_USB)
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(permissaoUsb, filtro, RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            registerReceiver(permissaoUsb, filtro)
        }
        if (estado == null) Registro.anotar("App aberto: ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}")
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        // Cabo recolocado: vale pedir a captura de novo.
        if (intent.action == UsbManager.ACTION_USB_ACCESSORY_ATTACHED) {
            capturaPedida = false
            usbPedido = false
            anexada = true
        }
        trocarVista(vistaPedida(intent))
    }

    private fun vistaPedida(intent: Intent) = when (intent.action) {
        PLAYER -> Vista.PLAYER
        DIVIDIR -> if (prepararDivisao()) Vista.DIVIDIDA else Vista.INICIO
        else -> Vista.INICIO
    }

    /** Quem pediu passa a ter o app dividido também da próxima vez. */
    private fun prepararDivisao(): Boolean {
        val atalho = TelaDividida.app?.takeIf { RegrasDividida.pode(it, naCentral) } ?: return false
        abrirNoMapa = atalho
        TelaDividida.lembrar(this, true)
        return true
    }

    /** Um passo para trás; na tela inicial não há para onde voltar dentro do painel. */
    private fun voltar() {
        if ((vista == Vista.GPS || vista == Vista.VIAGEM) && gps?.voltar() == true) return
        RegrasAjustes.volta(vista, veioDoGps)?.let(::trocarVista)
    }

    private var veioDoGps = false

    private fun trocarVista(nova: Vista) {
        if (naCentral && nova != Vista.INICIO) AnimacaoCarro.saiu(Central.conexoes)
        veioDoGps = vista == Vista.GPS
        vista = nova
        // Antes de a lista aparecer: a cópia do diagnóstico não pode pegá-la nem uma vez.
        if (naCentral) Mensagens.listaAberta = nova == Vista.MENSAGENS
        mapaSaiu = false
        if (naFrente && naCentral) velocidadeNaVista()
        localizarParaGps()
        prepararVoltar()
        montarVista()
    }

    /** Do Android 13 em diante, o gesto de voltar chega por aqui, e não por onBackPressed. */
    private var voltarAoInicio: OnBackInvokedCallback? = null

    private fun prepararVoltar() {
        if (Build.VERSION.SDK_INT < 33) return
        voltarAoInicio?.let(onBackInvokedDispatcher::unregisterOnBackInvokedCallback)
        voltarAoInicio = null
        if (vista == Vista.INICIO) return
        voltarAoInicio = OnBackInvokedCallback(::voltar).also {
            onBackInvokedDispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, it)
        }
    }

    @SuppressLint("GestureBackNavigation")
    @Deprecated("Só até o Android 12")
    override fun onBackPressed() {
        @Suppress("DEPRECATION")
        if (vista == Vista.INICIO) super.onBackPressed() else voltar()
    }

    override fun onResume() {
        super.onResume()
        if (naCentral || Build.VERSION.SDK_INT < 29) irParaFrente(true)
        conectadaAntes = false
        if (!naCentral) retomada = true
        inicio?.instalados(instalados())
        Musica.ligar(this, this, ::atualizar)
        if (!naCentral) procurarCentral()
        frenteDoGps = true
        localizarParaGps()
        gps?.ligar()
        aCadaSegundo.run()
    }

    override fun onPause() {
        if (!naCentral) retomada = false
        if (soToque) principal.post(voltarParaFrente)
        velocidade.desligar()
        inicio?.parar()
        mensagens?.ocultar()
        frenteDoGps = false
        gps?.desligar()
        localizarParaGps()
        if (vista == Vista.SIMULACAO || vista == Vista.VIAGEM && !pedindoMicrofone) voltar()
        if (naCentral) AnimacaoCarro.saiu(Central.conexoes)
        Musica.desligar(this)
        principal.removeCallbacks(aCadaSegundo)
        principal.removeCallbacks(pedirDepoisDoGiro)
        if (naCentral || Build.VERSION.SDK_INT < 29) irParaFrente(false)
        super.onPause()
    }

    /** Com outro app em janela por cima, o painel segue ativo atrás: só esta chamada diz quem está na frente. */
    override fun onTopResumedActivityChanged(naFrente: Boolean) {
        super.onTopResumedActivityChanged(naFrente)
        // Na tela virtual isto muda a cada toque na do celular; lá valem onResume e onPause.
        if (!naCentral && !soToque) irParaFrente(naFrente)
    }

    /** A localização só fica ligada com o painel na frente. */
    private fun irParaFrente(naFrente: Boolean) {
        mudarFrente(naFrente)
        if (naFrente) velocidadeNaVista() else velocidade.desligar()
    }

    /** Na tela dividida quem mostra a velocidade é o app de mapa. */
    private fun velocidadeNaVista() = if (vista == Vista.DIVIDIDA) velocidade.desligar() else velocidade.ligar()

    override fun onDestroy() {
        if (!naCentral) unregisterReceiver(permissaoUsb)
        if (CelularLivre.aoLiberar === sairDaFrente) CelularLivre.aoLiberar = null
        super.onDestroy()
    }

    /** O celular volta ao app que a pessoa usava quando o cabo entrou. */
    private val sairDaFrente: () -> Unit = {
        voltarAoBloqueio.run()
        if (retomada) moveTaskToBack(true)
    }

    /** O painel não fica por cima da tela de bloqueio do celular. */
    private val voltarAoBloqueio = Runnable { if (!isDestroyed) sobreOBloqueio(false) }

    /** O Android avisou de um cabo novo, ainda não aberto. */
    private var anexada = false
    private val procurarDeNovo = Runnable { if (!isDestroyed) procurarCentral() }

    /** O ajudante está sendo ligado para esta conexão; [preparado] quando já se tentou. */
    private var preparando = false
    private var preparado = false
    private val fimDoPreparo = Runnable {
        if (!preparando || isDestroyed) return@Runnable
        preparando = false
        preparado = true
        procurarCentral()
    }

    private fun prepararAjudante() {
        preparando = true
        val contexto = applicationContext
        principal.postDelayed(fimDoPreparo, RegrasCabo.PREPARO_MS)
        thread(name = "ajudante-preparar") {
            Depuracao.ligarParaCabo(contexto)
            Ajudante.procurar(contexto)
            principal.post {
                principal.removeCallbacks(fimDoPreparo)
                fimDoPreparo.run()
            }
        }
    }

    private fun procurarCentral() {
        if (!Central.conectada) {
            val usb = getSystemService(UsbManager::class.java)
            val central = usb.accessoryList?.firstOrNull(Central::ehCentral)
            if (central == null) {
                preparado = false
                Depuracao.conferir(applicationContext)
                return
            }
            if (!usb.hasPermission(central)) {
                // Fechar o aviso do Android retoma o painel; sem esta trava ele reapareceria sem parar.
                if (usbPedido) return
                usbPedido = true
                val resposta = Intent(PERMISSAO_USB).setPackage(packageName)
                // O Android preenche o resultado neste Intent, por isso ele precisa ser mutável.
                val mutavel = if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
                usb.requestPermission(central, PendingIntent.getBroadcast(this, 0, resposta, mutavel))
                return
            }
            if (!RegrasCabo.podeAbrir(Central.desdeQueda, anexada)) {
                principal.removeCallbacks(procurarDeNovo)
                principal.postDelayed(procurarDeNovo, RegrasCabo.DESCANSO_MS)
                return
            }
            if (preparando) return
            if (RegrasCabo.prepararAntes(querTelaVirtual, Ajudante.vivo, preparado)) return prepararAjudante()
            anexada = false
            preparado = false
            val contexto = applicationContext
            val lados = ladosDaTela()
            Registro.anotar("Tela inteira do celular: ${lados.max()}x${lados.min()}")
            Central.aoCair = { Depuracao.caboSaiu(contexto) }
            Central.aoNaoMostrar = Ajudante::refazerCabo
            Depuracao.caboChegou(contexto)
            Central.abrir(
                usb, central, TelaInformada(lados.max(), lados.min()),
                aoPrender = { semCabo -> Reinicio.porConexaoPresa(contexto, semCabo) },
            ) { JanelaCheia.escolher(contexto) }
            esperasPeloPedido = 0
        }
        principal.removeCallbacks(pedirDepoisDoGiro)
        principal.postDelayed(pedirDepoisDoGiro, ESPERA_GIRO_MS)
        atualizar()
    }

    /** Tela inteira de fábrica: a central usa essas medidas para posicionar o toque. */
    private fun ladosDaTela(): List<Int> {
        val modo = getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY).mode
        return listOf(modo.physicalWidth, modo.physicalHeight)
    }

    private fun pedirCaptura() {
        if (Reinicio.emCurso) return
        if (Central.virtual != null) {
            paradaNa = -1
            if (Ajudante.vivo && !ServicoEspelho.ativo) ServicoEspelho.iniciarVirtual(this)
            return
        }
        capturaPedida = true
        val gerente = getSystemService(MediaProjectionManager::class.java)
        val pedido = if (Build.VERSION.SDK_INT >= 34) {
            gerente.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay())
        } else {
            gerente.createScreenCaptureIntent()
        }
        @Suppress("DEPRECATION")
        startActivityForResult(pedido, PEDIDO_CAPTURA)
    }

    @Deprecated("Suficiente aqui, sem trazer o AndroidX")
    override fun onActivityResult(pedido: Int, resultado: Int, dados: Intent?) {
        if (pedido != PEDIDO_CAPTURA) return
        if (resultado == RESULT_OK && dados != null) {
            ServicoEspelho.iniciar(this, resultado, dados)
        } else {
            Registro.anotar("Captura recusada")
        }
    }

    private fun estadoAtual() = RegrasPainel.estado(
        Central.conectada, ServicoEspelho.ativo, Central.pedido != null, Central.pausada,
        recolocar = Central.muda || Central.virtual != null && !Ajudante.vivo,
    )

    private fun atualizar() {
        val conectada = Central.conectada
        @Suppress("DEPRECATION")
        if (!naCentral) giro = RegrasPainel.giroDeitado(windowManager.defaultDisplay.rotation, giro)
        // Livre, a do celular apaga no tempo normal, e quem segura a da central é o ajudante: daqui, o pedido valeria para as duas.
        manterTelaLigada(conectada && !CelularLivre.livre)
        if (naCentral && !ServicoEspelho.ativo) {
            finishAndRemoveTask()
            return
        }
        if (!naCentral && RegrasPainel.sairDaFrente(conectadaAntes, conectada)) moveTaskToBack(true)
        conectadaAntes = conectada
        if (!conectada) JanelaCheia.devolver(this)
        ajustarParte()
        ajustarSoToque()
        if (soToque) {
            if (paradaNa != Central.conexoes) pedirCaptura()
            toque?.mostrar(
                when {
                    ServicoEspelho.ativo -> "Painel na multimídia"
                    Ajudante.vivo -> "Toque para recomeçar"
                    else -> estadoAtual().texto
                },
            )
            return
        }
        if (temaMudou()) return montarVista()
        if (vista == Vista.PLAYER || vista == Vista.DIVIDIDA) Musica.esquecerInicio()
        if (soNoCelular && Central.conectada) return trocarVista(Vista.INICIO)
        if (vista == Vista.INICIO && Musica.consumirInicio()) {
            trocarVista(Vista.PLAYER)
            return
        }
        val musica = Musica.estado(this)
        val kmh = velocidade.texto
        val legenda = velocidade.legenda
        player?.atualizar(musica, kmh, legenda)
        dividida?.atualizar(musica)
        val estado = estadoAtual()
        ajustes?.atualizar(estado, ServicoEspelho.ativo, conectada)
        diagnostico?.atualizar(DiagnosticoAoVivo.ligado, Central.conectada)
        if (bluetooth != null) lerAparelhos()
        mensagens?.atualizar(Mensagens.lista)
        ajustesGps?.atualizar()
        aviso = RegrasPainel.aviso(
            estado, !Settings.canDrawOverlays(this), SomDoCarro.situacao,
            camera = ServicoEspelho.cameraAberta,
            mensagens = Mensagens.pendentes.size,
            vistas = Mensagens.lista.isNotEmpty(),
            emRota = Gps.emViagem,
            semTelaCheia = querTelaVirtual && procurouAjudante && !ligandoAjudante && !Ajudante.vivo &&
                (Religador.autorizado(this) || Depuracao.jaReligou(this)) &&
                Depuracao.avisarParada(this),
        )
        inicio?.atualizar(
            novoAviso = aviso,
            medida = velocidade.kmh,
            medidaEm = velocidade.medidaEm,
            kmh = kmh,
            legenda = legenda,
            musica = musica,
            semNome = if (Musica.liberada) "Nada tocando" else "Toque para liberar",
        )
    }

    /** Faz o que o aviso na tela diz, mesmo que o estado tenha mudado depois dele. */
    override fun tocarNoAviso() {
        when (aviso?.toque) {
            ToqueAviso.AUTORIZAR -> pedirCaptura()
            ToqueAviso.ATIVAR_BOTAO -> permitirBotao()
            ToqueAviso.BLUETOOTH -> abrirBluetooth()
            ToqueAviso.ESCOLHER_SOM -> trocarVista(Vista.BLUETOOTH)
            ToqueAviso.CONECTAR_SOM -> {
                SomDoCarro.conectar(this)
                atualizar()
            }
            ToqueAviso.TELA_CHEIA -> ligarAjudante()
            ToqueAviso.MENSAGENS -> {
                Registro.anotar("Mensagens: lista aberta")
                trocarVista(Vista.MENSAGENS)
            }
            ToqueAviso.GPS -> abrirGps()
            null -> Unit
        }
    }

    private fun abrirBluetooth() = abrirAjusteDoAndroid(Settings.ACTION_BLUETOOTH_SETTINGS)

    private var lendoAparelhos = false

    /** Ler os pareados passa pelo ajudante: fora da thread da tela, um pedido por vez. */
    private fun lerAparelhos() {
        if (lendoAparelhos) return
        lendoAparelhos = true
        thread(name = "aparelhos-de-som") {
            val aparelhos = Ajudante.aparelhosDeSom()
            principal.post {
                lendoAparelhos = false
                bluetooth?.atualizar(aparelhos, SomDoCarro.escolhido(this), SomDoCarro.conectando)
            }
        }
    }

    override fun tocarNoVisor() {
        if (velocidade.permitida) {
            if (velocidade.legenda != "km/h") startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
            return
        }
        // A pergunta do Android também esconde as janelas dos apps, e não passa por startActivity.
        if (naCentral) Ajudante.saida(true)
        // O Android exige pedir as duas juntas; a aproximada sozinha não dá velocidade.
        requestPermissions(
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION), PEDIDO_LOCALIZACAO,
        )
    }

    override fun onRequestPermissionsResult(pedido: Int, permissoes: Array<out String>, respostas: IntArray) {
        // Lista vazia é pedido interrompido, não recusa.
        if (pedido == PEDIDO_MICROFONE) {
            pedindoMicrofone = false
            gps?.microfone(temMicrofone)
            return
        }
        if (pedido != PEDIDO_LOCALIZACAO || respostas.isEmpty()) return
        if (velocidade.permitida) {
            velocidade.desligar()
            velocidade.ligar()
            localizarParaGps()
        } else if (!shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_FINE_LOCATION)) {
            // Recusada de vez, o Android não pergunta mais: só os ajustes dele resolvem.
            startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)),
            )
        }
    }

    override fun abrirPlayer() {
        if (Musica.liberada) {
            trocarVista(Vista.PLAYER)
            return
        }
        Toast.makeText(this, "Ligue \"Painel Central\" para ver o nome e a capa da música", Toast.LENGTH_LONG).show()
        abrirAjusteDoAndroid(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
    }

    override fun abrirAjustes() = trocarVista(Vista.AJUSTES)

    override fun abrirGps() {
        val telaCheia = RegrasMedidas.alturaPara(area.width, area.height) == RegrasMedidas.ALTURA_CHEIA
        val entrada = EntradaGps.ao(Central.conectada, telaCheia, Gps.dados.conferir().mapaERotas)
        if (entrada != EntradaGps.ABRIR) {
            Toast.makeText(this, entrada.recado, Toast.LENGTH_LONG).show()
            return
        }
        Registro.anotar("GPS: aberto")
        trocarVista(Vista.GPS)
    }

    override fun sairDoGps() = trocarVista(Vista.INICIO)
    override fun abrirAjustesGps() = trocarVista(Vista.AJUSTES_GPS)
    override fun ligarLocalizacao() = tocarNoVisor()
    override fun alternarVoz() = Gps.alternarVoz()
    override val mudo get() = Gps.mudo
    override val semLocalizacao get() = when (velocidade.legenda) {
        "km/h" -> null
        "Ligue a localização" -> "Ligue nos ajustes do Android"
        else -> "O GPS precisa dela"
    }

    override val temMicrofone get() = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    /** A pergunta do Android tira o painel da frente por um instante, e isso não é sair da simulação. */
    private var pedindoMicrofone = false

    override fun pedirMicrofone() {
        if (naCentral) Ajudante.saida(true)
        pedindoMicrofone = true
        requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), PEDIDO_MICROFONE)
    }

    /** Entre onResume e onPause. */
    private var frenteDoGps = false

    /** A posição só é lida com o GPS, ou os ajustes dele, à mostra. */
    private fun localizarParaGps() {
        // A do celular, com o painel na tela virtual, só repassa o toque e não fala pela da central.
        val aqui = frenteDoGps && !soToque
        if (!soToque) mapaNaTela = aqui && vista == Vista.GPS
        Gps.mostrar(this, mapa = aqui && vista == Vista.GPS, lugares = aqui && vista == Vista.AJUSTES_GPS)
    }

    private fun simularViagem() {
        if (Central.conectada) return
        if (Gps.dados.conferir().mapaERotas) trocarVista(Vista.VIAGEM)
        else Toast.makeText(this, EntradaGps.SEM_DADOS.recado, Toast.LENGTH_LONG).show()
    }

    private fun montarGps(tema: Tema): View {
        // Na central a proporção é a do desenho; no celular, o mapa ocupa a largura que sobra.
        val desenho = Desenho(this, tema, area.width, area.height, RegrasMedidas.ALTURA_CHEIA)
        val pasta = Gps.dados.pasta
        val sessao = if (Gps.abrir()) Gps.sessao else null
        if (pasta == null || sessao == null) {
            // Os dados sumiram com o GPS aberto.
            area.post { if (vista == Vista.GPS) trocarVista(Vista.INICIO) }
            return FrameLayout(this)
        }
        return VistaGps(desenho, sessao, this, File(pasta, RegrasDados.MAPA), desenho.px(1000) / 1000f) { RitmoMapa.quadros(Central.conexoes) }.also {
            gps = it
            it.keepScreenOn = !naCentral
            if (frenteDoGps) it.ligar()
        }
    }

    private fun detalheDe(cartao: CartaoAjuste) = when (cartao) {
        CartaoAjuste.TEMA -> (TemaAtual.pronto(TemaAtual.emUso)?.nome ?: "Sua cor").let { if (TemaAtual.automatico) "Automático: $it" else it }
        CartaoAjuste.CARRO -> CarroAtual.pronta?.nome ?: "Sua cor"
        CartaoAjuste.ANIMACOES -> if (CarroAtual.animado) "Ligadas" else "Desligadas"
        CartaoAjuste.BRILHO -> "Brilho, contraste e cor"
        CartaoAjuste.BLUETOOTH -> RegrasAjustes.detalheBluetooth(Volume.temBluetooth(this), Volume.nomeBluetooth(this))
        CartaoAjuste.MENSAGENS -> if (!Mensagens.existe) "Exige Android 11" else if (Mensagens.permitido(this)) "Ligadas" else "Desligadas"
        CartaoAjuste.GPS -> "Casa e favoritos"
        CartaoAjuste.PERMISSOES -> "Abrir no Android"
        CartaoAjuste.TELA_CHEIA -> when {
            !JanelaCheia.ligada(this) -> "Desligada"
            MedidaToque.modo(this) == ModoToque.FRACAO && !Ajudante.vivo -> when {
                ligandoAjudante -> "Ligando…"
                ajudanteFalhou -> "Não ligou"
                !Depuracao.avisarParada(this) -> "Liga com o cabo"
                else -> "Toque para ligar"
            }
            else -> "Ligada"
        }
        CartaoAjuste.DEPURACAO -> if (Depuracao.automatica(this)) "Só com o cabo" else "Não mexer"
        CartaoAjuste.TAMANHOS -> "Ajustar o painel"
        CartaoAjuste.DIAGNOSTICO -> if (DiagnosticoAoVivo.ligado) "Ao vivo, com imagem" else "Testes e registro"
    }

    private fun abrirCartao(cartao: CartaoAjuste) = when (cartao) {
        CartaoAjuste.TEMA -> trocarVista(Vista.TEMAS)
        CartaoAjuste.CARRO -> trocarVista(Vista.CARRO)
        CartaoAjuste.ANIMACOES -> {
            CarroAtual.animar(this, !CarroAtual.animado)
            atualizar()
        }
        CartaoAjuste.BRILHO -> trocarVista(Vista.BRILHO)
        CartaoAjuste.BLUETOOTH -> if (Ajudante.vivo) trocarVista(Vista.BLUETOOTH) else abrirBluetooth()
        CartaoAjuste.MENSAGENS -> alternarMensagens()
        CartaoAjuste.GPS -> trocarVista(Vista.AJUSTES_GPS)
        CartaoAjuste.PERMISSOES -> abrirPermissoes()
        CartaoAjuste.TELA_CHEIA -> alternarTelaCheia()
        CartaoAjuste.DEPURACAO -> {
            Depuracao.mudar(applicationContext, !Depuracao.automatica(this))
            atualizar()
        }
        CartaoAjuste.TAMANHOS -> trocarVista(Vista.TAMANHOS)
        CartaoAjuste.DIAGNOSTICO -> trocarVista(Vista.DIAGNOSTICO)
    }

    /** Quem liga o acesso é o ajudante; sem ele, a própria pessoa, na tela do Android. */
    private fun alternarMensagens() {
        if (!Mensagens.existe) return
        val ligar = !Mensagens.permitido(this)
        if (!Ajudante.vivo) return abrirAjusteDoAndroid(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
        Mensagens.mudarAcesso(ligar) { deu ->
            principal.post {
                if (!deu) Toast.makeText(this, "O celular não deixou mudar", Toast.LENGTH_LONG).show() else if (!ligar) Mensagens.desligar()
                atualizar()
            }
        }
    }

    private var ligandoAjudante = false

    /** Já tentou desde que a tela abriu, e nada. */
    private var ajudanteFalhou = false
    private val querTelaVirtual get() = JanelaCheia.ligada(this) && MedidaToque.modo(this) == ModoToque.FRACAO

    /** A primeira vez abre a pergunta do Android, "Permitir depuração?", na tela do celular. */
    private fun ligarAjudante() {
        if (ligandoAjudante) return
        ligandoAjudante = true
        atualizar()
        val contexto = applicationContext
        thread(name = "ajudante-ligar") {
            Depuracao.ligarPorPedido(contexto)
            val deu = Ajudante.procurar(contexto, pedirAutorizacao = true)
            Depuracao.pedidoAtendido(contexto)
            principal.post {
                ligandoAjudante = false
                ajudanteFalhou = !deu
                if (!deu) Toast.makeText(contexto, "Não ligou. Ligue uma vez pelo PC e tente de novo", Toast.LENGTH_LONG).show()
                atualizar()
            }
        }
    }

    /** Quem já usou o ajudante escolhe: desligar sem perguntar tiraria a tela cheia também da próxima viagem. */
    private fun perguntarTelaCheia() {
        if (lembrete?.isShowing == true) return
        lembrete = AlertDialog.Builder(this)
            .setMessage("A tela cheia não ligou. Tentar de novo ou usar a imagem com faixas?")
            .setPositiveButton("Tentar de novo") { _, _ -> ligarAjudante() }
            .setNegativeButton("Usar com faixas") { _, _ -> mudarTelaCheia() }
            .show()
    }

    private fun alternarTelaCheia() {
        when (RegrasJanela.toqueTelaCheia(querTelaVirtual, Ajudante.vivo, Religador.autorizado(this), ajudanteFalhou)) {
            ToqueTelaCheia.LIGAR_AJUDANTE -> ligarAjudante()
            ToqueTelaCheia.PERGUNTAR -> perguntarTelaCheia()
            ToqueTelaCheia.MUDAR -> mudarTelaCheia()
        }
    }

    private fun mudarTelaCheia() {
        ajudanteFalhou = false
        JanelaCheia.ligar(this, !JanelaCheia.ligada(this))
        if (Central.conectada) Toast.makeText(this, "Vale quando recolocar o cabo", Toast.LENGTH_LONG).show()
        atualizar()
    }

    private fun comecarOuParar() {
        if (ServicoEspelho.ativo) {
            paradaNa = Central.conexoes
            // Livre o celular, o toque da central volta a cair nele: o painel vem antes, para não ser no app da pessoa.
            val espera = if (naCentral && CelularLivre.livre) PAINEL_CHEGAR_MS else 0
            if (espera > 0) {
                startActivity(
                    Intent(this, TelaPainel::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    ActivityOptions.makeBasic().setLaunchDisplayId(Display.DEFAULT_DISPLAY).toBundle(),
                )
            }
            val aplicacao = applicationContext
            principal.postDelayed({ ServicoEspelho.parar(aplicacao) }, espera)
        } else if (Central.conectada) pedirCaptura()
        principal.postDelayed(::atualizar, 300)
    }

    private fun abrirAjusteDoAndroid(acao: String) {
        val parte = Central.parte
        if (parte != null && JanelaCheia.emUso()) {
            val intencao = Intent(acao).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            JanelaCheia.abrir(this, intencao, AJUSTES_DO_ANDROID, limitesDaJanela(parte), continuar = false) {
                Registro.anotar("Erro ao abrir em janela: $it")
            }
            return
        }
        try {
            startActivity(Intent(acao))
        } catch (_: ActivityNotFoundException) {
            startActivity(Intent(Settings.ACTION_SETTINGS))
        }
    }

    /** No Xiaomi, "abrir janelas em segundo plano" só existe no editor próprio dele. */
    private fun abrirPermissoes() {
        try {
            startActivity(Intent("miui.intent.action.APP_PERM_EDITOR").putExtra("extra_pkgname", packageName))
        } catch (_: RuntimeException) {
            startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)),
            )
        }
    }

    private fun alternarDiagnostico() {
        if (DiagnosticoAoVivo.ligado) {
            DiagnosticoAoVivo.desligar(applicationContext)
        } else {
            val copiado = getSystemService(ClipboardManager::class.java).primaryClip
                ?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(this)?.toString().orEmpty()
            if (!DiagnosticoAoVivo.ligar(applicationContext, copiado)) {
                Toast.makeText(this, "Copie antes o endereço do diagnóstico", Toast.LENGTH_LONG).show()
            }
        }
        atualizar()
    }

    override fun mudarVolume(aumentar: Boolean) {
        Volume.mudar(this, aumentar)
        atualizar()
    }

    override fun comandar(comando: ComandoMusica) {
        Musica.comandar(this, comando)
        principal.postDelayed(::atualizar, 300)
    }

    private fun instalados() = Atalho.entries.filterTo(mutableSetOf()) { intencaoDe(it) != null }

    private fun pacoteDe(atalho: Atalho) =
        atalho.pacote ?: getSystemService(TelecomManager::class.java)?.defaultDialerPackage

    private fun intencaoDe(atalho: Atalho): Intent? {
        val pacote = pacoteDe(atalho) ?: return null
        return if (atalho == Atalho.TELEFONE) {
            telefone(pacote)
        } else {
            packageManager.getLaunchIntentForPackage(pacote)
        }
    }

    /**
     * O teclado do Telefone, deitado, espreme a lista até os nomes virarem reticências; a lista de chamadas usa a tela
     * toda. Já aberto no teclado, ele ignora o pedido: por isso a tela dele recomeça.
     */
    private fun telefone(pacote: String): Intent {
        val chamadas = Intent(Intent.ACTION_VIEW).setDataAndType(CallLog.Calls.CONTENT_URI, CallLog.Calls.CONTENT_TYPE)
            .setPackage(pacote).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        if (chamadas.resolveActivity(packageManager) != null) return chamadas
        return Intent(Intent.ACTION_DIAL).setPackage(pacote).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    override fun abrir(atalho: Atalho) {
        val intencao = intencaoDe(atalho)
        when (RegrasPainel.aoTocar(atalho, intencao != null)) {
            AcaoAtalho.ABRIR -> abrir(atalho, intencao!!)
            AcaoAtalho.CONFIRMAR -> confirmar(atalho, intencao!!)
            AcaoAtalho.AVISAR_AUSENTE -> avisarAusente(atalho)
        }
    }

    private fun confirmar(atalho: Atalho, intencao: Intent) {
        // Dois toques muito rápidos chegam antes do primeiro aviso e abririam outro por baixo.
        if (lembrete?.isShowing == true) return
        val aviso = AlertDialog.Builder(this)
            .setMessage("Só com o carro parado. Abrir o ${atalho.nome}?")
            .setPositiveButton("Abrir") { _, _ -> abrir(atalho, intencao) }
            .setNegativeButton("Cancelar", null)
            .show()
        lembrete = aviso
        // O Android centraliza o aviso na tela inteira, e a central só mostra a esquerda dela.
        Central.parte?.let { parte ->
            aviso.window?.let { it.attributes = it.attributes.apply { x = (parte - Central.telaReal.maior) / 2 } }
        }
        // Tamanho de toque para a central, bem maior que o padrão do Android.
        aviso.findViewById<TextView>(android.R.id.message)?.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 24f)
        for (qual in listOf(DialogInterface.BUTTON_POSITIVE, DialogInterface.BUTTON_NEGATIVE)) {
            aviso.getButton(qual).apply {
                setTextSize(TypedValue.COMPLEX_UNIT_DIP, 22f)
                minHeight = dp(72)
                minWidth = dp(140)
            }
        }
        // "Abrir" nasce onde estava o ícone: um toque repetido passaria pelo lembrete sem ninguém ler.
        val abrir = aviso.getButton(DialogInterface.BUTTON_POSITIVE)
        abrir.isEnabled = false
        principal.postDelayed({ abrir.isEnabled = true }, ESPERA_LEITURA_MS)
    }

    private fun permitirBotao() {
        val desteApp = Uri.fromParts("package", packageName, null)
        try {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, desteApp))
        } catch (_: ActivityNotFoundException) {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, desteApp))
        }
    }

    /** A tela do mapa apareceu: o app vai para ela, já com a rota que tiver. */
    private fun mapaPronto(tela: Int?) {
        vigiaDoMapa = VigiaDoMapa()
        val atalho = abrirNoMapa ?: return
        abrirNoMapa = null
        val intencao = intencaoDe(atalho) ?: return
        if (tela == null) {
            Registro.anotar("A tela do mapa não abriu: ${atalho.nome} em tela cheia")
            mapaSaiu = true
            return abrirInteiro(atalho, intencao)
        }
        startActivity(intencao, ActivityOptions.makeBasic().setLaunchDisplayId(tela).toBundle())
        Registro.anotar("Aberto na tela dividida: ${atalho.nome}")
    }

    private fun voltarATelaCheia() {
        val atalho = TelaDividida.app ?: return
        TelaDividida.lembrar(this, false)
        mapaSaiu = true
        intencaoDe(atalho)?.let { abrirInteiro(atalho, it) }
    }

    private fun abrir(atalho: Atalho, intencao: Intent) {
        val pacote = intencao.component?.packageName ?: intencao.`package`
        if (naCentral && pacote != null && Ajudante.tirarDaJanelinha(pacote)) {
            Registro.anotar("Tirado da janelinha: ${atalho.nome}")
            // O Android termina de desmontar a janelinha depois de responder.
            principal.postDelayed({ if (!isDestroyed) abrirNaVista(atalho, intencao) }, ESPERA_JANELINHA_MS)
            return
        }
        abrirNaVista(atalho, intencao)
    }

    private fun abrirNaVista(atalho: Atalho, intencao: Intent) {
        TelaDividida.app = atalho
        if (RegrasDividida.abrirDividido(atalho, naCentral, TelaDividida.lembrada(this))) {
            abrirNoMapa = atalho
            return trocarVista(Vista.DIVIDIDA)
        }
        abrirInteiro(atalho, intencao)
    }

    private fun abrirInteiro(atalho: Atalho, intencao: Intent) {
        val parte = Central.parte
        val pacote = pacoteDe(atalho)
        if (parte != null && pacote != null && JanelaCheia.emUso()) {
            JanelaCheia.abrir(this, intencao, pacote, limitesDaJanela(parte)) { erro ->
                Registro.anotar("Erro ao abrir em janela: $erro")
                avisarAusente(atalho)
            }
            Registro.anotar("Aberto pelo painel na tela cheia: ${atalho.nome}")
            return
        }
        try {
            startActivity(intencao, if (naCentral) naMesmaTela() else null)
            Registro.anotar("Aberto pelo painel: ${atalho.nome}")
        } catch (_: ActivityNotFoundException) {
            avisarAusente(atalho)
        }
    }

    override fun onStop() {
        super.onStop()
        // Só agora, com o app por cima: antes, a tela inicial piscaria no meio da troca. Sem isto, sair do app
        // mostraria a divisão com o lado do mapa preto.
        if (mapaSaiu) trocarVista(Vista.INICIO)
    }

    override fun onStart() {
        super.onStart()
        // Ao reabrir, onNewIntent chega antes de onResume: o que valia antes de sair faria o painel se esconder.
        conectadaAntes = false
        if (naCentral) return
        val contexto = applicationContext
        val procurar = querTelaVirtual
        // Cedo, para ele já estar pronto quando a central pedir a imagem.
        thread(name = "ajudante-procurar") {
            if (!ligandoAjudante && !Depuracao.reabrindo) Religador.devolverSemFio(contexto)
            Depuracao.conferirPergunta(contexto)
            if (procurar && !Ajudante.procurar(contexto)) Depuracao.reabrirPorta(contexto)
            principal.post { procurouAjudante = true }
        }
    }

    private var procurouAjudante = false

    /**
     * Com a tela virtual, nada fica na frente do painel no celular: as telas de segurança do Android, inteiras ou em
     * janela, escondem a [CamadaToque], e o toque da central cairia nelas.
     */
    private val voltarParaFrente = Runnable {
        // Uma chamada a quem já está na frente também o pausa por um instante: chamar de novo daria uma volta sem fim.
        if (!retomada && !Reinicio.emCurso && !isFinishing && soToque && ServicoEspelho.ativo && !ServicoEspelho.cameraAberta && !CelularLivre.livre) {
            startActivity(Intent(this, TelaPainel::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    /** Traz para a tela virtual até o app que já estava aberto na do celular. */
    private fun naMesmaTela(): Bundle {
        @Suppress("DEPRECATION")
        val numero = windowManager.defaultDisplay.displayId
        return ActivityOptions.makeBasic().setLaunchDisplayId(numero).toBundle()
    }

    private fun limitesDaJanela(parte: Int) = Rect(0, barraDeCima(), parte, Central.telaReal.menor)

    /** O Android não deixa a janela subir por cima da barra dele; sem descontá-la, o pé do app sairia da tela. */
    private fun barraDeCima() = if (Build.VERSION.SDK_INT >= 30) {
        windowManager.currentWindowMetrics.windowInsets.getInsetsIgnoringVisibility(WindowInsets.Type.statusBars()).top
    } else {
        dp(24)
    }

    private fun avisarAusente(atalho: Atalho) =
        Toast.makeText(this, "${atalho.nome} não está instalado", Toast.LENGTH_LONG).show()

    private fun dp(valor: Int) = (valor * resources.displayMetrics.density).toInt()

    private fun montarTela() {
        area = FrameLayout(this)
        // As medidas do desenho dependem do espaço livre, que só se conhece depois do layout.
        area.addOnLayoutChangeListener { _, e, t, d, b, e0, t0, d0, b0 ->
            if (d - e != d0 - e0 || b - t != b0 - t0) area.post(::montarVista)
        }
        raiz = FrameLayout(this).apply {
            addView(area)
            setOnApplyWindowInsetsListener { v, bordas ->
                if (parteAtual != null) {
                    v.setPadding(0, 0, 0, 0)
                } else if (Build.VERSION.SDK_INT >= 30) {
                    val b = bordas.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                    v.setPadding(b.left, b.top, b.right, b.bottom)
                }
                if (Build.VERSION.SDK_INT >= 30 && soToque && bordas.isVisible(WindowInsets.Type.statusBars())) insistirSemBarras()
                bordas
            }
        }
        // Sem isto o Android pinta de preto a faixa do furo da câmera; o recuo de [raiz] mantém os botões longe dele.
        if (Build.VERSION.SDK_INT >= 30) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            }
        }
        setContentView(raiz)
        esconderBarras()
    }

    /** Barras do Android fora do painel; deslizar da borda as mostra por um instante. */
    private fun esconderBarras() {
        if (Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(false)
            window.insetsController?.apply {
                systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                hide(WindowInsets.Type.systemBars())
            }
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        }
    }

    private var vezesSemBarras = 0
    private var tirandoBarras = false

    /**
     * O Android só obedece quanto às barras à janela que já teve o foco, e esta não o aceita com a imagem na central
     * ([ajustarSoToque]). Aberta com o cabo já no lugar, nunca o teve: a barra fica com a tela de início, de pé, acima
     * da [CamadaToque], e o toque da central no alto da tela morre nela. Por isso o foco vem aqui por um instante.
     */
    private val pedirSemBarras = Runnable {
        if (Build.VERSION.SDK_INT < 30 || isDestroyed || !soToque || !retomada || tirandoBarras || CelularLivre.livre) return@Runnable
        if (raiz.rootWindowInsets?.isVisible(WindowInsets.Type.statusBars()) != true) return@Runnable
        if (vezesSemBarras >= VEZES_SEM_BARRAS) return@Runnable
        if (++vezesSemBarras == 1) Registro.anotar("Barra do Android de pé sobre o toque: pedido para ela sair")
        tirandoBarras = true
        window.clearFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
        getSystemService(ActivityManager::class.java).moveTaskToFront(taskId, 0)
        principal.postDelayed(devolverFoco, FOCO_MS)
    }

    private val devolverFoco = Runnable {
        tirandoBarras = false
        if (isDestroyed || !soToque) return@Runnable
        esconderBarras()
        window.addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
        principal.postDelayed(conferirBarras, CONFERIR_BARRAS_MS)
    }

    private val conferirBarras = Runnable {
        if (Build.VERSION.SDK_INT < 30 || isDestroyed || !soToque) return@Runnable
        if (raiz.rootWindowInsets?.isVisible(WindowInsets.Type.statusBars()) == true) {
            if (vezesSemBarras >= VEZES_SEM_BARRAS) Registro.anotar("Barra do Android: não saiu") else insistirSemBarras()
        }
    }

    private fun insistirSemBarras() {
        principal.removeCallbacks(pedirSemBarras)
        principal.postDelayed(pedirSemBarras, 300)
    }

    override fun dispatchTouchEvent(evento: MotionEvent): Boolean {
        if (naCentral) return super.dispatchTouchEvent(evento)
        MedidaToque.observar(this, evento) {
            Toast.makeText(this, "Tire e recoloque o cabo para acertar o toque", Toast.LENGTH_LONG).show()
        }
        val pedido = Central.virtual
        if (pedido == null || !ServicoEspelho.ativo || CelularLivre.livre) return super.dispatchTouchEvent(evento)
        CamadaToque.repassar(evento, pedido)
        return true
    }

    override fun onWindowFocusChanged(temFoco: Boolean) {
        super.onWindowFocusChanged(temFoco)
        // Um aviso ou outro app pode ter trazido as barras de volta.
        if (temFoco) esconderBarras()
    }

    private var parteAtual: Int? = null

    /** Na tela cheia o painel ocupa só a parte enviada, sem recuo: o furo da câmera não aparece na central. */
    private fun ajustarParte() {
        if (parteAtual == Central.parte) return
        parteAtual = Central.parte
        area.layoutParams = FrameLayout.LayoutParams(parteAtual ?: -1, -1)
        raiz.requestApplyInsets()
        // A tela cheia muda o desenho mesmo que as medidas não mudem.
        area.post(::montarVista)
    }

    private var toque: TextView? = null

    /** O foco fica na tela virtual: se cada toque o trouxesse para cá, o teclado de lá fecharia. */
    private fun ajustarSoToque() {
        val livre = CelularLivre.livre
        if (soToque == eraSoToque && livre == eraLivre) return
        eraSoToque = soToque
        eraLivre = livre
        val semFoco = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        if (soToque && livre) {
            window.clearFlags(semFoco)
        } else if (soToque) {
            window.addFlags(semFoco)
            velocidade.desligar()
            mudarFrente(false)
            vezesSemBarras = 0
            insistirSemBarras()
        } else {
            window.clearFlags(semFoco)
        }
        montarVista()
    }

    /** Quase tudo preto: com a imagem na central, a tela do celular só recebe o toque. */
    private fun montarSoToque() {
        inicio = null
        player = null
        ajustes = null
        diagnostico = null
        bluetooth = null
        mensagens = null
        dividida = null
        gps = null
        ajustesGps = null
        raiz.setBackgroundColor(Color.BLACK)
        val d = Desenho(this, TemaAtual.cores, area.width, area.height)
        val texto = d.texto(28, 400, CINZA, Gravity.CENTER).also {
            toque = it
            it.setOnClickListener { pedirCaptura() }
        }
        if (CelularLivre.livre) {
            CamadaToque.botaoCamera = null
            area.trocarPor(FrameLayout(this).apply { d.por(this, texto, 0, 185, 1000, 80) })
            return atualizar()
        }
        // Só desenho: com a imagem na central, quem recebe o toque é a [CamadaToque].
        val camera = LinearLayout(this).apply {
            gravity = Gravity.CENTER
            background = d.forma(0xFF1C2226.toInt(), 16)
            contentDescription = "Câmera"
            addView(d.icone(R.drawable.camera, null, 40, 40, CINZA), LinearLayout.LayoutParams(d.px(40), d.px(40)))
            addView(
                d.texto(28, 600, CINZA).apply { text = "Câmera" },
                LinearLayout.LayoutParams(-2, d.px(48)).apply { marginStart = d.px(16) },
            )
            addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
                val canto = IntArray(2).also(v::getLocationOnScreen)
                CamadaToque.botaoCamera = Caixa(canto[0], canto[1], v.width, v.height)
            }
        }
        area.trocarPor(
            FrameLayout(this).apply {
                d.por(this, texto, 0, 120, 1000, 80)
                d.por(this, camera, 360, 250, 280, 100)
            },
        )
        atualizar()
    }

    private fun pintarFundo(tema: Tema) {
        raiz.background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(tema.topo, tema.base))
    }

    /** Na escolha dos temas, o do dia ou o da noite que está à mostra; nulo é o que vale agora. */
    private var temaDe: Quando? = null
    private var temaMontado: Tema? = null

    /** Amanheceu ou anoiteceu. Nas telas de escolha espera a pessoa sair, para não desmontar o que ela está mexendo. */
    private fun temaMudou(): Boolean {
        TemaAtual.olharHora(this)
        val solta = vista in DESENHO_PROPRIO
        return solta && temaMontado != null && temaMontado != TemaAtual.cores
    }

    /** Telas que a do celular mostra só sem o cabo; o GPS em rota reaparece sozinho na central. */
    private val soNoCelular get() = vista == Vista.SIMULACAO || vista == Vista.VIAGEM || vista == Vista.GPS && !naCentral

    private fun montarVista() {
        // Em pé, no meio do giro, o desenho sairia minúsculo; a próxima medida refaz.
        if (area.width <= area.height) return
        // A imagem do celular pode ser a que vai à central: com o cabo, a simulação acaba.
        if (soNoCelular && Central.conectada) return trocarVista(Vista.INICIO)
        if (soToque) return montarSoToque()
        toque = null
        if (vista != Vista.TEMAS) temaDe = null
        val quando = temaDe ?: TemaAtual.emUso
        val tema = TemaAtual.cores(quando)
        temaMontado = tema
        val alto = RegrasMedidas.alturaPara(area.width, area.height)
        val cheia = alto == RegrasMedidas.ALTURA_CHEIA
        // Só estas têm desenho próprio para a tela cheia; as escolhas ficam centralizadas.
        val desenho = if (vista in DESENHO_PROPRIO) {
            Desenho(this, tema, area.width, area.height, alto)
        } else {
            Desenho(this, tema, area.width, area.height)
        }
        pintarFundo(tema)
        inicio = null
        player = null
        ajustes = null
        diagnostico = null
        bluetooth = null
        mensagens = null
        dividida = null
        gps = null
        ajustesGps = null
        area.trocarPor(
            when (vista) {
                Vista.INICIO -> VistaInicio(
                    desenho, this, if (cheia) RegrasMedidas.cheia(TamanhosAtuais.valor) else RegrasMedidas.comFaixas,
                    comPista = naCentral && cheia && CarroAtual.animado,
                ).also {
                    inicio = it
                    it.instalados(instalados())
                }

                Vista.PLAYER -> VistaPlayer(desenho, this, cheia, ::voltar).also { player = it }

                Vista.DIVIDIDA -> VistaDividida(
                    desenho, this, RegrasDividida.largura(area.width), RegrasDividida.densidade(resources.configuration.densityDpi),
                    painel = ::voltar, telaCheia = ::voltarATelaCheia, aoAbrir = ::mapaPronto,
                ).also { dividida = it }

                Vista.AJUSTES -> VistaAjustes(
                    desenho, alto, RegrasAjustes.cartoes(
                        JanelaCheia.disponivel(this), Central.parte != null || Central.virtual != null, Depuracao.permitida(this),
                    ),
                    detalhe = ::detalheDe,
                    abrir = ::abrirCartao,
                    comecarOuParar = ::comecarOuParar,
                    fechar = ::voltar,
                ).also { ajustes = it }

                Vista.BRILHO -> VistaBrilho(desenho, ::voltar)

                Vista.DIAGNOSTICO -> VistaDiagnostico(
                    desenho, ::alternarDiagnostico, reiniciar = { Reinicio.fazer(applicationContext, reabrir = true) },
                    testarBordas = { trocarVista(Vista.ALVOS) }, simular = { if (!Central.conectada) trocarVista(Vista.SIMULACAO) },
                    simularViagem = ::simularViagem, ::voltar,
                ).also { diagnostico = it }

                Vista.ALVOS -> VistaAlvos(desenho, ::voltar)

                Vista.SIMULACAO -> VistaSimulacao(this, tema, area.width, area.height, ::voltar)

                Vista.GPS -> montarGps(tema)

                Vista.AJUSTES_GPS -> VistaAjustesGps(desenho, Gps.lugares, { Gps.posicao }, ::voltar).also { ajustesGps = it }

                Vista.VIAGEM -> VistaViagem(
                    this, tema, area.width, area.height, RotasCelular.de(this, Gps.dados.pasta!!), File(Gps.dados.pasta, RegrasDados.MAPA), Gps.voz, this, ::voltar,
                ).also { gps = it.gps }

                Vista.BLUETOOTH -> VistaBluetooth(
                    desenho, alto,
                    escolher = { SomDoCarro.escolher(this, it.endereco); atualizar() },
                    abrirNoAndroid = ::abrirBluetooth,
                    fechar = ::voltar,
                ).also { bluetooth = it }

                Vista.MENSAGENS -> VistaMensagens(
                    desenho, alto, abrir = { Mensagens.aoAbrir?.invoke(it) }, fechar = ::voltar,
                ).also { mensagens = it }

                Vista.TEMAS -> VistaTemas(
                    desenho,
                    quando,
                    escolher = { TemaAtual.escolher(this, quando, it); montarVista() },
                    experimentar = { fundo, destaque -> pintarFundo(RegrasTema.proprio(fundo, destaque)) },
                    criar = { fundo, destaque -> TemaAtual.criar(this, quando, fundo, destaque); montarVista() },
                    mudarAutomatico = { TemaAtual.mudarAutomatico(this, it); temaDe = null; montarVista() },
                    verOutro = { temaDe = it; montarVista() },
                    fechar = ::voltar,
                )

                Vista.CARRO -> VistaCarro(
                    desenho,
                    escolher = { CarroAtual.escolher(this, it); montarVista() },
                    criar = { CarroAtual.criar(this, it); montarVista() },
                    fechar = ::voltar,
                )

                Vista.TAMANHOS -> VistaTamanhos(
                    desenho,
                    acoes = this,
                    guardar = { TamanhosAtuais.mudar(this, it) },
                    voltarAoPadrao = { TamanhosAtuais.mudar(this, Tamanhos.PADRAO); montarVista() },
                    fechar = ::voltar,
                )
            },
        )
        atualizar()
    }

    companion object {
        private const val VEZES_SEM_BARRAS = 5
        private const val FOCO_MS = 400L
        private const val CONFERIR_BARRAS_MS = 1500L

        /** Vale enquanto o processo vive: morto ele, a captura também morreu e cabe pedir de novo. */
        private var capturaPedida = false

        /** Conexão em que a pessoa mandou parar: nela a imagem não recomeça sozinha. */
        private var paradaNa = -1

        /** Posição do celular, em quartos de volta; o painel fica sempre deitado, para um lado ou para o outro. */
        @Volatile
        var giro = Surface.ROTATION_90
            private set

        /** O painel está na frente na tela do celular. */
        var retomada = false
            private set

        var naFrente = false
            private set

        /** O mapa do GPS está sendo desenhado: um engasgo da central pode ser culpa dele. */
        @Volatile
        var mapaNaTela = false
            private set

        /** Quantas vezes o painel veio para a frente. */
        var aberturas = 0
            private set

        /** Chamado na thread principal quando o painel entra ou sai da frente. */
        var aoMudarFrente: (() -> Unit)? = null

        private fun mudarFrente(nova: Boolean) {
            naFrente = nova
            if (nova) aberturas++
            aoMudarFrente?.invoke()
        }

        /** Abre o painel no player. */
        const val PLAYER = "br.painelcentral.PLAYER"

        /** Abre o painel com o último app de mapa ao lado. */
        const val DIVIDIR = "br.painelcentral.DIVIDIR"
        private val DESENHO_PROPRIO = setOf(Vista.INICIO, Vista.PLAYER, Vista.AJUSTES, Vista.DIVIDIDA, Vista.BLUETOOTH, Vista.MENSAGENS, Vista.GPS)
        private const val AJUSTES_DO_ANDROID = "com.android.settings"
        private const val PERMISSAO_USB = "br.painelcentral.PERMISSAO_USB"
        private const val PEDIDO_CAPTURA = 1
        private const val PEDIDO_LOCALIZACAO = 2
        private const val PEDIDO_MICROFONE = 41
        private const val CINZA = 0xFF7A8288.toInt()
        private const val ESPERA_LEITURA_MS = 1500L
        private const val ESPERA_JANELINHA_MS = 300L
        private const val PAINEL_CHEGAR_MS = 600L
        private const val REABERTURA_MS = 30_000L
        private const val ESPERA_GIRO_MS = 600L
        private const val ESPERAS_PELO_PEDIDO = 6
    }
}
