package br.painelcentral

import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.view.KeyEvent

/** O que a tela mostra da música. Sem [nome], só os botões funcionam. */
data class EstadoMusica(
    val tocando: Boolean = false,
    val nome: String? = null,
    val artista: String? = null,
    val capa: Bitmap? = null,
    val posicaoMs: Long = 0,
    val duracaoMs: Long = 0,
)

enum class ComandoMusica { ANTERIOR, ALTERNAR, PROXIMA }

/** Vazio de propósito: ter o acesso ligado é o que libera as sessões de mídia; nenhuma notificação é lida. */
class AcessoMusica : NotificationListenerService() {
    /** O Android religa este serviço quando o app morre ou o celular reinicia: hora de devolver o que ficou mudado nele. */
    override fun onListenerConnected() {
        JanelaCheia.devolver(this)
        Depuracao.conferir(applicationContext)
        Depuracao.conferirPergunta(applicationContext)
        Depuracao.reabrirPorta(applicationContext)
    }
}

/**
 * Música que toca no celular. Nome e capa exigem o acesso a notificações; sem ele, os botões seguem
 * por tecla de mídia.
 * Usar na thread principal.
 */
object Musica {
    private const val CONSULTA_MS = 2000L

    private val principal = Handler(Looper.getMainLooper())
    private val donos = mutableMapOf<Any, () -> Unit>()
    private val sessoes = mutableListOf<Sessao>()
    private val inicio = InicioMusica()
    private var consulta: Consulta? = null
    private var ultimoComando: Long? = null
    private var playerPendente = false

    var liberada = false
        private set

    /** [aoMudar] é chamado quando a música, a capa ou o estado mudam, enquanto [dono] não desligar. */
    fun ligar(contexto: Context, dono: Any, aoMudar: () -> Unit) {
        donos[dono] = aoMudar
        if (consulta == null) consulta = Consulta(contexto.applicationContext).also { it.run() }
    }

    fun desligar(dono: Any) {
        donos.remove(dono)
        if (donos.isNotEmpty()) return
        consulta?.let(principal::removeCallbacks)
        consulta = null
        sessoes.forEach(Sessao::soltar)
        sessoes.clear()
    }

