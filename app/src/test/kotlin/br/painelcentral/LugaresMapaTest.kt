package br.painelcentral

import java.io.File
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LugaresMapaTest {
    @Test
    fun `quem nunca escolheu ve postos, hospitais e shoppings, e quem escondeu tudo nao ve nada`() {
        assertEquals(setOf(TipoNoMapa.POSTOS, TipoNoMapa.HOSPITAIS, TipoNoMapa.SHOPPINGS), TipoNoMapa.ler(null))
        assertEquals(emptySet<TipoNoMapa>(), TipoNoMapa.ler(TipoNoMapa.texto(emptySet())))
    }

    @Test
    fun `a escolha volta como foi guardada, e um tipo que nao existe mais e ignorado`() {
        val escolha = setOf(TipoNoMapa.FARMACIAS, TipoNoMapa.BANCOS)
        assertEquals(escolha, TipoNoMapa.ler(TipoNoMapa.texto(escolha)))
        assertEquals(setOf(TipoNoMapa.BANCOS), TipoNoMapa.ler("PRACAS,BANCOS"))
    }

    @Test
    fun `cada especie do mapa pertence a um tipo so`() {
        val todas = TipoNoMapa.entries.flatMap { it.especies.toList() }
        assertEquals(todas.distinct(), todas)
        assertEquals(TipoNoMapa.POSTOS, TipoNoMapa.de("fuel"))
        assertEquals(null, TipoNoMapa.de("cemetery"))
        assertEquals(null, TipoNoMapa.de(null))
    }

    @Test
    fun `predio comercial com Shopping no nome e shopping, e os outros predios nao`() {
        for ((especie, nome) in listOf("commercial" to "Estação Mall Shopping", "retail" to "Cidade Shopping Center")) assertEquals(TipoNoMapa.SHOPPINGS, TipoNoMapa.de(especie, nome))
        assertEquals(null, TipoNoMapa.de("commercial", "Edifício Central"))
        assertEquals(null, TipoNoMapa.de("retail", null))
        assertEquals(TipoNoMapa.MERCADOS, TipoNoMapa.de("supermarket", "Shopping Del Mar"))
    }

    @Test
    fun `o detalhe diz o tipo e a distancia, ou so o tipo sem posicao`() {
        val posto = LugarNoMapa(TipoNoMapa.POSTOS, "Posto Exemplo", Lugar(-23.5, -46.6))
        assertEquals("Posto · 1,1 km", posto.detalhe(Lugar(-23.51, -46.6)))
        assertEquals("Posto", posto.detalhe(null))
        assertEquals("1,1 km", posto.copy(tipo = null).detalhe(Lugar(-23.51, -46.6)))
        assertEquals("Ponto no mapa", posto.copy(tipo = null).detalhe(null))
    }

    @Test
    fun `os lugares comecam escondidos, e o filtro pega so os marcados`() {
        val camadas = JSONObject(EstiloMapa.json(File("mapa"), true, 0, 0, 0)).getJSONArray("layers")
        val lugares = (0 until camadas.length()).map(camadas::getJSONObject).single { it.getString("id") == EstiloMapa.LUGARES }
        assertEquals("none", lugares.getJSONObject("layout").getString("visibility"))
        val filtro = EstiloMapa.quais(setOf(TipoNoMapa.POSTOS, TipoNoMapa.RESTAURANTES))
        for (um in listOf("fuel", "restaurant", "fast_food")) assertTrue(filtro.contains("\"$um\""))
        assertFalse(filtro.contains("hospital"))
    }

    @Test
    fun `a rota nunca tem a cor do transito`() {
        assertEquals("#4fe0e6", EstiloMapa.corDaRota(false, TemaPronto.PETROLEO.tema.destaque))
        for (tema in listOf(TemaPronto.TYPE_R, TemaPronto.GRAFITE)) assertEquals(tema.nome, "#5aa8ff", EstiloMapa.corDaRota(false, tema.tema.destaque))
    }

    @Test
    fun `ruas e avenidas se destacam do fundo do mapa, de dia e de noite`() {
        for (claro in listOf(true, false)) {
            val camadas = JSONObject(EstiloMapa.json(File("mapa"), claro, 0, 0, 0)).getJSONArray("layers")
            fun cor(id: String, qual: String) = (0 until camadas.length()).map(camadas::getJSONObject).single { it.getString("id") == id }
                .getJSONObject("paint").getString(qual).drop(1).toInt(16) or (0xFF shl 24)
            val fundo = cor("fundo", "background-color")
            assertTrue("rua, claro=$claro", RegrasTema.contraste(fundo, cor("rua", "line-color")) >= 1.7)
            assertTrue("avenida, claro=$claro", RegrasTema.contraste(fundo, cor("avenida", "line-color")) >= 2.8)
        }
    }
}
