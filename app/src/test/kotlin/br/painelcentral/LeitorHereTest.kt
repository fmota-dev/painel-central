package br.painelcentral

import java.io.File
import java.util.Properties
import java.util.concurrent.TimeUnit
import kotlin.math.roundToLong
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LeitorHereTest {
    private val origem = Lugar(-23.5, -46.6)
    private fun p(leste: Double, norte: Double) = Terra.adiante(Terra.adiante(origem, 90.0, leste), 0.0, norte)

    /** O contrário de [LeitorHere.linha], pela especificação do formato. */
    private fun comprimir(pontos: List<Lugar>): String {
        val letras = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"
        val s = StringBuilder()
        fun numero(valor: Long) {
            var v = valor
            while (v > 31) {
                s.append(letras[(v and 31 or 32).toInt()])
                v = v shr 5
            }
            s.append(letras[v.toInt()])
        }
        fun sinal(v: Long) = numero(if (v < 0) (v shl 1).inv() else v shl 1)
        numero(1)
        numero(5)
        var a = 0L
        var o = 0L
        for (l in pontos) {
            val la = (l.latitude * 1e5).roundToLong()
            val lo = (l.longitude * 1e5).roundToLong()
            sinal(la - a)
            sinal(lo - o)
            a = la
            o = lo
        }
        return s.toString()
    }

    private fun rua(nome: String) = JSONObject().put("name", JSONArray().put(JSONObject().put("value", nome)))
    private fun passo(acao: String, ponto: Int, segundos: Int, vararg mais: Pair<String, Any>) =
        JSONObject().put("action", acao).put("offset", ponto).put("duration", segundos).also { for ((k, v) in mais) it.put(k, v) }
    private fun span(ponto: Int, agora: Double, livre: Double) =
        JSONObject().put("offset", ponto).put("names", JSONArray().put(JSONObject().put("value", "Avenida A")))
            .put("dynamicSpeedInfo", JSONObject().put("trafficSpeed", agora).put("baseSpeed", livre))

    private fun trecho(pontos: List<Lugar>, passos: List<JSONObject>, spans: List<JSONObject> = emptyList()) = JSONObject()
        .put("polyline", comprimir(pontos)).put("turnByTurnActions", JSONArray(passos)).put("spans", JSONArray(spans))
        .put("summary", JSONObject().put("duration", passos.sumOf { it.getInt("duration") }).put("baseDuration", 60))

    private fun resposta(vararg trechos: JSONObject) =
        JSONObject().put("routes", JSONArray().put(JSONObject().put("routeHandle", "abc").put("sections", JSONArray(trechos.toList())))).toString()

    @Test
    fun `le a linha comprimida do exemplo da especificacao`() {
        val linha = LeitorHere.linha("BFoz5xJ67i1B1B7PzIhaxL7Y")
        assertEquals(Lugar(50.10228, 8.69821), linha.first())
        assertEquals(Lugar(50.09991, 8.69091 - 0.00323).latitude, 50.09991, 0.0)
        assertEquals(4, linha.size)
    }

    @Test
    fun `so a curva que importa, a rotatoria numa so e os trechos lentos`() {
        val pontos = (0..6).map { p(0.0, it * 500.0) }
        val rota = LeitorHere.rotas(
            resposta(
                trecho(
                    pontos,
                    listOf(
                        passo("depart", 0, 50), passo("continue", 1, 50, "nextRoad" to rua("Avenida A")),
                        passo("keep", 2, 50, "direction" to "left", "currentRoad" to rua("Avenida A"), "nextRoad" to rua("Avenida A")),
                        passo("keep", 3, 50, "direction" to "right", "currentRoad" to rua("Avenida A"), "nextRoad" to rua("Avenida B")),
                        passo("roundaboutEnter", 4, 5, "direction" to "right"), passo("roundaboutExit", 5, 45, "exit" to 2, "nextRoad" to rua("Avenida C")),
                        passo("arrive", 6, 0),
                    ),
                    listOf(span(0, 10.0, 10.0), span(1, 6.9, 10.0), span(2, 3.9, 10.0), span(3, 7.0, 10.0)),
                ),
            ),
        ).single()
        assertEquals(listOf(Giro.LEVE_DIREITA, Giro.ROTATORIA, Giro.CHEGADA), rota.curvas.map { it.giro })
        assertEquals("Avenida B", rota.curvas[0].rua)
        assertEquals("Na rotatória, 2ª saída", rota.curvas[1].texto("Casa"))
        assertEquals("Avenida C", rota.curvas[1].rua)
        assertEquals(250.0, rota.segundos, 0.1)
        assertEquals(listOf(false, true), rota.lentos.map { it.parado })
        assertEquals(500.0, rota.lentos[0].de, 2.0)
        assertEquals(1500.0, rota.lentos[1].ate, 2.0)
        assertEquals("lento em 1 trecho", RegrasTransito.texto(rota))
        assertTrue(rota.daHere && rota.transito)
        assertEquals("abc", rota.codigo)
    }

    @Test
    fun `com parada os trechos viram uma rota so`() {
        val rota = LeitorHere.rotas(
            resposta(
                trecho(listOf(p(0.0, 0.0), p(0.0, 1000.0)), listOf(passo("depart", 0, 100), passo("arrive", 1, 0))),
                trecho(listOf(p(0.0, 1000.0), p(1000.0, 1000.0)), listOf(passo("depart", 0, 200), passo("arrive", 1, 0))),
            ),
        ).single()
        assertEquals(2000.0, rota.caminho.total, 5.0)
        assertEquals(1000.0, rota.paradas.single(), 3.0)
        assertEquals(300.0, rota.segundos, 0.1)
        assertEquals(200.0, rota.faltam(rota.paradas.single()), 0.5)
    }

    @Test
    fun `sem rua perto do destino nao ha rota`() = assertTrue(LeitorHere.rotas("""{"notices":[{"code":"couldNotMatchDestination"}],"routes":[]}""").isEmpty())

    @Test
    fun `o pedido leva o sentido do carro so quando ele e certo`() {
        fun origem(v: Float) = LeitorHere.pedidoDeRota(Posicao(Lugar(-23.5, -46.6), 5f, v, 170f, 0), listOf(Lugar(-23.6, -46.5))).toMap()["origin"]
        assertEquals("-23.500000,-46.600000;course=170", origem(10f))
        assertEquals("-23.500000,-46.600000", origem(0f))
    }

    @Test
    fun `reconhece o mesmo caminho e o que e outro`() {
        fun rota(vararg l: Lugar) = Rota(Caminho(l.toList()), emptyList(), listOf(0.0 to 0.0, 1.0 to 1.0), null)
        val r = rota(p(0.0, 0.0), p(0.0, 3000.0))
        assertTrue(RegrasTransito.mesmo(r, 1000.0, rota(p(5.0, 1000.0), p(5.0, 3000.0))))
        assertFalse("outra rua", RegrasTransito.mesmo(r, 1000.0, rota(p(0.0, 1000.0), p(300.0, 2000.0), p(0.0, 3000.0))))
        assertFalse("mais curta", RegrasTransito.mesmo(r, 0.0, rota(p(0.0, 1000.0), p(0.0, 3000.0))))
    }

    @Test
    fun `transito novo muda o tempo do que falta e nao o caminho`() {
        val c = Caminho(listOf(p(0.0, 0.0), p(0.0, 2000.0)))
        val r = Rota(c, emptyList(), listOf(0.0 to 0.0, c.total to 200.0), null)
        val meia = Caminho(listOf(p(0.0, 1000.0), p(0.0, 2000.0)))
        val nova = r.comTransito(1000.0, Rota(meia, emptyList(), listOf(0.0 to 0.0, meia.total to 400.0), null, lentos = listOf(Lento(100.0, 300.0, true))))
        assertEquals(400.0, nova.faltam(1000.0), 1.0)
        assertEquals(1100.0, nova.lentos.single().de, 2.0)
        assertTrue(nova.caminho === c && nova.transito)
    }

    @Test
    fun `o contador para no limite do dia e do mes, e relogio atrasado nao o zera`() {
        val dia = ContadorHere(null)
        repeat(150) { assertNull(dia.gastar(ContadorHere.Tipo.ROTA, 100, 5)) }
        assertEquals(SemTransito.ATE_AMANHA, dia.gastar(ContadorHere.Tipo.ROTA, 100, 5))
        assertNull("busca tem conta própria", dia.gastar(ContadorHere.Tipo.BUSCA, 100, 5))
        assertEquals("ontem", SemTransito.ATE_AMANHA, dia.gastar(ContadorHere.Tipo.ROTA, 99, 4))
        val lido = ContadorHere(dia.texto())
        assertEquals("guardado", SemTransito.ATE_AMANHA, lido.gastar(ContadorHere.Tipo.ROTA, 100, 5))
        assertNull(lido.gastar(ContadorHere.Tipo.ROTA, 101, 5))

        val mes = ContadorHere(null)
        var feitos = 0
        for (d in 1L..40L) repeat(150) { if (mes.gastar(ContadorHere.Tipo.ROTA, d, 5) == null) feitos++ }
        assertEquals(4500, feitos)
        assertEquals(SemTransito.ATE_O_MES, mes.gastar(ContadorHere.Tipo.ROTA, 41, 5))
        assertNull(mes.gastar(ContadorHere.Tipo.ROTA, 42, 6))
        var buscas = 0
        for (d in 1L..40L) repeat(100) { if (mes.gastar(ContadorHere.Tipo.BUSCA, 100 + d, 7) == null) buscas++ }
        assertEquals(3100, buscas)
    }

    /** A chave só pode existir no local.properties, que fica fora do git. */
    @Test
    fun `nenhum arquivo versionado tem a chave da HERE`() {
        val locais = File("../local.properties").takeIf { it.exists() } ?: return
        val chave = Properties().apply { locais.reader().use(::load) }.getProperty("here.apiKey", "").trim()
        if (chave.isEmpty()) return
        val busca = ProcessBuilder("git", "grep", "-lF", "--untracked", "-f", "-").directory(File("..")).start()
        busca.outputStream.use { it.write(chave.toByteArray()) }
        val achados = busca.inputStream.bufferedReader().readText()
        assertTrue(busca.waitFor(30, TimeUnit.SECONDS))
        assertEquals("1 é não achou", 1, busca.exitValue())
        assertEquals("", achados)
    }

    @Test
    fun `quem fala com a HERE nao anota nada nem mostra o erro`() {
        val codigo = File("src/main/kotlin/br/painelcentral/ServicoHere.kt").readText()
        assertFalse(Regex("""Registro\.|\bLog\.|println|\.message|printStackTrace""").containsMatchIn(codigo))
    }

    @Test
    fun `le o limite de cada trecho em km por hora, sem os que nao fazem sentido`() {
        val pontos = listOf(p(0.0, 0.0), p(0.0, 500.0), p(0.0, 1000.0), p(0.0, 1500.0))
        val spans = listOf(span(0, 10.0, 10.0).put("speedLimit", 16.666667), span(1, 10.0, 10.0).put("speedLimit", 2.777778), span(2, 10.0, 10.0).put("speedLimit", "unlimited"))
        val rota = LeitorHere.rotas(resposta(trecho(pontos, listOf(passo("depart", 0, 100), passo("arrive", 3, 0)), spans))).single()
        assertEquals(60, rota.limite(200.0))
        assertNull(rota.limite(700.0))
        assertNull(rota.limite(1200.0))
        assertEquals("o transito novo traz os limites do que falta", 60, rota.comTransito(0.0, rota).limite(200.0))
    }
}
