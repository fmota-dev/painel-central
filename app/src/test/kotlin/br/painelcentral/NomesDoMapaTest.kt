package br.painelcentral

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NomesDoMapaTest {
    private val carro = Lugar(-23.55, -46.64)
    private val nomes = RegrasNomes.ler(javaClass.getResource("/lugares-exemplo.tsv")!!.readText().trimEnd().lineSequence())
    private fun daHere(nome: String, detalhe: String, latitude: Double, longitude: Double, codigo: String = nome) =
        Lugar(latitude, longitude).let { Achado(nome, detalhe, it, codigo, Terra.metros(carro, it), null) }

    /** A HERE o põe na do Morro, a uns 560 m. */
    private val errado = daHere("Relógio do Sol Orla Norte", "Travessa Segunda do Morro · Vila Alta", -23.53, -46.6255)
    private fun buscar(dito: String, vararg here: Achado) =
        RegrasNomes.juntar(here.toList(), nomes, RegrasBusca.entender(dito, LivroDeLugares()) as Pedido.Procurar, carro)

    @Test
    fun `o Relogio do Sol do mapa vem antes do da HERE, dito de qualquer jeito`() {
        for (dito in listOf("relógio do sol", "Relógio do sol em Vila Alta", "relógio do sol orla norte", "relógio do sol vila alta", "relógio solar")) {
            val achados = buscar(dito, errado)
            assertEquals(dito, "Relógio do Sol", achados[0].nome)
            assertTrue(dito, achados[0].detalhe.endsWith("Praia Clara"))
            assertTrue("o da HERE continua na lista: $dito", errado in achados)
        }
    }

    @Test
    fun `sem internet, valem os nomes do mapa`() {
        assertEquals("Relógio do Sol", buscar("relógio do sol")[0].nome)
        assertTrue(buscar("xyzzy").isEmpty())
    }

    @Test
    fun `o mesmo lugar nas duas fontes aparece uma vez, com o da HERE`() {
        val estacao = daHere("Estação Mall", "Avenida Carlos Gomes, 1200 · Jardins", -23.5491, -46.6411)
        val achados = buscar("estacao mall", estacao)
        assertEquals(estacao, achados[0])
        assertEquals(1, achados.count { Terra.metros(it.lugar, estacao.lugar) < 300 && "Estação" in it.nome && "Shopping" in it.nome || it == estacao })
    }

    @Test
    fun `dito o bairro, so entram os de la`() {
        val achados = buscar("supermercado em Porto Novo")
        assertTrue(achados.isNotEmpty())
        assertTrue(achados.all { Terra.metros(it.lugar, Lugar(-23.619, -46.607)) < 5000 })
    }

    @Test
    fun `o codigo do mapa guarda a posicao, e o da HERE nao e dele`() {
        assertEquals(carro, CodigoDoMapa.ler(CodigoDoMapa.de(carro)))
        for (outro in listOf("here:pds:place:1", "mapa:", "mapa:1", "mapa:a,b")) assertNull(outro, CodigoDoMapa.ler(outro))
    }

    @Test
    fun `nome generico de cidade distante nao passa a frente do que esta perto`() {
        val lucas = daHere("Hospital São Lucas", "Avenida Senador Campos Sales · Jardins", -23.5506, -46.6412)
        for (dito in listOf("hospital", "aeroporto", "posto", "padaria", "mercado", "delegacia", "borracharia")) {
            assertTrue(dito, buscar(dito, lucas)[0].metros <= lucas.metros)
            val achados = buscar(dito)
            assertEquals("só pela distância: $dito", achados.sortedBy { it.metros }, achados)
        }
    }

    @Test
    fun `nome inteiro e perto passa a frente do que so tem parte dele`() {
        val hotel = daHere("Hotel Morro do Vento", "Rua X, 10 · Porto Novo", -23.5504, -46.6401)
        assertEquals("Morro do Vento", buscar("morro do vento", hotel)[0].nome)
    }

    @Test
    fun `a cidade dita vale mesmo sem aparecer no detalhe`() {
        assertTrue(buscar("relógio do sol em vila exemplo")[0].detalhe.endsWith("Praia Clara"))
        assertTrue(buscar("relógio do sol em serra azul").none { it.detalhe.endsWith("Praia Clara") })
    }

    @Test
    fun `sem internet, o nome do mapa que comeca o que foi dito serve`() {
        assertTrue(buscar("relógio do sol orla norte")[0].detalhe.endsWith("Praia Clara"))
    }

    @Test
    fun `outra loja da rede e o bairro nao tomam o lugar do achado da HERE`() {
        val hotel = daHere("Porto Novo Praia Hotel", "Rua X · Porto Novo", -23.619, -46.607)
        assertEquals(hotel, buscar("porto novo praia hotel", hotel)[0])
        fun loja(longe: Double) = NomeNoMapa("Boa Saúde", "Rua Z · Jardins", Lugar(-23.55 + longe, -46.64))
        val daRede = daHere("Boa Saúde Jardins", "Rua Y · Jardins", -23.5504, -46.64)
        assertEquals(daRede, RegrasNomes.juntar(listOf(daRede), listOf(loja(0.004), loja(0.006)), Pedido.Procurar("boa saude jardins", null), carro)[0])
    }

    @Test
    fun `com lugar dito, a ordem da HERE fica`() {
        val daHere = listOf(daHere("Farmácia R", "Avenida R, 1", -23.5674, -46.634), daHere("Farmácia", "Rua S, 2", -23.5501, -46.6401))
        assertEquals(daHere, RegrasNomes.juntar(daHere, emptyList(), Pedido.Procurar("farmácia", "Avenida R"), carro))
    }

    /** A lista vem vazia no projeto (`docs/GPS.md`); gerada, tem de estar inteira. */
    @Test
    fun `cada linha da lista do app e um lugar valido`() {
        val linhas = File("src/main/assets/lugares.tsv").readLines().filter { it.isNotBlank() }
        assertEquals(linhas.size, RegrasNomes.ler(linhas.asSequence()).size)
    }

    @Test
    fun `aeroporto e o aeroporto, e nao o Jardim Aeroporto`() {
        val aeroporto = daHere("Aeroporto Internacional do Vale", "Avenida do Aeroporto, 3100", -23.51, -46.8)
        val achados = buscar("aeroporto", aeroporto)
        assertEquals(aeroporto, achados[0])
        assertEquals("o loteamento aparece uma vez", 1, achados.count { it.nome == "Jardim Aeroporto" })
    }
}
