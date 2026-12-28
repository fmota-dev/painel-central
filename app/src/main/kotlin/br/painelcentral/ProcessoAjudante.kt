package br.painelcentral

import android.annotation.SuppressLint
import android.annotation.TargetApi
import android.app.TaskInfo
import android.content.ComponentName
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.ContextWrapper
import android.database.Cursor
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Point
import android.graphics.PorterDuff
import android.graphics.Rect
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.net.Uri
import android.os.Binder
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.ParcelUuid
import android.os.Parcel
import android.os.PowerManager
import android.os.Process
import android.os.SystemClock
import android.system.Os
import android.system.OsConstants
import android.system.StructPollfd
import android.view.Display
import android.view.InputDevice
import android.view.InputEvent
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.Surface
import android.view.SurfaceControl
import java.io.File
import java.io.FileDescriptor
import java.net.InetAddress
import java.net.ServerSocket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.concurrent.thread
import kotlin.system.exitProcess

/** O que o app pede ao ajudante. */
object PedidosAjudante {
    const val TELA = 1
    const val TOCAR = 2
    const val VOLTAR = 3
    const val SOLTAR = 4
    const val SAIDA = 5
    const val MAPA = 6
    const val JANELINHA = 7
    const val NOME = 8
    const val TIRAR_TELEFONE = 9
    const val CONECTAR_SOM = 10
    const val APARELHOS_DE_SOM = 11
    const val TRAVAR_BOTOES = 12
    const val NA_FRENTE = 13
    const val ACESSO_MENSAGENS = 14
    const val AUDIOS = 15
    const val ABRIR_AUDIO = 16
    const val TOMAR_TOQUE = 17
    const val MAPA_COM_APP = 18
    const val CONFERIR_TOQUE = 19
    const val REFAZER_CABO = 20

    /** Do ajudante para o app, na ligação entregue em [TOMAR_TOQUE]. */
    const val PONTO = 1
    const val PERDIDO = 2

    const val SOM_PEDIDO = 0
    const val SOM_LIGANDO = 1
    const val SOM_DESLIGADO = 2
    const val SOM_RECUSADO = 3

    /** Bater nesta porta, só do próprio celular, faz o ajudante se apresentar ao app. Nada passa por ela. */
    const val PORTA = 47326
    const val AUTORIDADE = "br.painelcentral.ajudante"
    const val APRESENTAR = "apresentar"
    const val LIGACAO = "ligacao"

    /** De que instalação do app o ajudante saiu: atualizado o app, o antigo pode seguir vivo sem conhecer os pedidos novos. */
    const val ORIGEM = "origem"
}

/**
 * Processo ligado pelo PC, com o usuário do adb: cria a tela virtual em que os apps abrem e entrega nela o toque
 * da central. Só obedece ao uid do painel. Vive até o celular reiniciar.
 */
@SuppressLint("PrivateApi", "DiscouragedPrivateApi", "BlockedPrivateApi", "SoonBlockedPrivateApi")
@TargetApi(31) // main recusa o que for mais antigo.
object ProcessoAjudante {
    private const val AUDIOS_MS = 12 * 60 * 60_000L
    private const val EM_JANELINHA = 2 // WINDOWING_MODE_PINNED
    private const val DEVOLVER_MS = 400L
    private const val DORMIR_PELO_TEMPO = 2 // GO_TO_SLEEP_REASON_TIMEOUT
    private const val PACOTE = "br.painelcentral"
    private const val ADB = "com.android.shell"
    private const val CONTATOS = "com.android.contacts"

    // Só o sistema e o adb usam estas; por isso não estão no SDK.
    private const val TOQUE = 1 shl 6
    private const val CONFIAVEL = 1 shl 10
    private const val GRUPO_PROPRIO = 1 shl 11
    private const val SEMPRE_DESBLOQUEADA = 1 shl 12
    private const val SEM_SOM_DE_TOQUE = 1 shl 13
    private const val TECLADO_NA_PROPRIA_TELA = 0
    private const val JANELINHA = 2
    private const val QUALQUER_TIPO = 0
    private val RECEBE_SOM = ParcelUuid.fromString("0000110b-0000-1000-8000-00805f9b34fb")
    private const val MODO_NORMAL = 0

    /** Cortina, avisos que descem, início, voltar e recentes: valores de View.STATUS_BAR_DISABLE_*, fora do SDK. */
    private const val SEM_BARRAS = 0x10000 or 0x40000 or 0x200000 or 0x400000 or 0x1000000

    private lateinit var contexto: Context
    private var painel = -1
    private var virtual: VirtualDisplay? = null

    /** A segunda, desenhada dentro da primeira: só o app de mapa, na tela dividida. */
    private var mapa: VirtualDisplay? = null
    private var dono: IBinder? = null
    private val aoMorrer = IBinder.DeathRecipient { soltar(appMorreu = true) }

