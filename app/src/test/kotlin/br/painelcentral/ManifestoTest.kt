package br.painelcentral

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ManifestoTest {
    private val manifesto = DocumentBuilderFactory.newInstance().newDocumentBuilder()
        .parse(File("src/main/AndroidManifest.xml"))

    private fun nomes(etiqueta: String, atributo: String) = manifesto.getElementsByTagName(etiqueta).let { lista ->
        // "remove" tira o que uma biblioteca pediria: é o contrário de pedir.
        (0 until lista.length).map { lista.item(it).attributes }.filter { it.getNamedItem("tools:node")?.nodeValue != "remove" }
            .map { it.getNamedItem(atributo)?.nodeValue }
    }

    /** O acesso a notificações serve à música (um app só); SMS e acessibilidade continuam fora. */
    @Test
    fun `pede so captura, sobreposicao, internet, localizacao, medida do toque e janela dos apps`() {
        assertEquals(
            setOf(
                "android.permission.FOREGROUND_SERVICE",
                "android.permission.FOREGROUND_SERVICE_MEDIA_PROJECTION",
                // Mantém o serviço vivo com a tela virtual, que não usa captura.
                "android.permission.FOREGROUND_SERVICE_CONNECTED_DEVICE",
                "android.permission.SYSTEM_ALERT_WINDOW",
                "android.permission.INTERNET",
                "android.permission.ACCESS_FINE_LOCATION",
                "android.permission.ACCESS_COARSE_LOCATION",
                // A rota continua com outro app na frente.
                "android.permission.FOREGROUND_SERVICE_LOCATION",
                // Falar o destino do GPS.
                "android.permission.RECORD_AUDIO",
                // Do mapa do GPS (AD-003).
                "android.permission.ACCESS_NETWORK_STATE",
                "android.permission.DUMP",
                "android.permission.WRITE_SECURE_SETTINGS",
                "android.permission.PACKAGE_USAGE_STATS",
                "android.permission.REORDER_TASKS",
                // Atender pela central; só o adb a dá.
                "android.permission.MANAGE_ONGOING_CALLS",
            ),
            (nomes("uses-permission", "android:name") + nomes("uses-permission-sdk-23", "android:name")).toSet(),
        )
        // Acesso a notificações e acessibilidade entram por aqui, e não como uses-permission.
        assertEquals(
            listOf(null, null, "android.permission.BIND_INCALL_SERVICE", "android.permission.BIND_NOTIFICATION_LISTENER_SERVICE",
                // Mensagens do WhatsApp.
                "android.permission.BIND_NOTIFICATION_LISTENER_SERVICE"),
            nomes("service", "android:permission"),
        )
    }

    @Test
    fun `so quem tem permissao de adb chega a porta do ajudante`() {
        assertEquals(listOf("android.permission.DUMP"), nomes("provider", "android:permission"))
    }

    @Test
    fun `nenhum outro app chega ao alarme da depuracao`() {
        assertEquals(listOf("false"), nomes("receiver", "android:exported"))
        assertEquals(0, manifesto.getElementsByTagName("receiver").item(0).childNodes.let { n -> (0 until n.length).count { n.item(it).nodeName == "intent-filter" } })
    }

    @Test
    fun `o painel enxerga todos os apps dos atalhos`() {
        val visiveis = nomes("package", "android:name")
        assertEquals(Atalho.entries.mapNotNull { it.pacote }, visiveis)
    }

    @Test
    fun `o acesso da musica nao recebe nenhum tipo de notificacao`() {
        val texto = File("src/main/AndroidManifest.xml").readText()
        assertTrue(texto.contains("android:value=\"conversations|alerting|ongoing|silent\""))
    }

    @Test
    fun `velocidade, musica, mensagem e quem liga nunca vao ao registro`() {
        for (arquivo in listOf("Velocidade", "Musica", "RegrasMusica", "VistaInicio", "VistaPlayer", "ServicoLigacao", "FaixaLigacao", "RegrasPista", "VistaPista",
            "LeitorMensagens", "RegrasMensagens", "FaixaMensagem", "AudioMensagem", "PecasMensagem", "VistaMensagens",
            "Gps", "ServicoGps", "RegrasViagem", "FalaGps", "RegrasBusca", "ServicoHere", "LeitorHere", "RegrasTransito", "VozGps", "RegrasVoz", "RegrasGps", "SessaoGps", "VistaGps", "PecasGps", "VistaAjustesGps", "VistaViagem", "ViagemSimulada", "LugaresGps", "LugaresMapa", "NomesDoMapa", "RegrasAvisos", "DadosGps", "RotasCelular", "LeitorValhalla", "EstiloMapa")) {
            val codigo = File("src/main/kotlin/br/painelcentral/$arquivo.kt").readText()
            assertFalse(arquivo, codigo.contains("Registro."))
        }
    }
}