    fun estado(contexto: Context): EstadoMusica {
        val atual = atual() ?: return EstadoMusica(tocando = som(contexto).isMusicActive)
        val dados = atual.dados
        val reproducao = atual.reproducao
        val duracao = dados?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0
        return EstadoMusica(
            tocando = atual.tocando,
            nome = atual.nome,
            artista = dados?.getString(MediaMetadata.METADATA_KEY_ARTIST)
                ?: dados?.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE),
            capa = atual.capa,
            posicaoMs = reproducao?.let {
                RegrasMusica.posicao(
                    it.position, it.lastPositionUpdateTime, SystemClock.elapsedRealtime(), it.playbackSpeed, atual.tocando, duracao,
                )
            } ?: 0,
            duracaoMs = maxOf(0, duracao),
        )
    }

    /** Verdadeiro uma vez por música começada, enquanto ela toca. */
    fun consumirInicio(): Boolean {
        val abrir = playerPendente && atual()?.tocando == true
        playerPendente = false
        return abrir
    }

    /** O player já está à vista: a música que começou não precisa abri-lo de novo. */
    fun esquecerInicio() {
        playerPendente = false
    }

    fun comandar(contexto: Context, comando: ComandoMusica) {
        ultimoComando = SystemClock.elapsedRealtime()
        val atual = atual()
        if (atual != null) {
            val controle = atual.controle.transportControls
            when (comando) {
                ComandoMusica.ANTERIOR -> controle.skipToPrevious()
                ComandoMusica.ALTERNAR -> if (atual.tocando) controle.pause() else controle.play()
                ComandoMusica.PROXIMA -> controle.skipToNext()
            }
            return
        }
        val tecla = when (comando) {
            ComandoMusica.ANTERIOR -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
            ComandoMusica.ALTERNAR -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
            ComandoMusica.PROXIMA -> KeyEvent.KEYCODE_MEDIA_NEXT
        }
        for (acao in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) som(contexto).dispatchMediaKeyEvent(KeyEvent(acao, tecla))
    }

    private fun atual(): Sessao? =
        RegrasMusica.escolher(sessoes.map { RegrasMusica.Sessao(it.tocando, it.nome != null) })?.let(sessoes::get)

    private fun receber(contexto: Context, novoAcesso: Boolean, fichas: List<MediaSession.Token>) {
        val mudou = liberada != novoAcesso || sessoes.map { it.ficha } != fichas
        liberada = novoAcesso
        if (mudou) {
            val antigas = sessoes.associateBy { it.ficha }
            sessoes.filter { it.ficha !in fichas }.forEach(Sessao::soltar)
            sessoes.clear()
            fichas.mapTo(sessoes) { antigas[it] ?: Sessao(contexto, it) }
        }
        conferir(mudou)
    }

    private fun conferir(avisar: Boolean) {
        val tocando = atual()?.tocando == true
        if (inicio.comecou(SystemClock.elapsedRealtime(), tocando, ultimoComando)) playerPendente = true
        if (avisar) donos.values.toList().forEach { it() }
    }

    private fun som(contexto: Context) = contexto.getSystemService(AudioManager::class.java)

    /** Uma sessão de mídia; os dados chegam por aviso, sem buscar a capa de novo a cada segundo. */
    private class Sessao(contexto: Context, val ficha: MediaSession.Token) : MediaController.Callback() {
        val controle = MediaController(contexto, ficha)
        var dados: MediaMetadata? = controle.metadata
        var reproducao: PlaybackState? = controle.playbackState
        var capa: Bitmap? = lerCapa()

        val nome: String?
            get() = (dados?.getString(MediaMetadata.METADATA_KEY_TITLE) ?: dados?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE))
                ?.takeIf(String::isNotBlank)

        val tocando get() = when (reproducao?.state) {
            PlaybackState.STATE_PLAYING, PlaybackState.STATE_BUFFERING -> true
            else -> false
        }

        init {
            controle.registerCallback(this, principal)
        }

        fun soltar() = controle.unregisterCallback(this)

        override fun onMetadataChanged(novos: MediaMetadata?) {
            dados = novos
            // O app de música repete a mesma imagem em outro objeto, e o player se refaria à toa.
            lerCapa().let { nova -> if (nova == null || capa?.sameAs(nova) != true) capa = nova }
            conferir(true)
        }

        override fun onPlaybackStateChanged(novo: PlaybackState?) {
            reproducao = novo
            conferir(true)
        }

        private fun lerCapa() = dados?.let {
            it.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART) ?: it.getBitmap(MediaMetadata.METADATA_KEY_ART)
                ?: it.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
        }
    }

    /** O Android só mostra as sessões a quem tem o acesso a notificações ligado. */
    private class Consulta(private val contexto: Context) : Runnable {
        private val gerente = contexto.getSystemService(MediaSessionManager::class.java)

        override fun run() {
            val fichas = try {
                if (acessoLigado(contexto)) gerente.getActiveSessions(servico(contexto)).map { it.sessionToken } else null
            } catch (_: SecurityException) {
                // O acesso pode ser desligado entre a conferência e a leitura.
                null
            }
            receber(contexto, fichas != null, fichas.orEmpty())
            principal.postDelayed(this, CONSULTA_MS)
        }
    }

    private fun servico(contexto: Context) = ComponentName(contexto, AcessoMusica::class.java)

    private fun acessoLigado(contexto: Context): Boolean {
        if (Build.VERSION.SDK_INT >= 27) {
            return contexto.getSystemService(NotificationManager::class.java).isNotificationListenerAccessGranted(servico(contexto))
        }
        return Settings.Secure.getString(contexto.contentResolver, "enabled_notification_listeners").orEmpty()
            .split(":").any { ComponentName.unflattenFromString(it) == servico(contexto) }
    }
}