    @JvmStatic
    fun main(args: Array<String>) {
        if (Build.VERSION.SDK_INT < 31) {
            println("O ajudante precisa do Android 12 ou mais novo")
            exitProcess(1)
        }
        @Suppress("DEPRECATION")
        Looper.prepareMainLooper()
        val atividade = Class.forName("android.app.ActivityThread")
        val sistema = atividade.getMethod("getSystemContext").invoke(atividade.getMethod("systemMain").invoke(null)) as Context
        contexto = ComoAdb(sistema)
        painel = sistema.packageManager.getApplicationInfo(PACOTE, 0).uid
        val porta = try {
            ServerSocket(PedidosAjudante.PORTA, 4, InetAddress.getLoopbackAddress())
        } catch (e: java.io.IOException) {
            println("Já existe um ajudante ligado: ${e.message}")
            exitProcess(1)
        }
        println("Ajudante ligado, processo ${Process.myPid()}, painel $painel")
        thread(name = "ajudante-porta") {
            while (true) {
                porta.accept().close()
                runCatching(::apresentar).onFailure { println("Não me apresentei: $it") }
            }
        }
        runCatching(::apresentar).onFailure { println("Não me apresentei: $it") }
        Looper.loop()
    }

    /** Leva a ligação deste processo ao app, pela porta que só o adb pode chamar. */
    private fun apresentar() = comProvedor(PedidosAjudante.AUTORIDADE) { porta, tipo ->
        val origem = contexto.attributionSource
        val conteudo = Bundle().apply {
            putBinder(PedidosAjudante.LIGACAO, Ligacao)
            putString(PedidosAjudante.ORIGEM, System.getenv("CLASSPATH"))
        }
        tipo.getMethod(
            "call", origem.javaClass, String::class.java, String::class.java, String::class.java, Bundle::class.java,
        ).invoke(porta, origem, PedidosAjudante.AUTORIDADE, PedidosAjudante.APRESENTAR, null, conteudo)
    }

    /** Nome do contato que tem este número. */
    private fun nome(numero: String?): String? {
        if (numero.isNullOrBlank()) return null
        val onde = Uri.withAppendedPath(Uri.parse("content://$CONTATOS/phone_lookup"), Uri.encode(numero))
        return comProvedor(CONTATOS) { porta, tipo ->
            val origem = contexto.attributionSource
            val achados = tipo.getMethod(
                "query", origem.javaClass, Uri::class.java, Array<String>::class.java, Bundle::class.java,
                Class.forName("android.os.ICancellationSignal"),
            ).invoke(porta, origem, onde, arrayOf("display_name"), null, null) as Cursor?
            achados?.use { if (it.moveToFirst()) it.getString(0) else null }
        }
    }

    /** Este processo não é um app: o Android só lhe dá o provedor de outro por este caminho, o mesmo do comando `content`. */
    private fun <T> comProvedor(autoridade: String, usar: (Any, Class<*>) -> T): T {
        val gerente = Class.forName("android.app.ActivityManager").getMethod("getService").invoke(null)!!
        val interfaceGerente = Class.forName("android.app.IActivityManager")
        val ficha = Binder()
        val dados = interfaceGerente.getMethod(
            "getContentProviderExternal", String::class.java, Int::class.java, IBinder::class.java, String::class.java,
        ).invoke(gerente, autoridade, painel / 100_000, ficha, "ajudante") ?: error("sem o provedor")
        val porta = dados.javaClass.getField("provider").get(dados)!!
        try {
            return usar(porta, Class.forName("android.content.IContentProvider"))
        } finally {
            interfaceGerente.getMethod(
                "removeContentProviderExternalAsUser", String::class.java, IBinder::class.java, Int::class.java,
            ).invoke(gerente, autoridade, ficha, painel / 100_000)
        }
    }

