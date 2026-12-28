package br.painelcentral

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.SystemClock
import android.provider.Settings
import java.io.IOException
import java.net.ConnectException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/**
 * Liga o [ProcessoAjudante] pela depuração deste celular, sem PC. A porta local, aberta uma vez pelo PC, vale até o
 * celular reiniciar; depois disso, com um toque da pessoa, o app a reabre pela depuração sem fio, que só existe com Wi-Fi.
 */
object Religador {
    private const val PORTA = 5555
    private const val AUTORIZADO = "depuracaoAutorizada"
    private const val DEPURACAO_SEM_FIO = "adb_wifi_enabled"
    private const val ANTES = "antes_$DEPURACAO_SEM_FIO"
    private const val RESPOSTA_TARDIA_S = 60
    private const val ACOMODAR_S = 15

    fun autorizado(contexto: Context) = preferencias(contexto).getBoolean(AUTORIZADO, false)

    private fun preferencias(contexto: Context) = contexto.getSharedPreferences("ajustes", Context.MODE_PRIVATE)

    /** Demora: fora da thread da tela. Sem [pedir], não mostra nenhuma pergunta nem mexe na depuração sem fio. */
    @Synchronized
    fun ligar(contexto: Context, pedir: Boolean): Boolean {
        val guardado = preferencias(contexto)
        if (!pedir && !guardado.getBoolean(AUTORIZADO, false)) return false
        return try {
            abrir(contexto, pedir).use { it.executar("shell:" + RegrasAdb.comandoLigar(contexto.applicationInfo.sourceDir)) }
            guardado.edit().putBoolean(AUTORIZADO, true).apply()
            Registro.anotar("Ajudante religado pelo app")
            true
        } catch (e: SemAutorizacao) {
            guardado.edit().putBoolean(AUTORIZADO, false).apply()
            Registro.anotar("Ajudante parado: ${e.message}")
            false
        } catch (e: Exception) {
            Registro.anotar("Ajudante não religou: ${e.javaClass.simpleName}")
            false
        }
    }

    private fun abrir(contexto: Context, pedir: Boolean): ClienteAdb = try {
        insistir(1000, pedir)
    } catch (e: ConnectException) {
        // Numa rede nova o Android pergunta se pode: só com o toque da pessoa.
        if (!pedir || !podeUsarWifi(contexto)) throw e
        reabrirPorta(contexto)
        insistir(4000, pedir)
    }

    private fun insistir(porMs: Long, pedir: Boolean): ClienteAdb {
        val limite = SystemClock.elapsedRealtime() + porMs
        while (true) {
            try {
                return ClienteAdb.abrir(PORTA, pedir)
            } catch (e: IOException) {
                if (!RegrasAdb.valeInsistir(e) || SystemClock.elapsedRealtime() > limite) throw e
                SystemClock.sleep(100)
            }
        }
    }

    /** Só confere se a depuração atende, sem conversar com ela. */
    fun portaAberta() = try {
        Socket().use { it.connect(InetSocketAddress(InetAddress.getLoopbackAddress(), PORTA), 300) }
        true
    } catch (_: IOException) {
        false
    }

    /**
     * Sem o toque da pessoa, depois de o celular reiniciar. A depuração precisa estar ligada. Nulo se a depuração sem fio não
     * apareceu: a pergunta da rede nova pode estar na tela, sem resposta. Demora: fora da thread da tela.
     */
    @Synchronized
    fun reabrirSozinho(contexto: Context): Boolean? = try {
        // Já aberta, o app só não a tinha visto.
        if (!abriuEm(2_000)) reabrirPorta(contexto, sozinho = true)
        abriuEm(4_000)
    } catch (_: SemFioNaoApareceu) {
        Registro.anotar("Porta da tela cheia: a depuração sem fio não apareceu")
        null
    } catch (e: Exception) {
        Registro.anotar("Porta da tela cheia não reabriu: ${e.javaClass.simpleName}")
        false
    }

    private fun abriuEm(porMs: Long): Boolean {
        val limite = SystemClock.elapsedRealtime() + porMs
        while (!portaAberta()) {
            if (SystemClock.elapsedRealtime() > limite) return false
            SystemClock.sleep(100)
        }
        return true
    }

