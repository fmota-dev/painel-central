package br.painelcentral

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LeitorValhallaTest {
    /** Resposta no formato do Valhalla, com ruas e trajeto inventados. */
    private val resposta = javaClass.getResource("/rota-exemplo.json")!!.readText()
    private val rota = LeitorValhalla.rotas(resposta).first()

    @Test
    fun `le a linha, a distancia e o tempo`() {
        assertEquals(9_780.0, rota.caminho.total, 40.0)
        assertEquals(649.8, rota.segundos, 0.1)
        assertEquals(649.8, rota.faltam(0.0), 0.1)
        assertEquals(0.0, rota.faltam(rota.caminho.total), 0.1)
        assertTrue(rota.faltam(5000.0) in 200.0..500.0)
        assertEquals("Avenida Engenheiro Paulo Prado", rota.principal)
    }

    @Test
    fun `so curva que importa vira instrucao, e a rotatoria e uma so`() {
        assertEquals(
            listOf(
                "RETORNO Avenida Carlos Gomes",
                "DIREITA Avenida Senador Campos Sales",
                "LEVE_DIREITA null",
                // A placa muda ali: é uma escolha de verdade.
                "LEVE_ESQUERDA null",
                "ROTATORIA Avenida Engenheiro Paulo Prado 2",
                "DIREITA Rua Doutor Antônio Lima",
                "CHEGADA null",
            ),
            rota.curvas.map { listOfNotNull(it.giro, it.rua ?: "null", it.saida).joinToString(" ") },
        )
        val rotatoria = rota.curvas.first { it.giro == Giro.ROTATORIA }
        assertEquals("Na rotatória, 2ª saída", rotatoria.texto("Casa"))
        assertEquals("Saída à direita", rota.curvas[2].texto("Casa"))
        assertEquals(600.0, rota.curvas[0].em, 5.0)
        assertEquals(rota.caminho.total, rota.curvas.last().em, 0.1)
    }

    @Test
    fun `o sentido do carro so vai no pedido quando se sabe`() {
        val casa = Lugar(-23.5, -46.6)
        val origem = { rumo: Double? -> JSONObject(LeitorValhalla.pedidoDeRota(casa, rumo, listOf(casa))).getJSONArray("locations").getJSONObject(0) }
        assertEquals(170, origem(170.4).getInt("heading"))
        assertFalse(origem(null).has("heading"))
    }

    @Test
    fun `le a rua da ultima posicao`() {
        assertEquals(
            Lugar(-22.9, -46.6),
            LeitorValhalla.rua("""{"matched_points":[{"type":"matched","lat":-22.8,"lon":-46.5},{"type":"matched","lat":-22.9,"lon":-46.6}]}"""),
        )
        assertNull(LeitorValhalla.rua("""{"matched_points":[{"type":"matched","lat":-22.8,"lon":-46.5},{"type":"unmatched","lat":-22.9,"lon":-46.6}]}"""))
        assertNull(LeitorValhalla.rua("""{"matched_points":[]}"""))
        // Parado, as posições caem juntas, e ele só encaixa a primeira de verdade.
        val junto = """{"matched_points":[{"type":"matched","lat":-22.8,"lon":-46.5},{"type":"interpolated","lat":-22.9,"lon":-46.6}]}"""
        assertNull(LeitorValhalla.rua(junto))
        assertEquals(Lugar(-22.9, -46.6), LeitorValhalla.rua(junto, aproximada = true))
    }
}
