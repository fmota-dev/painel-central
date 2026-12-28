package br.painelcentral

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.os.IBinder
import android.os.ParcelFileDescriptor

/**
 * Único lugar que usa a permissão DUMP, dada pelo PC. O texto que o Android devolve não sai daqui:
 * quem chama recebe só números.
 */
object Diagnosticos {
    fun permitido(contexto: Context) =
        contexto.checkSelfPermission(Manifest.permission.DUMP) == PackageManager.PERMISSION_GRANTED

    /** Faixa de X e Y que o dispositivo de toque declarou. Demora: usar fora da thread da tela. */
    fun faixaDoToque(contexto: Context, dispositivo: Int): Pair<Int, Int>? =
        if (permitido(contexto)) RegrasToque.faixa(ler("input"), dispositivo) else null

    /** Número da tarefa do app, para trazê-lo de volta em janela. Demora: usar fora da thread da tela. */
    fun tarefa(contexto: Context, pacote: String): Int? =
        if (permitido(contexto)) RegrasJanela.tarefa(ler("activity", "recents"), pacote) else null

    /** Número da tarefa que está na frente; nulo se for o painel. */
    fun tarefaNaFrente(contexto: Context): Int? =
        if (permitido(contexto)) RegrasJanela.naFrente(ler("activity", "recents"), contexto.packageName) else null

    @SuppressLint("PrivateApi", "DiscouragedPrivateApi")
    private fun ler(servico: String, vararg argumentos: String): String = try {
        val alvo = Class.forName("android.os.ServiceManager").getMethod("getService", String::class.java)
            .invoke(null, servico) as IBinder
        val (leitura, escrita) = ParcelFileDescriptor.createPipe()
        escrita.use { alvo.dumpAsync(it.fileDescriptor, argumentos) }
        ParcelFileDescriptor.AutoCloseInputStream(leitura).bufferedReader().use { it.readText() }
    } catch (e: Exception) {
        Registro.anotar("Diagnóstico indisponível: ${e.javaClass.simpleName}")
        ""
    }
}
