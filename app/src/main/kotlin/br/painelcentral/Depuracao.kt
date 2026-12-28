package br.painelcentral

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.hardware.usb.UsbManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

/**
 * Liga a depuração quando o cabo da central entra e a desliga, com o modo desenvolvedor, depois que ele sai: apps como
 * o gov.br não abrem com ela ligada. As decisões estão em [RegrasDepuracao].
 */
object Depuracao {
    private const val AUTOMATICA = "depuracaoAutomatica"
    private const val HOUVE = "depuracaoHouveCabo"
    private const val SAIU = "depuracaoCaboSaiu"
    private const val TENTOU = "depuracaoTentou"
    private const val PARTIDA = "Partida"
    private const val FUNCIONA = "depuracaoReligaSozinha"
    private const val PORTA_VISTA = "depuracaoPortaVistaNaPartida"
    private const val LIGOU = "depuracaoLigadaPeloApp"
    private const val REABRIU = "depuracaoTentouReabrir"
    private const val PERGUNTA = "depuracaoPerguntaNaPartida"
    private const val ESPERA_WIFI_MS = 60_000L
    private const val PORTA_LENTA_MS = 10_000L
    private const val SEM_FIO = "adb_wifi_enabled"

    fun permitida(contexto: Context) =
        contexto.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED

    fun automatica(contexto: Context) = preferencias(contexto).getBoolean(AUTOMATICA, true)

    private fun ativa(contexto: Context) = RegrasDepuracao.ativa(automatica(contexto), permitida(contexto))

    private fun ligada(contexto: Context) = Settings.Global.getInt(contexto.contentResolver, Settings.Global.ADB_ENABLED, 0) == 1

    fun avisarParada(contexto: Context) = RegrasDepuracao.avisarParada(ativa(contexto), sabeReligar(contexto), ligada(contexto))

    /** O app já ligou a depuração neste celular, e a porta abriu: se a chave deixar de valer, vale avisar. */
    fun jaReligou(contexto: Context) = preferencias(contexto).getBoolean(FUNCIONA, false)

    private fun sabeReligar(contexto: Context) =
        RegrasDepuracao.sabeReligar(jaReligou(contexto), Religador.autorizado(contexto), portaVistaNa(contexto), agora(contexto).partida)

    private fun portaVistaNa(contexto: Context) = preferencias(contexto).run { if (contains(PORTA_VISTA)) getInt(PORTA_VISTA, 0) else null }

    /** Aberta, vale até o celular reiniciar. Se foi o app que ligou a depuração, religar funciona neste celular. */
    @Synchronized
    private fun portaVista(contexto: Context) {
        val edicao = preferencias(contexto).edit().putInt(PORTA_VISTA, agora(contexto).partida)
        if (ler(contexto).ligou) edicao.putBoolean(FUNCIONA, true)
        edicao.apply()
    }

    /** Também quando foi o PC que ligou o ajudante, ou a porta demorou. Fora da thread da tela, que não pode usar a rede. */
    private fun olharPorta(contexto: Context) {
        thread(name = "depuracao-porta") { if (ligada(contexto) && abriuEm(PORTA_LENTA_MS) != null) portaVista(contexto) }
    }

    @Synchronized
    fun mudar(contexto: Context, ligar: Boolean) {
        preferencias(contexto).edit().putBoolean(AUTOMATICA, ligar).apply()
        guardar(contexto, RegrasDepuracao.aoMudar(ligar, comCabo(contexto)))
        Registro.anotar("Depuração automática: " + if (ligar) "ligada" else "desligada")
        conferir(contexto)
        if (ligar) olharPorta(contexto)
    }

    /** O USB vai ser aberto. */
    @Synchronized
    fun caboChegou(contexto: Context) {
        if (!ativa(contexto)) return
        guardar(contexto, RegrasDepuracao.chegou(ler(contexto)))
        olharEm(contexto, RegrasDepuracao.VIGIA_MS)
        olharPorta(contexto)
    }

    /** A conexão caiu. O Android ainda mostra a central por um instante: aqui não adianta perguntar a ele. */
    @Synchronized
    fun caboSaiu(contexto: Context) {
        if (!ativa(contexto)) return
        val uso = RegrasDepuracao.saiu(ler(contexto), agora(contexto))
        guardar(contexto, uso)
        if (uso.houve) olharEm(contexto, RegrasDepuracao.PRAZO_MS)
    }

