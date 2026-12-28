package br.painelcentral

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RegrasGpsTest {
    private val origem = Lugar(-23.56, -46.65)

    /** Ponto a [leste] e [norte] metros da origem. */
    private fun p(leste: Double, norte: Double) = Terra.adiante(Terra.adiante(origem, 90.0, leste), 0.0, norte)

    /** 1 km para o norte, e depois 1 km para o leste. */
    private val esquina = rota(listOf(p(0.0, 0.0), p(0.0, 1000.0), p(1000.0, 1000.0)), Curva(1000.0, Giro.DIREITA, "Rua B"))

    private fun rota(pontos: List<Lugar>, vararg curvas: Curva): Rota {
        val c = Caminho(pontos)
        return Rota(c, curvas.toList() + Curva(c.total, Giro.CHEGADA), listOf(0.0 to 0.0, c.total to c.total / 10), null)
    }

    private fun em(leste: Double, norte: Double, s: Int, kmh: Double = 40.0, rumo: Double = 0.0, erro: Float = 5f) =
        Posicao(p(leste, norte), erro, (kmh / 3.6).toFloat(), rumo.toFloat(), s * 1000L)

    private fun navegador(rota: Rota = esquina, destino: Lugar = rota.caminho.pontos.last()) = Navegador(rota, Destino("Casa", destino), 0)

    @Test
    fun `contas do mapa batem com distancias conhecidas`() {
        // Um grau de latitude.
        assertEquals(111_320.0, Terra.metros(Lugar(-22.7, -46.4), Lugar(-23.7, -46.4)), 1.0)
        assertEquals(90.0, Terra.rumo(p(0.0, 0.0), p(100.0, 0.0)), 0.1)
        assertEquals(20.0, Terra.virada(350.0, 10.0), 0.001)
        assertEquals(-20.0, Terra.virada(10.0, 350.0), 0.001)
        assertEquals(300.0, Terra.metros(origem, Terra.adiante(origem, 33.0, 300.0)), 0.5)
    }

    @Test
    fun `mostra a curva, a que falta e a seguinte`() {
        val n = navegador()
        n.posicao(em(4.0, 750.0, 1))
        val (curva, falta) = n.curva(1000)!!
        assertEquals("Rua B", curva.rua)
        assertEquals(250.0, falta, 1.0)
        assertEquals(Giro.CHEGADA, n.rota.proximas(n.metros).second?.giro)
        assertEquals("250" to "m", TextosGps.distancia(falta))
    }

    @Test
    fun `passada a esquina, a curva seguinte entra no lugar`() {
        val n = navegador()
        n.posicao(em(0.0, 990.0, 1))
        assertEquals("Rua B", n.curva(1000)!!.first.rua)
        n.posicao(em(12.0, 1000.0, 2, rumo = 80.0))
        assertEquals(Giro.CHEGADA, n.curva(2000)!!.first.giro)
    }

    @Test
    fun `a mais de 50 m da rota por 5 s, recalcula sem mostrar curva`() {
        val n = navegador()
        n.posicao(em(0.0, 500.0, 0))
        for (s in 1..5) n.posicao(em(60.0, 500.0 + s * 10, s))
        assertEquals(Fase.EM_ROTA, n.fase)
        n.posicao(em(60.0, 560.0, 6))
        assertEquals(Fase.RECALCULANDO, n.fase)
        assertNull(n.curva(6000))
    }

    @Test
    fun `posicao tremendo a 10 m da rota nao recalcula`() {
        val n = navegador()
        for (s in 1..60) {
            n.posicao(em(if (s % 2 == 0) 10.0 else -10.0, 200.0 + s * 10, s))
            n.naRua(p(0.0, 200.0 + s * 10), s * 1000L)
        }
        assertEquals(Fase.EM_ROTA, n.fase)
    }

    @Test
    fun `um salto de um segundo para longe nao recalcula`() {
        val n = navegador()
        for (s in 1..20) n.posicao(em(if (s % 5 == 0) 90.0 else 0.0, 200.0 + s * 10, s))
        assertEquals(Fase.EM_ROTA, n.fase)
    }

    @Test
    fun `na marginal a 25 m, recalcula depois de 3 s em outra rua`() {
        val n = navegador()
        for (s in 0..2) {
            n.posicao(em(25.0, 300.0 + s * 11, s))
            n.naRua(p(25.0, 300.0 + s * 11), s * 1000L)
        }
        assertEquals(Fase.EM_ROTA, n.fase)
        n.posicao(em(25.0, 333.0, 3))
        n.naRua(p(25.0, 333.0), 3000)
        assertEquals(Fase.RECALCULANDO, n.fase)
    }

    @Test
    fun `cair na rua ao lado por menos de 3 s, ou sem rua no mapa, nao recalcula`() {
        val n = navegador()
        for (s in 0..30) {
            n.posicao(em(8.0, 100.0 + s * 11, s))
            n.naRua(if (s % 4 == 3) p(0.0, 100.0 + s * 11) else p(25.0, 100.0 + s * 11), s * 1000L)
        }
        assertEquals(Fase.EM_ROTA, n.fase)
        for (s in 31..40) n.naRua(null, s * 1000L)
        assertEquals(Fase.EM_ROTA, n.fase)
    }

    @Test
    fun `5 s no sentido contrario recalcula, parado nao`() {
        val n = navegador()
        for (s in 0..4) n.posicao(em(0.0, 500.0 - s * 10, s, rumo = 180.0))
        assertEquals(Fase.EM_ROTA, n.fase)
        n.posicao(em(0.0, 450.0, 5, rumo = 180.0))
        assertEquals(Fase.RECALCULANDO, n.fase)

        val parado = navegador()
        for (s in 0..15) parado.posicao(em(0.0, 500.0, s, kmh = 1.0, rumo = 180.0))
        assertEquals(Fase.EM_ROTA, parado.fase)
    }

    @Test
    fun `rota nova volta a mostrar curva, e sem rota espera a volta ao caminho`() {
        val n = navegador()
        for (s in 0..6) n.posicao(em(60.0, 500.0 + s * 10, s))
        n.semRota()
        assertEquals(Fase.SEM_ROTA, n.fase)
        for (s in 7..9) n.posicao(em(0.0, 500.0 + s * 10, s))
        assertEquals(Fase.SEM_ROTA, n.fase)
        n.posicao(em(0.0, 600.0, 10))
        assertEquals(Fase.EM_ROTA, n.fase)

        for (s in 11..17) n.posicao(em(60.0, 500.0 + s * 10, s))
        n.trocar(rota(listOf(p(60.0, 600.0), p(60.0, 900.0), p(500.0, 900.0)), Curva(300.0, Giro.DIREITA, "Rua C")))
        assertEquals("Rua C", n.curva(17_000)!!.first.rua)
        assertEquals(70.0, n.metros, 1.0)
    }

    @Test
    fun `10 s sem posicao, ou so com posicao ruim, e sem sinal, e ela volta na mesma rota`() {
        for (ruim in listOf(false, true)) {
            val n = navegador()
            n.posicao(em(0.0, 100.0, 0))
            for (s in 1..9) {
                if (ruim) n.posicao(em(0.0, 100.0 + s * 11, s, erro = 51f))
                n.relogio(s * 1000L)
            }
            assertEquals(Fase.EM_ROTA, n.fase)
            assertNull("curva velha", n.curva(9000))
            n.relogio(10_000)
            assertEquals(Fase.SEM_SINAL, n.fase)
            n.posicao(em(0.0, 600.0, 40))
            assertEquals(Fase.EM_ROTA, n.fase)
            assertEquals(400.0, n.curva(40_000)!!.second, 1.0)
        }
    }

    @Test
    fun `chega quando faltam menos de 40 m`() {
        val n = navegador()
        n.posicao(em(955.0, 1000.0, 1, rumo = 90.0))
        assertEquals(Fase.EM_ROTA, n.fase)
        n.posicao(em(965.0, 1000.0, 2, rumo = 90.0))
        assertEquals(Fase.CHEGOU, n.fase)
        // A rota acabou: andar perto do destino não recalcula.
        for (s in 3..30) n.posicao(em(965.0, 1000.0 + s * 4, s))
        assertEquals(Fase.CHEGOU, n.fase)
    }

    @Test
    fun `chega parado 20 s a menos de 60 m, e nao num sinal mais longe`() {
        for ((distancia, chega) in listOf(50.0 to true, 70.0 to false, 140.0 to false)) {
            val n = navegador()
            n.posicao(em(1000 - distancia - 10, 1000.0, 1, rumo = 90.0))
            for (s in 2..21) n.posicao(em(1000 - distancia, 1000.0, s, kmh = 0.0))
            assertEquals(Fase.EM_ROTA, n.fase)
            n.posicao(em(1000 - distancia, 1000.0, 22, kmh = 0.0))
            assertEquals(if (chega) Fase.CHEGOU else Fase.EM_ROTA, n.fase)
        }
    }

    /** Avenida de duas pistas: o destino fica a 25 m, mas a rota só chega nele depois do retorno. */
    @Test
    fun `destino do outro lado da avenida, com o retorno a frente, continua guiando`() {
        val ida = rota(listOf(p(0.0, 0.0), p(0.0, 950.0), p(25.0, 950.0), p(25.0, 500.0)), Curva(950.0, Giro.RETORNO))
        val n = navegador(ida, destino = p(25.0, 500.0))
        for (s in 0..20) n.posicao(em(0.0, 400.0 + s * 10, s))
        assertEquals(Fase.EM_ROTA, n.fase)
        assertEquals(Giro.RETORNO, n.curva(20_000)!!.first.giro)
        assertEquals(600.0, n.metros, 2.0)
    }

    /** Ainda na vaga, antes de sair, o destino pode estar perto. */
    @Test
    fun `parado desde o comeco nao e chegar`() {
        val curta = rota(listOf(p(0.0, 0.0), p(0.0, 120.0)))
        val n = navegador(curta)
        for (s in 0..60) n.posicao(em(0.0, 0.0, s, kmh = 0.0))
        assertEquals(Fase.EM_ROTA, n.fase)
    }

    @Test
    fun `diz o lado do destino`() {
        assertEquals("à direita", navegador(destino = p(1000.0, 970.0)).lado())
        assertEquals("à esquerda", navegador(destino = p(1000.0, 1030.0)).lado())
        assertNull(navegador().lado())
        assertEquals("Porto Novo, à direita", TextosGps.chegou("Porto Novo", "à direita"))
        assertEquals("Casa", TextosGps.chegou("Casa", null))
    }

    @Test
    fun `distancias e tempos como no desenho`() {
        assertEquals("1,2" to "km", TextosGps.distancia(1234.0))
        assertEquals("1,0" to "km", TextosGps.distancia(990.0))
        assertEquals("350" to "m", TextosGps.distancia(337.0))
        assertEquals("120" to "m", TextosGps.distancia(118.0))
        assertEquals("10" to "m", TextosGps.distancia(2.0))
        assertEquals("9,6", TextosGps.quilometros(9600.0))
        assertEquals(1, TextosGps.minutos(5.0))
        assertEquals(20, TextosGps.minutos(1190.0))
    }

    @Test
    fun `rua sem nome vira saida, e a rotatoria diz o numero`() {
        assertEquals("Saída à direita", Curva(0.0, Giro.LEVE_DIREITA).texto("Casa"))
        assertEquals("Saída à esquerda", Curva(0.0, Giro.ESQUERDA).texto("Casa"))
        assertEquals("Na rotatória, 2ª saída", Curva(0.0, Giro.ROTATORIA, "Rua X", 2).texto("Casa"))
        assertEquals("Chegada: Casa", Curva(0.0, Giro.CHEGADA).texto("Casa"))
        assertEquals("Rua X", Curva(0.0, Giro.DIREITA, "Rua X").texto("Casa"))
    }

    @Test
    fun `o mapa aproxima perto da curva e afasta depressa`() {
        assertEquals(17.4, CameraGps.zoom(true, 219.0, 80.0), 0.0)
        assertEquals(15.7, CameraGps.zoom(true, 221.0, 61.0), 0.0)
        assertEquals(16.5, CameraGps.zoom(true, 500.0, 60.0), 0.0)
        assertEquals(16.3, CameraGps.zoom(false, null, 100.0), 0.0)
    }

    @Test
    fun `carro parado e nada mudando nao desenha`() {
        val camera = CameraGps()
        val parado = em(0.0, 100.0, 0, kmh = 0.0)
        assertNotNull(camera.passo(0, parado, null))
        assertNull(camera.passo(33, parado, null))
        val n = navegador().apply { posicao(parado) }
        val desenhos = (1..600).count { camera.passo(33 + it * 33L, parado, n) != null }
        assertTrue("assenta e para: $desenhos", desenhos < 120)
        assertNull(camera.passo(30_000, parado, n))
    }

    @Test
    fun `entre duas medidas o mapa anda liso e sem voltar`() {
        val camera = CameraGps()
        val n = navegador()
        var antes = -1.0
        var agora = 0L
        for (s in 0..20) {
            val posicao = em(0.0, 100.0 + s * 11.1, s)
            n.posicao(posicao)
            repeat(30) {
                assertNotNull(camera.passo(agora, posicao, n))
                val metros = camera.naRota!!
                if (antes >= 0) assertTrue("de $antes a $metros", metros - antes in 0.0..1.0)
                antes = metros
                agora += 33
            }
        }
        assertEquals(n.metros, antes, 15.0)
    }

    /** A linha da rota não pode aparecer atrás do carro depois de ele passar. */
    @Test
    fun `depois de muitos toques em mais, o primeiro em menos ja afasta`() {
        val camera = CameraGps()
        val aqui = Posicao(p(0.0, 0.0), 5f, 0f, 0f, 0)
        fun zoom(): Double {
            camera.recomecar()
            return camera.passo(0, aqui, null)!!.zoom
        }
        zoom()
        repeat(8) { camera.aproximar(true) }
        assertEquals(18.5, zoom(), 0.001)
        camera.aproximar(false)
        assertEquals(17.7, zoom(), 0.001)
        repeat(20) { camera.aproximar(false) }
        assertEquals(9.0, zoom(), 0.001)
        camera.aproximar(true)
        assertEquals(9.8, zoom(), 0.001)
    }

    @Test
    fun `a linha nasce embaixo do carro em qualquer zoom`() {
        for (zoom in listOf(15.7, 16.5, 17.4)) {
            val metroPorPonto = 77_870 / Math.pow(2.0, zoom)
            // Atrasada em 8 m e com a ponta redonda de até 17 pontos, ainda não aparece atrás.
            val atras = CameraGps.sobOCarro(zoom) - 8 - 17 * metroPorPonto
            assertTrue("zoom $zoom: $atras", atras > 0)
            // Inclinado em 50 graus, o carro cobre 40 pontos da tela à frente de onde está, que valem mais no chão.
            assertTrue(CameraGps.sobOCarro(zoom) < 40 / 0.65 * metroPorPonto)
        }
    }

    @Test
    fun `envio de mais de meio segundo baixa o mapa para 15 ate a proxima conexao`() {
        assertEquals(30, RitmoMapa.quadros(901))
        assertFalse(RitmoMapa.enviou(901, 500, mapaNaTela = true))
        assertFalse("sem o mapa a culpa não é dele", RitmoMapa.enviou(901, 900, mapaNaTela = false))
        assertEquals(30, RitmoMapa.quadros(901))
        assertTrue(RitmoMapa.enviou(901, 501, mapaNaTela = true))
        assertEquals(15, RitmoMapa.quadros(901))
        assertFalse(RitmoMapa.enviou(901, 700, mapaNaTela = true))
        assertEquals(30, RitmoMapa.quadros(902))
    }

    @Test
    fun `sem tela cheia na central ou sem dados o GPS explica por que nao abre, e sem cabo abre no celular`() {
        assertEquals(EntradaGps.ABRIR, EntradaGps.ao(conectada = true, telaCheia = true, dados = true))
        assertEquals("O GPS precisa da tela cheia", EntradaGps.ao(true, telaCheia = false, dados = true).recado)
        assertEquals("Falta instalar os dados do GPS pelo PC", EntradaGps.ao(true, true, dados = false).recado)
        assertEquals(EntradaGps.ABRIR, EntradaGps.ao(conectada = false, telaCheia = false, dados = true))
        assertEquals(EntradaGps.SEM_DADOS, EntradaGps.ao(false, false, dados = false))
    }

    @Test
    fun `os botoes de zoom somam ao da camera, com limite, e a mira devolve`() {
        val camera = CameraGps()
        fun zoom(): Double {
            camera.recomecar()
            return camera.passo(0, em(0.0, 0.0, 0, kmh = 0.0), null)!!.zoom
        }
        val normal = zoom()
        camera.aproximar(true)
        assertEquals(normal + CameraGps.PASSO_ZOOM, zoom(), 0.001)
        repeat(20) { camera.aproximar(false) }
        assertEquals(9.0, zoom(), 0.001)
        repeat(40) { camera.aproximar(true) }
        assertEquals(18.5, zoom(), 0.001)
        camera.semAjuste()
        assertEquals(normal, zoom(), 0.001)
    }

    // Duas pernas de 1 km para o norte: parada aos 1000 m, destino aos 2000 m.
    private val comParada = Rota(
        Caminho(listOf(p(0.0, 0.0), p(0.0, 1000.0), p(0.0, 2000.0))), listOf(Curva(1000.0, Giro.PARADA), Curva(2000.0, Giro.CHEGADA)),
        listOf(0.0 to 0.0, 2000.0 to 200.0), null, paradas = listOf(1000.0),
    )

    @Test
    fun `chega a parada, espera, e segue para o destino quando o carro volta a andar`() {
        val posto = Destino("Posto", p(15.0, 1000.0))
        val n = Navegador(comParada, Destino("Casa", p(0.0, 2000.0)), 0, listOf(posto))
        n.posicao(em(0.0, 900.0, 1))
        assertNull(n.parada)
        assertEquals("conta até o destino final", 1100.0, n.restante, 2.0)
        n.posicao(em(0.0, 975.0, 2, kmh = 20.0))
        assertEquals(posto, n.parada)
        assertEquals("à direita", n.lado())
        assertEquals(Fase.EM_ROTA, n.fase)
        assertTrue(n.paradas.isEmpty())
        // No pátio, a 70 m da rua, por um minuto.
        for (s in 3..60) n.posicao(em(70.0, 1000.0, s, kmh = 0.0))
        assertEquals(posto, n.parada)
        assertEquals(Fase.EM_ROTA, n.fase)
        n.posicao(em(0.0, 1010.0, 61, kmh = 20.0))
        assertNull(n.parada)
        for (s in 62..70) n.posicao(em(0.0, 1010.0 + (s - 61) * 11, s))
        assertEquals(Fase.EM_ROTA, n.fase)
        n.posicao(em(0.0, 1970.0, 200))
        assertEquals(Fase.CHEGOU, n.fase)
    }

    @Test
    fun `estacionado antes da parada, ela deixa de ser a proxima curva`() {
        val n = Navegador(comParada, Destino("Casa", p(0.0, 2000.0)), 0, listOf(Destino("Posto", p(0.0, 1000.0))))
        n.posicao(em(0.0, 880.0, 1))
        assertEquals(Giro.PARADA, n.curva(1000)!!.first.giro)
        for (s in 2..30) n.posicao(em(0.0, 950.0, s, kmh = 0.0))
        assertEquals("Posto", n.parada?.nome)
        val (curva, falta) = n.curva(30_000)!!
        assertEquals("nunca 'Parada: Casa'", Giro.CHEGADA, curva.giro)
        assertEquals(1050.0, falta, 2.0)
    }

    @Test
    fun `passar direto pela parada tambem a cumpre`() {
        val n = Navegador(comParada, Destino("Casa", p(0.0, 2000.0)), 0, listOf(Destino("Posto", p(0.0, 1000.0))))
        for (s in 0..120) n.posicao(em(0.0, s * 10.0, s))
        assertNull(n.parada)
        assertTrue(n.paradas.isEmpty())
        assertEquals(Fase.EM_ROTA, n.fase)
    }

    @Test
    fun `parado, o carro nao pula de rua com o tremor, e andando acompanha a rua`() {
        val c = CarroNaRua()
        val parado = em(0.0, 0.0, 1, kmh = 0.0)
        assertEquals("sem rua achada", parado, c.em(parado))
        c.chegou(parado, p(15.0, 0.0))
        assertEquals(p(15.0, 0.0), c.em(parado).lugar)
        val tremeu = em(-10.0, 0.0, 2, kmh = 0.0)
        c.chegou(tremeu, p(-20.0, 0.0))
        assertEquals("tremor", p(15.0, 0.0), c.em(tremeu).lugar)
        val longe = em(-30.0, 0.0, 3, kmh = 0.0)
        c.chegou(longe, p(-20.0, 0.0))
        assertEquals("nao era tremor", p(-20.0, 0.0), c.em(longe).lugar)
        val andando = em(-30.0, 10.0, 4)
        c.chegou(andando, p(-20.0, 10.0))
        assertEquals(p(-20.0, 10.0), c.em(andando).lugar)
    }

    @Test
    fun `longe de qualquer rua, ou com a rua atrasada, vale a posicao medida`() {
        val c = CarroNaRua()
        val aqui = em(0.0, 0.0, 1)
        c.chegou(aqui, p(41.0, 0.0))
        assertEquals("estacionamento", aqui, c.em(aqui))
        c.chegou(aqui, p(39.0, 0.0))
        assertEquals(p(39.0, 0.0), c.em(em(0.0, 5.0, 4)).lugar)
        val depois = em(0.0, 60.0, 5)
        assertEquals("rua velha", depois, c.em(depois))
        c.chegou(aqui, null)
        assertEquals("rua sumiu", aqui, c.em(aqui))
    }

    @Test
    fun `o mapa se repinta cinco vezes ao abrir e a cada mudanca da ligacao, e depois sossega`() {
        val r = Repintura()
        assertFalse("antes de abrir", r.hora(100, false))
        r.recomecar(1000)
        fun vezes(de: Long, ligacao: Boolean) = (de..de + 60_000 step 33).count { r.hora(it, ligacao) }
        assertEquals(5, vezes(1000, false))
        assertEquals(0, vezes(70_000, false))
        assertEquals("ligação entrou", 5, vezes(140_000, true))
        assertEquals("ligação saiu", 5, vezes(210_000, false))
    }
}
