package br.painelcentral

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Settings

/** Com faixas, os apps aparecem na central com os botões do Android: no Xiaomi, dá para trocá-los por gestos enquanto isso. */
object BotoesAndroid {
    /** Opção da MIUI; nos outros celulares não existe, e nada é feito. */
    private const val GESTOS = "force_fsg_nav_bar"
    private const val ANTES = "antes_$GESTOS"

    @Synchronized
    fun esconder(contexto: Context) {
        val guardado = preferencias(contexto)
        if (guardado.contains(ANTES) || !permitido(contexto)) return
        val antes = Settings.Global.getString(contexto.contentResolver, GESTOS)?.toIntOrNull()
        if (antes != 0) return
        // Gravado de verdade antes da mudança: se o app morrer, ainda dá para devolver.
        @SuppressLint("ApplySharedPref")
        val gravou = guardado.edit().putInt(ANTES, antes).commit()
        if (gravou) mudar(contexto, 1)
    }

    /** Pode ser chamado à toa. */
    @Synchronized
    fun devolver(contexto: Context) {
        val guardado = preferencias(contexto)
        if (!guardado.contains(ANTES)) return
        if (mudar(contexto, guardado.getInt(ANTES, 0))) guardado.edit().remove(ANTES).apply()
    }

    private fun mudar(contexto: Context, valor: Int) = try {
        Settings.Global.putInt(contexto.contentResolver, GESTOS, valor)
    } catch (e: RuntimeException) {
        Registro.anotar("Botões do Android não mudaram: $e")
        false
    }

    private fun permitido(contexto: Context) =
        contexto.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED

    private fun preferencias(contexto: Context) = contexto.getSharedPreferences("ajustes", Context.MODE_PRIVATE)
}
