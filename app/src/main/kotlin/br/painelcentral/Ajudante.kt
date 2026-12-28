package br.painelcentral

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.Binder
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.Parcel
import android.os.ParcelFileDescriptor
import android.os.Process
import android.os.SystemClock
import android.view.MotionEvent
import android.view.Surface
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock

/** Lado do app na conversa com o [ProcessoAjudante]. Sem ele ligado, nada aqui faz efeito. */
object Ajudante {
    private const val ESPERA_MS = 1500L
    private const val ESPERA_VEZ_MS = 2000L
    private val umPorVez = ReentrantLock()

    @Volatile
    private var ligacao: IBinder? = null

    /** Segura a tela virtual: se o app morrer, o ajudante a solta. */
    private val ficha = Binder()

    /** Quem se apresentou saiu de uma versão anterior do app. */
    @Volatile
    private var antigo = false

    fun recusar() {
        antigo = true
    }

    val vivo get() = ligacao?.isBinderAlive == true

    fun receber(nova: IBinder) {
        // Sem pedir o aviso, o Android segue dizendo que está vivo um processo que já morreu.
        try {
            nova.linkToDeath({ if (ligacao === nova) ligacao = null }, 0)
            ligacao = nova
        } catch (_: android.os.RemoteException) {
            // Morreu antes de chegar.
        }
    }

    /** Pede ao ajudante que se apresente; se estiver parado, tenta ligá-lo. Fora da thread da tela. */
    fun procurar(contexto: Context, pedirAutorizacao: Boolean = false): Boolean {
        if (vivo || Build.VERSION.SDK_INT < 31) return vivo
        // Outra tentativa pode estar esperando a pessoa responder: a central não espera junto.
        if (!umPorVez.tryLock(ESPERA_VEZ_MS, TimeUnit.MILLISECONDS)) return vivo
        try {
            return procurarAgora(contexto, pedirAutorizacao)
        } finally {
            umPorVez.unlock()
        }
    }

    /** Espera quem já está sendo ligado, sem tentar ligar: para quem não pode demorar. */
    fun esperarVivo(ms: Long): Boolean {
        val limite = SystemClock.elapsedRealtime() + ms
        while (!vivo && SystemClock.elapsedRealtime() < limite) SystemClock.sleep(20)
        return vivo
    }

    private fun procurarAgora(contexto: Context, pedirAutorizacao: Boolean): Boolean {
        if (vivo) return true
        antigo = false
        try {
            Socket().use { it.connect(InetSocketAddress(InetAddress.getLoopbackAddress(), PedidosAjudante.PORTA), 300) }
        } catch (_: IOException) {
            if (!Religador.ligar(contexto, pedirAutorizacao)) return vivo
        }
        esperar()
        if (!vivo && antigo) {
            Registro.anotar("Ajudante de outra versão: trocando")
            // Ligar um novo encerra o antigo.
            antigo = false
            if (Religador.ligar(contexto, pedirAutorizacao)) esperar()
        }
        return vivo
    }

    private fun esperar() {
        val limite = SystemClock.elapsedRealtime() + ESPERA_MS
        while (!vivo && !antigo && SystemClock.elapsedRealtime() < limite) SystemClock.sleep(20)
    }

    /** Cria ou atualiza a tela virtual, que desenha em [superficie]. Devolve o número dela, ou nulo se não deu. */
    fun tela(largura: Int, altura: Int, densidade: Int, superficie: Surface?): Int? = chamar(PedidosAjudante.TELA) {
        writeStrongBinder(ficha)
        medidas(largura, altura, densidade, superficie)
    }

    /** Cria ou atualiza a tela do mapa, dentro do painel. Sem [superficie], ela só para de desenhar, com o app aberto. */
    fun mapa(largura: Int, altura: Int, densidade: Int, superficie: Surface?): Int? = chamar(PedidosAjudante.MAPA) {
        medidas(largura, altura, densidade, superficie)
    }?.takeIf { it >= 0 }

