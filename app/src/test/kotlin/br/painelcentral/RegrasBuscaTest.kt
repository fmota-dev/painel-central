package br.painelcentral

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RegrasBuscaTest {
    private val carro = Lugar(-23.51, -46.6)
    private val livro = LivroDeLugares(mapOf(Vaga.CASA to LugarSalvo("Casa", carro), Vaga.FAVORITO_1 to LugarSalvo("Mãe", carro)))

    @Test
    fun `casa, me leva pra casa e o nome do favorito vao direto`() {
        for (dito in listOf("casa", "Casa.", "me leva pra casa", "me leve para casa", "quero ir para casa", "ir pra casa", "vamos pra minha casa", "por favor me leva até a casa")) {
            assertEquals(dito, Pedido.Guardado(livro.em(Vaga.CASA)!!), RegrasBusca.entender(dito, livro))
        }
        assertEquals(Pedido.Guardado(livro.em(Vaga.FAVORITO_1)!!), RegrasBusca.entender("mae", livro))
        assertEquals(Pedido.PorDefinir(Vaga.TRABALHO), RegrasBusca.entender("me leva pro trabalho", livro))
    }

    @Test
    fun `separa o que se procura de onde`() {
        fun ver(dito: String) = RegrasBusca.entender(dito, livro)
        assertEquals(Pedido.Procurar("farmácia", "Paulo Prado"), ver("farmácia na Paulo Prado"))
        assertEquals(Pedido.Procurar("posto", "Porto Novo"), ver("me leva para posto perto de Porto Novo"))
        assertEquals(Pedido.Procurar("Rua das Flores 100", "Campinas"), ver("Rua das Flores 100 em Campinas"))
        assertEquals(Pedido.Procurar("Morro do Vento", null), ver("Morro do Vento"))
        assertEquals("nome que só parece começo", Pedido.Procurar("Casa de Saúde São Lucas", null), ver("Casa de Saúde São Lucas"))
        assertEquals(Pedido.Procurar("Vila de Porto Novo", null), ver("Vila de Porto Novo"))
        assertEquals(Pedido.Procurar("A Barraca", null), ver("A Barraca"))
    }

    private fun a(nome: String, metros: Double, rua: String? = null, longe: Double = 0.0) = Achado(nome, "", Lugar(-23.51 + longe, -46.6), nome + metros, metros, rua)

    @Test
    fun `mostra todos, o nome igual ao dito antes e o resto do mais perto ao mais longe`() {
        val achados = listOf(a("Hotel Morro do Vento", 900.0), a("Moro do Vento", 350.0), a("Morro do Vento", 9400.0), a("Outro", 100.0), a("Morro do Vento", 1700.0))
        assertEquals(listOf(1700.0, 9400.0, 100.0, 350.0, 900.0), RegrasBusca.escolher(achados, "morro do vento", carro).map { it.metros })
    }

    @Test
    fun `Rota das Flores e o nome da via, e rota para a praia e um pedido`() {
        for (dito in listOf("Rota das Flores", "me leva pra Rota das Flores")) assertEquals("Rota das Flores", RegrasBusca.limpar(dito))
        assertEquals("praia", RegrasBusca.limpar("rota para a praia"))
    }

    @Test
    fun `o mesmo lugar com dois codigos aparece uma vez`() {
        fun estacao(codigo: String, longe: Double) = Achado("Estação Mall", "Avenida Santos Dumont · Jardins", Lugar(-23.51 + longe, -46.6), codigo, 10.0, null)
        assertEquals(listOf("a", "c"), RegrasBusca.escolher(listOf(estacao("a", 0.0), estacao("b", 0.001), estacao("c", 0.01)), "estacao", carro).map { it.codigo })
    }

    @Test
    fun `na rua pedida, os dela primeiro`() {
        val achados = listOf(a("F1", 50.0, "Rua X"), a("F2", 300.0, "Avenida R"), a("F3", 200.0, "Avenida R"))
        assertEquals(listOf("F3", "F2", "F1"), RegrasBusca.escolher(achados, "farmácia", carro, "Avenida R").map { it.nome })
    }

    @Test
    fun `a mais de 400 km ou fora do Brasil sai`() {
        assertTrue(RegrasBusca.escolher(listOf(a("Longe", 1.0, longe = 4.0)), "x", carro).isEmpty())
        val fora = """{"items":[{"title":"X","id":"1","resultType":"place","address":{"countryCode":"SAU"},"position":{"lat":1,"lng":2}}]}"""
        assertTrue(RegrasBusca.ler(fora).isEmpty())
    }

    @Test
    fun `le a loja com rua e bairro, a rua com numero, e usa a entrada`() {
        val lidos = RegrasBusca.ler(
            """{"items":[
            {"title":"Loja","id":"1","resultType":"place","address":{"countryCode":"BRA","city":"Vila Exemplo","district":"Centro","street":"Rua A","houseNumber":"27"},"position":{"lat":-22.8,"lng":-46.5},"access":[{"lat":-22.9,"lng":-46.6}],"distance":19},
            {"title":"Rua B, 10, Sorocaba - SP, Brasil","id":"2","resultType":"houseNumber","address":{"countryCode":"BRA","city":"Sorocaba","street":"Rua B","houseNumber":"10"},"position":{"lat":-22.8,"lng":-46.5}},
            {"title":"Bairro, Vila Exemplo, SP, Brasil","id":"3","resultType":"locality","address":{"countryCode":"BRA","city":"Vila Exemplo","district":"Bairro"},"position":{"lat":-22.8,"lng":-46.5}}]}""",
        )
        assertEquals(listOf("Loja", "Rua B, 10", "Bairro"), lidos.map { it.nome })
        assertEquals(listOf("Rua A, 27 · Centro", "Sorocaba", "Vila Exemplo"), lidos.map { it.detalhe })
        assertEquals(Lugar(-22.9, -46.6), lidos[0].lugar)
    }

    @Test
    fun `simplifica o texto como a conta com Regex, que era lenta`() {
        fun comRegex(texto: String) = java.text.Normalizer.normalize(texto.lowercase(), java.text.Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
            .replace(Regex("[^a-z0-9 ]"), " ").replace(Regex(" +"), " ").trim()
        val textos = javaClass.getResource("/lugares-exemplo.tsv")!!.readText().lines() + listOf("", " ", "Ação!", "--São  João--", "ß 3ª º", "a\tb")
        for (t in textos) assertEquals(comRegex(t), RegrasBusca.simples(t))
    }
}