    private object Ligacao : Binder() {
        override fun onTransact(codigo: Int, dados: Parcel, resposta: Parcel?, flags: Int): Boolean {
            if (codigo !in PedidosAjudante.TELA..PedidosAjudante.REFAZER_CABO) return super.onTransact(codigo, dados, resposta, flags)
            if (getCallingUid() != painel) throw SecurityException("só o painel usa o ajudante")
            // Daqui em diante vale a permissão do adb, e não a do app que chamou.
            val quem = clearCallingIdentity()
            try {
                when (codigo) {
                    PedidosAjudante.TELA -> {
                        val ficha = dados.readStrongBinder()
                        val largura = dados.readInt()
                        val altura = dados.readInt()
                        val densidade = dados.readInt()
                        val superficie = if (dados.readInt() != 0) Surface.CREATOR.createFromParcel(dados) else null
                        val tela = tela(ficha, largura, altura, densidade, superficie)
                        resposta?.writeNoException()
                        resposta?.writeInt(tela)
                    }

                    PedidosAjudante.TOCAR -> {
                        val noMapa = dados.readInt() != 0
                        val evento = MotionEvent.CREATOR.createFromParcel(dados)
                        val entregue = runCatching { injetar(evento, if (noMapa) mapa else virtual) }.onFailure { println("Toque: $it") }
                        evento.recycle()
                        // Tomado e sem entregar, a central ficaria sem toque nenhum.
                        if (entregue.isFailure) tomado?.parar()
                    }

                    PedidosAjudante.MAPA -> {
                        val largura = dados.readInt()
                        val altura = dados.readInt()
                        val densidade = dados.readInt()
                        val superficie = if (dados.readInt() != 0) Surface.CREATOR.createFromParcel(dados) else null
                        val tela = telaDoMapa(largura, altura, densidade, superficie)
                        resposta?.writeNoException()
                        resposta?.writeInt(tela)
                    }

                    PedidosAjudante.JANELINHA -> {
                        val pacote = dados.readString()
                        val tirada = runCatching { tirarDaJanelinha(pacote) }.onFailure { println("Janelinha: $it") }.getOrDefault(false)
                        resposta?.writeNoException()
                        resposta?.writeInt(if (tirada) 1 else 0)
                    }

                    PedidosAjudante.NOME -> {
                        val numero = dados.readString()
                        // O erro pode trazer o número: só o tipo dele vai ao registro do ajudante.
                        val nome = runCatching { nome(numero) }.onFailure { println("Nome: ${it.javaClass.name}") }.getOrNull()
                        resposta?.writeNoException()
                        resposta?.writeString(nome)
                    }

                    PedidosAjudante.TIRAR_TELEFONE -> {
                        val pacote = dados.readString()
                        val emChamada = dados.readInt() != 0
                        runCatching { tirarTelefone(pacote, emChamada) }.onFailure { println("Telefone: $it") }
                    }

                    PedidosAjudante.CONECTAR_SOM -> {
                        val endereco = dados.readString()!!
                        val ligar = dados.readInt() != 0
                        // O erro pode trazer o endereço: só o tipo dele vai ao registro do ajudante.
                        val situacao = runCatching { conectarSom(endereco, ligar) }
                            .onFailure { println("Som: ${it.javaClass.name}") }.getOrDefault(PedidosAjudante.SOM_RECUSADO)
                        resposta?.writeNoException()
                        resposta?.writeInt(situacao)
                    }

                    PedidosAjudante.APARELHOS_DE_SOM -> {
                        val aparelhos = runCatching { aparelhosDeSom() }.onFailure { println("Aparelhos: ${it.javaClass.name}") }.getOrNull()
                        resposta?.writeNoException()
                        resposta?.writeInt(aparelhos?.size ?: -1)
                        aparelhos?.forEach {
                            resposta?.writeString(it.endereco)
                            resposta?.writeString(it.nome)
                            resposta?.writeInt(if (it.conectado) 1 else 0)
                        }
                    }

                    PedidosAjudante.TRAVAR_BOTOES -> {
                        val travar = dados.readInt() != 0
                        runCatching { travarBotoes(travar) }.onFailure { println("Barras: $it") }
                    }

                    PedidosAjudante.NA_FRENTE -> {
                        val pacote = runCatching { naFrenteNoCelular() }.onFailure { println("Na frente: $it") }.getOrNull()
                        resposta?.writeNoException()
                        resposta?.writeString(pacote)
                    }

                    PedidosAjudante.ACESSO_MENSAGENS -> {
                        val ligar = dados.readInt() != 0
                        val deu = runCatching { acessoMensagens(ligar) }.onFailure { println("Mensagens: $it") }.getOrDefault(false)
                        resposta?.writeNoException()
                        resposta?.writeInt(if (deu) 1 else 0)
                    }

                    PedidosAjudante.AUDIOS -> {
                        val achados = runCatching { audios() }.onFailure { println("Áudios: ${it.javaClass.name}") }.getOrDefault(emptyList())
                        resposta?.writeNoException()
                        resposta?.writeInt(achados.size)
                        achados.forEach {
                            resposta?.writeString(it.path)
                            resposta?.writeLong(it.lastModified())
                        }
                    }

                    PedidosAjudante.ABRIR_AUDIO -> {
                        val caminho = dados.readString()
                        val aberto = runCatching { abrirAudio(caminho) }.onFailure { println("Áudio: ${it.javaClass.name}") }.getOrNull()
                        resposta?.writeNoException()
                        resposta?.writeInt(if (aberto != null) 1 else 0)
                        aberto?.use { resposta?.writeFileDescriptor(it.fileDescriptor) }
                    }

                    PedidosAjudante.TOMAR_TOQUE -> {
                        val app = dados.readStrongBinder()
                        val tomou = runCatching { tomarToque(app) }.onFailure { println("Tomar o toque: $it") }.getOrDefault(false)
                        resposta?.writeNoException()
                        resposta?.writeInt(if (tomou) 1 else 0)
                    }

                    PedidosAjudante.CONFERIR_TOQUE -> {
                        val agora = runCatching { RegrasCelularLivre.daCentral(dumpsys("input")) }.getOrNull()
                        tomado?.let { if (it.aparelho != agora) it.parar() }
                        resposta?.writeNoException()
                    }

                    // Sem função pedida, o Android sai do modo acessório e refaz a ligação USB; a central pede tudo de novo.
                    PedidosAjudante.REFAZER_CABO -> {
                        ProcessBuilder("svc", "usb", "setFunctions").redirectErrorStream(true)
                            .redirectOutput(File("/dev/null")).start()
                        println("Cabo: modo do USB trocado")
                    }

                    PedidosAjudante.MAPA_COM_APP -> {
                        val tela = mapa?.display?.displayId
                        val tem = runCatching { tela != null && tarefasEm(tela).any { it.topActivity != null } }.getOrDefault(true)
                        resposta?.writeNoException()
                        resposta?.writeInt(if (tem) 1 else 0)
                    }

                    PedidosAjudante.VOLTAR -> runCatching { voltar() }.onFailure { println("Voltar: $it") }
                    PedidosAjudante.SAIDA -> {
                        val mostrar = dados.readInt() != 0
                        principal.post { runCatching { mostrarSaida(mostrar) }.onFailure { println("Saída: $it") } }
                    }

                    PedidosAjudante.SOLTAR -> {
                        soltar(caboSegue = dados.readInt() != 0)
                        resposta?.writeNoException()
                    }
                }
            } finally {
                restoreCallingIdentity(quem)
            }
            return true
        }
    }

