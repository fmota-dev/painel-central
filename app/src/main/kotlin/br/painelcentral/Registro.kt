package br.painelcentral

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Registro do teste: aparece na tela e fica num arquivo interno, para ler depois do carro. */
object Registro {
    private const val LINHAS_NA_TELA = 200
    private const val TAMANHO_MAXIMO = 500_000L
    private val principal = Handler(Looper.getMainLooper())
    private val hora = SimpleDateFormat("dd/MM HH:mm:ss.SSS", Locale.ROOT)
    private val linhas = ArrayDeque<String>()
    private var arquivo: File? = null

    /** Chamado na thread principal a cada linha nova. */
    var aoMudar: (() -> Unit)? = null

    /** Recebe cada linha nova; precisa voltar na hora, porque o vídeo também anota aqui. */
    @Volatile
    var aoAnotar: ((String) -> Unit)? = null

    @Synchronized
    fun iniciar(contexto: Context) {
        if (arquivo != null) return
        arquivo = File(contexto.filesDir, "registro.txt").also { if (it.length() > TAMANHO_MAXIMO) it.delete() }
    }

    @Synchronized
    fun anotar(texto: String) {
        val linha = "${hora.format(Date())} $texto"
        Log.i("PainelCentral", texto)
        linhas.addLast(linha)
        if (linhas.size > LINHAS_NA_TELA) linhas.removeFirst()
        runCatching { arquivo?.appendText(linha + "\n") }
        aoAnotar?.invoke(linha)
        principal.post { aoMudar?.invoke() }
    }

    @Synchronized
    fun texto(): String = linhas.reversed().joinToString("\n")
}
