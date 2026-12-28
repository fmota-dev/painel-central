package br.painelcentral

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SessaoGpsTest {
    private val origem = Lugar(-23.56, -46.65)
    private fun p(leste: Double, norte: Double) = Terra.adiante(Terra.adiante(origem, 90.0, leste), 0.0, norte)
    private val casa = Destino("Casa", p(0.0, 2000.0))

    /** Responde na hora com uma reta até o destino, ou com nada quando [semRota]. */
    private inner class RotasDeMentira : Rotas {
        val pedidos = mutableListOf<Posicao>()
        val fontes = mutableListOf<Fonte>()
        val porOnde = mutableListOf<List<Lugar>>()
        var semRota = false
        var proibidas = false
        var rua: (Posicao) -> Lugar? = { it.lugar }

        /** O que a HERE diria; nulo é não responder. */
        var here: ((Posicao, Lugar) -> List<Rota>)? = null
        var motivo = SemTransito.SEM_INTERNET
        var tempo: Rota? = null
        override fun pedir(de: Posicao, pontos: List<Lugar>, fonte: Fonte, resposta: (RespostaRotas) -> Unit) {
            pedidos += de
            porOnde += pontos
            fontes += fonte
            val daHere = here
            val para = pontos.last()
            resposta(
                when {
                    semRota -> RespostaRotas(emptyList())
                    fonte == Fonte.SO_TRANSITO && proibidas -> RespostaRotas(emptyList(), proibidas = true)
                    fonte != Fonte.CELULAR && daHere != null -> RespostaRotas(daHere(de, para))
                    fonte == Fonte.SO_TRANSITO -> RespostaRotas(emptyList(), motivo)
                    else -> RespostaRotas(listOf(passando(de.lugar, pontos)), motivo.takeIf { fonte != Fonte.CELULAR })
                },
            )
        }

        override fun tempo(rota: Rota, metros: Double, resposta: (Rota?) -> Unit) = resposta(tempo)

        override fun rua(ultimas: List<Posicao>, resposta: (Lugar?) -> Unit) = resposta(rua(ultimas.last()))

        var perto: (Posicao) -> Lugar? = { null }
        override fun ruaPerto(ultimas: List<Posicao>, resposta: (Lugar?) -> Unit) = resposta(perto(ultimas.last()))
    }

    private fun passando(de: Lugar, pontos: List<Lugar>): Rota {
        val c = Caminho(listOf(de) + pontos)
        val onde = (1 until pontos.size).map(c::ate)
        return Rota(c, onde.map { Curva(it, Giro.PARADA) } + Curva(c.total, Giro.CHEGADA), listOf(0.0 to 0.0, c.total to c.total / 10), null, paradas = onde)
    }

    private fun reta(de: Lugar, para: Lugar, segundos: Double? = null, transito: Boolean = false, meio: Lugar? = null): Rota {
        val c = Caminho(listOfNotNull(de, meio, para))
        return Rota(c, listOf(Curva(c.total, Giro.CHEGADA)), listOf(0.0 to 0.0, c.total to (segundos ?: (c.total / 10))), null, daHere = transito, transito = transito)
    }

    private val rotas = RotasDeMentira()
    private var agora = 0L
    private val eventos = mutableListOf<EventoGps>()
    private val sessao = SessaoGps(rotas, BuscaDeMentira, LugaresDeMentira, agora = { agora }).also { it.aoAcontecer = eventos::add }

    private fun andar(leste: Double, norte: Double, s: Int, kmh: Double = 40.0) {
        agora = s * 1000L
        sessao.chegou(Posicao(p(leste, norte), 5f, (kmh / 3.6).toFloat(), 0f, agora))
    }

    private fun emRota() {
        andar(0.0, 0.0, 0)
        sessao.verCaminhos(casa)
        sessao.ir()
    }

    @Test
    fun `sem rota o carro e desenhado na rua, e a posicao medida continua a mesma`() {
        rotas.perto = { Terra.adiante(it.lugar, 90.0, 15.0) }
        andar(0.0, 0.0, 0, kmh = 0.0)
        andar(1.0, 0.0, 1, kmh = 0.0)
        assertEquals(16.0, Terra.metros(p(0.0, 0.0), sessao.noMapa!!.lugar), 0.1)
        assertEquals(p(1.0, 0.0), sessao.posicao!!.lugar)
    }

    @Test
    fun `em rota, ou sem o mapa a mostra, ninguem procura a rua mais perto`() {
        var procuras = 0
        rotas.perto = { procuras++; it.lugar }
        sessao.comMapa = { false }
        andar(0.0, 0.0, 0)
        andar(0.0, 10.0, 1)
        assertEquals(0, procuras)
        sessao.comMapa = { true }
        andar(0.0, 20.0, 2)
        assertEquals(1, procuras)
        sessao.verCaminhos(casa)
        sessao.ir()
        andar(15.0, 30.0, 3)
        assertEquals(1, procuras)
        assertEquals("sobre a linha da rota", 0.0, Terra.metros(p(0.0, 30.0), sessao.noMapa!!.lugar), 0.5)
    }

    @Test
    fun `fora da rota o carro volta a ser desenhado na rua mais perto`() {
        emRota()
        rotas.semRota = true
        rotas.perto = { Terra.adiante(it.lugar, 90.0, 15.0) }
        for (s in 1..8) andar(200.0, 10.0 * s, s)
        assertEquals(Fase.SEM_ROTA, sessao.navegador!!.fase)
        assertEquals(15.0, Terra.metros(sessao.posicao!!.lugar, sessao.noMapa!!.lugar), 0.1)
    }

    @Test
    fun `escolhe o destino, ve o caminho e vai`() {
        andar(0.0, 0.0, 0)
        sessao.abrirDestino()
        assertEquals(TelaGps.DESTINO, sessao.tela)
        assertTrue(sessao.minutos.isNotEmpty())
        sessao.verCaminhos(casa)
        assertEquals(1, sessao.caminhos.size)
        assertFalse(sessao.emRota)
        sessao.ir()
        assertEquals(TelaGps.MAPA, sessao.tela)
        assertTrue(sessao.emRota)
        assertEquals(listOf(EventoGps.COMECOU), eventos)
    }

    @Test
    fun `sem posicao espera por ela, e sem rota diz que nao ha`() {
        sessao.verCaminhos(casa)
        assertTrue(rotas.pedidos.isEmpty())
        assertFalse(sessao.semCaminho)
        rotas.semRota = true
        andar(0.0, 0.0, 1)
        assertTrue(sessao.semCaminho)
        sessao.ir()
        assertNull(sessao.navegador)
    }

    @Test
    fun `fora do caminho pede a rota nova no sentido do carro`() {
        emRota()
        val antes = rotas.pedidos.size
        for (s in 1..6) andar(70.0, 500.0 + s * 10, s)
        assertEquals(antes + 1, rotas.pedidos.size)
        assertEquals(0.0, rotas.pedidos.last().rumoFirme!!, 0.0)
        assertEquals(Fase.EM_ROTA, sessao.navegador?.fase)
        assertEquals(EventoGps.RECALCULOU, eventos.last())
    }

    @Test
    fun `sem rota dali, tenta pelo celular a cada 15 s`() {
        emRota()
        rotas.semRota = true
        val antes = rotas.pedidos.size
        for (s in 1..6) andar(70.0, 500.0 + s * 10, s)
        assertEquals(Fase.SEM_ROTA, sessao.navegador?.fase)
        assertEquals(antes + 1, rotas.pedidos.size)
        for (s in 7..20) andar(70.0, 500.0 + s * 10, s)
        assertEquals(antes + 1, rotas.pedidos.size)
        rotas.semRota = false
        andar(70.0, 710.0, 21)
        assertEquals(antes + 2, rotas.pedidos.size)
        assertEquals(Fase.EM_ROTA, sessao.navegador?.fase)
    }

    @Test
    fun `a rua do mapa do celular tira o carro da rota`() {
        emRota()
        for (s in 1..5) andar(0.0, s * 11.0, s)
        val antes = rotas.pedidos.size
        rotas.rua = { Terra.adiante(it.lugar, 90.0, 25.0) }
        for (s in 6..9) andar(0.0, s * 11.0, s)
        assertEquals(antes + 1, rotas.pedidos.size)
    }

    @Test
    fun `chegou fica 30 s e encerra, sem recalcular`() {
        emRota()
        andar(0.0, 1950.0, 170)
        andar(0.0, 1970.0, 171)
        assertEquals(Fase.CHEGOU, sessao.navegador?.fase)
        val pedidos = rotas.pedidos.size
        for (s in 172..200) andar(100.0, 1970.0, s)
        assertNotNull(sessao.navegador)
        andar(100.0, 1970.0, 201)
        assertNull(sessao.navegador)
        for (s in 202..230) andar(120.0, 1900.0, s)
        assertEquals(pedidos, rotas.pedidos.size)
        assertEquals(listOf(EventoGps.COMECOU, EventoGps.CHEGOU), eventos)
    }

    @Test
    fun `o X da rota volta a viagem como estava`() {
        emRota()
        val rota = sessao.navegador?.rota
        andar(0.0, 100.0, 9)
        sessao.verRota()
        assertEquals(TelaGps.CAMINHOS, sessao.tela)
        sessao.fecharFolha()
        assertTrue(rota === sessao.navegador?.rota)
        sessao.verRota()
        sessao.encerrar()
        assertEquals(TelaGps.MAPA, sessao.tela)
        assertNull(sessao.navegador)
        assertEquals(EventoGps.ENCERROU, eventos.last())
    }

    private val lado = p(1500.0, 1000.0)

    @Test
    fun `sem internet a rota e a do celular, com o aviso por 10 s`() {
        emRota()
        assertEquals(SemTransito.SEM_INTERNET, sessao.aviso)
        andar(0.0, 50.0, 9)
        assertNotNull(sessao.aviso)
        andar(0.0, 60.0, 10)
        assertNull(sessao.aviso)
    }

    @Test
    fun `a internet volta e o transito entra na mesma rota em ate 5 min`() {
        emRota()
        val caminho = sessao.navegador!!.rota.caminho
        rotas.here = { de, para -> listOf(reta(de.lugar, para, 500.0, true)) }
        for (s in 1..300) andar(0.0, s * 1.0, s, kmh = 3.6)
        assertTrue(sessao.navegador!!.rota.transito)
        assertTrue(caminho === sessao.navegador!!.rota.caminho)
    }

    @Test
    fun `oferece outro caminho so com 3 min de ganho, por 30 s, e recusado so volta em 10 min`() {
        var outro = 600.0 - 120
        rotas.here = { de, para -> listOf(reta(de.lugar, para, outro, true, meio = lado), reta(de.lugar, para, 600.0, true)) }
        andar(0.0, 0.0, 0)
        sessao.verCaminhos(casa)
        sessao.marcar(1)
        sessao.ir()
        for (s in 1..301) andar(0.0, 5.0, s, kmh = 0.0)
        assertNull("2 min antes não basta", sessao.oferta)
        outro = 600.0 - 240
        for (s in 302..605) andar(0.0, 5.0, s, kmh = 0.0)
        assertEquals(4, sessao.oferta?.minutosAntes)
        val caminho = sessao.navegador!!.rota.caminho
        for (s in 606..640) andar(0.0, 5.0, s, kmh = 0.0)
        assertNull(sessao.oferta)
        assertTrue("não troca sozinho", caminho === sessao.navegador!!.rota.caminho)
        for (s in 641..1200) {
            andar(0.0, 5.0, s, kmh = 0.0)
            assertNull("aos $s s", sessao.oferta)
        }
        for (s in 1201..1540) if (sessao.oferta == null) andar(0.0, 5.0, s, kmh = 0.0)
        assertNotNull(sessao.oferta)
        sessao.trocar()
        assertFalse(caminho === sessao.navegador!!.rota.caminho)
        assertEquals(EventoGps.TROCOU, eventos.last())
        assertNull(sessao.oferta)
    }

    @Test
    fun `sem o tempo do caminho em uso nao oferece nada`() {
        emRota()
        rotas.here = { de, para -> listOf(reta(de.lugar, para, 10.0, true, meio = lado)) }
        for (s in 1..301) andar(0.0, 5.0, s, kmh = 0.0)
        assertNull(sessao.oferta)
        rotas.tempo = reta(p(0.0, 5.0), casa.lugar, 900.0, true)
        for (s in 302..602) if (sessao.oferta == null) andar(0.0, 5.0, s, kmh = 0.0)
        assertNotNull(sessao.oferta)
    }

    @Test
    fun `com os caminhos da HERE proibidos, o transito da rota em uso continua sendo atualizado`() {
        emRota()
        rotas.proibidas = true
        rotas.tempo = reta(origem, casa.lugar, 500.0, transito = true)
        andar(0.0, 100.0, 301)
        assertTrue(sessao.navegador!!.rota.transito)
        assertNull(sessao.oferta)
    }

    @Test
    fun `sem rota dali, a HERE so e tentada depois de 1, 5 e 10 min`() {
        emRota()
        rotas.semRota = true
        val antes = rotas.fontes.size
        for (s in 1..1500) andar(70.0, 500.0, s, kmh = 0.0)
        assertEquals("a primeira e mais três", 4, rotas.fontes.drop(antes).count { it != Fonte.CELULAR })
        assertTrue(rotas.fontes.size > 90)
    }

    @Test
    fun `duas horas de viagem gastam uns 25 pedidos`() {
        rotas.here = { de, para -> listOf(reta(de.lugar, para, 600.0, true)) }
        emRota()
        for (s in 1..7200) andar(0.0, 5.0 + s / 10.0, s, kmh = 0.4)
        assertTrue("${rotas.fontes.size}", rotas.fontes.size in 23..26)
    }

    @Test
    fun `so Casa e Trabalho pedem transito, no maximo a cada 5 min`() {
        rotas.here = { de, para -> listOf(reta(de.lugar, para, 600.0, true)) }
        andar(0.0, 0.0, 0)
        sessao.abrirDestino()
        assertEquals(2, rotas.fontes.count { it == Fonte.UMA })
        agora = 299_000
        sessao.abrirDestino()
        assertEquals(2, rotas.fontes.count { it == Fonte.UMA })
        agora = 300_000
        sessao.abrirDestino()
        assertEquals(4, rotas.fontes.count { it == Fonte.UMA })
    }

    @Test
    fun `sem o transito, abrir Para onde de novo nao repete o pedido na hora`() {
        andar(0.0, 0.0, 0)
        for (vez in 0..3) {
            agora = vez * 10_000L
            sessao.abrirDestino()
        }
        assertEquals(2, rotas.fontes.count { it == Fonte.UMA })
        agora = 120_000
        sessao.abrirDestino()
        assertEquals(4, rotas.fontes.count { it == Fonte.UMA })
    }

    @Test
    fun `pelo botao de parada se escolhe o lugar direto do mapa, sem pedir caminhos`() {
        emRota()
        val antes = rotas.fontes.count { it == Fonte.COM_TRANSITO }
        sessao.novaParada()
        assertEquals(TelaGps.DESTINO, sessao.tela)
        assertTrue(sessao.pondoParada)
        assertEquals(antes, rotas.fontes.count { it == Fonte.COM_TRANSITO })
        sessao.fecharFolha()
        assertTrue(sessao.emRota && sessao.tela == TelaGps.MAPA && !sessao.pondoParada)
    }

    /** Livro de verdade na memória, e uma busca que responde o que o teste manda. */
    private inner class ComLivro(var livro: LivroDeLugares = LivroDeLugares()) : Lugares, Busca {
        override fun em(vaga: Vaga) = livro.em(vaga)
        override val recentes get() = livro.recentes
        override fun usou(dito: String, codigo: String) { livro = livro.recente(dito, codigo) }
        override fun chegou(codigo: String, onde: Lugar) { livro = livro.chegando(codigo, onde) }
        override fun trocou(antigo: String, novo: String) { livro = livro.trocando(antigo, novo) }
        var achados = listOf(Achado("Farmácia Z", "Rua Z", casa.lugar, "z", 10.0, null))
        var aberto = RespostaBusca(emptyList())
        val buscas = mutableListOf<Pedido.Procurar>()
        override fun procurar(pedido: Pedido.Procurar, carro: Lugar, resposta: (RespostaBusca) -> Unit) { buscas += pedido; resposta(RespostaBusca(achados)) }
        override fun abrir(codigo: String, resposta: (RespostaBusca) -> Unit) = resposta(aberto)
        val sessao = SessaoGps(rotas, this, this, agora = { agora })
        fun em(norte: Double, s: Int) { agora = s * 1000L; sessao.chegou(Posicao(p(0.0, norte), 5f, 10f, 0f, agora)) }
    }

    @Test
    fun `os minutos de todos os achados aparecem`() {
        val t = ComLivro()
        t.achados = (1..6).map { Achado("Loja $it", "Rua Z", casa.lugar, "l$it", 10.0 * it, null) }
        t.em(0.0, 0)
        t.sessao.procurar("loja")
        assertEquals(t.achados.map { it.codigo }.toSet(), t.sessao.minutosDosAchados.keys)
        assertEquals("cada um com a distância pela rua", t.sessao.minutosDosAchados.keys, t.sessao.metrosDosAchados.keys)
        assertTrue(t.sessao.metrosDosAchados.values.all { it > 0 })
    }

    @Test
    fun `fala, escolhe, vai, entra nos recentes e na chegada fica com a posicao do carro`() {
        val t = ComLivro()
        t.em(0.0, 0)
        t.sessao.ouvir()
        t.sessao.procurar("me leva pra farmácia na Rua Z")
        assertEquals(TelaGps.ACHADOS, t.sessao.tela)
        assertEquals(Pedido.Procurar("farmácia", "Rua Z"), t.buscas.single())
        assertTrue(t.sessao.minutosDosAchados.containsKey("z"))
        t.sessao.escolher(t.sessao.achados[0])
        assertTrue("só entra quando a rota começa", t.livro.recentes.isEmpty())
        t.sessao.ir()
        assertEquals(listOf(LugarSalvo("Farmácia na Rua Z", null, "z")), t.livro.recentes)
        t.em(1970.0, 170)
        assertEquals(p(0.0, 1970.0), t.livro.recentes[0].lugar)
    }

    @Test
    fun `guardado sem posicao e reencontrado pelo codigo, e sem internet diz que precisa dela`() {
        val t = ComLivro(LivroDeLugares(mapOf(Vaga.CASA to LugarSalvo("Casa", null, "velho"))))
        t.em(0.0, 0)
        t.aberto = RespostaBusca(emptyList(), BuscaHere.SEM_INTERNET)
        t.sessao.procurar("casa")
        assertEquals("Precisa de internet até a primeira chegada", t.sessao.recado)
        assertTrue("nunca busca sozinho", t.buscas.isEmpty())
        t.aberto = RespostaBusca(t.achados)
        t.sessao.procurar("casa")
        assertEquals(TelaGps.CAMINHOS, t.sessao.tela)
        t.sessao.ir()
        assertTrue("Casa não vira recente", t.livro.recentes.isEmpty())
    }

    @Test
    fun `codigo que nao existe mais pede para a pessoa escolher, e o lugar passa a ser o escolhido`() {
        val t = ComLivro(LivroDeLugares(mapOf(Vaga.FAVORITO_1 to LugarSalvo("Posto", null, "velho"))))
        t.em(0.0, 0)
        t.sessao.usar(t.livro.em(Vaga.FAVORITO_1)!!)
        assertEquals(TelaGps.ACHADOS, t.sessao.tela)
        assertEquals("velho", t.livro.em(Vaga.FAVORITO_1)?.codigo)
        t.sessao.escolher(t.sessao.achados[0])
        assertEquals("z", t.livro.em(Vaga.FAVORITO_1)?.codigo)
    }

    @Test
    fun `busca vazia diz nao achei, e casa sem lugar abre os ajustes`() {
        val t = ComLivro()
        t.em(0.0, 0)
        t.achados = emptyList()
        t.sessao.procurar("xqzv")
        assertEquals("Não achei", t.sessao.recado)
        var abriu = false
        t.sessao.aoDefinir = { abriu = true }
        t.sessao.procurar("casa")
        assertTrue(abriu)
    }

    @Test
    fun `reiniciado no meio da rota, volta ao mesmo destino sozinho`() {
        sessao.retomar(listOf(LugarSalvo("Casa", casa.lugar)))
        assertNull("ainda sem posição", sessao.navegador)
        rotas.semRota = true
        andar(0.0, 0.0, 1)
        assertNull(sessao.navegador)
        rotas.semRota = false
        for (s in 2..20) andar(0.0, s.toDouble(), s)
        assertEquals(casa.lugar, sessao.navegador?.destino?.lugar)
        assertNull(sessao.retomando)
    }

    @Test
    fun `retomada pelo codigo, e desistencia em 10 min`() {
        val t = ComLivro()
        t.aberto = RespostaBusca(t.achados)
        t.sessao.retomar(listOf(LugarSalvo("Farmácia", null, "z")))
        t.em(0.0, 1)
        assertEquals("z", t.sessao.navegador?.destino?.codigo)
        assertFalse("posição da busca não se guarda", t.sessao.navegador!!.destino.proprio)
        rotas.semRota = true
        sessao.retomar(listOf(LugarSalvo("Casa", casa.lugar)))
        andar(0.0, 0.0, 601)
        assertNull(sessao.retomando)
    }

    @Test
    fun `lugares a mostra em toda folha e na chegada, e nao no mapa em rota`() {
        andar(0.0, 0.0, 0)
        sessao.comecar(casa, comCurva())
        assertFalse(sessao.expoe)
        sessao.abrirDestino()
        assertTrue(sessao.expoe)
        sessao.ouvir()
        assertTrue(sessao.expoe)
        sessao.fecharFolha()
        assertFalse(sessao.expoe)
    }

    private fun comCurva() = Rota(Caminho(listOf(origem, casa.lugar)), listOf(Curva(1000.0, Giro.DIREITA, "Rua A"), Curva(2000.0, Giro.CHEGADA)), listOf(0.0 to 0.0, 2000.0 to 200.0), null)

    @Test
    fun `no ultimo trecho o cartao diz o nome do destino, e a copia do diagnostico para`() {
        var avisos = 0
        andar(0.0, 0.0, 0)
        sessao.comecar(casa, comCurva())
        sessao.aoExpor = { avisos++ }
        for (s in 1..90) andar(0.0, s * 10.0, s)
        assertFalse(sessao.expoe)
        assertEquals(0, avisos)
        for (s in 91..120) andar(0.0, s * 10.0, s)
        assertEquals("Chegada: Casa", sessao.navegador!!.proximas.first!!.texto("Casa"))
        assertTrue(sessao.expoe)
        assertEquals("avisa uma vez, na hora", 1, avisos)
    }

    private fun chegar() {
        emRota()
        andar(0.0, 1970.0, 170)
        assertEquals(Fase.CHEGOU, sessao.navegador!!.fase)
    }

    @Test
    fun `o fim da chegada nao fecha os caminhos do proximo destino`() {
        chegar()
        val outro = lugar("Trabalho", 5000.0)
        sessao.verCaminhos(outro)
        andar(0.0, 1970.0, 201, 0.0)
        assertNull(sessao.navegador)
        assertEquals(TelaGps.CAMINHOS, sessao.tela)
        assertEquals(outro, sessao.escolha)
        sessao.ir()
        assertEquals(outro, sessao.navegador!!.destino)
    }

    private val posto = LugarNoMapa(TipoNoMapa.POSTOS, "Posto Exemplo", p(500.0, 0.0))

    @Test
    fun `tocar num lugar do mapa o mostra por 15 s, e Ir abre os caminhos ate ele`() {
        andar(0.0, 0.0, 0)
        assertFalse(sessao.expoe)
        sessao.tocar(posto)
        assertEquals(posto, sessao.tocado)
        assertTrue("o nome dele não vai à cópia do diagnóstico", sessao.expoe)
        agora = 14_999
        sessao.passo()
        assertEquals(posto, sessao.tocado)
        agora = 15_000
        sessao.passo()
        assertNull(sessao.tocado)
        assertFalse(sessao.expoe)

        sessao.tocar(posto)
        sessao.irAoTocado()
        assertNull(sessao.tocado)
        assertEquals(TelaGps.CAMINHOS, sessao.tela)
        assertEquals(Destino("Posto Exemplo", p(500.0, 0.0)), sessao.escolha)
        sessao.ir()
        assertTrue(sessao.emRota)
    }

    @Test
    fun `o ponto em que se segurou o dedo vai com o codigo dele e entra nos recentes`() {
        val t = ComLivro()
        t.em(0.0, 0)
        val onde = p(500.0, 0.0)
        t.sessao.tocar(LugarNoMapa(null, "Rua Z", onde))
        t.sessao.irAoTocado()
        assertEquals(onde, t.sessao.escolha!!.lugar)
        t.sessao.ir()
        assertEquals(listOf(LugarSalvo("Rua Z", null, CodigoDoMapa.de(onde))), t.livro.recentes)
    }

    @Test
    fun `tocar fora dos lugares fecha o cartao, e em rota eles nao respondem`() {
        andar(0.0, 0.0, 0)
        sessao.tocar(posto)
        sessao.tocar(null)
        assertNull(sessao.tocado)
        emRota()
        sessao.tocar(posto)
        assertNull(sessao.tocado)
    }

    @Test
    fun `a legenda abre sobre o mapa e fecha de volta nele`() {
        andar(0.0, 0.0, 0)
        sessao.tocar(posto)
        sessao.abrirLegenda()
        assertEquals(TelaGps.LEGENDA, sessao.tela)
        assertNull(sessao.tocado)
        sessao.fecharFolha()
        assertEquals(TelaGps.MAPA, sessao.tela)
    }

    @Test
    fun `encerrar pela tela da rota a fecha`() {
        emRota()
        sessao.verRota()
        sessao.encerrar()
        assertEquals(TelaGps.MAPA, sessao.tela)
    }

    @Test
    fun `chegar com Parar onde aberto faz do proximo lugar um destino`() {
        emRota()
        sessao.verRota()
        sessao.porParada()
        andar(0.0, 1970.0, 170)
        assertFalse(sessao.pondoParada)
        val outro = lugar("Trabalho", 5000.0)
        sessao.verCaminhos(outro)
        assertEquals(outro, sessao.escolha)
        assertTrue(sessao.paradasEscolhidas.isEmpty())
    }

    @Test
    fun `Casa com o codigo sumido busca pelo que a pessoa falou`() {
        val recente = LugarSalvo("Condomínio Exemplo", null, "velho")
        val t = ComLivro(LivroDeLugares().promover(Vaga.CASA, recente))
        t.livro = LivroDeLugares.ler(t.livro.texto())
        t.em(0.0, 0)
        t.sessao.procurar("casa")
        assertEquals(Pedido.Procurar("Condomínio Exemplo", null), t.buscas.single())
        t.sessao.escolher(t.sessao.achados[0])
        assertEquals("z", t.livro.em(Vaga.CASA)?.codigo)
        assertEquals("Casa", t.livro.em(Vaga.CASA)?.nome)
    }

    private fun lugar(nome: String, norte: Double) = Destino(nome, p(0.0, norte))

    private fun porParadas(vararg quais: Destino) {
        sessao.verRota()
        for (q in quais) {
            sessao.porParada()
            assertEquals(TelaGps.DESTINO, sessao.tela)
            sessao.verCaminhos(q)
        }
    }

    @Test
    fun `parada entra depois das outras e antes do destino, ate tres`() {
        emRota()
        val (a, b, c) = listOf(lugar("A", 500.0), lugar("B", 1000.0), lugar("C", 1500.0))
        porParadas(a, b)
        assertEquals(listOf(a, b), sessao.paradasEscolhidas)
        assertEquals(casa, sessao.escolha)
        assertTrue("só vale ao tocar em Ir", sessao.navegador!!.paradas.isEmpty())
        sessao.porParada()
        sessao.verCaminhos(c)
        assertFalse(sessao.cabeParada)
        sessao.porParada()
        assertEquals("com três, não abre", TelaGps.CAMINHOS, sessao.tela)
        assertEquals(listOf(a, b, c, casa).map { it.lugar }, rotas.porOnde.last())
        sessao.ir()
        assertEquals(listOf(a, b, c), sessao.navegador!!.paradas)
        assertEquals(casa, sessao.navegador!!.destino)
    }

    @Test
    fun `ir antes e tirar refazem a rota, e o X deixa como estava`() {
        emRota()
        val (a, b) = listOf(lugar("A", 500.0), lugar("B", 1000.0))
        porParadas(a, b)
        sessao.ir()
        sessao.verRota()
        sessao.adiantarParada(1)
        assertEquals(listOf(b, a, casa).map { it.lugar }, rotas.porOnde.last())
        sessao.tirarParada(0)
        assertEquals(listOf(a, casa).map { it.lugar }, rotas.porOnde.last())
        sessao.fecharFolha()
        assertEquals(listOf(a, b), sessao.navegador!!.paradas)
    }

    @Test
    fun `rota refeita passa pelas que faltam, e nunca pela que ja foi`() {
        emRota()
        val (a, b) = listOf(lugar("A", 500.0), lugar("B", 1000.0))
        porParadas(a, b)
        sessao.ir()
        for (s in 1..60) andar(0.0, s * 11.0, s)
        assertEquals(listOf(b), sessao.navegador!!.paradas)
        for (s in 61..70) andar((s - 60) * 30.0, 660.0, s)
        assertEquals(listOf(b.lugar, casa.lugar), rotas.porOnde.last())
        assertEquals(listOf(b), sessao.navegador!!.paradas)
    }

    @Test
    fun `reiniciado, volta com as paradas que faltavam`() {
        sessao.retomar(listOf(LugarSalvo("B", p(0.0, 1000.0)), LugarSalvo("Casa", casa.lugar)))
        andar(0.0, 0.0, 1)
        assertEquals(listOf("B"), sessao.navegador!!.paradas.map { it.nome })
        assertEquals(casa.lugar, sessao.navegador!!.destino.lugar)
    }

    @Test
    fun `o carro de mentira freia na curva e para no fim`() {
        val carro = CarroDeMentira(Caminho(listOf(p(0.0, 0.0), p(0.0, 1000.0))))
        repeat(20) { carro.andar(1.0, 500.0) }
        assertEquals(58.0, carro.velocidade * 3.6, 0.1)
        repeat(8) { carro.andar(1.0, 80.0) }
        assertEquals(22.0, carro.velocidade * 3.6, 0.1)
        repeat(200) { carro.andar(1.0, null) }
        assertEquals(1000.0, carro.metros, 2.0)
        assertTrue(carro.velocidade < 1)
    }

    @Test
    fun `adiantar leva o carro de mentira para perto da curva, e a rota o acompanha`() {
        val rota = passando(p(0.0, 0.0), listOf(p(0.0, 3000.0), p(2000.0, 3000.0)))
        val nav = Navegador(rota, casa, 0, listOf(lugar("A", 3000.0)))
        val carro = CarroDeMentira(rota.caminho)
        nav.posicao(carro.posicao(0))
        carro.adiantar(3000.0)
        nav.posicao(carro.posicao(1000))
        assertEquals(330.0, nav.curva(1000)!!.second, 2.0)
        carro.adiantar(330.0)
        nav.posicao(carro.posicao(2000))
        assertEquals(110.0, nav.curva(2000)!!.second, 2.0)
        carro.adiantar(110.0)
        assertEquals("perto, não pula a curva", 2890.0, carro.metros, 2.0)
    }

    /** A simulação não alcança a internet nem os lugares da pessoa. */
    @Test
    fun `a viagem simulada nao salva lugar nem usa o GPS`() {
        for (arquivo in listOf("ViagemSimulada", "VistaViagem", "VistaGps")) {
            val codigo = java.io.File("src/main/kotlin/br/painelcentral/$arquivo.kt").readText()
            assertFalse(arquivo, Regex("""LugaresGuardados|\bGps\.|LocationManager|HttpURLConnection""").containsMatchIn(codigo))
        }
    }

    @Test
    fun `avisa do radar da rota e, fora dela, de nenhum`() {
        val radar = AvisoNaVia(TipoDeAviso.RADAR, p(0.0, 1000.0), 60, listOf(0))
        emRota()
        sessao.avisos = listOf(radar)
        andar(0.0, 650.0, 60)
        assertTrue(sessao.avisosAFrente().isEmpty())
        andar(0.0, 750.0, 69)
        assertEquals(250.0, sessao.avisosAFrente().single().falta, 3.0)
        assertEquals(listOf(radar), sessao.avisosDaRota().map { it.second })
        andar(0.0, 1010.0, 90)
        assertTrue(sessao.avisosAFrente().isEmpty())
        sessao.encerrar()
        assertTrue(sessao.avisosDaRota().isEmpty())
        andar(0.0, 800.0, 120)
        assertEquals("sem rota tambem", radar, sessao.avisosAFrente().single().aviso)
    }
}
