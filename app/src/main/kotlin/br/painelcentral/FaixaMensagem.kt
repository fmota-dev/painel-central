package br.painelcentral

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.PixelFormat
import android.graphics.Point
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Display
import android.view.Gravity
import android.view.WindowManager
import kotlin.concurrent.thread

/**
 * Aviso de mensagem e, tocado, o cartão com ela, sobre o que estiver na tela da central. [aoMudar] pede uma nova
 * [atualizar]. Usar só na thread principal.
 */
class FaixaMensagem(private val contexto: Context, private val tela: Display, private val aoMudar: () -> Unit) : AcoesMensagem {
    private val janelas = contexto.getSystemService(WindowManager::class.java)
    private val principal = Handler(Looper.getMainLooper())
    private val velocidade = Velocidade(contexto)
    private var gps = false
    private val audio = AudioMensagem(contexto) {
        usado = SystemClock.uptimeMillis()
        aoMudar()
    }
    private var janela: QuadroDeToque? = null
    private var montagem: CenaMensagem? = null
    private val pecas = PecasMensagem(contexto, this)
    private var usado = 0L
    private var avisarAte = 0L

    /** A conversa cujo nome a pessoa pediu para ver neste aviso: o próximo começa oculto. */
    private var revelada: String? = null

    /** Chegou mensagem com o cartão aberto: o aviso dela espera ele fechar. */
    private var avisarDepois = false
    private var foto: Bitmap? = null
    private var semFoto: Marca? = null

    /** Onde o aviso começa, em pontos da tela; nulo sem ele. */
    var topo: Int? = null
        private set

    fun avisar() {
        revelada = null
        avisarAte = SystemClock.uptimeMillis() + RegrasMensagens.AVISO_MS
        avisarDepois = Mensagens.aberta != null
    }

    private fun avisarGuardado() {
        if (avisarDepois && Mensagens.pendentes.isNotEmpty()) avisar()
        avisarDepois = false
    }

    /** O nome ou a mensagem vai aparecer: decidido antes de aparecer, para a cópia do diagnóstico parar a tempo. */
    val vaiAparecer
        get() = Mensagens.aberta != null || (Mensagens.pendentes.isNotEmpty() && SystemClock.uptimeMillis() < avisarAte)

    /** Sem [chave], a do aviso. */
    fun abrir(chave: String? = null) {
        if (Mensagens.abrir(chave) == null) return
        pecas.outraConversa()
        revelada = null
        audio.parar()
        foto = null
        semFoto = null
        usado = SystemClock.uptimeMillis()
        aoMudar()
    }

    override fun abrirDoAviso() = abrir()

    override fun alternarNome(chave: String) {
        revelada = if (revelada == chave) null else chave
        // Quem pediu o nome ganha tempo para ler e decidir.
        avisarAte = SystemClock.uptimeMillis() + RegrasMensagens.AVISO_MS
        aoMudar()
    }

    override fun fecharAviso() {
        avisarAte = 0
        aoMudar()
    }

    override fun responder(frase: String) {
        Mensagens.responder(frase)
        aoMudar()
    }

    override fun cancelar() {
        Mensagens.cancelar()
        aoMudar()
    }

    override fun verFoto(mensagem: Mensagem) = carregar(mensagem)

    override fun fecharFoto() {
        foto = null
        aoMudar()
    }

    override fun ouvir(mensagem: Mensagem) = audio.alternar(mensagem)

    override fun fecharCartao() {
        largar()
        Mensagens.fechar()
        avisarGuardado()
        aoMudar()
    }

    private fun largar() {
        audio.parar()
        foto = null
        semFoto = null
        if (gps) velocidade.desligar()
        gps = false
    }

