package br.painelcentral

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class SimulacaoTest {
    private val simulacao = Simulacao(relogio = 100 * 3_600_000L, comecou = 1_000)

    @Test
    fun `quatro pessoas, uma ja vista e uma com tres mensagens`() {
        assertEquals(
            listOf(Triple("Ana", 3, 3), Triple("Bruno", 1, 1), Triple("Carla", 2, 2), Triple("Davi", 1, 0)),
            simulacao.lista.map { Triple(it.nome, it.quantas, it.novas) },
        )
        assertEquals("Ana", simulacao.noAviso?.nome)
    }

    @Test
    fun `o aviso some em 15 s, e o olho lhe da mais tempo`() {
        simulacao.passo(15_999)
        assertEquals("Ana", simulacao.noAviso?.nome)
        simulacao.alternarNome("Ana", 15_999)
        assertEquals("Ana", simulacao.revelada)
        simulacao.passo(30_998)
        assertEquals("Ana", simulacao.noAviso?.nome)
        simulacao.passo(30_999)
        assertNull(simulacao.noAviso)
    }

    @Test
    fun `aberta pela lista, fica vista e fecha sozinha em 30 s`() {
        simulacao.abrir("Ana", 2_000)
        assertEquals(3, simulacao.aberta?.mensagens?.size)
        assertEquals(0, simulacao.lista.first().novas)
        simulacao.passo(31_999)
        assertEquals("Ana", simulacao.aberta?.nome)
        simulacao.passo(32_000)
        assertNull(simulacao.aberta)
    }

    @Test
    fun `a resposta termina sem ser enviada, e cancelada nao termina`() {
        simulacao.abrir("Bruno", 2_000)
        simulacao.responder("Chego já", 3_000)
        assertEquals("Chego já", simulacao.enviando)
        simulacao.passo(5_999)
        assertNull(simulacao.resposta)
        simulacao.passo(6_000)
        assertEquals("Simulação: nada foi enviado", simulacao.resposta)
        assertNull(simulacao.enviando)
        simulacao.abrir("Carla", 7_000)
        assertNull("outra conversa", simulacao.resposta)
        simulacao.responder("Chego já", 8_000)
        simulacao.cancelar()
        simulacao.passo(20_000)
        assertNull(simulacao.resposta)
    }

    /** Mensagem de verdade não entra na simulação, e a resposta dela não tem por onde sair. */
    @Test
    fun `a simulacao nao alcanca as mensagens de verdade`() {
        for (arquivo in listOf("Simulacao", "VistaSimulacao", "PecasMensagem", "VistaMensagens")) {
            val codigo = File("src/main/kotlin/br/painelcentral/$arquivo.kt").readText()
            assertFalse(arquivo, Regex("""\bMensagens\.|PendingIntent|RemoteInput|NotificationListener""").containsMatchIn(codigo))
        }
    }
}
