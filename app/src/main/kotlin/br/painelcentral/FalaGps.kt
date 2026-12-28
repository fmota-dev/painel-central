package br.painelcentral

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer

/** Ouve o destino pelo reconhecedor do Android, com a música em pausa. Usar só na thread principal, com o microfone permitido. */
class FalaGps(private val contexto: Context, private val aoOuvir: (String) -> Unit, private val aoAcabar: (String?) -> Unit) : RecognitionListener {
    private val principal = Handler(Looper.getMainLooper())
    private val som = contexto.getSystemService(AudioManager::class.java)
    private var ouvinte: SpeechRecognizer? = null
    private var ultimo = ""
    private val foco = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
        .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
        .setOnAudioFocusChangeListener({ }, principal).build()

    /** De 0 a 1: a altura da voz, para as barras da tela. */
    var volume = 0f
        private set

    val ouvindo get() = ouvinte != null

    fun ouvir() {
        cancelar()
        if (!SpeechRecognizer.isRecognitionAvailable(contexto)) {
            principal.post { aoAcabar(null) }
            return
        }
        som.requestAudioFocus(foco)
        ultimo = ""
        val novo = SpeechRecognizer.createSpeechRecognizer(contexto)
        ouvinte = novo
        novo.setRecognitionListener(this)
        novo.startListening(
            Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE, "pt-BR")
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM).putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true),
        )
        principal.postDelayed(desistir, LIMITE_MS)
    }

    /** Passado o prazo, vale o que já se entendeu. */
    private val desistir = Runnable { acabar(ultimo.ifEmpty { null }) }

    private fun acabar(texto: String?) {
        if (ouvinte == null) return
        cancelar()
        aoAcabar(texto)
    }

    /** Solta o microfone e devolve a música. */
    fun cancelar() {
        principal.removeCallbacks(desistir)
        volume = 0f
        val velho = ouvinte ?: return
        ouvinte = null
        velho.destroy()
        som.abandonAudioFocusRequest(foco)
    }

    private fun melhor(resultado: Bundle?) = resultado?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim()?.ifEmpty { null }

    override fun onPartialResults(parcial: Bundle?) {
        val texto = melhor(parcial) ?: return
        ultimo = texto
        aoOuvir(texto)
        // Quem está falando não perde a vez no meio da frase.
        principal.removeCallbacks(desistir)
        principal.postDelayed(desistir, SILENCIO_MS)
    }

    override fun onResults(resultado: Bundle?) = acabar(melhor(resultado) ?: ultimo.ifEmpty { null })
    override fun onError(erro: Int) = acabar(ultimo.ifEmpty { null })
    override fun onRmsChanged(decibeis: Float) {
        volume = ((decibeis + 2) / 12).coerceIn(0f, 1f)
    }

    override fun onReadyForSpeech(parametros: Bundle?) = Unit
    override fun onBeginningOfSpeech() = Unit
    override fun onBufferReceived(som: ByteArray?) = Unit
    override fun onEndOfSpeech() = Unit
    override fun onEvent(tipo: Int, parametros: Bundle?) = Unit

    private companion object {
        const val LIMITE_MS = 10_000L
        const val SILENCIO_MS = 5_000L
    }
}
