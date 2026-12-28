package br.painelcentral

import kotlin.math.abs
import kotlin.math.max

/** Trecho da rota abaixo de 70% da velocidade livre; [parado], abaixo de 40%. */
data class Lento(val de: Double, val ate: Double, val parado: Boolean) {
    companion object {
        fun de(de: Double, ate: Double, agora: Double, livre: Double): Lento? =
            if (!(livre > 0) || agora.isNaN() || agora >= livre * 0.7) null else Lento(de, ate, parado = agora < livre * 0.4)
    }
}

/** Por que a rota está sem trânsito. */
enum class SemTransito(val titulo: String, val detalhe: String) {
    SEM_INTERNET("Sem internet", "Rota pelo mapa do celular, sem trânsito"),
    ATE_AMANHA("Trânsito pausado até amanhã", "Rota pelo mapa do celular"),
    ATE_O_MES("Trânsito pausado até o mês que vem", "Rota pelo mapa do celular"),
    RECUSADO("Trânsito fora do ar", "Rota pelo mapa do celular"),
}

object RegrasTransito {
    const val GANHO_S = 180.0
    private const val DESVIO_M = 35.0

    /** O que falta de [rota], a partir de [metros], é o mesmo caminho que [outra]? */
    fun mesmo(rota: Rota, metros: Double, outra: Rota): Boolean {
        val falta = rota.caminho.total - metros
        if (abs(falta - outra.caminho.total) > 100 + falta * 0.05) return false
        val passo = max(60.0, falta / 80)
        val pontos = generateSequence(metros) { it + passo }.takeWhile { it < rota.caminho.total }.toList()
        val fora = pontos.count { outra.caminho.projetar(rota.caminho.em(it)).longe > DESVIO_M }
        return fora <= pontos.size * 0.05
    }

    /** Em quantos lugares a rota está lenta: pedaços separados por menos de 200 m são um só, e um pedacinho não conta. */
    fun quantos(lentos: List<Lento>): Int {
        var grupos = 0
        var inicio = Double.NaN
        var fim = Double.NaN
        for (l in lentos + Lento(Double.MAX_VALUE, Double.MAX_VALUE, false)) {
            if (l.de - fim <= 200) fim = l.ate else {
                if (fim - inicio >= 100) grupos++
                inicio = l.de
                fim = l.ate
            }
        }
        return grupos
    }

    fun texto(rota: Rota) = when (val n = if (rota.transito) quantos(rota.lentos) else -1) {
        -1 -> "sem dados de trânsito"
        0 -> "livre"
        1 -> "lento em 1 trecho"
        else -> "lento em $n trechos"
    }
}

/** Quantos pedidos a HERE ainda aceita sem cobrar. [texto] é o que se guarda no celular. Sem Android. */
class ContadorHere(texto: String?) {
    enum class Tipo(val porDia: Int, val porMes: Int) { ROTA(150, 4500), BUSCA(100, 3100) }

    /** Dia e mês, e o que cada um já gastou de rotas e de buscas. */
    private val n = (texto?.split(' ')?.mapNotNull(String::toLongOrNull)?.takeIf { it.size == 6 } ?: List(6) { 0L }).toLongArray()

    /** Conta um pedido, que só pode sair se a resposta for nula. [dia] e [mes] só crescem: relógio atrasado não zera nada. */
    fun gastar(tipo: Tipo, dia: Long, mes: Long): SemTransito? {
        if (dia > n[0]) {
            n[0] = dia
            n[2] = 0
            n[3] = 0
        }
        if (mes > n[1]) {
            n[1] = mes
            n[4] = 0
            n[5] = 0
        }
        val i = tipo.ordinal
        if (n[4 + i] >= tipo.porMes) return SemTransito.ATE_O_MES
        if (n[2 + i] >= tipo.porDia) return SemTransito.ATE_AMANHA
        n[2 + i]++
        n[4 + i]++
        return null
    }

    fun texto() = n.joinToString(" ")
}
