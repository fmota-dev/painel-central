package br.painelcentral

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RegrasCaboTest {
    @Test
    fun `logo depois da queda so abre com aviso de cabo novo`() {
        assertTrue(RegrasCabo.podeAbrir(desdeQueda = null, anexada = false))
        // No carro, em 2026-12-24, abriu 0,2 s e 0,4 s depois da queda e ficou preso.
        assertFalse(RegrasCabo.podeAbrir(desdeQueda = 200, anexada = false))
        assertFalse(RegrasCabo.podeAbrir(desdeQueda = 400, anexada = false))
        assertTrue(RegrasCabo.podeAbrir(desdeQueda = 200, anexada = true))
        assertTrue(RegrasCabo.podeAbrir(desdeQueda = 2_000, anexada = false))
    }

    @Test
    fun `ajudante e ligado antes de abrir o USB, uma vez por cabo`() {
        assertTrue(RegrasCabo.prepararAntes(querTelaVirtual = true, ajudanteVivo = false, jaTentou = false))
        assertFalse(RegrasCabo.prepararAntes(querTelaVirtual = true, ajudanteVivo = false, jaTentou = true))
        assertFalse(RegrasCabo.prepararAntes(querTelaVirtual = true, ajudanteVivo = true, jaTentou = false))
        assertFalse(RegrasCabo.prepararAntes(querTelaVirtual = false, ajudanteVivo = false, jaTentou = false))
        // Com 1,18 s de demora, no carro, o toque não chegou mais.
        assertTrue(RegrasCabo.RESPOSTA_MS < 1_000)
    }

    @Test
    fun `conexao muda e a que nao recebeu nada em cinco segundos`() {
        assertFalse(RegrasCabo.muda(abertaHa = 1_200, recebeu = false))
        assertTrue(RegrasCabo.muda(abertaHa = 5_000, recebeu = false))
        assertFalse(RegrasCabo.muda(abertaHa = 60_000, recebeu = true))
    }

    @Test
    fun `reinicia sozinho no maximo uma vez por minuto`() {
        assertTrue(RegrasCabo.podeReiniciar(ultimo = null, agora = 10))
        assertFalse(RegrasCabo.podeReiniciar(ultimo = 1_000, agora = 60_999))
        assertTrue(RegrasCabo.podeReiniciar(ultimo = 1_000, agora = 61_000))
        // O celular reiniciou, e o relógio recomeçou.
        assertTrue(RegrasCabo.podeReiniciar(ultimo = 900_000, agora = 5_000))
    }

    @Test
    fun `envio preso e o que passa de dez segundos`() {
        assertFalse(RegrasCabo.presa(enviandoHa = null))
        // No carro, em 2026-12-24, uma parada de 6 s passou sozinha; outra não acabou mais.
        assertFalse(RegrasCabo.presa(enviandoHa = 6_010))
        assertTrue(RegrasCabo.presa(enviandoHa = 10_000))
    }

    /** Paradas em (segundo depois da resposta em que acabou, duração). Verdadeiro se em algum segundo o app desistiria. */
    private fun desiste(respondeuMs: Long, vararg paradas: Pair<Int, Long>): Boolean {
        val inicio = InicioDaCentral(abertaEm = 0).apply { respondeu(respondeuMs) }
        val faltam = paradas.toMutableList()
        for (s in 0L..60) {
            faltam.filter { it.first <= s }.forEach { inicio.enviou(it.second); faltam.remove(it) }
            val agora = s * 1000
            val emCurso = faltam.firstOrNull()?.let { agora - (it.first * 1000 - it.second) }?.takeIf { it > 0 }
            if (inicio.naoMostra(respondeuMs + agora, emCurso)) return true
        }
        return false
    }

    @Test
    fun `central que ainda iniciava e nao mostrou a imagem, como no carro`() {
        assertTrue(desiste(550, 11 to 1_211L, 21 to 6_010L)) // 24/12 10:38
        assertTrue(desiste(550, 11 to 7_356L, 17 to 548L)) // 28/12 12:07
        assertTrue(desiste(540, 5 to 549L, 6 to 533L, 8 to 550L, 10 to 1_101L, 16 to 2_035L)) // 28/12 12:34
        assertTrue(desiste(350, 7 to 3_099L, 9 to 550L, 10 to 550L)) // 28/12 13:16
    }

    @Test
    fun `conexao que funcionou no carro nao e refeita`() {
        assertFalse(desiste(420, 2 to 630L)) // 24/12 10:19
        assertFalse(desiste(490, 5 to 1_101L)) // 24/12 10:48
        assertFalse(desiste(430, 4 to 726L)) // 24/12 17:02
        assertFalse(desiste(560)) // 24/12 08:39
        // Resposta demorada: a parada tem outra causa.
        assertFalse(desiste(1_950, 16 to 1_106L, 21 to 3_027L, 27 to 3_212L)) // 23/12 23:39
        // Andando há tempo, a imagem já entrou.
        assertFalse(desiste(500, 40 to 5_000L))
        assertFalse(InicioDaCentral(abertaEm = 0).naoMostra(agora = 5_000, enviandoHa = 4_000))
    }
}