    /** Cria a tela, ou troca a imagem e as medidas da que já existe, para os apps continuarem abertos nela. */
    @Synchronized
    private fun tela(ficha: IBinder, largura: Int, altura: Int, densidade: Int, superficie: Surface?): Int {
        val atual = virtual
        if (atual != null && dono == ficha) {
            if (superficie == null) {
                atual.surface = null
                return atual.display.displayId
            }
            atual.resize(largura, altura, densidade)
            atual.surface = superficie
            return atual.display.displayId
        }
        soltar()
        if (superficie == null) return -1
        val nova = criar("painel-central", largura, altura, densidade, superficie)
        virtual = nova
        dono = ficha
        ficha.linkToDeath(aoMorrer, 0)
        runCatching { travarBarras(true) }.onFailure { println("Barras: $it") }
        return nova.display.displayId
    }

    /** Só existe com a principal, e acaba com ela. */
    @Synchronized
    private fun telaDoMapa(largura: Int, altura: Int, densidade: Int, superficie: Surface?): Int {
        val atual = mapa
        if (superficie == null) {
            atual?.surface = null
            return atual?.display?.displayId ?: -1
        }
        if (virtual == null) return -1
        if (atual != null) {
            atual.resize(largura, altura, densidade)
            atual.surface = superficie
            return atual.display.displayId
        }
        return criar("painel-central-mapa", largura, altura, densidade, superficie).also { mapa = it }.display.displayId
    }

    @SuppressLint("WrongConstant") // As opções do adb não estão no SDK.
    private fun criar(nome: String, largura: Int, altura: Int, densidade: Int, superficie: Surface): VirtualDisplay {
        val flags = DisplayManager.VIRTUAL_DISPLAY_FLAG_PUBLIC or DisplayManager.VIRTUAL_DISPLAY_FLAG_PRESENTATION or
            DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY or TOQUE or CONFIAVEL or GRUPO_PROPRIO or
            SEMPRE_DESBLOQUEADA or SEM_SOM_DE_TOQUE
        val telas = DisplayManager::class.java.getDeclaredConstructor(Context::class.java)
            .apply { isAccessible = true }.newInstance(contexto)
        val nova = telas.createVirtualDisplay(nome, largura, altura, densidade, superficie, flags)
        runCatching { tecladoNaPropriaTela(nova.display.displayId) }.onFailure { println("Teclado: $it") }
        runCatching { semGirar(nova.display.displayId) }.onFailure { println("Giro: $it") }
        runCatching { manterAcesa(nova.display.displayId) }.onFailure { println("Acesa: $it") }
        println("Tela ${nova.display.displayId}: ${largura}x$altura a $densidade")
        return nova
    }

    private val acesas = mutableListOf<PowerManager.WakeLock>()

    /** Cada tela virtual apaga sozinha sem toque, mesmo com a do celular em uso, se o app dela não pedir para ficar acesa. */
    @Suppress("DEPRECATION")
    private fun manterAcesa(tela: Int) {
        acesas += (
            PowerManager::class.java.getMethod("newWakeLock", Int::class.java, String::class.java, Int::class.java).invoke(
                contexto.getSystemService(Context.POWER_SERVICE), PowerManager.SCREEN_BRIGHT_WAKE_LOCK, RegrasCelularLivre.TRAVA_DA_CENTRAL, tela,
            ) as PowerManager.WakeLock
            ).apply { acquire() }
    }

    /**
     * Um app em janelinha, como o Maps em rota, trocado de tela assim fica preto: o Android ainda trata a imagem dele
     * como a da janelinha. Aqui ele volta ao tamanho normal, por trás do que estiver na frente, e segue aberto.
     */
    private fun tirarDaJanelinha(pacote: String?): Boolean {
        val tarefas = Class.forName("android.app.ActivityTaskManager").getMethod("getService").invoke(null)
        val servico = Class.forName("android.app.IActivityTaskManager")
        val tarefa = servico.getMethod("getRootTaskInfo", Int::class.java, Int::class.java)
            .invoke(tarefas, JANELINHA, QUALQUER_TIPO) ?: return false
        val dela = tarefa.javaClass.getField("baseActivity").get(tarefa) as? ComponentName
        if (pacote == null || dela?.packageName != pacote) return false
        val ficha = tarefa.javaClass.getField("token").get(tarefa)
        val tipoFicha = Class.forName("android.window.WindowContainerToken")
        val tipo = Class.forName("android.window.WindowContainerTransaction")
        val mudanca = tipo.getConstructor().newInstance()
        tipo.getMethod("setWindowingMode", tipoFicha, Int::class.java).invoke(mudanca, ficha, MODO_NORMAL)
        tipo.getMethod("setBounds", tipoFicha, Rect::class.java).invoke(mudanca, ficha, null)
        tipo.getMethod("reorder", tipoFicha, Boolean::class.java).invoke(mudanca, ficha, false)
        val organizador = servico.getMethod("getWindowOrganizerController").invoke(tarefas)
        Class.forName("android.window.IWindowOrganizerController").getMethod("applyTransaction", tipo)
            .invoke(organizador, mudanca)
        return true
    }

