package br.painelcentral

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import kotlin.concurrent.thread

/** Conecta o som ao Bluetooth do carro. Só o ajudante pode pedir isso ao Android. Usar na thread principal. */
object SomDoCarro {
    private const val ENDERECO = "somDoCarro"
    private const val PASSO_MS = 1000L
    private const val PEDIDOS = "somPedidos"
    private const val FIRMOU = "somFirmou"
    private const val GUARDADA_EM = "somGuardadaEm"

    /** Reiniciar leva poucos segundos; depois disso, é outro cabo. */
    private const val VALIDADE_MS = 60_000L
    private val principal = Handler(Looper.getMainLooper())
    private val tentativas = TentativasSom()
    private var contexto: Context? = null
    private var pedindo = false
    private var pediu = false

    /** O que avisar na tela inicial; nulo quando não falta nada. */
    var situacao: SituacaoSom? = null
        private set

    /** A pessoa acabou de pedir, e o som ainda não veio. */
    val conectando get() = tentativas.conectando(SystemClock.elapsedRealtime())

    private val passo = object : Runnable {
        override fun run() {
            contexto?.let(::olhar)
            principal.postDelayed(this, PASSO_MS)
        }
    }

    /** Vive com o envio da imagem: segue tentando com outro app na frente do painel. */
    fun iniciar(contexto: Context) {
        this.contexto = contexto.applicationContext
        retomar(contexto)
        principal.removeCallbacks(passo)
        principal.post(passo)
    }

    /** O app vai se reiniciar com o cabo no lugar: quem desligou o som do carro não pode vê-lo voltar por isso. */
    @SuppressLint("ApplySharedPref") // O processo acaba em seguida.
    fun guardarConta(contexto: Context) {
        val conta = tentativas.conta
        preferencias(contexto).edit().putInt(PEDIDOS, conta.pedidos).putBoolean(FIRMOU, conta.firmou)
            .putLong(GUARDADA_EM, SystemClock.elapsedRealtime()).commit()
    }

    private fun retomar(contexto: Context) {
        val salvo = preferencias(contexto)
        if (!salvo.contains(GUARDADA_EM)) return
        val idade = SystemClock.elapsedRealtime() - salvo.getLong(GUARDADA_EM, 0)
        if (idade in 0..VALIDADE_MS) tentativas.retomar(ContaDoSom(salvo.getInt(PEDIDOS, 0), salvo.getBoolean(FIRMOU, false)))
        salvo.edit().remove(PEDIDOS).remove(FIRMOU).remove(GUARDADA_EM).apply()
    }

    fun parar() {
        principal.removeCallbacks(passo)
        contexto = null
        situacao = null
    }

    private fun olhar(contexto: Context) {
        val conexao = Central.conexoes
        if (!AnimacaoCarro.mostrando(conexao)) return
        val agora = SystemClock.elapsedRealtime()
        val temSom = Volume.temBluetooth(contexto)
        val carro = escolhido(contexto)
        val antes = situacao
        val radioLigado = Settings.Global.getInt(contexto.contentResolver, Settings.Global.BLUETOOTH_ON, 0) != 0
        if (tentativas.passo(agora, conexao, temSom, carro != null, Ajudante.vivo, radioLigado)) {
            pedir(carro!!, ligar = tentativas.podeLigar)
        }
        situacao = tentativas.situacao(agora, carro != null, Ajudante.vivo)
        if (temSom && pediu) Registro.anotar("Som do carro: conectado")
        if (temSom) pediu = false
        if (situacao == SituacaoSom.NAO_CONECTOU && antes != situacao) Registro.anotar("Som do carro: não conectou")
    }

    fun escolhido(contexto: Context): String? = preferencias(contexto).getString(ENDERECO, null)

    fun escolher(contexto: Context, endereco: String) {
        preferencias(contexto).edit().putString(ENDERECO, endereco).apply()
        conectar(contexto)
    }

    /** A pessoa pediu: vale mesmo depois de as tentativas acabarem. */
    fun conectar(contexto: Context) {
        val carro = escolhido(contexto) ?: return
        val agora = SystemClock.elapsedRealtime()
        tentativas.tocou(agora)
        situacao = tentativas.situacao(agora, true, Ajudante.vivo)
        pedir(carro, ligar = true)
    }

    /** O Android pode demorar a responder: nunca na thread da tela. */
    private fun pedir(endereco: String, ligar: Boolean) {
        if (pedindo) return
        pedindo = true
        pediu = true
        Registro.anotar("Som do carro: conexão pedida")
        thread(name = "som-do-carro") {
            val resposta = Ajudante.conectarSom(endereco, ligar)
            principal.post {
                pedindo = false
                when (resposta) {
                    PedidosAjudante.SOM_PEDIDO -> Unit
                    PedidosAjudante.SOM_LIGANDO -> {
                        Registro.anotar("Som do carro: ligando o Bluetooth do celular")
                        tentativas.ligando(SystemClock.elapsedRealtime())
                    }
                    PedidosAjudante.SOM_DESLIGADO -> Registro.anotar("Som do carro: Bluetooth do celular desligado")
                    else -> Registro.anotar("Som do carro: o Android não aceitou o pedido")
                }
            }
        }
    }

    private fun preferencias(contexto: Context) = contexto.getSharedPreferences("ajustes", Context.MODE_PRIVATE)
}
