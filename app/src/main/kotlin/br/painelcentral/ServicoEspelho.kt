package br.painelcentral

import android.app.ActivityOptions
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.provider.MediaStore
import android.provider.Settings
import android.telecom.TelecomManager
import android.view.Display
import android.view.Surface
import android.widget.Toast
import java.io.IOException
import kotlin.concurrent.thread

/** Captura a tela, comprime em H.264 e envia para a central enquanto ela pedir. */
class ServicoEspelho : Service() {
    private var fonte: Fonte? = null
    private val principal = Handler(Looper.getMainLooper())

    /** Na tela virtual, só existe depois dela. */
    private var botao: BotaoVoltar? = null
    private val camada by lazy { CamadaToque(this) }

    /** Só na tela virtual: sem ela, a central mostra a ligação do próprio celular. */
    private var faixa: FaixaLigacao? = null
    private var mensagem: FaixaMensagem? = null
    private var respostaAnotada: EstadoResposta? = null
    private var mensagemAberta = false
    private var telaVirtual: Int? = null

    /** Última chamada que trouxe o painel para a frente, e o último estado anotado. */
    private var chamadaTrazida: Int? = null
    private var estadoAnotado: EstadoChamada? = null
    private var chamadaVista: Pair<Int, EstadoChamada>? = null
    private var chamadaMudou = 0L
    private var noTelefone = false

    private val conferirBotao = object : Runnable {
        override fun run() {
            avaliarBotao()
            telaVirtual?.let { if (!encerrando) CelularLivre.tentar(this@ServicoEspelho, it) }
            principal.postDelayed(this, 500)
        }
    }