    /**
     * A tela de chamada abre onde o Telefone já estiver aberto: na central, cobriria o mapa. No celular ela fica por
     * baixo do painel, pronta para quando o cabo sair. Livre, o celular tem a própria tela de chamada: ali ele não
     * pode tomar o lugar do app que a pessoa usa.
     */
    private fun tirarTelefone(pacote: String?, emChamada: Boolean) {
        val livre = tomado?.vivo == true
        val daPessoa = if (livre && celularAceso()) tarefaDaPessoa() else null
        val tela = virtual?.display?.displayId ?: return
        val tarefas = Class.forName("android.app.ActivityTaskManager").getMethod("getService").invoke(null)
        val servico = Class.forName("android.app.IActivityTaskManager")
        val abertas = servico.getMethod("getAllRootTaskInfosOnDisplay", Int::class.java).invoke(tarefas, tela) as List<*>
        for (tarefa in abertas.filterIsInstance<TaskInfo>()) {
            if (pacote == null || tarefa.baseActivity?.packageName != pacote) continue
            if (livre && !emChamada) {
                servico.getMethod("removeTask", Int::class.java).invoke(tarefas, tarefa.taskId)
                continue
            }
            servico.getMethod("moveRootTaskToDisplay", Int::class.java, Int::class.java)
                .invoke(tarefas, tarefa.taskId, Display.DEFAULT_DISPLAY)
            if (daPessoa != null) devolver(daPessoa)
        }
    }

    /** Sem a tela virtual não há o que travar: o cabo pode ter saído enquanto o pedido vinha. */
    @Synchronized
    private fun travarBotoes(travar: Boolean) {
        if (virtual != null) travarBarras(travar)
    }

    /** A lista vem de cima para baixo. A janelinha fica acima de todos, e não é ela que a pessoa está usando. */
    private fun naFrenteNoCelular(): String? = tarefaNoCelular()?.topActivity?.packageName

    /** O que a pessoa usava antes de o app se reiniciar: volta para a frente quando o celular fica livre de novo. */
    @Volatile
    private var aDevolver: Int? = null

    /** Os apps que estavam na central quando ela acabou, e que caíram no celular. */
    @Volatile
    private var daCentral = emptySet<Int>()

    private fun devolver(tarefa: Int) = runCatching { trazer(tarefa) }.onFailure { println("Frente: $it") }

    private fun trazer(tarefa: Int) {
        val tarefas = Class.forName("android.app.ActivityTaskManager").getMethod("getService").invoke(null)
        Class.forName("android.app.IActivityTaskManager").getMethod("setFocusedTask", Int::class.java).invoke(tarefas, tarefa)
    }

    private fun tarefaNoCelular(): TaskInfo? = runCatching {
        tarefasNoCelular().firstOrNull { it.javaClass.getField("visible").getBoolean(it) }
    }.getOrNull()

    /** O app que a pessoa usa: a tela do painel, quando está por cima, veio por causa do cabo. */
    private fun tarefaDaPessoa(): Int? = runCatching {
        tarefasNoCelular().firstOrNull { it.topActivity?.packageName != PACOTE }?.taskId
    }.getOrNull()

    /** O que reabre o app que a pessoa usa, sem os dados com que foi aberto. */
    private fun intencaoDaPessoa(): Intent? = runCatching {
        tarefasNoCelular().firstOrNull { it.topActivity?.packageName != PACOTE }?.baseIntent?.cloneFilter()
    }.getOrNull()

    /** Da frente para trás, sem as janelinhas. */
    private fun tarefasNoCelular() = tarefasEm(Display.DEFAULT_DISPLAY)

    private fun tarefasDaCentral() = runCatching {
        listOfNotNull(virtual, mapa).flatMap { tarefasEm(it.display.displayId) }.map { it.taskId }.toSet()
    }.getOrDefault(emptySet())

    private fun tarefasEm(tela: Int): List<TaskInfo> {
        val tarefas = Class.forName("android.app.ActivityTaskManager").getMethod("getService").invoke(null)
        val abertas = Class.forName("android.app.IActivityTaskManager")
            .getMethod("getAllRootTaskInfosOnDisplay", Int::class.java).invoke(tarefas, tela) as List<*>
        return abertas.filterIsInstance<TaskInfo>()
            .filter { it.topActivity != null && it.javaClass.getMethod("getWindowingMode").invoke(it) != EM_JANELINHA }
    }

    private fun acessoMensagens(ligar: Boolean): Boolean {
        val ordem = if (ligar) "allow_listener" else "disallow_listener"
        val usuario = (painel / 100_000).toString()
        return ProcessBuilder("cmd", "notification", ordem, "$PACOTE/br.painelcentral.LeitorMensagens", usuario)
            .redirectErrorStream(true).start().run {
                inputStream.readBytes()
                waitFor() == 0
            }
    }

    private val pastaDeAudios by lazy {
        java.io.File("/storage/emulated/${painel / 100_000}/Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Voice Notes").canonicalFile
    }

    /** Há uma pasta por semana: as duas últimas cobrem a virada. Só os de há pouco: a lista inteira é enorme. */
    private fun audios(): List<java.io.File> {
        val desde = System.currentTimeMillis() - AUDIOS_MS
        return pastaDeAudios.listFiles().orEmpty().filter { it.isDirectory }.sortedByDescending { it.name }.take(2)
            .flatMap { it.listFiles().orEmpty().toList() }
            .filter { it.name.endsWith(".opus") && it.lastModified() > desde }
    }