    /** Tira o app da janelinha antes de abri-lo na central. Verdadeiro se ele estava numa. */
    fun tirarDaJanelinha(pacote: String) = chamar(PedidosAjudante.JANELINHA) { writeString(pacote) } == 1

    /** Passa para a tela do celular o que o Telefone, de nome [pacote], tiver aberto na central. */
    fun tirarTelefone(pacote: String, emChamada: Boolean) = avisar(PedidosAjudante.TIRAR_TELEFONE) {
        writeString(pacote)
        writeInt(if (emChamada) 1 else 0)
    }

    /** Se há um app na tela do mapa; nulo quando não deu para saber. Fora da thread da tela. */
    fun mapaComApp(): Boolean? = chamar(PedidosAjudante.MAPA_COM_APP) {}?.let { it == 1 }

    /** Nome do contato que tem este número, se houver. Fora da thread da tela. */
    fun nome(numero: String): String? = pedir(PedidosAjudante.NOME, { writeString(numero) }) { readString() }

    /** Pede ao Android que conecte o som; com [ligar], liga antes o Bluetooth do celular. Fora da thread da tela. */
    fun conectarSom(endereco: String, ligar: Boolean): Int? = chamar(PedidosAjudante.CONECTAR_SOM) {
        writeString(endereco)
        writeInt(if (ligar) 1 else 0)
    }

    /** Os pareados que recebem som; nulo quando não deu para ler. Fora da thread da tela. */
    fun aparelhosDeSom(): List<AparelhoSom>? = pedir(PedidosAjudante.APARELHOS_DE_SOM, {}) {
        val quantos = readInt()
        if (quantos < 0) null else List(quantos) { AparelhoSom(readString().orEmpty(), readString().orEmpty(), readInt() != 0) }
    }

    /** Tira ou devolve os botões do Android: com a câmera aberta no celular, é por eles que se sai dela. */
    fun travarBotoes(travar: Boolean) = avisar(PedidosAjudante.TRAVAR_BOTOES) { writeInt(if (travar) 1 else 0) }

    /** Pacote do app na frente na tela do celular. Fora da thread da tela. */
    fun naFrenteNoCelular(): String? = pedir(PedidosAjudante.NA_FRENTE, {}) { readString() }

    /** Liga ou desliga o acesso do painel às notificações; falso se o Android não aceitou. Fora da thread da tela. */
    fun acessoMensagens(ligar: Boolean) = chamar(PedidosAjudante.ACESSO_MENSAGENS) { writeInt(if (ligar) 1 else 0) } == 1

    /** Áudios que o WhatsApp baixou há pouco. Fora da thread da tela. */
    fun audios(): List<ArquivoZap>? = pedir(PedidosAjudante.AUDIOS, {}) { List(readInt()) { ArquivoZap(readString()!!, readLong()) } }

    fun abrirAudio(caminho: String): ParcelFileDescriptor? =
        pedir(PedidosAjudante.ABRIR_AUDIO, { writeString(caminho) }) { if (readInt() == 1) readFileDescriptor() else null }

    private fun Parcel.medidas(largura: Int, altura: Int, densidade: Int, superficie: Surface?) {
        writeInt(largura)
        writeInt(altura)
        writeInt(densidade)
        writeInt(if (superficie == null) 0 else 1)
        superficie?.writeToParcel(this, 0)
    }

    fun tocar(evento: MotionEvent, noMapa: Boolean = false) = avisar(PedidosAjudante.TOCAR) {
        writeInt(if (noMapa) 1 else 0)
        evento.writeToParcel(this, 0)
    }

    /** Verdadeiro se o toque da central passou a vir só por [app], sem cair no celular. Fora da thread da tela: demora. */
    fun tomarToque(app: IBinder) = chamar(PedidosAjudante.TOMAR_TOQUE) { writeStrongBinder(app) } == 1

