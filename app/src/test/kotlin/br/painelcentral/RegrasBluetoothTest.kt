package br.painelcentral

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RegrasBluetoothTest {
    /** Anda de segundo em segundo e devolve as horas, em segundos, em que o app pediu a conexão. */
    private fun TentativasSom.andar(
        segundos: IntRange, conexao: Int = 1, carro: Boolean = true, ajudante: Boolean = true, som: (Int) -> Boolean = { false },
    ) = segundos.filter { passo(it * 1000L, conexao, som(it), carro, ajudante) }

    private fun TentativasSom.em(segundo: Int, carro: Boolean = true, ajudante: Boolean = true) =
        situacao(segundo * 1000L, carro, ajudante)

    @Test
    fun `pede em 3 s, repete a cada 8 s, no maximo 4 vezes, e so entao avisa`() {
        val t = TentativasSom()
        assertEquals(listOf(3, 11, 19, 27), t.andar(0..34))
        assertNull(t.em(34))
        assertEquals(emptyList<Int>(), t.andar(35..600))
        assertEquals(SituacaoSom.NAO_CONECTOU, t.em(35))
    }

    @Test
    fun `som que conecta sozinho ou na segunda vez encerra os pedidos`() {
        assertEquals(emptyList<Int>(), TentativasSom().andar(0..60) { it >= 2 })
        val t = TentativasSom()
        assertEquals(listOf(3, 11), t.andar(0..60) { it >= 13 })
        assertNull(t.em(60))
    }

    @Test
    fun `conectou e caiu antes de 5 s conta como nao conectado`() {
        assertEquals(listOf(3, 11, 19, 27), TentativasSom().andar(0..60) { it in 4..8 })
    }

    @Test
    fun `quem desliga o som depois de firme nao e reconectado, so avisado apos 15 s`() {
        val t = TentativasSom()
        assertEquals(listOf(3), t.andar(0..60) { it in 4..9 })
        assertNull(t.em(24))
        assertEquals(SituacaoSom.NAO_CONECTOU, t.em(25))
    }

    @Test
    fun `fone ligado desde o comeco nao gera pedido nem aviso`() {
        val t = TentativasSom()
        assertEquals(emptyList<Int>(), t.andar(0..300) { true })
        assertNull(t.em(300))
    }

    @Test
    fun `cabo novo recomeca a conta`() {
        val t = TentativasSom()
        t.andar(0..60) { it in 4..20 }
        assertEquals(listOf(103, 111, 119, 127), t.andar(100..200, conexao = 2))
    }

    @Test
    fun `sem carro escolhido ou sem ajudante nada e pedido, e o aviso diz o que falta`() {
        val semCarro = TentativasSom()
        assertEquals(emptyList<Int>(), semCarro.andar(0..60, carro = false))
        assertNull(semCarro.em(14, carro = false))
        assertEquals(SituacaoSom.SEM_CARRO, semCarro.em(15, carro = false))
        val semAjudante = TentativasSom()
        assertEquals(emptyList<Int>(), semAjudante.andar(0..60, ajudante = false))
        assertNull(semAjudante.em(14, ajudante = false))
        assertEquals(SituacaoSom.SEM_AJUDANTE, semAjudante.em(15, ajudante = false))
    }

    @Test
    fun `Bluetooth que estava desligado ganha 3 s para ligar, e o pedido seguinte espera`() {
        val t = TentativasSom()
        assertEquals(listOf(3), t.andar(0..3))
        t.ligando(3_000)
        assertEquals(listOf(6, 14, 22, 30), t.andar(4..100))
        t.tocou(100_000)
        t.ligando(100_000)
        assertEquals("o pedido da pessoa sai mesmo com a conta esgotada", listOf(103), t.andar(101..109))
        assertEquals(SituacaoSom.CONECTANDO, t.em(110))
        assertEquals(SituacaoSom.NAO_CONECTOU, t.em(111))
    }

    @Test
    fun `um fone que conecta enquanto o Bluetooth liga fica com o som`() {
        val t = TentativasSom()
        t.andar(0..3)
        t.ligando(3_000)
        assertEquals(emptyList<Int>(), t.andar(4..100) { it >= 5 })
    }

    @Test
    fun `so liga o Bluetooth que ja estava desligado, e so no primeiro pedido`() {
        val desligado = TentativasSom()
        for (s in 0..3) desligado.passo(s * 1000L, 1, false, true, true, radioLigado = false)
        assertTrue(desligado.podeLigar)
        for (s in 4..11) desligado.passo(s * 1000L, 1, false, true, true, radioLigado = false)
        assertFalse(desligado.podeLigar)
        val ligado = TentativasSom()
        ligado.passo(0, 1, false, true, true, radioLigado = true)
        for (s in 1..3) ligado.passo(s * 1000L, 1, false, true, true, radioLigado = false)
        assertFalse("a pessoa desligou durante as tentativas", ligado.podeLigar)
    }

    @Test
    fun `reiniciar o app no mesmo cabo nao recomeca a conta`() {
        val antes = TentativasSom()
        antes.andar(0..60) { it in 4..20 }
        val firme = TentativasSom().apply { retomar(antes.conta) }
        assertEquals(emptyList<Int>(), firme.andar(0..60))
        assertEquals("o cabo seguinte e outro", listOf(103, 111, 119, 127), firme.andar(100..200, conexao = 2))
        val meio = TentativasSom()
        meio.andar(0..12)
        assertEquals(listOf(3, 11), TentativasSom().apply { retomar(meio.conta) }.andar(0..60))
    }

    @Test
    fun `o toque mostra conectando por 8 s e nao deixa um pedido sozinho vir junto`() {
        val t = TentativasSom()
        t.andar(0..40)
        t.tocou(40_000)
        assertEquals(SituacaoSom.CONECTANDO, t.em(47))
        assertEquals(SituacaoSom.NAO_CONECTOU, t.em(48))
        t.tocou(50_000)
        t.andar(51..52) { true }
        assertNull(t.em(52))
        val cedo = TentativasSom()
        cedo.andar(0..1)
        cedo.tocou(1_000)
        assertEquals(listOf(9), cedo.andar(2..9))
    }

    @Test
    fun `a lista comeca pelo carro, depois o conectado, depois por nome`() {
        val fone = AparelhoSom("1", "fone", true)
        val b = AparelhoSom("2", "Bravo", false)
        val a = AparelhoSom("3", "alfa", false)
        val carro = AparelhoSom("4", "CAR-BT CARRO", false)
        assertEquals(listOf(carro, fone, a, b), RegrasBluetooth.ordenar(listOf(b, a, fone, carro), "4"))
        assertEquals(listOf(fone, a, b, carro), RegrasBluetooth.ordenar(listOf(b, carro, a, fone), null))
    }

    @Test
    fun `cada aparelho diz se e o do carro e se esta conectado`() {
        val carro = AparelhoSom("4", "CAR", false)
        assertEquals("Som do carro", RegrasBluetooth.detalhe(carro, "4", false))
        assertEquals("Som do carro, conectando…", RegrasBluetooth.detalhe(carro, "4", true))
        assertEquals("Som do carro, conectado", RegrasBluetooth.detalhe(carro.copy(conectado = true), "4", true))
        assertEquals("", RegrasBluetooth.detalhe(carro, null, true))
        assertEquals("Conectado", RegrasBluetooth.detalhe(carro.copy(conectado = true), "1", false))
    }

    @Test
    fun `o aviso diz o que o toque faz`() {
        fun aviso(som: SituacaoSom?) = RegrasPainel.aviso(EstadoPainel.ENVIANDO, false, som)
        assertNull(aviso(null))
        assertEquals(Aviso("Bluetooth desconectado\nToque para conectar", ToqueAviso.BLUETOOTH), aviso(SituacaoSom.SEM_AJUDANTE))
        assertEquals(Aviso("Escolher o som do carro", ToqueAviso.ESCOLHER_SOM), aviso(SituacaoSom.SEM_CARRO))
        assertEquals(Aviso("Conectando o som…"), aviso(SituacaoSom.CONECTANDO))
        assertEquals(Aviso("Som do carro não conectou\nToque para tentar", ToqueAviso.CONECTAR_SOM), aviso(SituacaoSom.NAO_CONECTOU))
    }

    @Test
    fun `nome e endereco de aparelho nunca vao ao registro`() {
        fun codigo(arquivo: String) = java.io.File("src/main/kotlin/br/painelcentral/$arquivo.kt").readText()
        for (arquivo in listOf("RegrasBluetooth", "VistaBluetooth")) assertFalse(arquivo, codigo(arquivo).contains("Registro."))
        val linhas = codigo("SomDoCarro").lines().filter { it.contains("Registro.") }
        assertTrue(linhas.isNotEmpty())
        // Só texto fixo: nada montado com o que se sabe do aparelho.
        for (linha in linhas) assertTrue(linha, Regex("""Registro\.anotar\("[^"$]*"\)""").containsMatchIn(linha))
    }
}
