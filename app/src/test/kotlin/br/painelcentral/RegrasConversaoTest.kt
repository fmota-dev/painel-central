package br.painelcentral

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RegrasConversaoTest {
    private val origem = Lugar(-23.5, -46.6)
    private fun p(leste: Double, norte: Double) = Terra.adiante(Terra.adiante(origem, 90.0, leste), 0.0, norte)
    private val esquina = Caminho(listOf(p(0.0, 0.0), p(0.0, 200.0), p(-300.0, 200.0)))

    @Test
    fun `a sonda vem da rua de antes e vai para a de depois`() {
        val s = RegrasConversao.sondas(esquina, 200.0).first()
        assertEquals(90.0, s.metros, 0.5)
        assertEquals(0.0, Terra.virada(0.0, s.rumoDe), 1.0)
        assertEquals(270.0, s.rumoAte, 1.0)
        assertTrue(Terra.metros(p(-45.0, 200.0), s.ate) < 1)
    }

    @Test
    fun `proibida e a que so cabe ignorando as placas, nas tres distancias`() {
        fun proibida(medir: (Sonda, Boolean) -> Double?) = RegrasConversao.proibida(esquina, 200.0, medir)
        assertFalse("cabe", proibida { s, _ -> s.metros + 5 })
        assertTrue("Rui Barbosa com Carlos Gomes", proibida { s, respeitar -> s.metros + if (respeitar) 288 else -6 })
        assertTrue("nem dando a volta", proibida { s, respeitar -> if (respeitar) null else s.metros })
        assertFalse("rua que o celular desenha em outro lugar", proibida { s, _ -> s.metros + 1830 })
        assertFalse("mapa do celular sem a rua", proibida { _, _ -> null })
        assertFalse("caiu na pista errada só numa distância", proibida { s, respeitar -> s.metros + if (respeitar && s.metros < 60) 500 else 0 })
    }

    @Test
    fun `chegada, parada e rotatoria nao sao conversao`() {
        val rota = Rota(esquina, listOf(Curva(100.0, Giro.ROTATORIA), Curva(300.0, Giro.PARADA), Curva(500.0, Giro.CHEGADA)), listOf(0.0 to 0.0, 500.0 to 50.0), null)
        assertTrue(RegrasConversao.permitida(rota, null) { s, respeitar -> if (respeitar) null else s.metros })
    }

    @Test
    fun `o pedido da sonda leva os dois sentidos, e so ignora as placas quando pedido`() {
        val s = RegrasConversao.sondas(esquina, 200.0).first()
        val normal = JSONObject(LeitorValhalla.pedidoDeSonda(s, true))
        assertEquals(2, (0..1).count { normal.getJSONArray("locations").getJSONObject(it).has("heading") })
        assertFalse(normal.has("costing_options"))
        val auto = JSONObject(LeitorValhalla.pedidoDeSonda(s, false)).getJSONObject("costing_options").getJSONObject("auto")
        assertTrue(auto.getBoolean("ignore_restrictions") && auto.getBoolean("ignore_oneways"))
        assertEquals(378.0, LeitorValhalla.metros("""{"trip":{"summary":{"length":0.378}}}"""), 0.001)
    }

    /** As ruas do celular, 5 m ao lado do traço da HERE. */
    private val ruas = Caminho(listOf(p(5.0, 0.0), p(5.0, 205.0), p(-300.0, 205.0)))

    @Test
    fun `sobre as ruas do celular basta um desvio curto numa das distancias`() {
        fun proibida(medir: (Sonda, Boolean) -> Double?) = RegrasConversao.proibidaNasRuas(ruas, 205.0, medir)
        assertFalse("cabe", proibida { s, _ -> s.metros })
        assertTrue("Dois de Julho com Carlos Gomes: o desvio não chega a 100 m", proibida { s, respeitar -> s.metros + if (respeitar) 74 else -2 })
        assertTrue("a sonda longa começa antes de um atalho", proibida { s, respeitar -> s.metros + if (!respeitar) -1 else if (s.metros < 80) 148 else 2 })
        var contas = 0
        assertFalse(proibida { s, _ -> contas++; s.metros })
        assertEquals("a permitida se resolve numa conta", 1, contas)
        assertTrue("nem dando a volta", proibida { s, respeitar -> if (respeitar) null else s.metros })
        assertFalse("o celular não faz essa conversão de jeito nenhum: não dá para julgar", proibida { s, respeitar -> s.metros + if (respeitar) 900 else 366 })
        assertFalse(proibida { _, _ -> null })
    }

    @Test
    fun `com a rota encaixada a sonda sai das ruas do celular, e nao do traco da HERE`() {
        val feitas = mutableListOf<Sonda>()
        val rota = rota(50.0, true)
        // A pista contrária, mais perto do traço, só serviria dando a volta: Mário Câmara com Jerônimo Câmara.
        assertTrue(RegrasConversao.permitida(rota, ruas) { s, respeitar -> feitas += s; s.metros + if (respeitar && !s.exata) 351 else 0 })
        assertTrue(feitas.isNotEmpty() && feitas.all { it.exata && ruas.projetar(it.de).longe < 0.5 && ruas.projetar(it.ate).longe < 0.5 })
    }

    @Test
    fun `onde o encaixe foge do traco vale a medida pelo proprio traco`() {
        val fugiu = Caminho(listOf(p(5.0, 0.0), p(5.0, 100.0), p(-60.0, 100.0), p(-60.0, 200.0), p(-300.0, 200.0)))
        assertEquals(null, RegrasConversao.nasRuas(esquina, fugiu, 200.0))
        assertEquals(205.0, RegrasConversao.nasRuas(esquina, ruas, 200.0)!!, 6.0)
        val contramao = { s: Sonda, respeitar: Boolean -> s.metros + if (respeitar && !s.exata) 400 else 0 }
        assertFalse(RegrasConversao.permitida(rota(50.0, true), fugiu, contramao))
        assertFalse(RegrasConversao.permitida(rota(50.0, true), null, contramao))
    }

    @Test
    fun `o encaixe ignora as placas, mas nao a mao, e a sonda exata vai pelo mais curto`() {
        val auto = JSONObject(LeitorValhalla.pedidoDeRuas(esquina)).getJSONObject("costing_options").getJSONObject("auto")
        assertTrue(auto.getBoolean("ignore_restrictions") && !auto.has("ignore_oneways"))
        val exata = RegrasConversao.sondas(esquina, 200.0).first().copy(exata = true)
        assertTrue(JSONObject(LeitorValhalla.pedidoDeSonda(exata, true)).getJSONObject("costing_options").getJSONObject("auto").getBoolean("shortest"))
    }

    // A escolha entre os caminhos da HERE e os do celular.

    private fun rota(segundos: Double, daHere: Boolean) =
        Rota(esquina, listOf(Curva(200.0, Giro.ESQUERDA)), listOf(0.0 to 0.0, esquina.total to segundos), null, daHere = daHere, transito = daHere)

    private val doCelular = listOf(rota(60.0, false), rota(70.0, false))

    private inner class Celular(val rotas: List<Rota>, val boas: (List<Rota>) -> List<Rota>) : Rotas {
        override fun pedir(de: Posicao, pontos: List<Lugar>, fonte: Fonte, resposta: (RespostaRotas) -> Unit) = resposta(RespostaRotas(rotas))
        override fun tempo(rota: Rota, metros: Double, resposta: (Rota?) -> Unit) = resposta(null)
        override fun rua(ultimas: List<Posicao>, resposta: (Lugar?) -> Unit) = resposta(null)
        override fun ruaPerto(ultimas: List<Posicao>, resposta: (Lugar?) -> Unit) = resposta(null)
        override fun permitidas(rotas: List<Rota>, resposta: (List<Rota>) -> Unit) = resposta(boas(rotas))
    }

    /** Dá [caminhos] ao pedido de rota e, a cada linha do celular, o próximo dos [tempos]. */
    private class HereDeMentira(val caminhos: List<Rota>?, val tempos: List<Rota?> = emptyList()) : Here {
        var linhas = 0
        var vencer: () -> Unit = {}

        /** Os pedidos de tempo que ficam sem resposta. */
        var mudaDepoisDe = Int.MAX_VALUE
        var motivo: SemTransito? = null

        override fun daqui(ms: Long, acao: () -> Unit) {
            assertTrue("a rota nova vem em até 5 s", ms < 5_000)
            vencer = acao
        }

        @Suppress("UNCHECKED_CAST")
        override fun <T> pedir(tipo: ContadorHere.Tipo, endereco: String, campos: List<Pair<String, String>>, corpo: String?, ler: (String) -> T, resposta: (T?, SemTransito?) -> Unit) {
            if (corpo == null) return resposta(caminhos as T?, SemTransito.SEM_INTERNET.takeIf { caminhos == null })
            if (linhas >= mudaDepoisDe) return
            val tempo = tempos.getOrNull(linhas++)
            resposta(if (tempo == null && motivo != null) null else listOfNotNull(tempo) as T, motivo.takeIf { tempo == null })
        }
    }

    private fun pedir(celular: Rotas, here: Here, fonte: Fonte = Fonte.COM_TRANSITO): RespostaRotas {
        var veio: RespostaRotas? = null
        RotasComTransito(celular, here).pedir(Posicao(origem, 5f, 0f, null, 0), listOf(p(-300.0, 200.0)), fonte) { veio = it }
        return veio!!
    }

    @Test
    fun `caminho com conversao proibida sai da lista`() {
        val (ruim, boa) = listOf(rota(50.0, true), rota(55.0, true))
        val r = pedir(Celular(doCelular) { it - ruim }, HereDeMentira(listOf(ruim, boa)))
        assertEquals(listOf(boa), r.rotas)
    }

    @Test
    fun `todos proibidos, valem os do celular com o tempo do transito, o mais rapido primeiro`() {
        val here = HereDeMentira(listOf(rota(50.0, true)), listOf(rota(300.0, true), rota(200.0, true)))
        val r = pedir(Celular(doCelular) { emptyList() }, here)
        assertEquals(listOf(200.0, 300.0), r.rotas.map { it.segundos })
        assertTrue(r.rotas.all { it.transito && !it.daHere })
        assertEquals(null, r.aviso)
        assertEquals(2, here.linhas)
    }

    @Test
    fun `sem o tempo da HERE a do celular vale assim mesmo, com aviso, e sem rota no celular fica a dela`() {
        val proibida = rota(50.0, true)
        val r = pedir(Celular(doCelular) { emptyList() }, HereDeMentira(listOf(proibida)))
        assertEquals(doCelular, r.rotas)
        assertEquals(SemTransito.RECUSADO, r.aviso)
        assertEquals(listOf(proibida), pedir(Celular(emptyList()) { emptyList() }, HereDeMentira(listOf(proibida))).rotas)
    }

    @Test
    fun `se o tempo demora, vale o que ja veio, uma vez so`() {
        val here = HereDeMentira(listOf(rota(50.0, true)), listOf(rota(300.0, true)))
        here.mudaDepoisDe = 1
        val vieram = mutableListOf<RespostaRotas>()
        RotasComTransito(Celular(doCelular) { emptyList() }, here).pedir(Posicao(origem, 5f, 0f, null, 0), listOf(p(-300.0, 200.0)), Fonte.COM_TRANSITO) { vieram += it }
        assertTrue(vieram.isEmpty())
        here.vencer()
        here.vencer()
        assertEquals(1, vieram.size)
        assertEquals("a de 70 s, sem trânsito, pareceria a mais rápida", listOf(300.0), vieram.single().rotas.map { it.segundos })
    }

    @Test
    fun `sem rota no celular, a da HERE vale mesmo se a conferencia passa do prazo`() {
        val dela = rota(50.0, true)
        var conferir: () -> Unit = {}
        val semRota = object : Rotas by Celular(emptyList(), { it }) {
            override fun permitidas(rotas: List<Rota>, resposta: (List<Rota>) -> Unit) {
                conferir = { resposta(rotas) }
            }
        }
        val here = HereDeMentira(listOf(dela))
        val vieram = mutableListOf<RespostaRotas>()
        RotasComTransito(semRota, here).pedir(Posicao(origem, 5f, 0f, null, 0), listOf(p(-300.0, 200.0)), Fonte.COM_TRANSITO) { vieram += it }
        here.vencer()
        assertTrue("dizer que não há rota seria errado: a HERE ainda pode ter uma", vieram.isEmpty())
        conferir()
        assertEquals(listOf(dela), vieram.single().rotas)
    }

    @Test
    fun `sem rota no celular nem na HERE, a resposta vem vazia`() {
        assertTrue(pedir(Celular(emptyList()) { it }, HereDeMentira(null)).rotas.isEmpty())
    }

    @Test
    fun `quando so a primeira rota interessa, no maximo um pedido de tempo`() {
        val here = HereDeMentira(listOf(rota(50.0, true)), listOf(rota(300.0, true), rota(200.0, true)))
        assertEquals(300.0, pedir(Celular(doCelular) { emptyList() }, here, Fonte.UMA).rotas.first().segundos, 0.1)
        assertEquals(1, here.linhas)
    }

    @Test
    fun `o aviso diz por que o tempo nao veio`() {
        val here = HereDeMentira(listOf(rota(50.0, true)))
        here.motivo = SemTransito.ATE_AMANHA
        assertEquals(SemTransito.ATE_AMANHA, pedir(Celular(doCelular) { emptyList() }, here).aviso)
    }

    @Test
    fun `na atualizacao do transito, a proibida nunca e oferecida, e quem pediu sabe por que veio vazio`() {
        val r = pedir(Celular(doCelular) { emptyList() }, HereDeMentira(listOf(rota(50.0, true))), Fonte.SO_TRANSITO)
        assertTrue(r.rotas.isEmpty() && r.proibidas)
        assertFalse(pedir(Celular(doCelular) { it }, HereDeMentira(null), Fonte.SO_TRANSITO).proibidas)
    }
}