    /** Se o aparelho tomado deixou de ser o único de toque, o ajudante o solta, e a trava volta. Fora da thread da tela. */
    fun conferirToque() = chamar(PedidosAjudante.CONFERIR_TOQUE) {}

    fun voltar() = avisar(PedidosAjudante.VOLTAR) {}

    private var refezEm: Long? = null

    /** O mesmo que tirar e recolocar o cabo, no máximo uma vez por minuto. O ajudante morre junto e é religado na volta. */
    fun refazerCabo() {
        val agora = SystemClock.elapsedRealtime()
        if (!vivo || !RegrasCabo.podeReiniciar(refezEm, agora)) return
        refezEm = agora
        Registro.anotar("Refazendo a conexão do cabo")
        avisar(PedidosAjudante.REFAZER_CABO) {}
    }

    /** O botão de volta está à mostra; quem o desenha é o ajudante, e quem trata o toque nele é a [CamadaToque]. */
    @Volatile
    var comSaida = false
        private set

    /**
     * Mostra ou tira o botão de volta ao painel. Os ajustes do Android escondem os botões de qualquer app, menos os
     * de quem tem a permissão do adb.
     */
    fun saida(mostrar: Boolean) {
        if (comSaida == mostrar) return
        comSaida = mostrar
        avisar(PedidosAjudante.SAIDA) { writeInt(if (mostrar) 1 else 0) }
    }

    fun soltar() {
        comSaida = false
        chamar(PedidosAjudante.SOLTAR) { writeInt(if (Reinicio.emCurso || Central.virtual != null) 1 else 0) }
    }

    private fun chamar(codigo: Int, dados: Parcel.() -> Unit): Int? =
        pedir(codigo, dados) { if (dataAvail() > 0) readInt() else null }

    private fun <T> pedir(codigo: Int, dados: Parcel.() -> Unit, ler: Parcel.() -> T?): T? {
        val destino = ligacao ?: return null
        val ida = Parcel.obtain()
        val volta = Parcel.obtain()
        return try {
            ida.dados()
            destino.transact(codigo, ida, volta, 0)
            volta.readException()
            volta.ler()
        } catch (e: Exception) {
            Registro.anotar("Ajudante não atendeu: $e")
            null
        } finally {
            ida.recycle()
            volta.recycle()
        }
    }

    /** Sem esperar resposta: o toque não pode travar a tela. */
    private fun avisar(codigo: Int, dados: Parcel.() -> Unit) {
        val destino = ligacao ?: return
        val ida = Parcel.obtain()
        try {
            ida.dados()
            destino.transact(codigo, ida, null, IBinder.FLAG_ONEWAY)
        } catch (_: android.os.RemoteException) {
            // Morreu agora: quem mostra a imagem percebe e avisa.
        } finally {
            ida.recycle()
        }
    }
}

/** Por onde o ajudante entrega a ligação. O manifesto exige permissão que só o adb tem, e o uid é conferido de novo. */
class PortaAjudante : ContentProvider() {
    override fun onCreate() = true

    override fun call(metodo: String, argumento: String?, extras: Bundle?): Bundle? {
        if (Binder.getCallingUid() != Process.SHELL_UID) throw SecurityException("só o ajudante")
        if (metodo == PedidosAjudante.APRESENTAR) {
            val desteApp = extras?.getString(PedidosAjudante.ORIGEM) == context?.packageCodePath
            extras?.getBinder(PedidosAjudante.LIGACAO)?.let { if (desteApp) Ajudante.receber(it) else Ajudante.recusar() }
        }
        return null
    }

    override fun query(uri: Uri, c: Array<String>?, s: String?, a: Array<String>?, o: String?): Cursor? = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, valores: ContentValues?): Uri? = null
    override fun delete(uri: Uri, s: String?, a: Array<String>?) = 0
    override fun update(uri: Uri, valores: ContentValues?, s: String?, a: Array<String>?) = 0
}
