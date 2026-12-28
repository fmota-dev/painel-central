package br.painelcentral

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.SystemClock
import android.view.Gravity
import android.widget.FrameLayout

/** A lista e o cartão de mensagem na tela do celular, na proporção da central e com conversas inventadas. */
@SuppressLint("ViewConstructor")
class VistaSimulacao(contexto: Context, private val tema: Tema, largura: Int, altura: Int, fechar: () -> Unit) : FrameLayout(contexto), AcoesMensagem {
    private val w = minOf(largura, altura * 1000 / RegrasMedidas.ALTURA_CHEIA)
    private val h = w * RegrasMedidas.ALTURA_CHEIA / 1000
    private val d = Desenho(contexto, tema, w, h, RegrasMedidas.ALTURA_CHEIA)
    private val simulacao = Simulacao(System.currentTimeMillis(), SystemClock.uptimeMillis())
    private val pecas = PecasMensagem(contexto, this)
    private val lista = VistaMensagens(d, RegrasMedidas.ALTURA_CHEIA, ::abrir, fechar, "Simulação")
    private val quadro = QuadroDeToque(contexto) { simulacao.tocado(SystemClock.uptimeMillis()) }
    private var cena: CenaMensagem? = null

    private val aCadaMeioSegundo = object : Runnable {
        override fun run() {
            atualizar()
            postDelayed(this, 500)
        }
    }

    init {
        setBackgroundColor(Color.BLACK)
        val central = FrameLayout(contexto).apply {
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(tema.topo, tema.base))
            addView(lista, LayoutParams(-1, -1))
            addView(quadro, LayoutParams(0, 0))
        }
        addView(central, LayoutParams(w, h, Gravity.CENTER))
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        aCadaMeioSegundo.run()
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(aCadaMeioSegundo)
        super.onDetachedFromWindow()
    }

    private fun atualizar() {
        simulacao.passo(SystemClock.uptimeMillis())
        lista.atualizar(simulacao.lista)
        val cartao = simulacao.aberta
        val conversa = cartao ?: simulacao.noAviso
        quadro.visivel(conversa != null)
        if (conversa == null) {
            cena = null
            return
        }
        val nova = CenaMensagem(
            conversa.chave, conversa.nome, cartao, dividida = false, tema, simulacao.enviando, simulacao.resposta, responde = true,
            audio = null to AudioMensagem.Estado.PARADO, parado = true, foto = null, semFoto = null, revelada = simulacao.revelada,
        )
        if (nova == cena) return
        val lugar = pecas.montar(d, quadro, nova)
        quadro.layoutParams = LayoutParams(d.px(lugar.w), d.px(lugar.h)).apply {
            leftMargin = d.px(lugar.x)
            topMargin = d.px(lugar.y)
        }
        if (nova.trocouBotoes(cena)) quadro.botoesDesde = SystemClock.uptimeMillis()
        cena = nova
    }

    private fun fazer(o: (agora: Long) -> Unit) {
        o(SystemClock.uptimeMillis())
        atualizar()
    }

    private fun abrir(chave: String?) {
        pecas.outraConversa()
        fazer { simulacao.abrir(chave, it) }
    }

    override fun abrirDoAviso() = abrir(null)
    override fun alternarNome(chave: String) = fazer { simulacao.alternarNome(chave, it) }
    override fun fecharAviso() = fazer { simulacao.fecharAviso() }
    override fun fecharCartao() = fazer { simulacao.fechar() }
    override fun responder(frase: String) = fazer { simulacao.responder(frase, it) }
    override fun cancelar() = fazer { simulacao.cancelar() }

    // As conversas inventadas não têm arquivo: estes botões não aparecem nelas.
    override fun verFoto(mensagem: Mensagem) = Unit
    override fun fecharFoto() = Unit
    override fun ouvir(mensagem: Mensagem) = Unit
}