    /** Só dentro da pasta de áudios: o pedido não pode servir para ler outra coisa do celular. */
    private fun abrirAudio(caminho: String?): android.os.ParcelFileDescriptor? {
        val arquivo = java.io.File(caminho ?: return null).canonicalFile
        if (!arquivo.path.startsWith(pastaDeAudios.path + "/") || !arquivo.isFile) return null
        return android.os.ParcelFileDescriptor.open(arquivo, android.os.ParcelFileDescriptor.MODE_READ_ONLY)
    }

    private fun tecladoNaPropriaTela(tela: Int) {
        val janelas = Class.forName("android.view.WindowManagerGlobal").getMethod("getWindowManagerService").invoke(null)
        Class.forName("android.view.IWindowManager").getMethod("setDisplayImePolicy", Int::class.java, Int::class.java)
            .invoke(janelas, tela, TECLADO_NA_PROPRIA_TELA)
    }

    /** Um app em pé giraria a tela, e o toque, calculado para ela deitada, cairia em outro lugar: fica em pé no meio. */
    private fun semGirar(tela: Int) {
        val janelas = Class.forName("android.view.WindowManagerGlobal").getMethod("getWindowManagerService").invoke(null)
        Class.forName("android.view.IWindowManager")
            .getMethod("setIgnoreOrientationRequest", Int::class.java, Boolean::class.java).invoke(janelas, tela, true)
    }

    private val principal by lazy { Handler(Looper.getMainLooper()) }
    private var saida: SurfaceControl? = null

    /**
     * Só o desenho: o toque chega primeiro ao app, que é quem pode abrir o painel. Direto numa camada da tela, porque
     * as janelas do Android não se montam num processo sem aplicativo. Usar só na thread principal.
     */
    private fun mostrarSaida(mostrar: Boolean) {
        saida?.let { SurfaceControl.Transaction().reparent(it, null).apply() }
        saida?.release()
        saida = null
        val tela = virtual?.display ?: return
        if (!mostrar) return
        val medidas = Point()
        @Suppress("DEPRECATION")
        tela.getRealSize(medidas)
        val lugar = RegrasJanela.saida(PedidoVideo(medidas.x, medidas.y, 0))
        val camada = SurfaceControl.Builder().setName("painel-saida").setBufferSize(lugar.w, lugar.h)
            .setFormat(PixelFormat.RGBA_8888).build()
        saida = camada
        val transacao = SurfaceControl.Transaction()
        val tipo = SurfaceControl.Transaction::class.java
        val pilha = Display::class.java.getMethod("getLayerStack").invoke(tela)
        tipo.getMethod("setLayerStack", SurfaceControl::class.java, Int::class.java).invoke(transacao, camada, pilha)
        tipo.getMethod("setPosition", SurfaceControl::class.java, Float::class.java, Float::class.java)
            .invoke(transacao, camada, lugar.x.toFloat(), lugar.y.toFloat())
        transacao.setLayer(camada, Int.MAX_VALUE).setVisibility(camada, true).apply()
        val papel = Surface(camada)
        val desenho = papel.lockCanvas(null)
        desenharSaida(desenho, lugar.w.toFloat(), lugar.h.toFloat())
        papel.unlockCanvasAndPost(desenho)
        papel.release()
    }

    /** O símbolo do botão de voltar, só com formas: este processo não tem as fontes do Android, e um texto o derrubaria. */
    private fun desenharSaida(tela: Canvas, w: Float, h: Float) {
        val pincel = Paint(Paint.ANTI_ALIAS_FLAG)
        val canto = h * 0.2f
        tela.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
        pincel.color = Color.WHITE
        tela.drawRoundRect(0f, 0f, w, h, canto, canto, pincel)
        pincel.color = 0xFF101418.toInt()
        tela.drawRoundRect(3f, 3f, w - 3, h - 3, canto - 3, canto - 3, pincel)
        pincel.color = Color.WHITE
        val lado = h * 0.2f
        val vao = h * 0.05f
        for (x in listOf(w / 2 - vao - lado, w / 2 + vao)) {
            for (y in listOf(h / 2 - vao - lado, h / 2 + vao)) tela.drawRect(x, y, x + lado, y + lado, pincel)
        }
    }

    /** Um só: é por ele que o Android sabe de quem é a trava. */
    private val barra by lazy { contexto.getSystemService("statusbar")!! }

    /**
     * A cortina, os avisos e os botões ficam acima de qualquer janela de app: o toque da central cairia neles sem
     * ela os mostrar. O Android desfaz sozinho se este processo morrer.
     */
    private fun travarBarras(travar: Boolean) {
        barra.javaClass.getMethod("disable", Int::class.java).invoke(barra, if (travar) SEM_BARRAS else 0)
    }

    @Synchronized
    private fun soltar(caboSegue: Boolean = false, appMorreu: Boolean = false) {
        dono?.let { runCatching { it.unlinkToDeath(aoMorrer, 0) } }
        dono = null
        // Antes de a tela acabar: depois, os apps da central já terão caído na frente deste.
        val frente = if (tomado != null) tarefaDaPessoa() else null
        if (frente != null) daCentral = tarefasDaCentral()
        tomado?.parar()
        tomado = null
        if (virtual != null) runCatching { travarBarras(false) }.onFailure { println("Barras: $it") }
        acesas.forEach { runCatching { it.release() } }
        acesas.clear()
        mapa?.release()
        mapa = null
        virtual?.release()
        virtual = null
        principal.post { mostrarSaida(false) }
        // Os apps da central caem na frente do que a pessoa usava no celular.
        if (frente != null) {
            principal.postDelayed({
                if (RegrasCelularLivre.devolverFrente(naFrenteNoCelular() == PACOTE, caboSegue, appMorreu)) {
                    devolver(frente)
                } else {
                    aDevolver = frente
                }
            }, DEVOLVER_MS)
        }
    }

