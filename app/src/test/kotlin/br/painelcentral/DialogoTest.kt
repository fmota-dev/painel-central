package br.painelcentral

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class DialogoTest {
    private val enviados = mutableListOf<ByteArray>()
    private val pedidos = mutableListOf<PedidoVideo>()
    private val pausas = mutableListOf<Boolean>()
    private val registros = mutableListOf<String>()
    private val dialogo = dialogo(TelaInformada(2400, 1080))

    private fun dialogo(tela: TelaInformada) = Dialogo(
        { tela }, { enviados += it },
        object : Dialogo.Eventos {
            override fun aoPedirVideo(pedido: PedidoVideo) { pedidos += pedido }
            override fun aoPausar(pausado: Boolean) { pausas += pausado }
            override fun aoRegistrar(texto: String) { registros += texto }
        },
    )

    private fun receber(b: ByteArray) = dialogo.receber(b, b.size)

    private fun star(largura: Int, altura: Int, bitrate: Int) = Protocolo.montar("STAR", tamanhoCampos = 12) {
        putShort(largura.toShort()); putShort(altura.toShort()); putInt(bitrate); putInt(0)
    }

    @Test
    fun `devolve o batimento`() {
        receber(ByteArray(4))
        assertArrayEquals(ByteArray(4), enviados.single())
    }

    @Test
    fun `responde o SYNC com a versao e a sequencia recebida`() {
        val pedido = Protocolo.montar("SYNC", tamanhoCampos = 0) {}
        receber(pedido)

        val resposta = enviados.single()
        assertEquals("SYNC", Protocolo.ler(resposta, 0, 64)!!.comando)
        assertEquals(2, Protocolo.ler(resposta, 0, 64)!!.inteiro(0))
        val respondeA = (0..3).map { resposta[12 + it].toInt() xor resposta[16 + it].toInt() }
        val seq = (0..3).map { pedido[8 + it].toInt() xor pedido[16 + it].toInt() }
        assertEquals(seq, respondeA)
    }

    @Test
    fun `aceita o STAR limitando o bitrate e informa a tela do celular`() {
        receber(star(800, 480, 12_000_000))

        assertEquals(PedidoVideo(800, 480, 6_000_000), pedidos.single())
        val r = Protocolo.ler(enviados.single(), 0, 64)!!
        assertEquals("STAR", r.comando)
        assertEquals(listOf(800, 480, 2400, 1080), listOf(r.curto(0), r.curto(2), r.curto(8), r.curto(10)))
        assertEquals(6_000_000, r.inteiro(4))
    }

    @Test
    fun `usa 800x480 quando a central manda medidas invalidas e arredonda impares`() {
        receber(star(0, 0, 0))
        receber(star(801, 481, 1_000_000))
        assertEquals(listOf(PedidoVideo(800, 480, 6_000_000), PedidoVideo(800, 480, 1_000_000)), pedidos)
    }

    @Test
    fun `avisa pausa e retomada`() {
        receber(Protocolo.montar("VCTL", tamanhoCampos = 1) { put(1) })
        receber(Protocolo.montar("VCTL", tamanhoCampos = 1) { put(0) })
        assertEquals(listOf(true, false), pausas)
    }

    @Test
    fun `trata varias mensagens na mesma leitura`() {
        receber(ByteArray(4) + star(800, 480, 1) + Protocolo.montar("LIVE", tamanhoCampos = 0) {} + ByteArray(4))
        assertEquals(1, pedidos.size)
        assertEquals(listOf(4, 64, 64, 4), enviados.map { it.size })
    }

    @Test
    fun `lixo nao gera resposta nem trava`() {
        receber(ByteArray(200) { 0x7F })
        receber(ByteArray(3))
        receber(star(800, 480, 1))
        assertEquals(1, pedidos.size)
        assertEquals(1, enviados.size)
    }

    @Test
    fun `na tela cheia a resposta leva so a parte enviada`() {
        val pedido = star(1000, 600, 12_000_000)
        dialogo(TelaInformada(1800, 1080)).receber(pedido, pedido.size)
        val resposta = Protocolo.ler(enviados.single(), 0, enviados.single().size)!!
        assertEquals(1000 to 600, resposta.curto(0) to resposta.curto(2))
        assertEquals(6_000_000, resposta.inteiro(4))
        assertEquals(1800 to 1080, resposta.curto(8) to resposta.curto(10))
    }
}
