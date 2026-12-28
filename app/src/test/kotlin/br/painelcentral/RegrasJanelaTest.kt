package br.painelcentral

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RegrasJanelaTest {
    @Test
    fun `cada tipo de toque so usa a tela cheia em que acerta`() {
        fun escolher(modo: ModoToque?, ajudante: Boolean = true, permitida: Boolean = true, ligada: Boolean = true) =
            RegrasJanela.escolher(modo, ajudante, permitida, ligada)
        assertEquals(Cheia.VIRTUAL, escolher(ModoToque.FRACAO))
        assertEquals(Cheia.VIRTUAL, escolher(ModoToque.FRACAO, permitida = false))
        assertEquals(Cheia.NAO, escolher(ModoToque.FRACAO, ajudante = false))
        assertEquals(Cheia.JANELA, escolher(ModoToque.PONTOS))
        assertEquals(Cheia.NAO, escolher(ModoToque.PONTOS, permitida = false))
        assertEquals(Cheia.NAO, escolher(null))
        for (modo in ModoToque.entries) assertEquals(Cheia.NAO, escolher(modo, ligada = false))
    }

    @Test
    fun `toque cai no mesmo lugar da tela virtual`() {
        val (x, y) = RegrasJanela.escalaDoToque(xiaomi, central)
        assertEquals(500f, 1200 * x, 0.01f)
        assertEquals(300f, 540 * y, 0.01f)
        assertEquals(1000f, 2400 * x, 0.01f)
        assertEquals(600f, 1080 * y, 0.01f)
    }

    @Test
    fun `apps ficam do tamanho que teriam na altura do celular`() {
        assertEquals(244, RegrasJanela.densidadeVirtual(440, xiaomi, central))
    }

    private val xiaomi = TelaInformada(2400, 1080)
    private val central = PedidoVideo(1000, 600, 6_000_000)

    @Test
    fun `a parte enviada tem a proporcao da central`() {
        assertEquals(1800, RegrasJanela.largura(xiaomi, central))
        assertEquals(TelaInformada(1800, 1080), RegrasToque.informada(xiaomi, 1800))
        // Tela mais larga que a do celular: não há o que recortar.
        assertNull(RegrasJanela.largura(TelaInformada(1800, 1080), central))
        assertNull(RegrasJanela.largura(TelaInformada(1600, 1200), central))
    }

    @Test
    fun `so liga com a medida em pontos, a permissao e a opcao`() {
        assertTrue(RegrasJanela.usar(ModoToque.PONTOS, permitida = true, ligada = true))
        assertFalse(RegrasJanela.usar(ModoToque.FRACAO, permitida = true, ligada = true))
        assertFalse(RegrasJanela.usar(null, permitida = true, ligada = true))
        assertFalse(RegrasJanela.usar(ModoToque.PONTOS, permitida = false, ligada = true))
        assertFalse(RegrasJanela.usar(ModoToque.PONTOS, permitida = true, ligada = false))
    }

    @Test
    fun `sem captura ativa nao poe app em janela nem mexe nas opcoes do Android`() {
        assertTrue(RegrasJanela.emUso(1800, capturando = true))
        assertFalse(RegrasJanela.emUso(1800, capturando = false))
        assertFalse(RegrasJanela.emUso(null, capturando = true))
    }

    @Test
    fun `sabe que app esta na frente, menos quando e o painel`() {
        val inicio = "ACTIVITY MANAGER RECENT TASKS\n  * Recent #0: "
        assertEquals(79, RegrasJanela.naFrente(inicio + "Task{25e #79 type=home I=com.a/.B}\n  * Recent #1: Task{1 #5 A=1:b}", "br.painelcentral"))
        assertEquals(87, RegrasJanela.naFrente(inicio + "Task{5a3 #87 type=standard A=10143:com.waze}\n", "br.painelcentral"))
        assertNull(RegrasJanela.naFrente(inicio + "Task{5a3 #86 type=standard A=10174:br.painelcentral}\n", "br.painelcentral"))
        assertNull(RegrasJanela.naFrente("", "br.painelcentral"))
    }

    @Test
    fun `toque alem da parte enviada desmente a medida`() {
        assertFalse(RegrasJanela.desmentida(0f, 1800))
        assertFalse(RegrasJanela.desmentida(1800f, 1800))
        assertTrue(RegrasJanela.desmentida(2100f, 1800))
    }

    @Test
    fun `captura cortada na parte enviada da a imagem pedida`() {
        assertEquals(1333, RegrasJanela.larguraCaptura(central, 2400, 1800))
        assertEquals(1000, RegrasJanela.larguraCaptura(central, 2400, null))
        assertEquals(TelaInformada(2390, 1080), RegrasToque.informada(xiaomi, null))
    }

    @Test
    fun `acha a tarefa do app certo`() {
        val texto = """
            |  * Recent #0: Task{1d2 #81 type=standard A=10150:com.google.android.apps.maps.lite}
            |    Activities=[ActivityRecord{1a u0 com.google.android.apps.maps.lite/.Tela} t81}]
            |  * Recent #1: Task{ab2 #76 type=undefined A=10151:com.google.android.apps.maps}
            |    mActivityComponent=com.google.android.apps.maps/com.google.android.maps.MapsActivity
            |    Activities=[]
            |  * Recent #2: Task{ab3 #75 type=standard A=10151:com.google.android.apps.maps}
            |    mActivityComponent=com.google.android.apps.maps/com.google.android.maps.MapsActivity
            |    Activities=[ActivityRecord{4f7 u0 com.google.android.apps.maps/com.google.android.maps.MapsActivity} t75}]
            |  * Recent #3: Task{ab4 #74 type=standard A=10151:com.google.android.apps.maps}
            |    Activities=[ActivityRecord{4f8 u0 com.google.android.apps.maps/.Outra} t74}]
            |  * Recent #4: Task{ab5 #60 type=standard A=10152:com.waze:mapa U=0}
            |    Activities=[ActivityRecord{4f9 u0 com.waze/.Tela} t60}]
            |  * Recent #6: Task{a82 #102 type=standard A=1000:com.android.settings}
            |    Activities=[TaskFragment{a22b105 mode=freeform}, TaskFragment{62fc949 mode=freeform}]
            |  * Recent #7: Task{ab6 #59 type=undefined A=10153:com.google.android.youtube}
            |    Activities=[]
        """.trimMargin()
        assertEquals(75, RegrasJanela.tarefa(texto, "com.google.android.apps.maps"))
        assertEquals(102, RegrasJanela.tarefa(texto, "com.android.settings"))
        assertEquals(60, RegrasJanela.tarefa(texto, "com.waze"))
        assertNull(RegrasJanela.tarefa(texto, "com.google.android.youtube"))
        assertNull(RegrasJanela.tarefa("", "com.waze"))
    }

    @Test
    fun `depois de falhar, o toque em Tela cheia pergunta a quem ja a usou, e nunca a desliga calado`() {
        fun toque(quer: Boolean = true, vivo: Boolean = false, jaUsou: Boolean = true, falhou: Boolean = false) = RegrasJanela.toqueTelaCheia(quer, vivo, jaUsou, falhou)
        assertEquals(ToqueTelaCheia.LIGAR_AJUDANTE, toque())
        assertEquals(ToqueTelaCheia.PERGUNTAR, toque(falhou = true))
        assertEquals("nunca funcionou aqui", ToqueTelaCheia.MUDAR, toque(jaUsou = false, falhou = true))
        assertEquals("funcionando", ToqueTelaCheia.MUDAR, toque(vivo = true))
        assertEquals("desligada", ToqueTelaCheia.MUDAR, toque(quer = false, falhou = true))
    }

    @Test
    fun `volta ao painel cabe na tela virtual e fica longe do botao da central`() {
        assertEquals(RegrasJanela.SAIDA, RegrasJanela.saida(central))
        assertEquals(Caixa(668, 200, 115, 80), RegrasJanela.saida(PedidoVideo(800, 480, 0)))
        assertTrue(RegrasJanela.SAIDA.contem(900f, 300f))
        assertFalse(RegrasJanela.SAIDA.contem(980f, 300f))
        assertFalse(RegrasJanela.SAIDA.cobre(RegrasMedidas.BOTAO_DA_CENTRAL))
    }
}
