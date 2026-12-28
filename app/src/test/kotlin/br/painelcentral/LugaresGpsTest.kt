package br.painelcentral

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LugaresGpsTest {
    private val aqui = Lugar(-23.51, -46.6)
    private val ali = Lugar(-23.6, -46.5)

    @Test
    fun `usar onde estou agora salva, troca e apaga cada lugar`() {
        var livro = LivroDeLugares().aqui(Vaga.CASA, aqui)
        assertEquals(LugarSalvo("Casa", aqui), livro.em(Vaga.CASA))
        assertNull(livro.em(Vaga.TRABALHO))
        livro = livro.aqui(Vaga.CASA, ali)
        assertEquals(ali, livro.em(Vaga.CASA)?.lugar)
        assertNull(livro.apagar(Vaga.CASA).em(Vaga.CASA))
    }

    @Test
    fun `favorito tem nome, que fica quando ele muda de lugar`() {
        val livro = LivroDeLugares().aqui(Vaga.FAVORITO_1, aqui).renomear(Vaga.FAVORITO_1, "  Mãe ")
        assertEquals("Mãe", livro.em(Vaga.FAVORITO_1)?.nome)
        assertEquals(LugarSalvo("Mãe", ali), livro.aqui(Vaga.FAVORITO_1, ali).em(Vaga.FAVORITO_1))
        assertEquals("Mãe", livro.renomear(Vaga.FAVORITO_1, "   ").em(Vaga.FAVORITO_1)?.nome)
        assertEquals("Casa", LivroDeLugares().aqui(Vaga.CASA, aqui).renomear(Vaga.CASA, "Outra").em(Vaga.CASA)?.nome)
    }

    @Test
    fun `guardado e lido de volta e o mesmo`() {
        val livro = LivroDeLugares(mapOf(Vaga.CASA to LugarSalvo("Casa", aqui)), listOf(LugarSalvo("farmácia", null, "here:123")))
        assertEquals(livro, LivroDeLugares.ler(livro.texto()))
        assertEquals(LivroDeLugares(), LivroDeLugares.ler(null))
        assertEquals(LivroDeLugares(), LivroDeLugares.ler("{estragado"))
    }

    @Test
    fun `so salva com posicao dos ultimos 10 s e erro de ate 50 m`() {
        fun p(erro: Float) = Posicao(aqui, erro, 0f, null, 1_000)
        assertTrue(RegrasLugares.serve(p(50f), 11_000))
        assertFalse(RegrasLugares.serve(p(50f), 11_001))
        assertFalse(RegrasLugares.serve(p(51f), 1_000))
        assertFalse(RegrasLugares.serve(null, 0))
    }

    @Test
    fun `teclado so com medida recente de 0 km por hora`() {
        fun p(velocidade: Float?) = Posicao(aqui, 5f, velocidade, null, 1_000)
        assertTrue(RegrasLugares.podeDigitar(p(0.2f), 5_000))
        assertFalse("medida velha", RegrasLugares.podeDigitar(p(0.2f), 5_001))
        assertFalse("andando", RegrasLugares.podeDigitar(p(1.5f), 1_000))
        assertFalse("sem velocidade", RegrasLugares.podeDigitar(p(null), 1_000))
        assertFalse(RegrasLugares.podeDigitar(null, 0))
    }

    @Test
    fun `dados incompletos ou de outro tamanho nao servem, e a voz conta a parte`() {
        val lista = """{"arquivos":{"mapa.pmtiles":10,"rotas.tar":20,"kokoro/voices.bin":30}}"""
        fun ver(vararg tem: Pair<String, Long>) = RegrasDados.conferir(lista) { tem.toMap()[it] }
        assertEquals(SituacaoDados(true, true), ver("mapa.pmtiles" to 10, "rotas.tar" to 20, "kokoro/voices.bin" to 30))
        assertEquals(SituacaoDados(true, false), ver("mapa.pmtiles" to 10, "rotas.tar" to 20))
        assertEquals(SituacaoDados(false, true), ver("mapa.pmtiles" to 10, "rotas.tar" to 19, "kokoro/voices.bin" to 30))
        assertEquals(SituacaoDados(false, false), RegrasDados.conferir(null) { 10 })
        assertEquals(SituacaoDados(false, false), RegrasDados.conferir("{") { 10 })
        assertEquals(SituacaoDados(false, false), RegrasDados.conferir("""{"arquivos":{}}""") { 10 })
    }

    @Test
    fun `recentes sao os dois ultimos, sem repetir, com o que a pessoa falou`() {
        val livro = LivroDeLugares().recente("Farmácia", "a").recente("Posto", "b").recente("Praia", "c")
        assertEquals(listOf("Praia", "Posto"), livro.recentes.map { it.nome })
        assertEquals(listOf("Posto do Zé", "Praia"), livro.recente("Posto do Zé", "b").recentes.map { it.nome })
        assertNull("da busca, nunca a posição", livro.recentes.first().lugar)
    }

    @Test
    fun `na chegada, recente e favorito do mesmo codigo ficam com a posicao do carro`() {
        val recente = LivroDeLugares().recente("Posto", "b")
        val livro = recente.promover(Vaga.CASA, recente.recentes[0]).promover(Vaga.FAVORITO_1, recente.recentes[0])
        assertEquals(LugarSalvo("Casa", null, "b", "Posto"), livro.em(Vaga.CASA))
        assertEquals("Posto", livro.em(Vaga.FAVORITO_1)?.nome)
        val chegou = livro.chegando("b", aqui)
        assertEquals(listOf(aqui, aqui, aqui), listOf(chegou.em(Vaga.CASA), chegou.em(Vaga.FAVORITO_1), chegou.recentes[0]).map { it?.lugar })
        assertEquals("a primeira chegada vale", aqui, chegou.chegando("b", ali).em(Vaga.CASA)?.lugar)
        assertEquals("a rota de novo não perde a posição", aqui, chegou.recente("Posto", "b").recentes[0].lugar)
        assertEquals("outro lugar não muda", livro, livro.chegando("z", aqui))
        assertEquals(LugarSalvo("Casa", null, "n", "Posto"), chegou.trocando("b", "n").em(Vaga.CASA))
    }
}