    @Volatile
    private var tomado: ToqueTomado? = null

    /** Toma o toque da central só para o painel: o Android deixa de vê-lo, e ele não cai no app aberto no celular. */
    private fun tomarToque(app: IBinder): Boolean {
        if (tomado?.vivo == true) return true
        val aparelho = RegrasCelularLivre.daCentral(dumpsys("input")) ?: return false
        synchronized(this) {
            // O cabo pode ter saído enquanto o Android respondia.
            if (virtual == null) return false
            tomado = ToqueTomado(aparelho, app).also { it.comecar() }
        }
        val anotado = aDevolver
        aDevolver = null
        if (anotado != null) {
            principal.postDelayed({
                if (RegrasCelularLivre.devolverDepois(tarefaDaPessoa(), anotado, daCentral)) devolver(anotado)
            }, DEVOLVER_MS)
        }
        principal.removeCallbacks(apagarCelular)
        livreDesde = SystemClock.elapsedRealtime()
        principal.postDelayed(apagarCelular, RegrasCelularLivre.CONFERIR_TELA_MS)
        return true
    }

    private var livreDesde = 0L

    /** Fora da thread principal, que é a que cria e solta as telas. */
    private val apagarCelular = object : Runnable {
        override fun run() {
            if (tomado?.vivo != true) return
            thread(name = "tela-do-celular") { runCatching(::apagarSeForHora).onFailure { println("Apagar: $it") } }
            principal.postDelayed(this, RegrasCelularLivre.CONFERIR_TELA_MS)
        }
    }

    private fun apagarSeForHora() {
        if (!celularAceso()) return
        if (!RegrasCelularLivre.horaDeApagar(dumpsys("power"), SystemClock.elapsedRealtime() - livreDesde)) return
        if (RegrasCelularLivre.pedeAcesa(dumpsys("window", "windows"))) return
        // Só o grupo da tela do celular: as da central são de outro.
        PowerManager::class.java.getMethod("goToSleep", Long::class.java, Int::class.java, Int::class.java)
            .invoke(contexto.getSystemService(Context.POWER_SERVICE), SystemClock.uptimeMillis(), DORMIR_PELO_TEMPO, 0)
        println("Tela do celular apagada pelo tempo")
    }

    private fun celularAceso(): Boolean {
        val telas = Class.forName("android.hardware.display.DisplayManagerGlobal")
        val global = telas.getMethod("getInstance").invoke(null)
        val tela = telas.getMethod("getRealDisplay", Int::class.java).invoke(global, Display.DEFAULT_DISPLAY) as? Display
        return tela?.state == Display.STATE_ON
    }

    private fun dumpsys(vararg oQue: String) =
        ProcessBuilder("dumpsys", *oQue).redirectErrorStream(true).start().inputStream.use { it.readBytes().decodeToString() }

    /** O Android só devolve o aparelho quando o arquivo fecha, e ele não fecha no meio de uma leitura: por isso o prazo. */
    private class ToqueTomado(val aparelho: AparelhoDeToque, private val app: IBinder) {
        private val arquivo = Os.open(aparelho.caminho, OsConstants.O_RDONLY or OsConstants.O_NONBLOCK, 0)
        private val leitor = LeitorDeToque(aparelho)

        @Volatile
        private var parando = false

        @Volatile
        var vivo = true
            private set

        fun comecar() {
            try {
                tomar(arquivo)
            } catch (e: Exception) {
                vivo = false
                Os.close(arquivo)
                throw e
            }
            thread(name = "toque-da-central") {
                runCatching(::ler).onFailure { println("Toque da central: $it") }
                runCatching { leitor.cancelar()?.let(::mandar) }
                vivo = false
                runCatching { Os.close(arquivo) }
                // Se foi o cabo, o Xiaomi encerra este processo em meio segundo: quem devolve a frente é o app.
                val daPessoa = intencaoDaPessoa()
                avisar(PedidosAjudante.PERDIDO) {
                    writeInt(if (daPessoa == null) 0 else 1)
                    daPessoa?.writeToParcel(this, 0)
                }
            }
        }

        fun parar() {
            parando = true
        }

        private fun ler() {
            val lido = ByteBuffer.allocate(64 * EVENTO).order(ByteOrder.nativeOrder())
            val espera = StructPollfd().apply {
                fd = arquivo
                events = OsConstants.POLLIN.toShort()
            }
            while (!parando) {
                if (Os.poll(arrayOf(espera), PRAZO_MS) == 0) continue
                if (espera.revents.toInt() and OsConstants.POLLIN == 0) return
                lido.clear()
                val quantos = Os.read(arquivo, lido.array(), 0, lido.capacity())
                if (quantos <= 0) return
                for (i in 0 until quantos / EVENTO) {
                    // Depois da hora, que ocupa os primeiros 16: tipo, código e valor.
                    val em = i * EVENTO + 16
                    leitor.ler(lido.getShort(em).toInt(), lido.getShort(em + 2).toInt() and 0xFFFF, lido.getInt(em + 4))?.let(::mandar)
                }
            }
        }