    /** Desliga, se for a hora; senão, marca quando olhar de novo. Pode ser chamado à toa. */
    @Synchronized
    fun conferir(contexto: Context) {
        // O app pode ter acordado sem tela nenhuma, e ela é que começa o registro.
        Registro.iniciar(contexto.applicationContext)
        val antes = ler(contexto)
        val c = RegrasDepuracao.conferir(
            antes, RegrasDepuracao.podeDesligar(ativa(contexto), antes, sabeReligar(contexto)), comCabo(contexto), agora(contexto),
        )
        if (c.desligar) desligar(contexto)
        if (c.uso != antes) guardar(contexto, c.uso)
        olharEm(contexto, c.olharEmMs)
    }

    /** No preparo da conexão, antes de abrir o USB. Demora: fora da thread da tela. */
    fun ligarParaCabo(contexto: Context) {
        val esperar = synchronized(this) {
            if (!ativa(contexto)) return
            val uso = RegrasDepuracao.chegou(ler(contexto))
            val agora = agora(contexto)
            val pode = RegrasDepuracao.podeLigar(
                ativa = true, Religador.autorizado(contexto), RegrasDepuracao.portaPodeAbrir(portaVistaNa(contexto), agora.partida),
                ligada(contexto), uso, agora,
            )
            // Guardado antes: ligar pode derrubar o cabo, e o app com ele.
            guardar(contexto, if (pode) uso.copy(tentou = agora, ligou = true) else uso)
            olharEm(contexto, RegrasDepuracao.VIGIA_MS)
            if (pode) ligar(contexto) else ligada(contexto) && RegrasDepuracao.esperarPorta(uso, agora)
        }
        if (esperar) esperarPorta(contexto)
    }

    /** A pessoa tocou em Tela cheia: vale mesmo com o automático desligado. Demora: fora da thread da tela. */
    fun ligarPorPedido(contexto: Context) {
        // Se o app a está reabrindo sozinho, ele a desligaria no meio do pedido.
        synchronized(reabertura) {
            esquecerPergunta(contexto)
            ligarPorPedidoAgora(contexto)
        }
    }

    private fun ligarPorPedidoAgora(contexto: Context) {
        val ligou = synchronized(this) {
            val antes = ler(contexto)
            val vaiLigar = permitida(contexto) && !ligada(contexto)
            val uso = when {
                !ativa(contexto) -> antes
                vaiLigar -> RegrasDepuracao.aoLigarPorPedido(antes, comCabo(contexto), agora(contexto))
                else -> RegrasDepuracao.aoPedir(antes, agora(contexto))
            }
            if (uso != antes) {
                guardar(contexto, uso)
                olharEm(contexto, if (uso.saiu == null) RegrasDepuracao.VIGIA_MS else RegrasDepuracao.PRAZO_MS)
            }
            vaiLigar && ligar(contexto)
        }
        if (ligou) esperarPorta(contexto)
    }

    private val reabertura = Any()

    /** O app está reabrindo a porta sozinho: a depuração sem fio ligada agora é dele. */
    @Volatile
    var reabrindo = false
        private set

    /**
     * Depois de o celular reiniciar, reabre a porta da tela cheia pelo Wi-Fi e deixa a depuração como estava. Pode ser
     * chamado à toa, de qualquer thread.
     */
    fun reabrirPorta(contexto: Context) {
        if (!podeReabrir(contexto) || !esperandoWifi.compareAndSet(false, true)) return
        thread(name = "depuracao-reabrir") {
            // Fora da trava: o toque da pessoa não pode esperar por um Wi-Fi que talvez não venha.
            val temWifi = try {
                esperarWifi(contexto)
            } finally {
                esperandoWifi.set(false)
            }
            // A pessoa pode ter resolvido enquanto isso.
            if (temWifi) reabrirNaVez(contexto, tardia = false) { podeReabrir(contexto) }
        }
    }

    private val esperandoWifi = AtomicBoolean()

    /** Logo depois de ligar, o celular ainda não achou o Wi-Fi. */
    private fun esperarWifi(contexto: Context): Boolean {
        val limite = SystemClock.elapsedRealtime() + ESPERA_WIFI_MS
        while (!Religador.podeUsarWifi(contexto)) {
            if (comCabo(contexto) || SystemClock.elapsedRealtime() > limite) return false
            SystemClock.sleep(1000)
        }
        return true
    }

