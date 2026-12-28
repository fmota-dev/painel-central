package br.painelcentral

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RegrasPainelTest {
    @Test
    fun `mostra os cinco apps na ordem combinada`() {
        assertEquals(listOf("Waze", "Maps", "YouTube", "YT Music", "Telefone"), Atalho.entries.map { it.nome })
    }

    @Test
    fun `app instalado abre, YouTube pergunta antes e ausente avisa`() {
        val abrem = Atalho.entries.filter { RegrasPainel.aoTocar(it, instalado = true) == AcaoAtalho.ABRIR }
        assertEquals(listOf(Atalho.WAZE, Atalho.MAPS, Atalho.YT_MUSIC, Atalho.TELEFONE), abrem)
        assertEquals(AcaoAtalho.CONFIRMAR, RegrasPainel.aoTocar(Atalho.YOUTUBE, instalado = true))
        for (atalho in Atalho.entries) {
            assertEquals(AcaoAtalho.AVISAR_AUSENTE, RegrasPainel.aoTocar(atalho, instalado = false))
        }
    }

    @Test
    fun `mostra o estado da conexao`() {
        fun texto(conectada: Boolean, capturando: Boolean, pediu: Boolean, pausada: Boolean) =
            RegrasPainel.estado(conectada, capturando, pediu, pausada).texto
        assertEquals("Conecte o cabo", texto(false, false, false, false))
        // Cabo retirado com a captura ainda ativa.
        assertEquals("Conecte o cabo", texto(false, true, false, true))
        assertEquals("Toque para autorizar", texto(true, false, true, false))
        assertEquals("Esperando a central", texto(true, true, false, false))
        assertEquals("Pausado pela central", texto(true, true, true, true))
        assertEquals("Conectado", texto(true, true, true, false))
    }

    @Test
    fun `tela cheia parada so e avisada antes do cabo`() {
        val parada = Aviso("Tela cheia parada\nToque para ligar", ToqueAviso.TELA_CHEIA)
        assertEquals(parada, RegrasPainel.aviso(EstadoPainel.SEM_CABO, false, null, semTelaCheia = true))
        for (estado in EstadoPainel.entries - EstadoPainel.SEM_CABO) {
            assertEquals(RegrasPainel.aviso(estado, false, null), RegrasPainel.aviso(estado, false, null, semTelaCheia = true))
        }
    }

    @Test
    fun `sem o ajudante no meio do uso, pede para recolocar o cabo`() {
        for (capturando in listOf(true, false)) {
            assertEquals(EstadoPainel.RECOLOCAR, RegrasPainel.estado(true, capturando, true, false, recolocar = true))
        }
        assertEquals(EstadoPainel.SEM_CABO, RegrasPainel.estado(false, true, true, false, recolocar = true))
        assertEquals(Aviso("Tire e recoloque o cabo"), RegrasPainel.aviso(EstadoPainel.RECOLOCAR, true, SituacaoSom.SEM_AJUDANTE))
    }

    @Test
    fun `avisa do Bluetooth so com a imagem na central e nada mais urgente`() {
        fun toque(estado: EstadoPainel, semBotao: Boolean, semBluetooth: Boolean) =
            RegrasPainel.aviso(estado, semBotao, SituacaoSom.SEM_AJUDANTE.takeIf { semBluetooth })?.toque
        assertEquals(ToqueAviso.BLUETOOTH, toque(EstadoPainel.ENVIANDO, semBotao = false, semBluetooth = true))
        assertEquals(ToqueAviso.ATIVAR_BOTAO, toque(EstadoPainel.ENVIANDO, semBotao = true, semBluetooth = true))
        assertEquals(null, RegrasPainel.aviso(EstadoPainel.ENVIANDO, semBotao = false, som = null))
        assertEquals(ToqueAviso.AUTORIZAR, toque(EstadoPainel.SEM_CAPTURA, semBotao = true, semBluetooth = true))
        for (estado in listOf(EstadoPainel.SEM_CABO, EstadoPainel.ESPERANDO, EstadoPainel.PAUSADO)) {
            assertEquals(Aviso(estado.texto), RegrasPainel.aviso(estado, semBotao = true, som = SituacaoSom.SEM_AJUDANTE))
        }
    }

    @Test
    fun `pede a captura sozinho so uma vez e so com a central`() {
        assertTrue(RegrasPainel.pedirCapturaSozinho(conectada = true, capturando = false, jaPedida = false))
        assertFalse(RegrasPainel.pedirCapturaSozinho(conectada = true, capturando = false, jaPedida = true))
        assertFalse(RegrasPainel.pedirCapturaSozinho(conectada = true, capturando = true, jaPedida = false))
        assertFalse(RegrasPainel.pedirCapturaSozinho(conectada = false, capturando = false, jaPedida = false))
    }

    @Test
    fun `botao aparece so com captura, central, permissao e outro app na frente`() {
        assertTrue(RegrasPainel.mostrarBotao(true, true, true, painelNaFrente = false))
        assertFalse(RegrasPainel.mostrarBotao(true, true, true, painelNaFrente = true))
        assertFalse(RegrasPainel.mostrarBotao(capturando = false, conectada = true, permitido = true, painelNaFrente = false))
        assertFalse(RegrasPainel.mostrarBotao(true, true, permitido = false, painelNaFrente = false))
    }

    @Test
    fun `sem cabo o botao sai mesmo com a captura ainda ativa`() {
        assertFalse(RegrasPainel.mostrarBotao(capturando = true, conectada = false, permitido = true, painelNaFrente = false))
    }

    @Test
    fun `trocar de app depois de voltar nao conta como bloqueio`() {
        assertFalse(RegrasPainel.voltaFalhou(aberturasAntes = 3, aberturasAgora = 4))
        assertTrue(RegrasPainel.voltaFalhou(aberturasAntes = 3, aberturasAgora = 3))
    }

    @Test
    fun `painel sai da frente so quando o cabo e retirado`() {
        assertTrue(RegrasPainel.sairDaFrente(conectadaAntes = true, conectada = false))
        assertFalse(RegrasPainel.sairDaFrente(conectadaAntes = false, conectada = false))
        assertFalse(RegrasPainel.sairDaFrente(conectadaAntes = true, conectada = true))
    }

    @Test
    fun `toque tremido nao e arraste`() {
        assertFalse(RegrasPainel.ehArraste(3f, -4f, 5))
        assertTrue(RegrasPainel.ehArraste(-4f, 4f, 5))
    }

    @Test
    fun `encosta na borda mais proxima`() {
        assertFalse(RegrasPainel.encostar(1000, 300, 200, 20, 2400, 1080).naDireita)
        assertTrue(RegrasPainel.encostar(1200, 300, 200, 20, 2400, 1080).naDireita)
    }

    @Test
    fun `solto fora da tela volta inteiro para dentro`() {
        fun solto(x: Int, y: Int) =
            RegrasPainel.posicao(RegrasPainel.encostar(x, y, 200, 20, 2400, 1080), 200, 20, 2400, 1080)
        assertEquals(2180 to 860, solto(3000, 5000))
        assertEquals(20 to 20, solto(-500, -500))
    }

    @Test
    fun `guarda a altura onde foi solto e se ajusta a outra tela`() {
        val lugar = RegrasPainel.encostar(2000, 440, 200, 20, 2400, 1080)
        assertEquals(LugarBotao(true, 0.5f), lugar)
        assertEquals(860 to 1100, RegrasPainel.posicao(lugar, 200, 20, 1080, 2400))
    }

    @Test
    fun `a barra abre a partir da borda do botao`() {
        val direita = LugarBotao(naDireita = true, altura = 1f)
        assertEquals(1380 to 860, RegrasPainel.posicao(direita, 200, 20, 2400, 1080, comprimento = 1000))
        assertEquals(20 to 860, RegrasPainel.posicao(direita.copy(naDireita = false), 200, 20, 2400, 1080, comprimento = 1000))
    }

    @Test
    fun `no meio do giro vale a ultima posicao deitada`() {
        assertEquals(1, RegrasPainel.giroDeitado(lido = 0, anterior = 1))
        assertEquals(3, RegrasPainel.giroDeitado(lido = 2, anterior = 3))
        assertEquals(3, RegrasPainel.giroDeitado(lido = 3, anterior = 1))
        assertEquals(1, RegrasPainel.giroDeitado(lido = 1, anterior = 3))
    }
}