        private fun mandar(ponto: PontoLido) = avisar(PedidosAjudante.PONTO) {
            writeInt(ponto.acao.ordinal)
            writeFloat(ponto.x)
            writeFloat(ponto.y)
        }

        private fun avisar(codigo: Int, dados: Parcel.() -> Unit) {
            val ida = Parcel.obtain()
            try {
                ida.dados()
                // Sem ninguém do outro lado, o toque se perderia.
                if (runCatching { app.transact(codigo, ida, null, IBinder.FLAG_ONEWAY) }.isFailure) parando = true
            } finally {
                ida.recycle()
            }
        }

        /** `EVIOCGRAB`. O pedido do Android que o aceita mudou de forma no 13. */
        private fun tomar(arquivo: FileDescriptor) {
            val pedido = Os::class.java.declaredMethods.first { it.name == "ioctlInt" }.apply { isAccessible = true }
            if (pedido.parameterCount == 2) {
                pedido.invoke(null, arquivo, EVIOCGRAB)
            } else {
                val um = pedido.parameterTypes[2].getConstructor(Int::class.java).newInstance(1)
                pedido.invoke(null, arquivo, EVIOCGRAB, um)
            }
        }

        private companion object {
            const val EVIOCGRAB = 0x40044590
            const val EVENTO = 24
            const val PRAZO_MS = 100
        }
    }

    private val injetor by lazy {
        val classe = runCatching { Class.forName("android.hardware.input.InputManagerGlobal") }
            .getOrElse { Class.forName("android.hardware.input.InputManager") }
        classe.getMethod("getInstance").invoke(null)!! to
            classe.getMethod("injectInputEvent", InputEvent::class.java, Int::class.java)
    }
    private val porNaTela by lazy { InputEvent::class.java.getMethod("setDisplayId", Int::class.java) }

    private fun injetar(evento: InputEvent, onde: VirtualDisplay? = virtual) {
        val tela = onde?.display?.displayId ?: return
        porNaTela.invoke(evento, tela)
        check(injetor.second.invoke(injetor.first, evento, 0) != false) { "o Android recusou o evento" }
    }

    private fun voltar() {
        val agora = SystemClock.uptimeMillis()
        for (acao in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) {
            injetar(
                KeyEvent(
                    agora, agora, acao, KeyEvent.KEYCODE_BACK, 0, 0, KeyCharacterMap.VIRTUAL_KEYBOARD, 0, 0,
                    InputDevice.SOURCE_KEYBOARD,
                ),
            )
        }
    }

    /** Num app, quem prepara o Bluetooth é o Android ao abri-lo; este processo não passa por ali. */
    private val bluetooth: BluetoothAdapter? by lazy {
        if (Build.VERSION.SDK_INT >= 33) Class.forName("android.app.ActivityThread").getMethod("initializeMainlineModules").invoke(null)
        BluetoothManager::class.java.getDeclaredConstructor(Context::class.java).apply { isAccessible = true }
            .newInstance(contexto).adapter
    }

    /**
     * Conecta só o que está ligado no aparelho: as chamadas, desligadas pela pessoa, continuam assim. A resposta diz que
     * o pedido saiu, e não que conectou.
     */
    @SuppressLint("MissingPermission") // A permissão é a do adb, e não a do app.
    private fun conectarSom(endereco: String, ligar: Boolean): Int {
        val radio = bluetooth ?: return PedidosAjudante.SOM_RECUSADO
        if (!radio.isEnabled) {
            if (!ligar) return PedidosAjudante.SOM_DESLIGADO
            @Suppress("DEPRECATION")
            return if (radio.enable()) PedidosAjudante.SOM_LIGANDO else PedidosAjudante.SOM_DESLIGADO
        }
        val aparelho = radio.getRemoteDevice(endereco)
        val pedido = if (Build.VERSION.SDK_INT >= 33) {
            BluetoothDevice::class.java.getMethod("connect").invoke(aparelho) == 0
        } else {
            // No 12 o pedido é do rádio, e a resposta já foi booleana.
            val feito = BluetoothAdapter::class.java.getMethod("connectAllEnabledProfiles", BluetoothDevice::class.java).invoke(radio, aparelho)
            feito == true || feito == 0
        }
        return if (pedido) PedidosAjudante.SOM_PEDIDO else PedidosAjudante.SOM_RECUSADO
    }

    @SuppressLint("MissingPermission") // A permissão é a do adb, e não a do app.
    private fun aparelhosDeSom(): List<AparelhoSom>? {
        val radio = bluetooth?.takeIf { it.isEnabled } ?: return null
        val conectado = BluetoothDevice::class.java.getMethod("isConnected")
        return radio.bondedDevices.filter { it.uuids.orEmpty().contains(RECEBE_SOM) }.map {
            AparelhoSom(it.address, it.alias ?: it.name ?: "Sem nome", conectado.invoke(it) == true)
        }
    }

    /** O Android confere se o pacote de quem pede é do mesmo uid: aqui, o do adb. */
    private class ComoAdb(base: Context) : ContextWrapper(base) {
        override fun getPackageName() = ADB
        override fun getOpPackageName() = ADB
        override fun getApplicationContext(): Context = this
        override fun getAttributionSource() =
            android.content.AttributionSource.Builder(Process.myUid()).setPackageName(ADB).build()
    }
}