    fun atualizar(dividida: Boolean) {
        val agora = SystemClock.uptimeMillis()
        val parado = Mensagens.pendente == null && !audio.ocupado
        if (Mensagens.aberta != null && parado && agora - usado >= RegrasMensagens.CARTAO_MS) {
            largar()
            Mensagens.devolver()
            avisarGuardado()
        }
        if (!vaiAparecer) return esconder()
        val cartao = Mensagens.aberta
        revelada = RegrasMensagens.segueRevelada(revelada, cartao?.chave ?: Mensagens.pendentes.first().chave)
        val comFoto = cartao?.mensagens?.any { it.foto != null } == true
        if (comFoto && !gps) velocidade.ligar()
        if (!comFoto && gps) velocidade.desligar()
        gps = comFoto
        val podeFoto = comFoto && RegrasMensagens.podeVerFoto(velocidade.kmh)
        if (!podeFoto) foto = null
        val nova = CenaMensagem(
            cartao?.chave ?: Mensagens.pendentes.first().chave, cartao?.nome ?: Mensagens.pendentes.first().nome, cartao, dividida, TemaAtual.cores, Mensagens.pendente?.frase,
            Mensagens.resposta?.texto, cartao != null && Mensagens.podeResponder(), audio.marca to audio.estado, podeFoto, foto, semFoto, revelada,
        )
        if (nova != montagem) montar(nova)
    }

    fun esconder() {
        if (Mensagens.aberta == null) largar()
        janela?.let { runCatching { janelas.removeViewImmediate(it) } }
        janela = null
        montagem = null
        revelada = null
        topo = null
    }

    /** Ligação ou tela do Android por cima: o cartão sai, com a resposta que não saiu, e a mensagem volta a esperar. */
    fun sair() {
        if (Mensagens.aberta != null) {
            largar()
            Mensagens.devolver()
            avisarDepois = false
        }
        if (Mensagens.pendentes.isNotEmpty()) avisar()
        esconder()
    }

    private fun montar(nova: CenaMensagem) {
        val real = Point()
        @Suppress("DEPRECATION")
        tela.getRealSize(real)
        val d = Desenho(contexto, nova.tema, real.x, real.y, RegrasMedidas.ALTURA_CHEIA)
        val quadro = janela ?: QuadroDeToque(contexto) {
            usado = SystemClock.uptimeMillis()
            Mensagens.tocado()
        }
        val lugar = pecas.montar(d, quadro, nova)
        val medidas = WindowManager.LayoutParams(
            d.px(lugar.w), d.px(lugar.h), RegrasCelularLivre.tipoDeJanela(tela.displayId),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.LEFT
            x = d.px(lugar.x)
            y = d.px(lugar.y)
            if (Build.VERSION.SDK_INT >= 30) fitInsetsTypes = 0
        }
        try {
            if (janela == null) janelas.addView(quadro, medidas) else janelas.updateViewLayout(quadro, medidas)
        } catch (_: RuntimeException) {
            return
        }
        if (nova.trocouBotoes(montagem)) quadro.botoesDesde = SystemClock.uptimeMillis()
        janela = quadro
        montagem = nova
        topo = if (nova.cartao == null) medidas.y else null
    }

    private fun carregar(mensagem: Mensagem) {
        val endereco = mensagem.foto ?: return
        val chave = Mensagens.aberta?.chave
        thread(name = "mensagem-foto") {
            val lida = runCatching { ler(Uri.parse(endereco)) }.getOrNull()
            principal.post {
                if (Mensagens.aberta?.chave != chave) return@post
                // Aberta só se o carro ainda está parado: quem decide é [atualizar].
                if (lida == null) semFoto = mensagem.marca else foto = lida
                aoMudar()
            }
        }
    }

    private fun ler(endereco: Uri): Bitmap? {
        val dados = contexto.contentResolver
        val medidas = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        dados.openInputStream(endereco)?.use { BitmapFactory.decodeStream(it, null, medidas) }
        var menor = 1
        while (maxOf(medidas.outWidth, medidas.outHeight) / menor > 1600) menor *= 2
        return dados.openInputStream(endereco)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = menor })
        }
    }
}
