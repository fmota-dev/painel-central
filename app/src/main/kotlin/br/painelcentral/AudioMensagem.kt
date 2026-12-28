package br.painelcentral

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import kotlin.concurrent.thread

/** Toca o áudio de uma mensagem no som do celular, que é o do carro, com a música pausada enquanto isso. */
class AudioMensagem(private val contexto: Context, private val aoMudar: () -> Unit) {
    enum class Estado { PARADO, PROCURANDO, TOCANDO, SEM_ARQUIVO }

    private val principal = Handler(Looper.getMainLooper())
    private val som = contexto.getSystemService(AudioManager::class.java)
    private var tocador: MediaPlayer? = null
    private var foco: AudioFocusRequest? = null

    /** Muda a cada pedido: o arquivo que chega depois de a pessoa desistir não toca. */
    private var vez = 0

    var marca: Marca? = null
        private set
    var estado = Estado.PARADO
        private set
    val ocupado get() = estado == Estado.PROCURANDO || estado == Estado.TOCANDO

    fun alternar(mensagem: Mensagem) {
        val mesma = marca == mensagem.marca && ocupado
        parar()
        if (mesma) return
        marca = mensagem.marca
        mudar(Estado.PROCURANDO)
        val minha = vez
        thread(name = "mensagem-audio") {
            val arquivo = achar(mensagem)
            val fonte = arquivo?.let { Ajudante.abrirAudio(it.caminho) }
            principal.post {
                if (minha != vez) fonte?.close() else if (fonte == null) mudar(Estado.SEM_ARQUIVO) else tocar(fonte)
            }
        }
    }

    private fun achar(mensagem: Mensagem): ArquivoZap? {
        if (mensagem.duracaoS == null) return null
        val perto = Ajudante.audios().orEmpty().filter { RegrasMensagens.noHorario(it.modificado, mensagem.hora) }
        return RegrasMensagens.audio(perto.map { it.copy(duracaoMs = duracao(it.caminho)) }, mensagem)
    }

    private fun duracao(caminho: String): Long = Ajudante.abrirAudio(caminho)?.use { aberto ->
        val leitor = MediaMetadataRetriever()
        try {
            leitor.setDataSource(aberto.fileDescriptor)
            leitor.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
        } catch (_: RuntimeException) {
            null
        } finally {
            leitor.release()
        }
    } ?: 0

    private fun tocar(fonte: android.os.ParcelFileDescriptor) {
        val tipo = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
        val pedido = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT).setAudioAttributes(tipo)
            .setOnAudioFocusChangeListener(::mudouOFoco, principal).build()
        if (som.requestAudioFocus(pedido) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
            fonte.close()
            return mudar(Estado.PARADO)
        }
        foco = pedido
        val novo = MediaPlayer()
        tocador = novo
        try {
            novo.setAudioAttributes(tipo)
            fonte.use { novo.setDataSource(it.fileDescriptor) }
            novo.setOnCompletionListener { parar() }
            novo.setOnErrorListener { _, _, _ -> parar().let { true } }
            novo.prepare()
            novo.start()
            mudar(Estado.TOCANDO)
        } catch (_: java.io.IOException) {
            parar()
            mudar(Estado.SEM_ARQUIVO)
        }
    }

    /** A voz do mapa pede só um instante: o áudio abaixa e continua. Ligação ou outro tocador o param. */
    private fun mudouOFoco(mudanca: Int) {
        when (mudanca) {
            AudioManager.AUDIOFOCUS_GAIN -> tocador?.setVolume(1f, 1f)
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> tocador?.setVolume(0.3f, 0.3f)
            else -> parar()
        }
    }

    /** Devolve o som à música. */
    fun parar() {
        vez++
        tocador?.release()
        tocador = null
        foco?.let(som::abandonAudioFocusRequest)
        foco = null
        if (estado != Estado.PARADO) mudar(Estado.PARADO)
    }

    private fun mudar(novo: Estado) {
        estado = novo
        aoMudar()
    }
}
