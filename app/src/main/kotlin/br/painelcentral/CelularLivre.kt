package br.painelcentral

import android.content.Context
import android.content.Intent
import android.hardware.display.DisplayManager
import android.hardware.input.InputManager
import android.os.Binder
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Parcel
import android.os.Process
import android.os.SystemClock
import android.view.InputDevice
import kotlin.concurrent.thread

/**
 * Com o ajudante lendo o toque da central direto do aparelho dela, o celular não precisa mais da trava e serve para
 * qualquer app. Usar só na thread principal, menos a leitura de [livre].
 */
object CelularLivre {
    @Volatile
    var livre = false
        private set

    /** Chamado quando [livre] muda com a imagem na central. */
    var aoMudar: (() -> Unit)? = null

    /** Para a tela do painel no celular, que sai da frente. */
    var aoLiberar: (() -> Unit)? = null

    private val principal = Handler(Looper.getMainLooper())
    private var tentando = false
    private var tentouEm = 0L
    private var avisou = false

    /** Muda a cada tentativa e ao parar: o que vier da anterior não vale. */
    private var vez = 0

    /** Os aparelhos externos que havia quando o ajudante conferiu pela última vez. */
    private var conferidos = emptySet<Int>()

    /** Chamar de tempos em tempos com a tela virtual, de número [tela], pronta. */
    fun tentar(contexto: Context, tela: Int) {
        val agora = SystemClock.elapsedRealtime()
        val externos = externos(contexto)
        if (livre && externos != conferidos) {
            // A central pode ter se registrado de novo: o toque do aparelho novo cairia no app da pessoa.
            conferidos = externos
            thread(name = "conferir-toque") { Ajudante.conferirToque() }
        }
        // Com o dedo na central, o gesto ficaria pela metade no celular.
        if (livre || tentando || CamadaToque.tocando || agora - tentouEm < RegrasCelularLivre.TENTAR_MS || externos.isEmpty()) return
        conferidos = externos
        tentando = true
        tentouEm = agora
        val esta = ++vez
        thread(name = "tomar-toque") {
            val tomou = Ajudante.tomarToque(Ouvinte(esta, contexto.applicationContext, tela))
            principal.post {
                if (esta != vez) return@post
                tentando = false
                if (tomou) {
                    mudar(true)
                    aoLiberar?.invoke()
                } else if (!avisou) {
                    avisou = true
                    Registro.anotar("Celular preso ao painel: o toque da central não pôde ser separado")
                }
            }
        }
    }

    /** A imagem acabou, e com ela a tela virtual: quem solta o aparelho é o ajudante. */
    fun parar() {
        vez++
        tentando = false
        avisou = false
        tentouEm = 0
        livre = false
    }

    private fun mudar(novo: Boolean) {
        if (livre == novo) return
        livre = novo
        Registro.anotar(if (novo) "Celular livre: o toque da central vai só para o painel" else "O toque da central voltou a passar pelo celular")
        CamadaToque.cancelar()
        aoMudar?.invoke()
    }

    /** Se a tela virtual não acabar, não foi o cabo, e o app da pessoa segue onde está. */
    private fun esperarTelaAcabar(contexto: Context, daPessoa: Intent, tela: Int, desde: Long) {
        if (contexto.getSystemService(DisplayManager::class.java).getDisplay(tela) == null) {
            principal.postDelayed({ devolverFrente(contexto, daPessoa) }, RegrasCelularLivre.APPS_CAIREM_MS)
        } else if (SystemClock.elapsedRealtime() - desde < RegrasCelularLivre.TELA_ACABAR_MS) {
            principal.postDelayed({ esperarTelaAcabar(contexto, daPessoa, tela, desde) }, 50)
        }
    }

    private fun devolverFrente(contexto: Context, daPessoa: Intent) {
        if (!RegrasCelularLivre.appDevolve(Central.conectada, Ajudante.vivo)) return
        // A tarefa já existe: o Android só a traz para a frente.
        runCatching { contexto.startActivity(daPessoa.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onSuccess { Registro.anotar("Cabo fora: celular de volta ao app que a pessoa usava") }
            .onFailure { Registro.anotar("Cabo fora: o app da pessoa não voltou (${it.javaClass.simpleName})") }
    }

    /**
     * Poupa o ajudante de perguntar ao Android à toa. Não exige tela de toque: conforme o que o aparelho declara, o
     * Android o trata como mouse ou caneta.
     */
    private fun externos(contexto: Context): Set<Int> {
        if (Build.VERSION.SDK_INT < 31) return emptySet()
        val aparelhos = contexto.getSystemService(InputManager::class.java)
        return aparelhos.inputDeviceIds.filter { n ->
            aparelhos.getInputDevice(n)?.let { it.isExternal && it.sources and InputDevice.SOURCE_CLASS_POINTER != 0 } == true
        }.toSet()
    }

    /** Por onde o ajudante entrega cada ponto. */
    private class Ouvinte(private val esta: Int, private val contexto: Context, private val tela: Int) : Binder() {
        override fun onTransact(codigo: Int, dados: Parcel, resposta: Parcel?, flags: Int): Boolean {
            if (codigo != PedidosAjudante.PONTO && codigo != PedidosAjudante.PERDIDO) return super.onTransact(codigo, dados, resposta, flags)
            if (getCallingUid() != Process.SHELL_UID) throw SecurityException("só o ajudante")
            if (codigo == PedidosAjudante.PERDIDO) {
                val daPessoa = if (dados.readInt() == 1) Intent.CREATOR.createFromParcel(dados) else null
                principal.post {
                    if (daPessoa != null) esperarTelaAcabar(contexto, daPessoa, tela, SystemClock.elapsedRealtime())
                    // Pode chegar antes da resposta de quem tomou: ela não vale mais.
                    if (esta != vez) return@post
                    vez++
                    tentando = false
                    mudar(false)
                }
                return true
            }
            val acao = AcaoDoDedo.entries[dados.readInt()]
            val x = dados.readFloat()
            val y = dados.readFloat()
            principal.post {
                val pedido = Central.virtual
                if (esta != vez || pedido == null) return@post
                val (parteX, parteY) = RegrasCelularLivre.girar(x, y, TelaPainel.giro)
                CamadaToque.daCentral(acao, parteX, parteY, pedido)
            }
            return true
        }
    }
}
