package br.painelcentral

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class RegrasTracoTest {
    private val origem = Lugar(-23.5, -46.6)
    private fun p(leste: Double, norte: Double) = Terra.adiante(Terra.adiante(origem, 90.0, leste), 0.0, norte)
    private fun linha(vararg onde: Pair<Int, Int>) = Caminho(onde.map { (x, y) -> p(x.toDouble(), y.toDouble()) })

    /** Avenida para o norte: a mão certa em x=0, a contrária em x=-13. O traço da HERE corre em x=-8. */
    private val traco = linha(-8 to 0, -8 to 1000, 500 to 1000)
    private val ruas = linha(0 to 0, 0 to 995, 500 to 995)

    private fun Caminho.longeDe(outro: Caminho) = generateSequence(0.0) { it + 10 }.takeWhile { it <= total }.maxOf { outro.projetar(em(it)).longe }

    @Test
    fun `o traco que caia perto da mao contraria vai para a rua em que se anda`() {
        val e = RegrasTraco.encaixar(traco, ruas)!!
        assertTrue(traco.longeDe(ruas) > 7)
        assertEquals(0.0, e.caminho.longeDe(ruas), 0.1)
        assertEquals(ruas.total, e.caminho.total, 5.0)
    }

    @Test
    fun `curva, parada, tempo, transito e limite seguem no mesmo lugar da rua`() {
        val fim = traco.total
        val rota = Rota(
            traco, listOf(Curva(1000.0, Giro.DIREITA, "Rua B"), Curva(fim, Giro.CHEGADA)), listOf(0.0 to 0.0, 1000.0 to 60.0, fim to 100.0), "A",
            daHere = true, transito = true, lentos = listOf(Lento(400.0, 600.0, true)), livre = 90.0, codigo = "x", paradas = listOf(500.0), limites = listOf(Limite(0.0, 1000.0, 60)),
        )
        val nova = rota.nasRuas(ruas)
        assertTrue(Terra.metros(p(0.0, 995.0), nova.caminho.em(nova.curvas[0].em)) < 10)
        assertEquals(nova.caminho.total, nova.curvas[1].em, 0.01)
        assertEquals(100.0, nova.segundos, 0.0)
        assertEquals(0.0, nova.faltam(nova.caminho.total), 0.01)
        assertTrue(Terra.metros(p(0.0, 400.0), nova.caminho.em(nova.lentos[0].de)) < 3)
        assertTrue(Terra.metros(p(0.0, 500.0), nova.caminho.em(nova.paradas[0])) < 3)
        assertEquals(60, nova.limite(500.0))
        assertEquals(listOf("x", "A", 90.0, true, true), listOf(nova.codigo, nova.principal, nova.livre, nova.daHere, nova.transito))
        // Ao pedir o tempo de novo, o ponto é do traço que a HERE conhece, também depois de o trânsito mudar.
        for (r in listOf(nova, nova.comTransito(0.0, rota))) assertTrue(Terra.metros(p(-8.0, 500.0), r.noTracoOriginal(r.paradas[0])) < 3)
        assertEquals(rota.caminho.em(300.0), rota.noTracoOriginal(300.0))
    }

    @Test
    fun `onde as ruas do celular vao por outro lado, fica o traco`() {
        val volta = linha(0 to 0, 0 to 300, 200 to 300, 200 to 700, 0 to 700, 0 to 1000, 500 to 1000)
        val e = RegrasTraco.encaixar(traco, volta)!!
        assertTrue("meio", traco.projetar(e.caminho.em(e.novo(500.0))).longe < 1)
        assertTrue("começo", volta.projetar(e.caminho.em(e.novo(150.0))).longe < 1)
        assertTrue("fim", volta.projetar(e.caminho.em(e.novo(1300.0))).longe < 1)
        assertTrue(e.caminho.total < traco.total + 60)
    }

    @Test
    fun `no retorno, a ida fica na pista da ida e a volta na da volta`() {
        val here = linha(-5 to 0, -5 to 500, -11 to 500, -11 to 0)
        val pistas = linha(0 to 0, 0 to 500, -13 to 500, -13 to 0)
        val e = RegrasTraco.encaixar(here, pistas)!!
        assertEquals(0.0, Terra.metros(p(0.0, 250.0), e.caminho.em(e.novo(250.0))), 3.0)
        assertEquals(0.0, Terra.metros(p(-13.0, 250.0), e.caminho.em(e.novo(756.0))), 3.0)
    }

    @Test
    fun `so a pista contraria ou outra rua nao servem`() {
        assertNull(RegrasTraco.encaixar(traco, linha(-13 to 1000, -13 to 0)))
        assertNull(RegrasTraco.encaixar(traco, linha(300 to 0, 300 to 900)))
        val rota = Rota(traco, emptyList(), listOf(0.0 to 0.0, traco.total to 100.0), null)
        assertSame(rota, rota.nasRuas(null))
        assertSame(rota, rota.nasRuas(linha(300 to 0, 300 to 900)))
    }

    @Test
    fun `ruas so ate o meio da viagem deixam o resto no traco`() {
        val e = RegrasTraco.encaixar(traco, linha(0 to 0, 0 to 500))
        assertNotNull(e)
        assertTrue(Terra.metros(p(0.0, 300.0), e!!.caminho.em(e.novo(300.0))) < 3)
        assertEquals(traco.em(1300.0).longitude, e.caminho.em(e.novo(1300.0)).longitude, 1e-5)
        assertEquals(e.caminho.total, e.novo(traco.total), 0.01)
    }
}
