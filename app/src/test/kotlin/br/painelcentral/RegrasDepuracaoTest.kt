package br.painelcentral

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RegrasDepuracaoTest {
    @Test
    fun `a rede aceita tarde vale so na mesma partida e sem o cabo`() {
        assertTrue(RegrasDepuracao.respostaTardia(7, 7, semFioLigada = true, comCabo = false))
        assertFalse("ninguem perguntou", RegrasDepuracao.respostaTardia(null, 7, semFioLigada = true, comCabo = false))
        assertFalse("reiniciou", RegrasDepuracao.respostaTardia(6, 7, semFioLigada = true, comCabo = false))
        assertFalse(RegrasDepuracao.respostaTardia(7, 7, semFioLigada = false, comCabo = false))
        assertFalse(RegrasDepuracao.respostaTardia(7, 7, semFioLigada = true, comCabo = true))
    }

    @Test
    fun `reiniciado o celular, a porta reabre sozinha uma vez a cada meia hora, e nunca com o cabo`() {
        val agora = Instante(10 * 60_000L, 7)
        fun pode(
            ativa: Boolean = true, autorizado: Boolean = true, quer: Boolean = true, vista: Int? = 6, cabo: Boolean = false, tentou: Instante? = null,
        ) = RegrasDepuracao.podeReabrir(ativa, autorizado, quer, vista, cabo, tentou, agora)
        assertTrue(pode())
        assertTrue("nunca vista", pode(vista = null))
        assertTrue("fechada", pode(vista = RegrasDepuracao.PORTA_FECHADA))
        assertFalse("ja aberta nesta partida", pode(vista = 7))
        assertFalse(pode(cabo = true))
        assertFalse(pode(ativa = false))
        assertFalse("a chave nunca foi aceita", pode(autorizado = false))
        assertFalse("tela cheia desligada", pode(quer = false))
        assertFalse("tentou agora ha pouco", pode(tentou = Instante(60_000L, 7)))
        assertTrue("tentou antes de reiniciar", pode(tentou = Instante(60_000L, 6)))
        assertTrue(RegrasDepuracao.podeReabrir(true, true, true, 6, false, Instante(0, 7), Instante(RegrasDepuracao.REABRIR_MS, 7)))
    }

    private val prazo = RegrasDepuracao.PRAZO_MS
    private fun em(ms: Long, partida: Int = 7) = Instante(ms, partida)
    private fun conferir(uso: UsoDoCabo, agora: Instante, pode: Boolean = true, comCabo: Boolean = false) =
        RegrasDepuracao.conferir(uso, pode, comCabo, agora)

    private val comCabo = RegrasDepuracao.chegou(UsoDoCabo())
    private val semCabo = RegrasDepuracao.saiu(comCabo, em(1_000_000))

    @Test
    fun `desliga uns 2 min depois de o cabo sair, e nao antes`() {
        assertEquals(120_000L, prazo)
        val antes = conferir(semCabo, em(1_000_000 + prazo - 1))
        assertFalse(antes.desligar)
        assertEquals(1L, antes.olharEmMs)
        assertEquals(semCabo, antes.uso)
        val fim = conferir(semCabo, em(1_000_000 + prazo))
        assertTrue(fim.desligar)
        assertNull(fim.olharEmMs)
        assertEquals("desligada uma vez, nao desliga a que a pessoa ligar depois", UsoDoCabo(), fim.uso)
        assertFalse(conferir(fim.uso, em(9_000_000)).desligar)
    }

    @Test
    fun `cabo de volta antes do prazo cancela`() {
        val voltou = RegrasDepuracao.chegou(semCabo)
        assertNull(voltou.saiu)
        val c = conferir(voltou, em(1_000_000 + 2 * prazo), comCabo = true)
        assertFalse(c.desligar)
        // Outra queda conta do zero.
        assertFalse(conferir(RegrasDepuracao.saiu(voltou, em(1_100_000)), em(1_000_000 + prazo)).desligar)
    }

    @Test
    fun `com a central no cabo nunca desliga, e segue olhando`() {
        // Prazo vencido, mas ela voltou sem o app ver.
        val c = conferir(semCabo, em(1_000_000 + 5 * prazo), comCabo = true)
        assertFalse(c.desligar)
        assertNull(c.uso.saiu)
        assertEquals(RegrasDepuracao.VIGIA_MS, c.olharEmMs)
        assertFalse(conferir(semCabo, em(1, partida = 8), comCabo = true).desligar)
    }

    @Test
    fun `sem cabo desde que o automatico vale, ou sem poder desligar, nada acontece`() {
        assertEquals(Conferencia(UsoDoCabo()), conferir(UsoDoCabo(), em(9_000_000)))
        assertEquals(UsoDoCabo(), RegrasDepuracao.saiu(UsoDoCabo(), em(5)))
        assertEquals(Conferencia(semCabo), conferir(semCabo, em(9_000_000), pode = false))
        assertEquals(UsoDoCabo(), RegrasDepuracao.aoMudar(ligado = false, comCabo = true))
        assertEquals(UsoDoCabo(), RegrasDepuracao.aoMudar(ligado = true, comCabo = false))
        assertTrue(RegrasDepuracao.aoMudar(ligado = true, comCabo = true).houve)
    }

    @Test
    fun `app morto com o cabo no lugar comeca o prazo quando percebe a saida`() {
        val c = conferir(comCabo, em(3_000_000))
        assertFalse(c.desligar)
        assertEquals(em(3_000_000), c.uso.saiu)
        assertEquals(prazo, c.olharEmMs)
        assertTrue(conferir(c.uso, em(3_000_000 + prazo)).desligar)
    }

    @Test
    fun `celular reiniciado, o relogio recomeca e o prazo nao fica preso`() {
        assertTrue(conferir(semCabo, em(5_000, partida = 8)).desligar)
        assertTrue(conferir(semCabo, em(1_000_001, partida = 8)).desligar)
        // Sem a contagem de partidas, resta o relógio que andou para trás.
        assertTrue(conferir(semCabo, em(5_000)).desligar)
    }

    @Test
    fun `liga so com tudo no lugar`() {
        fun pode(ativa: Boolean = true, autorizado: Boolean = true, porta: Boolean = true, ligada: Boolean = false) =
            RegrasDepuracao.podeLigar(ativa, autorizado, porta, ligada, UsoDoCabo(), em(1_000))
        assertTrue(pode())
        assertFalse(pode(ativa = false))
        assertFalse(pode(autorizado = false))
        assertFalse("porta fechada", pode(porta = false))
        assertFalse(pode(ligada = true))
        assertTrue(RegrasDepuracao.ativa(ligado = true, permitido = true))
        assertFalse(RegrasDepuracao.ativa(ligado = true, permitido = false))
        assertFalse(RegrasDepuracao.ativa(ligado = false, permitido = true))
    }

    @Test
    fun `o cabo que cai e volta por causa dela nao liga de novo em laco`() {
        fun pode(uso: UsoDoCabo, agora: Instante) = RegrasDepuracao.podeLigar(true, true, true, false, uso, agora)
        val tentou = comCabo.copy(tentou = em(1_000_000))
        // A marca atravessa a queda e a volta.
        val voltou = RegrasDepuracao.chegou(RegrasDepuracao.saiu(tentou, em(1_001_000)))
        assertFalse(pode(voltou, em(1_003_000)))
        assertFalse(pode(voltou, em(1_000_000 + RegrasDepuracao.ENTRE_TENTATIVAS_MS - 1)))
        assertTrue(pode(voltou, em(1_000_000 + RegrasDepuracao.ENTRE_TENTATIVAS_MS)))
        assertTrue("reiniciado", pode(voltou, em(1_003_000, partida = 8)))
        // Desligada pelo prazo, a próxima viagem liga, por mais perto que esteja.
        val desligada = conferir(RegrasDepuracao.saiu(tentou, em(1_001_000)), em(1_001_000 + prazo)).uso
        assertTrue(pode(desligada, em(1_001_000 + prazo)))
    }

    @Test
    fun `cabo de volta com a porta ainda abrindo espera por ela, e so ai`() {
        val tentou = comCabo.copy(tentou = em(1_000_000))
        assertTrue(RegrasDepuracao.esperarPorta(tentou, em(1_002_000)))
        assertFalse(RegrasDepuracao.esperarPorta(tentou, em(1_000_000 + RegrasDepuracao.PORTA_MS)))
        assertFalse(RegrasDepuracao.esperarPorta(comCabo, em(1_002_000)))
        assertTrue("sobra tempo para o ajudante subir", RegrasDepuracao.PORTA_MS + 1_500 <= RegrasCabo.PREPARO_MS)
    }

    @Test
    fun `pedir a tela cheia recomeca o prazo que corria`() {
        val pedido = RegrasDepuracao.aoPedir(semCabo, em(1_100_000))
        assertFalse(conferir(pedido, em(1_000_000 + prazo)).desligar)
        assertTrue(conferir(pedido, em(1_100_000 + prazo)).desligar)
        assertEquals(UsoDoCabo(), RegrasDepuracao.aoPedir(UsoDoCabo(), em(5)))
        assertEquals(comCabo, RegrasDepuracao.aoPedir(comCabo, em(5)))
    }

    @Test
    fun `tela cheia parada so e aviso quando o cabo nao a traz de volta sozinho`() {
        assertFalse(RegrasDepuracao.avisarParada(ativa = true, sabeReligar = true, depuracaoLigada = false))
        assertTrue(RegrasDepuracao.avisarParada(ativa = true, sabeReligar = true, depuracaoLigada = true))
        assertTrue(RegrasDepuracao.avisarParada(ativa = false, sabeReligar = true, depuracaoLigada = false))
        assertTrue(RegrasDepuracao.avisarParada(ativa = true, sabeReligar = false, depuracaoLigada = false))
    }

    @Test
    fun `sabe religar so com a chave aceita e a porta vista desde que o celular ligou`() {
        fun sabe(funciona: Boolean = true, autorizado: Boolean = true, porta: Int? = 7) = RegrasDepuracao.sabeReligar(funciona, autorizado, porta, 7)
        assertTrue(sabe())
        assertFalse("nunca religou", sabe(funciona = false))
        assertFalse("chave recusada", sabe(autorizado = false))
        assertFalse("porta nunca vista", sabe(porta = null))
        assertFalse("celular reiniciado", sabe(porta = 6))
        assertFalse("nao abriu", sabe(porta = RegrasDepuracao.PORTA_FECHADA))
    }

    @Test
    fun `desliga sempre o que o app ligou, e o que a pessoa ligou so se souber religar`() {
        val doApp = semCabo.copy(ligou = true)
        assertTrue(RegrasDepuracao.podeDesligar(true, doApp, sabeReligar = false))
        assertTrue(RegrasDepuracao.podeDesligar(true, semCabo, sabeReligar = true))
        assertFalse(RegrasDepuracao.podeDesligar(true, semCabo, sabeReligar = false))
        assertFalse(RegrasDepuracao.podeDesligar(false, doApp, sabeReligar = true))
        // Celular reiniciado logo depois de o cabo sair: a depuração do app não fica ligada para sempre.
        val c = conferir(doApp, em(5_000, partida = 8), pode = RegrasDepuracao.podeDesligar(true, doApp, sabeReligar = false))
        assertTrue(c.desligar)
        assertFalse(c.uso.ligou)
    }

    @Test
    fun `celular reiniciado ou porta que nao abriu nao liga a toa`() {
        assertTrue("nunca vista", RegrasDepuracao.portaPodeAbrir(null, 7))
        assertTrue(RegrasDepuracao.portaPodeAbrir(7, 7))
        assertFalse(RegrasDepuracao.portaPodeAbrir(6, 7))
        assertFalse(RegrasDepuracao.portaPodeAbrir(RegrasDepuracao.PORTA_FECHADA, 7))
    }

    @Test
    fun `ligada pelo toque em Tela cheia, sem cabo o prazo corre, e com ele nao`() {
        val solta = RegrasDepuracao.aoLigarPorPedido(UsoDoCabo(), comCabo = false, em(1_000))
        assertFalse(conferir(solta, em(1_000 + prazo - 1)).desligar)
        assertTrue(conferir(solta, em(1_000 + prazo)).desligar)
        assertNull(RegrasDepuracao.aoLigarPorPedido(semCabo, comCabo = true, em(1_000)).saiu)
    }
}