    fun podeUsarWifi(contexto: Context): Boolean {
        if (Central.conectada) return false // No carro não dá tempo.
        if (contexto.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) != PackageManager.PERMISSION_GRANTED) return false
        // Pela interface, e não pelo ConnectivityManager, que pediria mais uma permissão.
        return NetworkInterface.getByName("wlan0")?.inetAddresses?.hasMoreElements() == true
    }

    private class SemFioNaoApareceu : IOException("depuração sem fio não apareceu")

    private fun reabrirPorta(contexto: Context, sozinho: Boolean = false) {
        val opcoes = contexto.contentResolver
        val antes = Settings.Global.getInt(opcoes, DEPURACAO_SEM_FIO, 0)
        // Gravado antes da mudança: se o app morrer no meio, ainda dá para desligar.
        @SuppressLint("ApplySharedPref")
        if (antes != 1) preferencias(contexto).edit().putInt(ANTES, antes).commit()
        var respondida = false
        try {
            if (antes != 1) Settings.Global.putInt(opcoes, DEPURACAO_SEM_FIO, 1)
            val porta = portaSemFio(contexto) ?: throw SemFioNaoApareceu()
            respondida = true
            ClienteAdb.abrir(porta).use { it.executar("tcpip:$PORTA") }
        } finally {
            // Sozinho, a resposta pode demorar horas: quem a espera é a [Depuracao].
            if (sozinho && !respondida) devolverSemFio(contexto) else manterDesligada(contexto, if (respondida) ACOMODAR_S else RESPOSTA_TARDIA_S)
        }
    }

    /** Desliga a depuração sem fio, se foi este app que a ligou. Pode ser chamado à toa. */
    fun devolverSemFio(contexto: Context) {
        val guardado = preferencias(contexto)
        if (!guardado.contains(ANTES)) return
        desligarSemFio(contexto)
        guardado.edit().remove(ANTES).apply()
    }

    private fun desligarSemFio(contexto: Context) {
        val opcoes = contexto.contentResolver
        if (Settings.Global.getInt(opcoes, DEPURACAO_SEM_FIO, 0) == 1) Settings.Global.putInt(opcoes, DEPURACAO_SEM_FIO, 0)
    }

    /**
     * Desligar uma vez não basta: o Android a religa ao terminar de ligá-la, e a pergunta, que segue na tela depois
     * da desistência, também. A marca só sai no fim, para valer se o app morrer antes.
     */
    private fun manterDesligada(contexto: Context, segundos: Int) {
        if (!preferencias(contexto).contains(ANTES)) return
        thread(name = "depuracao-sem-fio") {
            repeat(segundos) {
                desligarSemFio(contexto)
                SystemClock.sleep(1000)
            }
            devolverSemFio(contexto)
        }
    }

    /** O Android sorteia a porta e só a conta pela rede local; vale apenas a que for deste aparelho. */
    private fun portaSemFio(contexto: Context): Int? {
        val meus = NetworkInterface.getNetworkInterfaces().toList().flatMap { it.inetAddresses.toList() }.toSet()
        val servicos = contexto.getSystemService(NsdManager::class.java)
        val pronto = CountDownLatch(1)
        var porta: Int? = null
        val busca = object : NsdManager.DiscoveryListener {
            override fun onServiceFound(achado: NsdServiceInfo) {
                @Suppress("DEPRECATION")
                servicos.resolveService(
                    achado,
                    object : NsdManager.ResolveListener {
                        override fun onServiceResolved(info: NsdServiceInfo) {
                            if (info.host !in meus) return
                            porta = info.port
                            pronto.countDown()
                        }

                        override fun onResolveFailed(info: NsdServiceInfo, erro: Int) = Unit
                    },
                )
            }

            override fun onServiceLost(info: NsdServiceInfo) = Unit
            override fun onDiscoveryStarted(tipo: String) = Unit
            override fun onDiscoveryStopped(tipo: String) = Unit
            override fun onStartDiscoveryFailed(tipo: String, erro: Int) = pronto.countDown()
            override fun onStopDiscoveryFailed(tipo: String, erro: Int) = Unit
        }
        servicos.discoverServices("_adb-tls-connect._tcp", NsdManager.PROTOCOL_DNS_SD, busca)
        try {
            // O cabo tem pressa; a pessoa, respondendo à pergunta, não.
            val limite = SystemClock.elapsedRealtime() + 30_000
            while (!Central.conectada && SystemClock.elapsedRealtime() < limite) if (pronto.await(200, TimeUnit.MILLISECONDS)) break
        } finally {
            runCatching { servicos.stopServiceDiscovery(busca) }
        }
        return porta
    }
}
