package br.painelcentral

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import android.os.Process
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsKokoroModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import java.io.File
import java.io.IOException
import java.util.concurrent.Executors

/** Fala as curvas por cima da música, com a voz escolhida. Usar só na thread principal. */
class VozGps(private val contexto: Context, private val pastaDaVoz: () -> File?) {
    var mudo = false
        set(valor) {
            field = valor
            if (valor) calar()
        }

    private val som = contexto.getSystemService(AudioManager::class.java)
    private val principal = Handler(Looper.getMainLooper())
    private val guardadas = FrasesGuardadas(contexto)
    private var locutor = Locutor()
    private val locutorDeRadar = LocutorDeRadar()
    private var viagem: Navegador? = null
    private var caminho: Caminho? = null
    private var tocador: MediaPlayer? = null

    private val tipo = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()

    /** "Pode baixar": o próprio Android abaixa a música e a devolve. Ligação, que toma o foco, cala a voz. */
    private val foco = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK).setAudioAttributes(tipo)
        .setOnAudioFocusChangeListener({ mudanca -> if (mudanca != AudioManager.AUDIOFOCUS_GAIN) calar() }, principal).build()

    /** Chamado a cada posição e umas vezes por segundo, com a viagem em curso ou nula. */
    fun passo(navegador: Navegador?, agora: Long) {
        if (navegador !== viagem) {
            viagem = navegador
            locutor = Locutor()
        }
        if (navegador == null) {
            if (caminho == null) return
            caminho = null
            calar()
            guardadas.preparar(emptyList(), pastaDaVoz)
            return
        }
        if (navegador.rota.caminho !== caminho) {
            caminho = navegador.rota.caminho
            guardadas.preparar(Locutor.preparar(navegador.rota, navegador.metros), pastaDaVoz)
        }
        // Calada também se acompanha a rota: ao voltar, não diz o que já passou.
        val frase = locutor.passo(agora, navegador, guardadas::duracao) ?: return
        if (!mudo && !emLigacao()) falar(frase)
    }

    /** O radar à frente, com ou sem rota. Chamar depois de [passo]: a frase da curva sai primeiro. */
    fun radar(frente: AvisoAFrente?, navegador: Navegador?, velocidade: Float?, agora: Long) {
        val curva = navegador?.curva(agora)?.second
        val frase = locutorDeRadar.passo(agora, frente, velocidade, curva, tocador == null, guardadas::duracao) ?: return
        if (!mudo && !emLigacao()) falar(frase)
    }

    /** Tocando ou em curso, de qualquer app: o WhatsApp também muda o modo do som. */
    private fun emLigacao() = som.mode != AudioManager.MODE_NORMAL

    private fun falar(frase: String) {
        calar()
        if (som.requestAudioFocus(foco) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return
        val novo = MediaPlayer()
        tocador = novo
        try {
            novo.setAudioAttributes(tipo)
            guardadas.abrir(frase, novo)
            novo.setOnCompletionListener { if (tocador === novo) calar() }
            novo.setOnErrorListener { _, _, _ ->
                if (tocador === novo) calar()
                true
            }
            novo.prepare()
            novo.start()
        } catch (_: IOException) {
            calar()
        }
    }

    fun calar() {
        val velho = tocador ?: return
        tocador = null
        velho.release()
        som.abandonAudioFocusRequest(foco)
    }

    /** A tela que falava saiu: cala, e não prepara mais nada. */
    fun encerrar() {
        calar()
        passo(null, 0)
    }
}

/** As frases gravadas no app e as que o celular gera, com nome de rua, enquanto a viagem corre. */
private class FrasesGuardadas(private val contexto: Context) {
    private val pasta = File(contexto.filesDir, "voz").apply { mkdirs() }
    private val fila = Executors.newSingleThreadExecutor { tarefa ->
        Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
            tarefa.run()
        }, "gps-voz")
    }

    /** A lista em uso; trocada quando a rota muda, e quem está gerando percebe entre uma frase e outra. */
    @Volatile
    private var lista: List<String> = emptyList()

    /** Duração das gravadas, medida na primeira vez. */
    private val medidas = mutableMapOf<String, Double>()

    private fun gerada(frase: String) = File(pasta, "${Frases.arquivo(frase)}.wav")
    private fun gravada(frase: String) = "voz/${Frases.arquivo(frase)}.ogg"

    /** Em segundos; nula para a que não está pronta. */
    fun duracao(frase: String): Double? {
        val arquivo = gerada(frase)
        if (arquivo.isFile) return (arquivo.length() - CABECALHO) / 2.0 / TAXA
        return medidas[frase] ?: try {
            MediaPlayer().run {
                try {
                    abrir(frase, this)
                    prepare()
                    duration / 1000.0
                } finally {
                    release()
                }
            }.also { medidas[frase] = it }
        } catch (_: IOException) {
            null
        }
    }

    fun abrir(frase: String, tocador: MediaPlayer) {
        val arquivo = gerada(frase)
        if (arquivo.isFile) return tocador.setDataSource(arquivo.path)
        contexto.assets.openFd(gravada(frase)).use { tocador.setDataSource(it.fileDescriptor, it.startOffset, it.length) }
    }

    /** [pastaDaVoz] confere centenas de arquivos: só fora da thread principal. */
    fun preparar(frases: List<String>, pastaDaVoz: () -> File?) {
        lista = frases
        if (frases.isEmpty()) return
        fila.execute {
            limpar()
            if (lista !== frases) return@execute
            val faltam = frases.filterNot { gerada(it).isFile }
            if (faltam.isEmpty()) return@execute
            val modelo = pastaDaVoz() ?: return@execute
            // Cerca de 400 MB de memória: só enquanto há o que gerar.
            val voz = abrirVoz(modelo)
            try {
                for (frase in faltam) {
                    if (lista !== frases) break
                    gravar(voz.generate(frase, sid = SANTA).samples, gerada(frase))
                }
            } finally {
                voz.free()
            }
        }
    }

    private fun abrirVoz(modelo: File) = OfflineTts(
        null,
        OfflineTtsConfig(
            OfflineTtsModelConfig(
                kokoro = OfflineTtsKokoroModelConfig(
                    model = "$modelo/model.int8.onnx", voices = "$modelo/voices.bin", tokens = "$modelo/tokens.txt",
                    dataDir = "$modelo/espeak-ng-data", lang = "pt-br",
                ),
                numThreads = 2,
            ),
        ),
    )

    /** Num arquivo à parte até acabar: a frase pela metade não pode tocar. */
    private fun gravar(amostras: FloatArray, destino: File) {
        val inteiro = File(pasta, "gerando.tmp")
        try {
            inteiro.writeBytes(Onda.wav(amostras, TAXA))
            inteiro.renameTo(destino)
        } catch (_: IOException) {
            inteiro.delete()
        }
    }

    private fun limpar() {
        val todas = pasta.listFiles().orEmpty().map { FraseGuardada(it.name, it.length(), it.lastModified()) }
        for (nome in RegrasFrases.vencidas(todas, System.currentTimeMillis())) File(pasta, nome).delete()
    }

    private companion object {
        const val SANTA = 44
        const val TAXA = 24_000
        const val CABECALHO = 44
    }
}
