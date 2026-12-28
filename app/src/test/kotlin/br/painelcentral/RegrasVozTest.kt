package br.painelcentral

import java.io.File
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RegrasVozTest {
    private val origem = Lugar(-23.5, -46.6)
    private fun norte(m: Double) = Terra.adiante(origem, 0.0, m)

    private fun rota(vararg curvas: Curva, kmh: Double = 50.0): Rota {
        val c = Caminho(listOf(norte(0.0), norte(5000.0)))
        return Rota(c, curvas.toList() + Curva(c.total, Giro.CHEGADA), listOf(0.0 to 0.0, c.total to c.total / (kmh / 3.6)), null)
    }

    /** Anda do metro [de] ao [ate] e devolve o que foi dito, com a distância real até [curva]. */
    private fun andar(rota: Rota, kmh: Double, de: Double, ate: Double, curva: Double, prontas: Set<String> = emptySet(), dura: Double = 2.5): List<Pair<String, Double>> {
        val nav = Navegador(rota, Destino("Casa", norte(5000.0)), 0)
        val locutor = Locutor()
        val ditas = mutableListOf<Pair<String, Double>>()
        var m = de
        var t = 0L
        while (m < ate) {
            nav.posicao(Posicao(norte(m), 5f, (kmh / 3.6).toFloat(), 0f, t))
            locutor.passo(t, nav) { if (it in prontas || it in Frases.gravadas()) dura else null }?.let { ditas += it to curva - m }
            m += kmh / 3.6 / 4
            t += 250
        }
        return ditas
    }

    private val direita = Curva(2000.0, Giro.DIREITA, "Avenida Senador Campos Sales")

    @Test
    fun `a 40 por hora fala a 300 m e a uns 80 m`() {
        val ditas = andar(rota(direita), 40.0, 1000.0, 2100.0, 2000.0)
        assertEquals(listOf("Em trezentos metros, vire à direita.", "Vire à direita."), ditas.map { it.first })
        assertEquals(300.0, ditas[0].second, 5.0)
        assertEquals(78.0, ditas[1].second, 5.0)
    }

    @Test
    fun `a 110 por hora fala a 1 km e a uns 210 m`() {
        val ditas = andar(rota(direita), 110.0, 500.0, 2100.0, 2000.0)
        assertEquals(listOf("Em um quilômetro, vire à direita.", "Vire à direita."), ditas.map { it.first })
        assertEquals(1000.0, ditas[0].second, 10.0)
        assertEquals(214.0, ditas[1].second, 10.0)
    }

    @Test
    fun `a rua entra no primeiro aviso, se a frase estiver pronta`() {
        val comRua = "Em trezentos metros, vire à direita na Avenida Senador Campos Sales."
        assertEquals(listOf(comRua), Locutor.preparar(rota(direita), 0.0))
        assertEquals(listOf(comRua, "Vire à direita."), andar(rota(direita), 40.0, 1000.0, 2100.0, 2000.0, setOf(comRua)).map { it.first })
    }

    @Test
    fun `curvas a 120 m uma da outra sao ditas juntas, uma vez`() {
        val ditas = andar(rota(direita, Curva(2120.0, Giro.ESQUERDA, "Rua B")), 40.0, 1000.0, 2200.0, 2000.0).map { it.first }
        assertEquals(listOf("Em trezentos metros, vire à direita.", "Vire à direita e depois à esquerda."), ditas)
    }

    @Test
    fun `rota nova com a curva perto diz a distancia que falta de verdade`() {
        assertEquals("Em cem metros, vire à direita.", andar(rota(direita), 40.0, 1890.0, 2050.0, 2000.0).single().first)
        assertEquals("Vire à direita.", andar(rota(direita), 40.0, 1940.0, 2050.0, 2000.0).single().first)
        assertTrue("com menos de 50 m, calada", andar(rota(direita), 40.0, 1955.0, 2050.0, 2000.0).isEmpty())
    }

    @Test
    fun `distancia falada erra no maximo 20 por cento, ou nao e dita`() {
        for (m in 50..1200) for (d in Frases.distancias(m.toDouble())) assertTrue("$d a $m m", abs(d - m) <= m * 0.2)
        assertTrue(Frases.distancias(60.0).isEmpty())
        for (m in 90..1200) assertTrue("$m m", Frases.distancias(m.toDouble()).isNotEmpty())
    }

    @Test
    fun `frase que acabaria depois da curva nao e dita`() {
        assertTrue(andar(rota(direita), 40.0, 1000.0, 2100.0, 2000.0, dura = 40.0).isEmpty())
    }

    @Test
    fun `sem sinal ou fora do caminho nao fala, e na chegada fala uma vez`() {
        val nav = Navegador(rota(direita), Destino("Casa", norte(5000.0)), 0)
        val locutor = Locutor()
        nav.posicao(Posicao(norte(1750.0), 5f, 11f, 0f, 0))
        nav.relogio(10_000)
        assertNull(locutor.passo(10_000, nav) { 2.0 })
        nav.posicao(Posicao(norte(4970.0), 5f, 11f, 0f, 11_000))
        assertEquals(Frases.CHEGOU, locutor.passo(11_000, nav) { 2.0 })
        assertNull(locutor.passo(11_250, nav) { 2.0 })
    }

    @Test
    fun `rotatoria e nomes de rua`() {
        val rotatoria = Curva(0.0, Giro.ROTATORIA, "Rodovia BR-101", 2)
        assertEquals("Na rotatória, pegue a segunda saída.", Frases.curva(rotatoria))
        assertEquals("Em trezentos metros, na rotatória, pegue a segunda saída para a Rodovia BR 101.", Frases.comRua(rotatoria, 300))
        assertEquals("Em cem metros, vire à esquerda no Viaduto do Baldo.", Frases.comRua(Curva(0.0, Giro.ESQUERDA, "Viaduto do Baldo"), 100))
        assertNull(Frases.comRua(Curva(0.0, Giro.DIREITA), 100))
        assertNull("mais de seis saídas não está gravada", Frases.gravadas().find { "sétima" in it })
        assertEquals("Entre na rotatória.", Frases.curva(Curva(0.0, Giro.ROTATORIA, saida = 7)))
    }

    @Test
    fun `prepara da mais proxima para a mais distante, sem repetir as que passaram`() {
        val r = rota(Curva(500.0, Giro.DIREITA, "Rua A"), Curva(620.0, Giro.ESQUERDA, "Rua B"), Curva(3000.0, Giro.ESQUERDA, "Rua C"))
        assertEquals(
            listOf("Em cem metros, vire à esquerda na Rua B.", "Em trezentos metros, vire à esquerda na Rua C."), Locutor.preparar(r, 505.0),
        )
        assertEquals("Em um quilômetro, vire à esquerda na Rua C.", Locutor.preparar(rota(Curva(3000.0, Giro.ESQUERDA, "Rua C"), kmh = 100.0), 0.0).single())
    }

    @Test
    fun `frases guardadas saem com 30 dias ou passando de 50 MB, as mais antigas primeiro`() {
        val dia = 24 * 3_600_000L
        val agora = 100 * dia
        val f = listOf(FraseGuardada("velha", 1, agora - 31 * dia), FraseGuardada("a", 20_000_000, agora - 3 * dia), FraseGuardada("b", 20_000_000, agora - 2 * dia), FraseGuardada("c", 20_000_000, agora - dia))
        assertEquals(setOf("velha", "a"), RegrasFrases.vencidas(f, agora).toSet())
        assertEquals(listOf("velha"), RegrasFrases.vencidas(f.take(3), agora))
        assertFalse(Regex("[A-Za-z]{5}").containsMatchIn(Frases.arquivo("Rua das Flores").replace(Regex("[a-f]"), "")))
    }

    /** O app só encontra a gravação pelo texto exato. */
    @Test
    fun `toda frase sem rua esta gravada no app`() {
        val lista = File("src/main/assets/voz/frases.txt")
        if (System.getenv("GRAVAR_LISTA") != null) lista.apply { parentFile.mkdirs() }.writeText(Frases.gravadas().joinToString("\n", postfix = "\n"))
        assertEquals(Frases.gravadas(), lista.readLines())
        for (frase in Frases.gravadas()) assertTrue(frase, File("src/main/assets/voz/${Frases.arquivo(frase)}.ogg").length() > 1000)
    }
}
