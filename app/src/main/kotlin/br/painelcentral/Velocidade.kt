package br.painelcentral

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Looper
import android.os.SystemClock
import kotlin.math.roundToInt

/** Decisões da velocidade, sem depender do Android. */
object RegrasVelocidade {
    const val VALIDADE_MS = 4000L
    private const val PARADO_KMH = 3

    /** Nulo quando não há medida recente. */
    fun kmh(metrosPorSegundo: Float?, idadeMs: Long): Int? {
        if (metrosPorSegundo == null || idadeMs > VALIDADE_MS) return null
        val kmh = (metrosPorSegundo * 3.6f).roundToInt()
        // Parado, o GPS oscila entre 0 e 2.
        return if (kmh < PARADO_KMH) 0 else kmh
    }

    /** Traço sem medida recente: número velho no túnel engana quem dirige. */
    fun texto(metrosPorSegundo: Float?, idadeMs: Long) = kmh(metrosPorSegundo, idadeMs)?.toString() ?: "–"

    fun legenda(permitida: Boolean, ligada: Boolean) = when {
        !permitida -> "Toque para ligar"
        !ligada -> "Ligue a localização"
        else -> "km/h"
    }
}

/** Velocidade do GPS, só enquanto o painel está na frente. A posição não é guardada nem anotada. */
class Velocidade(private val contexto: Context) : LocationListener {
    private val gerente = contexto.getSystemService(LocationManager::class.java)
    private var medida: Float? = null
    var medidaEm = 0L
        private set

    val permitida get() = contexto.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    val texto get() = RegrasVelocidade.texto(medida, SystemClock.elapsedRealtime() - medidaEm)

    val kmh get() = RegrasVelocidade.kmh(medida, SystemClock.elapsedRealtime() - medidaEm)

    val legenda get() = RegrasVelocidade.legenda(permitida, gerente.isProviderEnabled(LocationManager.GPS_PROVIDER))

    fun ligar() {
        if (!permitida || LocationManager.GPS_PROVIDER !in gerente.allProviders) return
        try {
            gerente.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, this, Looper.getMainLooper())
        } catch (_: SecurityException) {
            // A permissão pode ser retirada entre a conferência e o pedido: o visor volta a oferecer.
        }
    }

    fun desligar() {
        gerente.removeUpdates(this)
        medida = null
    }

    override fun onLocationChanged(posicao: Location) {
        medida = if (posicao.hasSpeed()) posicao.speed else null
        medidaEm = SystemClock.elapsedRealtime()
    }

    companion object {
        /** Último lugar que o celular conhece, sem ligar o GPS. Nulo sem permissão ou sem medida. */
        fun lugar(contexto: Context): Lugar? {
            val gerente = contexto.getSystemService(LocationManager::class.java)
            return try {
                gerente.allProviders.mapNotNull(gerente::getLastKnownLocation).maxByOrNull { it.elapsedRealtimeNanos }
                    ?.let { Lugar(it.latitude, it.longitude) }
            } catch (_: SecurityException) {
                null
            }
        }
    }

    // Antes do Android 11 estes métodos não têm corpo padrão, e faltar um derruba o app.
    override fun onProviderEnabled(provedor: String) = Unit
    override fun onProviderDisabled(provedor: String) = Unit

    @Deprecated("Chamado só até o Android 9")
    override fun onStatusChanged(provedor: String?, estado: Int, extras: Bundle?) = Unit
}