    private fun reabrirNaVez(contexto: Context, tardia: Boolean, vale: () -> Boolean) = synchronized(reabertura) {
        if (!vale()) return@synchronized
        reabrindo = true
        try {
            if (tardia) {
                // Desligada e ligada de novo pelo app, para ele saber que é dele e desligá-la no fim.
                gravar(contexto, SEM_FIO, 0)
                SystemClock.sleep(1500)
            }
            reabrirAgora(contexto, tardia)
        } finally {
            reabrindo = false
        }
    }

    private var olheiro: ContentObserver? = null

    /**
     * Numa rede nova o Android pergunta, e a resposta pode vir muito depois: ela liga a depuração sem fio, que ficaria assim.
     * O app então a aproveita para reabrir a porta e a desliga. Vale uma vez. Pode ser chamado à toa.
     */
    @Synchronized
    fun conferirPergunta(contexto: Context) {
        val perguntaNa = perguntaNa(contexto) ?: return
        if (perguntaNa != agora(contexto).partida) return esquecerPergunta(contexto)
        if (olheiro == null) {
            olheiro = object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(sozinha: Boolean) = conferirPergunta(contexto)
            }.also { contexto.contentResolver.registerContentObserver(Settings.Global.getUriFor(SEM_FIO), false, it) }
        }
        if (reabrindo || !responderam(contexto)) return
        esquecerPergunta(contexto)
        thread(name = "depuracao-resposta") { reabrirNaVez(contexto, tardia = true) { !comCabo(contexto) } }
    }

    private fun responderam(contexto: Context) = RegrasDepuracao.respostaTardia(
        perguntaNa(contexto), agora(contexto).partida, Settings.Global.getInt(contexto.contentResolver, SEM_FIO, 0) == 1, comCabo(contexto),
    )

    private fun perguntaNa(contexto: Context) = preferencias(contexto).run { if (contains(PERGUNTA)) getInt(PERGUNTA, 0) else null }

    @Synchronized
    private fun esquecerPergunta(contexto: Context) {
        olheiro?.let(contexto.contentResolver::unregisterContentObserver)
        olheiro = null
        preferencias(contexto).edit().remove(PERGUNTA).apply()
    }

    private fun podeReabrir(contexto: Context) = RegrasDepuracao.podeReabrir(
        ativa(contexto), Religador.autorizado(contexto),
        JanelaCheia.ligada(contexto) && MedidaToque.modo(contexto) == ModoToque.FRACAO,
        portaVistaNa(contexto), comCabo(contexto), lerInstante(contexto, REABRIU), agora(contexto),
    )

    private fun reabrirAgora(contexto: Context, tardia: Boolean) {
        val antes = synchronized(this) {
            val agora = agora(contexto)
            preferencias(contexto).edit().putLong(REABRIU, agora.ms).putInt(REABRIU + PARTIDA, agora.partida).apply()
            if (ligada(contexto)) null else ler(contexto).also {
                // Guardado antes, com o alarme: se o app morrer no meio, a depuração não fica ligada.
                guardar(contexto, RegrasDepuracao.aoLigarPorPedido(it, comCabo = false, agora))
                olharEm(contexto, RegrasDepuracao.PRAZO_MS)
                ligar(contexto)
            }
        }
        val reabriu = Religador.reabrirSozinho(contexto)
        if (reabriu == null && !tardia) {
            preferencias(contexto).edit().putInt(PERGUNTA, agora(contexto).partida).apply()
            conferirPergunta(contexto)
        }
        if (reabriu == true) {
            Registro.anotar("Porta da tela cheia reaberta pelo app")
            portaVista(contexto)
        }
        synchronized(this) {
            // O cabo entrou no meio: agora a depuração é dele, e sai com ele.
            if (antes == null || comCabo(contexto)) return
            guardar(contexto, antes)
            if (gravar(contexto, Settings.Global.ADB_ENABLED, 0)) Registro.anotar("Depuração: desligada de novo pelo app")
        }
    }

    /** O pedido terminou: a porta pode ter sido reaberta pelo Wi-Fi. */
    fun pedidoAtendido(contexto: Context) = olharPorta(contexto)

    private fun ligar(contexto: Context) = gravar(contexto, Settings.Global.ADB_ENABLED, 1).also {
        if (it) Registro.anotar("Depuração: ligada pelo app")
    }

    /** Em quantos ms a porta atendeu; nulo se passou de [limite]. */
    private fun abriuEm(limite: Long): Long? {
        val inicio = SystemClock.elapsedRealtime()
        var passou = 0L
        while (passou < limite) {
            if (Religador.portaAberta()) return passou
            SystemClock.sleep(100)
            passou = SystemClock.elapsedRealtime() - inicio
        }
        return null
    }

    private fun esperarPorta(contexto: Context) {
        val ms = abriuEm(RegrasDepuracao.PORTA_MS)
        if (ms != null) {
            Registro.anotar("Depuração: porta aberta em $ms ms")
            portaVista(contexto)
        } else {
            Registro.anotar("Depuração: a porta não abriu em ${RegrasDepuracao.PORTA_MS} ms")
            preferencias(contexto).edit().putInt(PORTA_VISTA, RegrasDepuracao.PORTA_FECHADA).apply()
        }
    }

    private fun desligar(contexto: Context) {
        val opcoes = listOf(SEM_FIO, Settings.Global.ADB_ENABLED, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED)
            .filter { Settings.Global.getInt(contexto.contentResolver, it, 0) != 0 }
        // Todas, mesmo que uma falhe.
        val deu = opcoes.map { gravar(contexto, it, 0) }.all { it }
        if (opcoes.isNotEmpty() && deu) Registro.anotar("Depuração e modo desenvolvedor: desligados, sem o cabo")
    }

    private fun gravar(contexto: Context, opcao: String, valor: Int) = try {
        Settings.Global.putInt(contexto.contentResolver, opcao, valor).also {
            if (!it) Registro.anotar("Depuração: o Android não aceitou $opcao=$valor")
        }
    } catch (e: RuntimeException) {
        Registro.anotar("Depuração: $opcao não mudou: ${e.javaClass.simpleName}")
        false
    }

    /** Com o processo recém-aberto não há conexão, mas a central pode estar no cabo. */
    private fun comCabo(contexto: Context) = Central.conectada ||
        contexto.getSystemService(UsbManager::class.java)?.accessoryList?.any(Central::ehCentral) == true

    /** Sem hora exata, que pediria mais uma permissão. Nulo tira o alarme. */
    private fun olharEm(contexto: Context, ms: Long?) {
        val alarmes = contexto.getSystemService(AlarmManager::class.java)
        val pedido = PendingIntent.getBroadcast(
            contexto, 0, Intent(contexto, AlarmeDepuracao::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        if (ms == null) return alarmes.cancel(pedido)
        // Vale com o celular dormindo.
        alarmes.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + ms, pedido)
    }

    private fun agora(contexto: Context) =
        Instante(SystemClock.elapsedRealtime(), Settings.Global.getInt(contexto.contentResolver, Settings.Global.BOOT_COUNT, 0))

    private fun ler(contexto: Context) = preferencias(contexto).run {
        UsoDoCabo(getBoolean(HOUVE, false), lerInstante(contexto, SAIU), lerInstante(contexto, TENTOU), getBoolean(LIGOU, false))
    }

    private fun lerInstante(contexto: Context, nome: String) =
        preferencias(contexto).run { if (contains(nome)) Instante(getLong(nome, 0), getInt(nome + PARTIDA, 0)) else null }

    /** Gravado na hora: sem o cabo, o processo pode acabar em seguida. */
    @SuppressLint("ApplySharedPref")
    private fun guardar(contexto: Context, uso: UsoDoCabo) {
        val edicao = preferencias(contexto).edit().putBoolean(HOUVE, uso.houve).putBoolean(LIGOU, uso.ligou)
        for ((nome, instante) in listOf(SAIU to uso.saiu, TENTOU to uso.tentou)) {
            if (instante == null) edicao.remove(nome).remove(nome + PARTIDA)
            else edicao.putLong(nome, instante.ms).putInt(nome + PARTIDA, instante.partida)
        }
        edicao.commit()
    }

    private fun preferencias(contexto: Context) = contexto.getSharedPreferences("ajustes", Context.MODE_PRIVATE)
}

/** O alarme da [Depuracao]: chega mesmo com o app fechado. */
class AlarmeDepuracao : BroadcastReceiver() {
    override fun onReceive(contexto: Context, intent: Intent) {
        Depuracao.conferir(contexto.applicationContext)
    }
}
