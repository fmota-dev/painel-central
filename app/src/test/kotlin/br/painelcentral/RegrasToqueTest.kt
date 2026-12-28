package br.painelcentral

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RegrasToqueTest {
    @Test
    fun `alvos das beiradas ficam na tela e fora do botao da central`() {
        assertTrue(RegrasToque.ALVOS.all { (x, y) -> x in 0..999 && y in 0..599 && !RegrasMedidas.BOTAO_DA_CENTRAL.contem(x.toFloat(), y.toFloat()) })
        assertEquals("Alvo 962,36: caiu em 940,60, dedo andou 3", RegrasToque.linhaDoAlvo(962 to 36, 940 to 60, 3))
    }

    private val texto = """
        |Event Hub State:
        |  Devices:
        |    9: Central
        |Input Reader State (Nums of device: 2):
        |  Device 3: tela do celular
        |    Touch Input Mapper (mode - DIRECT):
        |      Raw Touch Axes:
        |        X: min=0, max=17279, flat=0, fuzz=0, resolution=0
        |        Y: min=0, max=38399, flat=0, fuzz=0, resolution=0
        |  Device 9: 
        |    Touch Input Mapper (mode - DIRECT):
        |      Raw Touch Axes:
        |        X: min=0, max=1080, flat=0, fuzz=0, resolution=0
        |        Y: min=0, max=2390, flat=0, fuzz=0, resolution=0
        |  Device 12: teclado
        |    Keyboard Input Mapper:
    """.trimMargin()

    @Test
    fun `le a faixa do dispositivo certo, mesmo sem nome`() {
        assertEquals(1080 to 2390, RegrasToque.faixa(texto, 9))
        assertEquals(17279 to 38399, RegrasToque.faixa(texto, 3))
    }

    @Test
    fun `sem faixa nao inventa a do vizinho`() {
        assertNull(RegrasToque.faixa(texto, 12))
        assertNull(RegrasToque.faixa(texto, 77))
        assertNull(RegrasToque.faixa("", 9))
        assertNull(RegrasToque.faixa("Permission Denial", 9))
    }

    @Test
    fun `faixa que acompanha o informado e fracao, faixa fixa no tamanho real e pontos`() {
        val informada = RegrasToque.larguraInformada(2400)
        assertEquals(2390, informada)
        assertEquals(ModoToque.FRACAO, RegrasToque.modo(1080 to 2390, informada, 2400))
        assertEquals(ModoToque.FRACAO, RegrasToque.modo(2389 to 1079, informada, 2400))
        assertEquals(ModoToque.PONTOS, RegrasToque.modo(1080 to 2400, informada, 2400))
        assertEquals(ModoToque.PONTOS, RegrasToque.modo(2399 to 1079, informada, 2400))
        assertEquals(ModoToque.FRACAO, RegrasToque.modo(4095 to 4095, informada, 2400))
        assertEquals(ModoToque.FRACAO, RegrasToque.modo(32767 to 32767, informada, 2400))
    }

    @Test
    fun `desmentida uma vez, a medida nao volta para pontos na conexao seguinte`() {
        assertEquals(ModoToque.PONTOS, RegrasToque.aGravar(ModoToque.PONTOS, desmentido = false))
        assertEquals(ModoToque.FRACAO, RegrasToque.aGravar(ModoToque.PONTOS, desmentido = true))
        assertEquals(ModoToque.FRACAO, RegrasToque.aGravar(ModoToque.FRACAO, desmentido = false))
    }

    @Test
    fun `a folga da medida desloca o toque menos de meio por cento`() {
        assertTrue((2400 - RegrasToque.larguraInformada(2400)) / 2400f < 0.005f)
    }

    /** DUMP lê o estado do celular inteiro; aqui só o toque, e só números saem do objeto. */
    @Test
    fun `a permissao de diagnostico so le o que foi combinado`() {
        val codigo = File("src/main/kotlin/br/painelcentral").listFiles()!!.associate { it.name to it.readText() }
        assertEquals(setOf("Diagnosticos.kt"), codigo.filterValues { "permission.DUMP" in it || "ServiceManager" in it || "dumpAsync" in it }.keys)
        val unico = codigo.getValue("Diagnosticos.kt")
        val lidos = Regex("""\bler\(("[^)]*)\)""").findAll(unico).map { it.groupValues[1] }.toSet()
        assertTrue("$lidos", setOf("\"input\"", "\"activity\", \"recents\"").containsAll(lidos) && lidos.isNotEmpty())
        assertTrue("o texto lido não pode ir ao registro", Regex("""Registro\.anotar\([^\n]*""").findAll(unico).all { "javaClass" in it.value })
    }
}
