package br.painelcentral

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RegrasCameraTest {
    private val botao = Caixa(100, 200, 300, 80)

    @Test
    fun `so o dedo no celular aciona o botao`() {
        assertTrue(RegrasCamera.noBotao(daCentral = false, botao, 150f, 240f))
        assertFalse(RegrasCamera.noBotao(daCentral = true, botao, 150f, 240f))
        assertFalse(RegrasCamera.noBotao(daCentral = false, botao, 99f, 240f))
        assertFalse(RegrasCamera.noBotao(daCentral = false, null, 150f, 240f))
    }

    @Test
    fun `abre a camera que veio com o celular`() {
        val baixada = AppCamera("gcam", "g", false)
        val propria = AppCamera("com.android.camera", "c", true)
        assertEquals(propria, RegrasCamera.escolher(listOf(baixada, propria)))
        assertEquals(baixada, RegrasCamera.escolher(listOf(baixada)))
        assertNull(RegrasCamera.escolher(emptyList()))
    }

    @Test
    fun `com a camera aberta, a tela inicial avisa por que nao aceita toque`() {
        val aviso = Aviso("Câmera aberta no celular")
        assertEquals(aviso, RegrasPainel.aviso(EstadoPainel.ENVIANDO, true, SituacaoSom.NAO_CONECTOU, camera = true))
        assertEquals(EstadoPainel.PAUSADO.texto, RegrasPainel.aviso(EstadoPainel.PAUSADO, false, null, camera = true)?.texto)
    }

    private fun vigia() = VigiaCamera("cam", "painel", 0)

    private fun VigiaCamera.acabaEm(vararg naFrente: String?) =
        naFrente.indices.firstOrNull { acabou(it * VigiaCamera.PASSO_MS, naFrente[it]) }

    @Test
    fun `sair da camera devolve a trava na segunda leitura`() {
        assertEquals(4, vigia().acabaEm("painel", "cam", "cam", "inicio", "inicio"))
        assertEquals("uma leitura solta não fecha", null, vigia().acabaEm("cam", null, "cam", "x", "cam"))
    }

    @Test
    fun `a pergunta de permissao nao fecha a camera`() {
        val pergunta = "com.lbe.security.miui"
        assertNull(vigia().acabaEm(*arrayOfNulls<String>(20).map { pergunta }.toTypedArray(), "cam", pergunta, "cam"))
    }

    @Test
    fun `sair antes de a camera ser vista tambem devolve a trava`() {
        assertEquals(2, vigia().acabaEm("painel", "inicio", "inicio"))
    }

    @Test
    fun `camera que nao abre em 5 s devolve a trava`() {
        assertEquals(10, vigia().acabaEm(*Array(12) { "painel" }))
    }
}