    @Volatile
    private var encerrando = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (ativo) return START_NOT_STICKY
        mostrarNotificacao(intent?.getBooleanExtra(VIRTUAL, false) == true)
        if (intent?.getBooleanExtra(VIRTUAL, false) == true) {
            comecar(FonteVirtual())
            return START_NOT_STICKY
        }
        @Suppress("DEPRECATION")
        val autorizacao = intent?.getParcelableExtra<Intent>(AUTORIZACAO)
        val nova = autorizacao?.let {
            getSystemService(MediaProjectionManager::class.java).getMediaProjection(intent.getIntExtra(RESULTADO, 0), it)
        }
        if (nova == null) {
            Registro.anotar("Captura de tela não autorizada")
            stopSelf()
            return START_NOT_STICKY
        }
        nova.registerCallback(
            object : MediaProjection.Callback() {
                override fun onStop() {
                    Registro.anotar("Captura encerrada pelo Android")
                    stopSelf()
                }
            },
            Handler(Looper.getMainLooper()),
        )
        Registro.anotar("Captura autorizada")
        botao = BotaoVoltar(this)
        comecar(FonteCaptura(nova))
        return START_NOT_STICKY
    }

    private fun comecar(nova: Fonte) {
        fonte = nova
        ativo = true
        TelaPainel.aoMudarFrente = ::avaliarBotao
        TelaDividida.aoMudar = ::avaliarLigacao
        SomDoCarro.iniciar(this)
        Ligacoes.aoMudar = ::avaliarLigacao
        Mensagens.aoMudar = { nova ->
            if (nova) {
                mensagem?.avisar()
                Registro.anotar("Mensagem: chegou")
            }
            avaliarLigacao()
        }
        Musica.ligar(this, this) { botao?.atualizar() }
        conferirBotao.run()
        Thread({ executar(nova) }, "espelho-video").start()
    }

    /** De onde vem a imagem. A mesma serve a várias conexões, até o serviço acabar. */
    private interface Fonte {
        /** Quanto esperar o cabo voltar. */
        val espera: Long

        /** Passa a desenhar em [clareador]; falso se não deu. */
        fun apontar(clareador: Clareador, pedido: PedidoVideo, larguraCaptura: Int): Boolean
        fun soltar()
        fun fechar()

        /** Ainda dá para tirar imagem dela. */
        val serve: Boolean
    }

    private inner class FonteCaptura(private val projecao: MediaProjection) : Fonte {
        private var tela: VirtualDisplay? = null

        // Autorizar de novo exige um toque: vale esperar.
        override val espera = 60_000L
        override val serve get() = Central.virtual == null

        /** O Android 14 só aceita uma tela virtual por autorização; nas próximas vezes ela é reaproveitada. */
        override fun apontar(clareador: Clareador, pedido: PedidoVideo, larguraCaptura: Int): Boolean {
            val densidade = resources.configuration.densityDpi
            val existente = tela
            if (existente == null) {
                tela = projecao.createVirtualDisplay(
                    "painel-central", larguraCaptura, pedido.altura, densidade,
                    DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, clareador.entrada, null, null,
                )
            } else {
                existente.resize(larguraCaptura, pedido.altura, densidade)
                existente.surface = clareador.entrada
            }
            return true
        }

        override fun soltar() {
            runCatching { tela?.surface = null }
        }

        override fun fechar() {
            tela?.release()
            projecao.stop()
        }
    }

    /** Tela em que só entram o painel e os apps abertos por ele, sem mexer na do celular. */
    private inner class FonteVirtual : Fonte {
        private var tela: Int? = null
        private var medidas: Triple<Int, Int, Int>? = null
        private var fechada = false

        // Ao soltar a tela, os apps dela vêm para a frente no celular: só pode ser na hora em que o cabo sai.
        override val espera = 0L
        override val serve get() = Central.virtual != null && Ajudante.vivo

        @Synchronized
        override fun apontar(clareador: Clareador, pedido: PedidoVideo, larguraCaptura: Int): Boolean {
            if (fechada) return false
            val densidade = RegrasJanela.densidadeVirtual(resources.displayMetrics.densityDpi, Central.telaReal, pedido)
            val nova = Ajudante.tela(pedido.largura, pedido.altura, densidade, clareador.entrada) ?: return false
            medidas = Triple(pedido.largura, pedido.altura, densidade)
            if (nova != tela) {
                tela = nova
                principal.post { mostrarPainel(nova) }
            }
            return true
        }

        /** O vídeo termina depois do serviço: sem [fechada], pediria de volta a tela já solta. */
        @Synchronized
        override fun soltar() {
            val (l, a, d) = medidas ?: return
            if (!fechada && Ajudante.vivo) Ajudante.tela(l, a, d, null)
        }

        @Synchronized
        override fun fechar() {
            fechada = true
            Ajudante.soltar()
        }
    }

    /** Sem a tela virtual, os apps dela caem na do celular, e o toque da central cairia neles. */
    private fun trazerPainel() {
        if (Reinicio.emCurso) return
        startActivity(Intent(this, TelaPainel::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private fun mostrarPainel(numero: Int) {
        val tela = getSystemService(DisplayManager::class.java).getDisplay(numero)
        if (encerrando || tela == null) return
        botao?.esconder()
        botao = BotaoVoltar(createDisplayContext(tela), tela)
        faixa?.esconder()
        faixa = FaixaLigacao(createDisplayContext(tela), tela)
        mensagem?.esconder()
        mensagem = FaixaMensagem(createDisplayContext(tela), tela, ::avaliarLigacao)
        Mensagens.comecar()
        Mensagens.aoAbrir = { mensagem?.abrir(it) }
        telaVirtual = numero
        Ligacoes.religarSeFaltar(this)
        CamadaToque.aoSair = { TelaCentral.abrir(this, numero) }
        CamadaToque.aoTocarCamera = ::abrirCamera
        CelularLivre.aoMudar = ::mudarTrava
        if (!cameraAberta && !CelularLivre.livre) camada.mostrar()
        TelaCentral.abrir(this, numero)
    }

    private fun mudarTrava() {
        if (encerrando) return
        // A câmera era a única folga da trava: sem ela, é um app como outro.
        largarCamera()
        Ajudante.travarBotoes(!CelularLivre.livre)
        if (CelularLivre.livre) {
            camada.esconder()
        } else if (Central.conectada && Ajudante.vivo) {
            camada.mostrar()
            principal.postDelayed(trazerSePreso, RegrasCelularLivre.PODE_SER_O_CABO_MS)
        }
    }

    private val trazerSePreso = Runnable {
        if (!encerrando && !CelularLivre.livre && !cameraAberta && Central.conectada && !TelaPainel.retomada) trazerPainel()
    }

    private var vigiaCamera: VigiaCamera? = null

    /** Só ela sai da trava: a central segue com a imagem, e o toque dela cai na câmera até a volta. */
    private fun abrirCamera() {
        if (cameraAberta || CelularLivre.livre || encerrando || Ligacoes.daFaixa() != null) return
        val pedido = Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)
        val apps = packageManager.queryIntentActivities(pedido, PackageManager.MATCH_DEFAULT_ONLY).map {
            val sistema = it.activityInfo.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM != 0
            AppCamera(it.activityInfo.packageName, it.activityInfo.name, sistema)
        }
        val camera = RegrasCamera.escolher(apps)
        if (camera == null) {
            Toast.makeText(this, "Não achei a câmera do celular", Toast.LENGTH_LONG).show()
            return
        }
        cameraAberta = true
        vigiaCamera = VigiaCamera(camera.pacote, packageName, SystemClock.elapsedRealtime())
        Ajudante.travarBotoes(false)
        camada.esconder()
        Registro.anotar("Câmera aberta no celular")
        try {
            startActivity(
                pedido.setClassName(camera.pacote, camera.tela).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                ActivityOptions.makeBasic().setLaunchDisplayId(Display.DEFAULT_DISPLAY).toBundle(),
            )
            principal.postDelayed(vigiarCamera, VigiaCamera.PASSO_MS)
        } catch (e: RuntimeException) {
            Registro.anotar("A câmera não abriu: ${e.javaClass.simpleName}")
            fecharCamera()
        }
    }

    private val vigiarCamera = object : Runnable {
        override fun run() {
            if (!cameraAberta) return
            thread(name = "camera-vigia") {
                val pacote = Ajudante.naFrenteNoCelular()
                principal.post {
                    if (vigiaCamera?.acabou(SystemClock.elapsedRealtime(), pacote) == true) fecharCamera()
                    else principal.postDelayed(this, VigiaCamera.PASSO_MS)
                }
            }
        }
    }

    private fun fecharCamera() {
        if (!cameraAberta) return
        largarCamera()
        if (encerrando) return
        Ajudante.travarBotoes(true)
        camada.mostrar()
        trazerPainel()
        Registro.anotar("Câmera fechada")
    }

    private fun largarCamera() {
        cameraAberta = false
        vigiaCamera = null
        principal.removeCallbacks(vigiarCamera)
    }

    private fun avaliarBotao() {
        val mostrar = RegrasPainel.mostrarBotao(
            capturando = ativo,
            conectada = Central.conectada,
            permitido = Settings.canDrawOverlays(this),
            painelNaFrente = TelaPainel.naFrente,
        )
        if (mostrar) botao?.mostrar() else botao?.esconder()
        avaliarLigacao()
    }

    private fun afastarTelefone(chamada: Chamada?) {
        val agora = SystemClock.uptimeMillis()
        val nova = chamada?.let { it.id to it.estado }
        if (nova != chamadaVista) {
            chamadaVista = nova
            chamadaMudou = agora
        }
        val voltou = noTelefone && TelaPainel.naFrente
        noTelefone = TelaDividida.app == Atalho.TELEFONE && !TelaPainel.naFrente
        if (!RegrasLigacao.tirarTelefone(chamada?.let { agora - chamadaMudou }, voltou)) return
        getSystemService(TelecomManager::class.java)?.defaultDialerPackage?.let { Ajudante.tirarTelefone(it, chamada != null) }
        if (chamada == null) return
        principal.removeCallbacks(vigiarChamada)
        principal.postDelayed(vigiarChamada, VIGIA_MS)
    }

    /**
     * A tela de chamada, no celular, esconde a [CamadaToque]: o toque da central cairia nela. O painel volta sozinho
     * quando é coberto, mas ela pode chegar no meio dessa volta e ficar por cima.
     */
    private val vigiarChamada = Runnable {
        if (!TelaPainel.retomada && Central.conectada && !CelularLivre.livre) trazerPainel()
        avaliarLigacao()
    }

    private fun avaliarLigacao() {
        val chamada = Ligacoes.daFaixa()
        // Antes de a faixa aparecer: a imagem com o nome não pode ser copiada nem uma vez.
        val agora = SystemClock.uptimeMillis()
        val comMensagem = mensagem?.vaiAparecer == true || Mensagens.listaAberta || Mensagens.avisoDoAndroidNaCentral(agora)
        DiagnosticoAoVivo.sigilo.mudar(
            agora, comMensagem || RegrasLigacao.exposto(chamada != null, TelaDividida.app, TelaPainel.naFrente),
        )
        if (chamada != null) fecharCamera()
        val atual = faixa ?: return
        afastarTelefone(chamada)
        if (chamada?.estado != estadoAnotado) {
            estadoAnotado = chamada?.estado
            Registro.anotar(RegrasLigacao.linha(estadoAnotado))
        }
        if (chamada == null) {
            atual.esconder()
        } else {
            Ligacoes.procurarNomes()
            // As telas do Android escondem as janelas de qualquer app: a faixa só aparece depois de sair delas.
            if (Ajudante.comSaida) {
                atual.esconder()
                if (chamadaTrazida != chamada.id) telaVirtual?.let { TelaCentral.abrir(this, it) }
            } else {
                atual.mostrar(chamada, Ligacoes.vivaVoz, TelaDividida.mapaNaTela && TelaPainel.naFrente)
            }
            chamadaTrazida = chamada.id
        }
        avaliarMensagem(agora, chamada != null)
        botao?.teto = atual.topo ?: mensagem?.topo
    }

    private fun avaliarMensagem(agora: Long, emLigacao: Boolean) {
        val atual = mensagem ?: return
        Mensagens.religarSeFaltar(this, agora) { aceito ->
            Registro.anotar("Mensagens: leitor parado, " + if (aceito) "pedido para religar aceito" else "pedido para religar recusado")
        }
        if (emLigacao || Ajudante.comSaida) return atual.sair()
        val aberta = Mensagens.aberta != null
        Mensagens.passo(this, agora)
        atual.atualizar(TelaDividida.mapaNaTela && TelaPainel.naFrente)
        if (aberta != mensagemAberta) {
            mensagemAberta = aberta
            if (aberta) Registro.anotar("Mensagem: aberta")
        }
        val resposta = Mensagens.resposta
        if (resposta != respostaAnotada) {
            respostaAnotada = resposta
            if (resposta != null) Registro.anotar("Mensagem: ${resposta.texto}")
        }
    }

    override fun onConfigurationChanged(nova: Configuration) {
        super.onConfigurationChanged(nova)
        botao?.reposicionar()
    }

    private fun executar(fonte: Fonte) {
        var semCentralDesde = 0L
        try {
            while (!encerrando) {
                val pedido = Central.pedido
                if (pedido != null) {
                    semCentralDesde = 0
                    if (!fonte.serve) {
                        Registro.anotar("A imagem que a central espera é outra: envio encerrado")
                        principal.post(::trazerPainel)
                        break
                    }
                    try {
                        transmitir(fonte, pedido)
                    } catch (e: IOException) {
                        Registro.anotar("Envio interrompido: ${e.message}")
                    }
                } else if (Central.conectada) {
                    semCentralDesde = 0
                } else {
                    JanelaCheia.devolver(this)
                    val agora = SystemClock.elapsedRealtime()
                    if (semCentralDesde == 0L) semCentralDesde = agora
                    if (agora - semCentralDesde > fonte.espera) {
                        Registro.anotar("Sem central: envio desligado")
                        break
                    }
                }
                SystemClock.sleep(100)
            }
        } catch (e: RuntimeException) {
            if (!encerrando) Registro.anotar("Erro no vídeo: $e")
        } finally {
            stopSelf()
        }
    }

    private fun transmitir(fonte: Fonte, pedido: PedidoVideo) {
        val codificador = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        var superficie: Surface? = null
        var clareador: Clareador? = null
        val parte = Central.parte
        val larguraCaptura = RegrasJanela.larguraCaptura(pedido, Central.telaReal.maior, parte)
        if (parte != null) JanelaCheia.preparar(this)
        if (Central.virtual == null) BotoesAndroid.esconder(this)
        try {
            codificador.configure(formato(pedido), null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            superficie = codificador.createInputSurface()
            codificador.start()
            clareador = Clareador(superficie, pedido.largura, pedido.altura, larguraCaptura)
            if (!fonte.apontar(clareador, pedido, larguraCaptura)) throw IOException("a tela virtual não abriu")
            Registro.anotar("Vídeo iniciado: ${pedido.largura}x${pedido.altura}, ${pedido.bitrate / 1000} kbps, ${codificador.name}" + when {
                    Central.virtual != null -> ", tela virtual"
                    parte != null -> ", tela cheia de $parte pontos"
                    else -> ""
                })
            enviarQuadros(codificador, clareador, pedido, fonte)
        } finally {
            fonte.soltar()
            clareador?.fechar()
            runCatching { codificador.stop() }
            codificador.release()
            superficie?.release()
        }
    }

    private fun formato(pedido: PedidoVideo) =
        MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, pedido.largura, pedido.altura).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, pedido.bitrate)
            setInteger(MediaFormat.KEY_FRAME_RATE, 30)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            // Tela parada não gera quadros: repete o último para a central não ficar sem imagem.
            setLong(MediaFormat.KEY_REPEAT_PREVIOUS_FRAME_AFTER, 100_000)
            if (Build.VERSION.SDK_INT >= 29) setInteger(MediaFormat.KEY_MAX_B_FRAMES, 0)
        }

    private fun enviarQuadros(codificador: MediaCodec, clareador: Clareador, pedido: PedidoVideo, fonte: Fonte) {
        val info = MediaCodec.BufferInfo()
        var cabecalho: ByteArray? = null
        var esperandoImagemCompleta = true
        val ritmo = RitmoImagemCompleta()
        var quadros = 0
        var completas = 0
        var maiorQuadro = 0
        var maiorDemora = 0L
        var bytes = 0L
        var inicioResumo = SystemClock.elapsedRealtime()

        while (!encerrando && Central.pedido == pedido && fonte.serve) {
            val agora = SystemClock.elapsedRealtime()
            if (Central.querImagemCompleta) {
                Central.querImagemCompleta = false
                esperandoImagemCompleta = true
                ritmo.pedirJa()
            }
            if (ritmo.devePedir(agora, esperandoImagemCompleta, Central.pausada)) {
                codificador.setParameters(Bundle().apply { putInt(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME, 0) })
                clareador.redesenhar()
            }
            if (agora - inicioResumo >= RESUMO_MS) {
                Registro.anotar(
                    "Vídeo: ${quadros * 1000L / (agora - inicioResumo)} quadros/s, ${bytes / (agora - inicioResumo)} KB/s, " +
                        "$completas completas, maior ${maiorQuadro / 1024} KB, demora máx. $maiorDemora ms",
                )
                quadros = 0
                completas = 0
                maiorQuadro = 0
                maiorDemora = 0
                bytes = 0
                inicioResumo = agora
            }

            val indice = codificador.dequeueOutputBuffer(info, 100_000)
            if (indice == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                cabecalho = lerCabecalho(codificador.outputFormat)
                continue
            }
            if (indice < 0) continue

            val completa = info.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME != 0
            val configuracao = info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0
            // Um quadro perdido estraga os seguintes: depois de pausa, só recomeça por uma imagem completa.
            if (Central.pausada) esperandoImagemCompleta = true
            val inicial = cabecalho
            val enviar = !configuracao && info.size > 0 && inicial != null && !Central.pausada &&
                (completa || !esperandoImagemCompleta)
            val dados = if (enviar) {
                ByteArray(info.size).also { destino ->
                    codificador.getOutputBuffer(indice)!!.apply { position(info.offset) }.get(destino)
                }
            } else {
                null
            }
            codificador.releaseOutputBuffer(indice, false)
            if (dados == null || inicial == null) continue

            if (esperandoImagemCompleta) {
                enviarVideo(inicial)
                esperandoImagemCompleta = false
            }
            val inicioEnvio = SystemClock.elapsedRealtime()
            enviarVideo(dados)
            val fimEnvio = SystemClock.elapsedRealtime()
            if (completa) {
                completas++
                ritmo.enviada(fimEnvio)
            }
            val demora = fimEnvio - inicioEnvio
            maiorDemora = maxOf(maiorDemora, demora)
            maiorQuadro = maxOf(maiorQuadro, dados.size)
            if (RitmoImagemCompleta.engasgou(demora)) {
                Registro.anotar("A central parou de receber por $demora ms")
                esperandoImagemCompleta = true
                ritmo.pedirJa()
            }
            if (AnimacaoCarro.enviou(Central.conexoes, inicioEnvio, fimEnvio, RitmoImagemCompleta.engasgou(demora))) {
                Registro.anotar("Carro parado até a próxima conexão")
            }
            if (RitmoMapa.enviou(Central.conexoes, demora, TelaPainel.mapaNaTela)) Registro.anotar("GPS: mapa a 15 por segundo até a próxima conexão")
            quadros++
            bytes += dados.size
        }
    }

    private fun lerCabecalho(formato: MediaFormat): ByteArray =
        listOf("csd-0", "csd-1").mapNotNull { formato.getByteBuffer(it) }.fold(ByteArray(0)) { soma, parte ->
            soma + ByteArray(parte.remaining()).also { parte.duplicate().get(it) }
        }

    private var giroInformado = -1

    /**
     * Com o painel na tela virtual, o Android responde ao serviço pela posição dela, sempre em pé, e a central
     * trocaria os lados do toque: vale o que diz a tela que está mesmo no celular.
     */
    private fun giroDoCelular() = if (Central.virtual != null) {
        TelaPainel.giro
    } else {
        getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY).rotation
    }

    private fun enviarVideo(h264: ByteArray) {
        val giro = giroDoCelular() * 90
        if (giro != giroInformado) {
            giroInformado = giro
            Registro.anotar("Posição do celular informada: $giro graus")
        }
        Central.enviar(
            Protocolo.montar("VDAT", tamanhoCampos = 12 + h264.size) {
                putInt(System.currentTimeMillis().toInt())
                putInt(giro)
                putInt(h264.size)
                put(h264)
            },
        )
    }

    private fun mostrarNotificacao(virtual: Boolean) {
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(CANAL, "Espelhamento", NotificationManager.IMPORTANCE_LOW))
        val abrir = PendingIntent.getActivity(
            this, 0, Intent(this, TelaPainel::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        val notificacao = Notification.Builder(this, CANAL)
            .setContentTitle("Tela sendo enviada à central")
            .setSmallIcon(android.R.drawable.ic_menu_slideshow)
            .setContentIntent(abrir)
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= 29) {
            val tipo = if (virtual) ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE else ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            startForeground(1, notificacao, tipo)
        } else {
            startForeground(1, notificacao)
        }
    }

    override fun onDestroy() {
        encerrando = true
        ativo = false
        principal.removeCallbacks(conferirBotao)
        principal.removeCallbacks(vigiarChamada)
        SomDoCarro.parar()
        largarCamera()
        TelaPainel.aoMudarFrente = null
        TelaDividida.aoMudar = null
        Ligacoes.aoMudar = null
        if (faixa != null) Ligacoes.largarSom()
        faixa?.esconder()
        faixa = null
        Mensagens.aoMudar = null
        Mensagens.aoAbrir = null
        Mensagens.soltar()
        mensagem?.esconder()
        mensagem = null
        Musica.desligar(this)
        botao?.esconder()
        JanelaCheia.devolver(this)
        TelaCentral.fechar()
        fonte?.fechar()
        camada.esconder()
        CamadaToque.aoSair = null
        CamadaToque.aoTocarCamera = null
        principal.removeCallbacks(trazerSePreso)
        CelularLivre.aoMudar = null
        CelularLivre.parar()
        CamadaToque.cancelar()
        // Com o cabo fora ela já é nula, e quem devolve a frente ao app que a pessoa usava é o ajudante.
        if (Central.virtual != null) trazerPainel()
        Registro.anotar("Espelhamento desligado")
        super.onDestroy()
    }

    companion object {
        private const val CANAL = "espelho"
        private const val RESULTADO = "resultado"
        private const val AUTORIZACAO = "autorizacao"
        private const val VIRTUAL = "virtual"
        private const val RESUMO_MS = 10_000L
        private const val VIGIA_MS = 250L

        @Volatile
        var ativo = false
            private set

        /** A pessoa está com a câmera do celular; a central só mostra. */
        @Volatile
        var cameraAberta = false
            private set

        fun iniciar(contexto: Context, resultado: Int, autorizacao: Intent) {
            contexto.startForegroundService(
                Intent(contexto, ServicoEspelho::class.java)
                    .putExtra(RESULTADO, resultado)
                    .putExtra(AUTORIZACAO, autorizacao),
            )
        }

        /** Com a tela virtual não há captura, nem autorização a pedir. */
        fun iniciarVirtual(contexto: Context) {
            contexto.startForegroundService(Intent(contexto, ServicoEspelho::class.java).putExtra(VIRTUAL, true))
        }

        fun parar(contexto: Context) {
            contexto.stopService(Intent(contexto, ServicoEspelho::class.java))
        }
    }
}
