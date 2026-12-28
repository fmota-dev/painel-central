package br.painelcentral

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.media.AudioManager
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import kotlin.concurrent.thread

/** Linhas à espera de envio, com tamanho limitado: sem sinal, as mais antigas se perdem. */
class FilaDiagnostico(private val maximo: Int = 500) {
    private val linhas = ArrayDeque<String>()

    @Synchronized
    fun por(linha: String) {
        linhas.addLast(linha)
        if (linhas.size > maximo) linhas.removeFirst()
    }

    @Synchronized
    fun lote(quantas: Int = 100): List<String> = linhas.take(quantas)

    /** Só sai da fila o que chegou; o que foi descartado durante o envio não conta de novo. */
    @Synchronized
    fun confirmar(lote: List<String>) {
        for (linha in lote) if (linhas.firstOrNull() === linha) linhas.removeFirst()
    }
}

/** Quando copiar a imagem da central: uma por vez, com intervalo, para o envio nunca atrasar o vídeo. */
class RitmoCopia(private val intervaloMs: Long = 2000) {
    private var ultima: Long? = null
    private var enviando = false

    @Synchronized
    fun podeCopiar(agora: Long): Boolean {
        if (enviando || ultima.let { it != null && agora - it < intervaloMs }) return false
        ultima = agora
        enviando = true
        return true
    }

    @Synchronized
    fun enviada() {
        enviando = false
    }
}

/**
 * Envia ao endereço colado nos ajustes o texto do registro e cópias da imagem que vai para a central, e nada mais.
 * Desligado por padrão.
 */
object DiagnosticoAoVivo {
    private const val ENDERECO = "diagnosticoEndereco"
    private const val ATE = "diagnosticoAte"
    private const val VALIDADE_MS = 6 * 60 * 60 * 1000L
    private val FORMATO = Regex("""https://(?:[a-z0-9-]+\.)+trycloudflare\.com/[A-Za-z0-9_-]{20,}""")

    private class Envio(val endereco: String, val ate: Long) {
        val fila = FilaDiagnostico()
        val ritmo = RitmoCopia()
    }

    @Volatile
    private var envio: Envio? = null

    /** Quem liga não sai do celular: com o nome ou o número à mostra, a imagem não é copiada. */
    val sigilo = Sigilo()

    /** O mesmo, para as telas do GPS que mostram lugares. */
    val sigiloGps = Sigilo()
    private var som: AudioManager? = null

    /** O som do celular também diz: sem a tela virtual, o aviso de uma ligação de qualquer app aparece na imagem. */
    fun imagemLivre(agora: Long) = sigilo.podeCopiar(agora) && sigiloGps.podeCopiar(agora) && som?.let { RegrasLigacao.emChamada(it.mode) } != true

    val ligado: Boolean get() = envio != null

    /** Só o túnel do teste é aceito: qualquer outro texto copiado é ignorado. */
    fun enderecoValido(texto: String): String? = texto.trim().takeIf(FORMATO::matches)

    fun carregar(contexto: Context) {
        som = contexto.getSystemService(AudioManager::class.java)
        val salvo = preferencias(contexto)
        val endereco = salvo.getString(ENDERECO, null) ?: return
        if (ligado) return
        if (System.currentTimeMillis() < salvo.getLong(ATE, 0)) iniciar(Envio(endereco, salvo.getLong(ATE, 0))) else desligar(contexto)
    }

    fun ligar(contexto: Context, texto: String): Boolean {
        val endereco = enderecoValido(texto) ?: return false
        val ate = System.currentTimeMillis() + VALIDADE_MS
        preferencias(contexto).edit().putString(ENDERECO, endereco).putLong(ATE, ate).apply()
        iniciar(Envio(endereco, ate))
        Registro.anotar("Diagnóstico ao vivo ligado")
        return true
    }

    fun desligar(contexto: Context) {
        preferencias(contexto).edit().remove(ENDERECO).remove(ATE).apply()
        Registro.aoAnotar = null
        envio = null
    }

    private fun iniciar(novo: Envio) {
        envio = novo
        Registro.aoAnotar = novo.fila::por
        thread(name = "diagnostico", isDaemon = true, priority = Thread.MIN_PRIORITY) {
            while (envio === novo && System.currentTimeMillis() < novo.ate) {
                val lote = novo.fila.lote()
                if (lote.isNotEmpty() && enviar(novo.endereco, lote)) novo.fila.confirmar(lote)
                Thread.sleep(2000)
            }
            if (envio === novo) {
                Registro.aoAnotar = null
                envio = null
            }
        }
    }

    /** Hora de copiar a imagem? Quem recebe sim deve terminar com [mandarImagem]. */
    fun querImagem(agora: Long): Boolean {
        val atual = envio ?: return false
        return System.currentTimeMillis() < atual.ate && atual.ritmo.podeCopiar(agora)
    }

    /** [pontos] em RGBA, de baixo para cima, como a placa gráfica entrega. Sem sinal, a imagem se perde. */
    fun mandarImagem(pontos: ByteBuffer, largura: Int, altura: Int) {
        val atual = envio ?: return
        thread(name = "diagnostico-imagem", isDaemon = true, priority = Thread.MIN_PRIORITY) {
            try {
                val virada = Bitmap.createBitmap(largura, altura, Bitmap.Config.ARGB_8888)
                virada.copyPixelsFromBuffer(pontos)
                val certa = Bitmap.createBitmap(virada, 0, 0, largura, altura, Matrix().apply { setScale(1f, -1f) }, false)
                val jpeg = ByteArrayOutputStream().also { certa.compress(Bitmap.CompressFormat.JPEG, 70, it) }.toByteArray()
                // Pode ter sido desligado enquanto a imagem era preparada.
                if (envio === atual) enviar("${atual.endereco}/imagem", "image/jpeg", jpeg)
            } finally {
                atual.ritmo.enviada()
            }
        }
    }

    private fun enviar(endereco: String, lote: List<String>) =
        enviar(endereco, "text/plain; charset=utf-8", lote.joinToString("\n").toByteArray())

    private fun enviar(endereco: String, tipo: String, dados: ByteArray): Boolean = try {
        val conexao = URL(endereco).openConnection() as HttpURLConnection
        try {
            conexao.requestMethod = "POST"
            conexao.connectTimeout = 8000
            conexao.readTimeout = 8000
            conexao.doOutput = true
            conexao.setRequestProperty("Content-Type", tipo)
            conexao.outputStream.use { it.write(dados) }
            conexao.responseCode in 200..299
        } finally {
            conexao.disconnect()
        }
    } catch (_: Exception) {
        // Sem sinal: tenta de novo no próximo ciclo. Anotar aqui encheria a própria fila.
        false
    }

    private fun preferencias(contexto: Context) = contexto.getSharedPreferences("ajustes", Context.MODE_PRIVATE)
}
