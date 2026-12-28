package br.painelcentral

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RegrasCelularLivreTest {
    private class Um(val numero: Int, val nome: String, val classes: String, val maior: Int = 1024, val bus: Int = 3)

    private fun dump(vararg aparelhos: Um) = "Event Hub State:\n  BuiltInKeyboardId: 7\n  Devices:" +
        aparelhos.joinToString("") {
            "\n    ${it.numero}: ${it.nome}\n      Classes: ${it.classes}\n      Path: /dev/input/event${it.numero}\n      Enabled: true\n      Location: " +
                "\n      Identifier: bus=0x000${it.bus}, vendor=0x04e8, product=0x7021, version=0x001b\n      VideoDevice: <none>"
        } + "\n\nInput Reader State (Nums of device: ${aparelhos.size}):" +
        aparelhos.joinToString("") {
            "\n  Device ${it.numero + 100}: ${it.nome}\n    EventHub Devices: [ ${it.numero} ] \n    IsExternal: x" +
                "\n      Raw Touch Axes:\n        X: min=0, max=${it.maior}, flat=0\n        Y: min=0, max=${it.maior}, flat=0"
        }

    private val celular = Um(4, "goodix_ts", "KEYBOARD | TOUCH | TOUCH_MT", 1080)
    private val central = Um(14, "Central", "TOUCH | EXTERNAL")
    private val mouse = Um(9, "Mouse", "CURSOR | EXTERNAL")

    @Test
    fun `só o aparelho externo de toque é o da central`() {
        val achado = AparelhoDeToque("/dev/input/event14", 0..1024, 0..1024)
        assertEquals(achado, RegrasCelularLivre.daCentral(dump(celular, central, mouse)))
        assertEquals(achado, RegrasCelularLivre.daCentral(dump(central, celular)))
        assertEquals(achado, RegrasCelularLivre.daCentral(dump(Um(14, "Central", "KEYBOARD | TOUCH_MT | EXTERNAL"))))
    }

    @Test
    fun `o Bluetooth do carro, que também se diz de toque, não atrapalha a central`() {
        // Como no carro em 2026-12-28: a central vem sem nome, pelo USB; o rádio, 5 s depois, como teclado com toque.
        val usb = Um(28, "", "TOUCH | TOUCH_MT | EXTERNAL")
        val radio = Um(29, "CAR-BT", "KEYBOARD | TOUCH | EXTERNAL", bus = 5)
        val achado = AparelhoDeToque("/dev/input/event28", 0..1024, 0..1024)
        assertEquals(achado, RegrasCelularLivre.daCentral(dump(celular, usb)))
        assertEquals(achado, RegrasCelularLivre.daCentral(dump(celular, usb, radio)))
        assertEquals(achado, RegrasCelularLivre.daCentral(dump(radio, usb, celular)))
        assertNull(RegrasCelularLivre.daCentral(dump(celular, radio)))
    }

    @Test
    fun `sem exatamente um, nenhum é tomado`() {
        assertNull(RegrasCelularLivre.daCentral(dump(celular)))
        assertNull(RegrasCelularLivre.daCentral(dump(celular, mouse)))
        assertNull(RegrasCelularLivre.daCentral(dump(celular, central, Um(15, "Outra", "TOUCH | EXTERNAL"))))
        assertNull(RegrasCelularLivre.daCentral(dump(celular, Um(8, "Caneta", "EXTERNAL_STYLUS | TOUCH"))))
        assertNull(RegrasCelularLivre.daCentral(""))
    }

    private fun naImagem(x: Int, y: Int, giro: Int): Pair<Int, Int> {
        val lido = LeitorDeToque(AparelhoDeToque("", 0..1023, 0..1023)).desce(x, y)!!
        val (l, a) = RegrasCelularLivre.girar(lido.x, lido.y, giro)
        return (l * 1000).toInt() to (a * 600).toInt()
    }

    private fun LeitorDeToque.desce(x: Int, y: Int): PontoLido? {
        ler(1, 330, 1)
        ler(3, 0, x)
        ler(3, 1, y)
        return ler(0, 0, 0)
    }

    @Test
    fun `o ponto cai no lugar conforme a posição informada`() {
        // Medido no Android 13, numa tela de toque: a 90 graus o mesmo ponto sai em (300, 810) de 2400x1080; a 270, em (2100, 270).
        assertEquals(125 to 450, naImagem(256, 128, giro = 1))
        assertEquals(875 to 150, naImagem(256, 128, giro = 3))
        assertEquals(250 to 75, naImagem(256, 128, giro = 0))
        assertEquals(750 to 525, naImagem(256, 128, giro = 2))
    }

    private val leitor = LeitorDeToque(AparelhoDeToque("", 0..1023, 0..1023))

    @Test
    fun `descer, mover e subir formam um gesto`() {
        assertEquals(PontoLido(AcaoDoDedo.DESCEU, 0.5f, 0.25f), leitor.desce(512, 256))
        // Só o eixo que mudou vem.
        assertNull(leitor.ler(3, 0, 256))
        assertEquals(PontoLido(AcaoDoDedo.MOVEU, 0.25f, 0.25f), leitor.ler(0, 0, 0))
        leitor.ler(1, 330, 0)
        assertEquals(PontoLido(AcaoDoDedo.SUBIU, 0.25f, 0.25f), leitor.ler(0, 0, 0))
        assertNull(leitor.ler(0, 0, 0))
    }

    @Test
    fun `aparelho de vários dedos vale pelo primeiro`() {
        leitor.ler(3, 47, 0)
        leitor.ler(3, 57, 9)
        leitor.ler(3, 53, 512)
        leitor.ler(3, 54, 512)
        leitor.ler(3, 47, 1)
        leitor.ler(3, 57, 10)
        leitor.ler(3, 53, 0)
        assertEquals(PontoLido(AcaoDoDedo.DESCEU, 0.5f, 0.5f), leitor.ler(0, 0, 0))
        leitor.ler(3, 57, -1)
        assertEquals(AcaoDoDedo.MOVEU, leitor.ler(0, 0, 0)?.acao)
        leitor.ler(3, 47, 0)
        leitor.ler(3, 57, -1)
        assertEquals(AcaoDoDedo.SUBIU, leitor.ler(0, 0, 0)?.acao)
    }

    @Test
    fun `gesto interrompido é cancelado uma vez só`() {
        assertNull(leitor.cancelar())
        leitor.desce(512, 512)
        assertEquals(AcaoDoDedo.CANCELOU, leitor.cancelar()?.acao)
        assertNull(leitor.cancelar())
        leitor.desce(100, 100)
        assertEquals(AcaoDoDedo.CANCELOU, leitor.ler(0, 3, 0)?.acao)
        // O dedo que ficou não vira toque novo.
        leitor.ler(3, 0, 200)
        assertNull(leitor.ler(0, 0, 0))
    }

    @Test
    fun `sem conhecer os dois eixos não há toque`() {
        leitor.ler(1, 330, 1)
        leitor.ler(3, 0, 10)
        assertNull(leitor.ler(0, 0, 0))
        leitor.ler(3, 1, 10)
        assertEquals(AcaoDoDedo.DESCEU, leitor.ler(0, 0, 0)?.acao)
    }

    @Test
    fun `o app da pessoa volta para a frente, menos sobre o painel que reabre`() {
        fun volta(painel: Boolean, cabo: Boolean, morreu: Boolean) = RegrasCelularLivre.devolverFrente(painel, cabo, morreu)
        // Cabo fora: o Waze da central caiu no celular, ou o painel veio para a frente.
        assertEquals(true, volta(painel = false, cabo = false, morreu = false))
        assertEquals(true, volta(painel = true, cabo = false, morreu = false))
        assertEquals(true, volta(painel = false, cabo = false, morreu = true))
        assertEquals(false, volta(painel = true, cabo = false, morreu = true))
        assertEquals(false, volta(painel = true, cabo = true, morreu = false))
    }

    @Test
    fun `as janelas da central não são do tipo que um app no celular esconde`() {
        assertEquals(2038, RegrasCelularLivre.tipoDeJanela(null))
        assertEquals(2038, RegrasCelularLivre.tipoDeJanela(0))
        assertEquals(2037, RegrasCelularLivre.tipoDeJanela(7))
    }

    @Test
    fun `livre de novo, só volta por cima do que caiu da central`() {
        assertEquals(true, RegrasCelularLivre.devolverDepois(naFrente = 7, anotado = 5, daCentral = setOf(7, 8)))
        assertEquals(true, RegrasCelularLivre.devolverDepois(naFrente = 5, anotado = 5, daCentral = emptySet()))
        // A pessoa abriu outro app entre um cabo e o outro.
        assertEquals(false, RegrasCelularLivre.devolverDepois(naFrente = 9, anotado = 5, daCentral = setOf(7, 8)))
        assertEquals(false, RegrasCelularLivre.devolverDepois(naFrente = null, anotado = 5, daCentral = setOf(7)))
    }

    @Test
    fun `o app só devolve a frente se o ajudante morreu com o cabo`() {
        assertEquals(true, RegrasCelularLivre.appDevolve(caboDeVolta = false, ajudanteVivo = false))
        assertEquals(false, RegrasCelularLivre.appDevolve(caboDeVolta = false, ajudanteVivo = true))
        assertEquals(false, RegrasCelularLivre.appDevolve(caboDeVolta = true, ajudanteVivo = false))
    }

    private fun energia(parado: Long, prazo: Long = 15_000, ligada: Boolean = false, vararg travas: String) =
        "POWER MANAGER\n  mStayOn=$ligada\nScreen off timeout: $prazo ms\nScreen dim duration: 7000 ms\n\n" +
            "Wake Locks: size=${travas.size}\n" + travas.joinToString("") { "  $it ACQ=-1s (uid=1000)\n" } + "\nSuspend Blockers: size=5\n" +
            "Display Group User Activity:\n  displayGroupId=0\n  userActivitySummary=0x1\n  lastUserActivityTime=9 ($parado ms ago)\n" +
            "  displayGroupId=9\n  userActivitySummary=0x1\n  lastUserActivityTime=9 (1 ms ago)\n"

    private val waze = "SCREEN_BRIGHT_WAKE_LOCK 'WindowManager' ON_AFTER_RELEASE"
    private val nossa = "SCREEN_BRIGHT_WAKE_LOCK 'painelcentral:central'"

    @Test
    fun `a tela do celular apaga no tempo dela, mesmo com o app da central pedindo acesa`() {
        assertEquals(true, RegrasCelularLivre.horaDeApagar(energia(16_000, travas = arrayOf(waze, nossa)), livreHa = 60_000))
        assertEquals(false, RegrasCelularLivre.horaDeApagar(energia(14_000, travas = arrayOf(waze, nossa)), livreHa = 60_000))
        // O tempo parado antes de ficar livre não conta.
        assertEquals(false, RegrasCelularLivre.horaDeApagar(energia(90_000), livreHa = 5_000))
        assertEquals(false, RegrasCelularLivre.horaDeApagar(energia(16_000, ligada = true), livreHa = 60_000))
        assertEquals(false, RegrasCelularLivre.horaDeApagar("", livreHa = 60_000))
    }

    @Test
    fun `outra trava de tela segura a do celular`() {
        val leitor = "SCREEN_DIM_WAKE_LOCK 'Leitor'"
        val chamada = "PROXIMITY_SCREEN_OFF_WAKE_LOCK 'Telecom'"
        val parcial = "PARTIAL_WAKE_LOCK 'Zap'"
        assertEquals(false, RegrasCelularLivre.horaDeApagar(energia(16_000, travas = arrayOf(waze, leitor)), livreHa = 60_000))
        assertEquals(false, RegrasCelularLivre.horaDeApagar(energia(16_000, travas = arrayOf(chamada)), livreHa = 60_000))
        assertEquals(true, RegrasCelularLivre.horaDeApagar(energia(16_000, travas = arrayOf(parcial, nossa)), livreHa = 60_000))
    }

    private fun janela(n: Int, tela: Int, acesa: Boolean, visivel: Boolean) =
        "\n  Window #$n Window{a u0 x}:\n    mDisplayId=$tela mSession=s\n      fl=${if (acesa) "KEEP_SCREEN_ON " else ""}FULLSCREEN\n    isOnScreen=$visivel"

    @Test
    fun `só uma janela à mostra no celular o mantém aceso`() {
        assertEquals(true, RegrasCelularLivre.pedeAcesa(janela(0, 39, true, true) + janela(1, 0, true, true)))
        assertEquals(false, RegrasCelularLivre.pedeAcesa(janela(0, 39, true, true) + janela(1, 0, false, true)))
        assertEquals(false, RegrasCelularLivre.pedeAcesa(janela(0, 39, true, true) + janela(1, 0, true, false)))
    }

    @Test
    fun `o mapa que sai da divisão é percebido depois de ter entrado`() {
        val vigia = VigiaDoMapa()
        assertEquals(listOf(false, false, false, false, false, false, true), listOf(false, false, true, false, null, true, false).map(vigia::saiu).dropLast(1) + vigia.saiu(false))
    }
}
