package br.painelcentral

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build

/** Volume de mídia do celular; com Bluetooth, o Android o repassa ao aparelho conectado. */
object Volume {
    fun atual(contexto: Context) = som(contexto).getStreamVolume(AudioManager.STREAM_MUSIC)

    fun mudar(contexto: Context, aumentar: Boolean) {
        val sentido = if (aumentar) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER
        try {
            som(contexto).adjustStreamVolume(AudioManager.STREAM_MUSIC, sentido, 0)
        } catch (e: SecurityException) {
            Registro.anotar("O celular não deixou mudar o volume: ${e.message}")
        }
    }

    /** Há um aparelho Bluetooth recebendo o som. Um fone também conta: o Android não diz qual é o carro. */
    fun temBluetooth(contexto: Context) = som(contexto).getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        .any { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP }

    /** Nome do aparelho que recebe o som; nulo quando o Android não o diz. */
    fun nomeBluetooth(contexto: Context) = som(contexto).getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        .firstOrNull { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP }?.productName?.toString()
        ?.takeIf { it.isNotBlank() && it != Build.MODEL }

    private fun som(contexto: Context) = contexto.getSystemService(AudioManager::class.java)
}
