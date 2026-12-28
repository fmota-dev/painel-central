package br.painelcentral

import java.util.TimeZone
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/** Lugar na Terra, em graus. Só serve para a conta do sol: não é guardado nem anotado. */
data class Lugar(val latitude: Double, val longitude: Double)

/** Dia ou noite, sem depender do Android nem da internet. */
object RegrasSol {
    /** A borda de cima do sol toca o horizonte: é o nascer e o pôr dos calendários. */
    private const val HORIZONTE = -0.833
    private const val AMANHECE = 6
    private const val ANOITECE = 18
    private const val DIA_MS = 86_400_000.0
    private const val ANO_2000_MS = 946_728_000_000L

    /** Sem o [lugar], vale o relógio. */
    fun noite(agora: Long, lugar: Lugar?, fuso: TimeZone): Boolean {
        if (lugar != null) return altura(agora, lugar) < HORIZONTE
        val hora = Math.floorMod((agora + fuso.getOffset(agora)) / 3_600_000, 24L).toInt()
        return hora < AMANHECE || hora >= ANOITECE
    }

    /** Altura do sol sobre o horizonte, em graus, pela fórmula curta do Astronomical Almanac (erro perto de 0,01 grau). */
    fun altura(agora: Long, lugar: Lugar): Double {
        val dias = (agora - ANO_2000_MS) / DIA_MS
        val anomalia = Math.toRadians(357.528 + 0.9856003 * dias)
        val longitude = Math.toRadians(280.460 + 0.9856474 * dias + 1.915 * sin(anomalia) + 0.020 * sin(2 * anomalia))
        val eixo = Math.toRadians(23.439 - 0.0000004 * dias)
        val ascensao = atan2(cos(eixo) * sin(longitude), cos(longitude))
        val declinacao = asin(sin(eixo) * sin(longitude))
        val giro = Math.toRadians(280.46062 + 360.98564737 * dias + lugar.longitude) - ascensao
        val latitude = Math.toRadians(lugar.latitude)
        return Math.toDegrees(asin(sin(latitude) * sin(declinacao) + cos(latitude) * cos(declinacao) * cos(giro)))
    }
}
