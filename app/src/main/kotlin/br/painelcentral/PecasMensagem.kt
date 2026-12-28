package br.painelcentral

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView

/** Tudo o que muda o desenho do aviso e do cartão: igual, nada se redesenha, e nenhuma imagem a mais vai para a central. */
data class CenaMensagem(
    val chave: String, val nome: String, val cartao: Conversa?, val dividida: Boolean, val tema: Tema, val enviando: String?,
    val resposta: String?, val responde: Boolean, val audio: Pair<Marca?, AudioMensagem.Estado>, val parado: Boolean,
    val foto: Bitmap?, val semFoto: Marca?, val revelada: String?,
) {
    /** Trocados os botões de lugar, o dedo que já descia não vale; "Cancelar" precisa valer na hora. */
    fun trocouBotoes(antes: CenaMensagem?) = antes == null || antes.chave != chave || (antes.cartao == null) != (cartao == null) ||
        antes.dividida != dividida || (antes.enviando != null && enviando == null)
}

/** O que os botões do aviso e do cartão fazem: na central, de verdade; na simulação, sem sair dela. */
interface AcoesMensagem {
    fun abrirDoAviso()
    fun alternarNome(chave: String)
    fun fecharAviso()
    fun fecharCartao()
    fun responder(frase: String)
    fun cancelar()
    fun verFoto(mensagem: Mensagem)
    fun fecharFoto()
    fun ouvir(mensagem: Mensagem)
}

/** Desenho do aviso e do cartão de mensagem, o mesmo na central e na simulação. */
class PecasMensagem(private val contexto: Context, private val acoes: AcoesMensagem) {
    /** O cartão que vai abrir não herda a rolagem do anterior. */
    fun outraConversa() {
        rolagem = null
    }

    /** Refaz [quadro] e devolve o lugar dele na tela. */
    fun montar(d: Desenho, quadro: FrameLayout, nova: CenaMensagem): Caixa {
        quadro.removeAllViews()
        quadro.background = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(nova.tema.topo, nova.tema.base),
        ).apply {
            cornerRadius = d.px(18).toFloat()
            setStroke(d.px(2), nova.tema.destaque)
        }
        val lugar = RegrasMensagens.lugar(cartao = nova.cartao != null, nova.dividida)
        if (nova.cartao == null) aviso(d, quadro, nova, lugar) else cartao(d, quadro, nova, nova.cartao, lugar)
        return lugar
    }

    private fun por(d: Desenho, quadro: FrameLayout, peca: android.view.View, onde: Caixa) = quadro.addView(
        peca,
        FrameLayout.LayoutParams(d.px(onde.w), d.px(onde.h)).apply {
            leftMargin = d.px(onde.x)
            topMargin = d.px(onde.y)
        },
    )

    private fun aviso(d: Desenho, quadro: FrameLayout, nova: CenaMensagem, lugar: Caixa) {
        val (lugarOlho, lugarFechar) = RegrasMensagens.botoesDoAviso(nova.dividida)
        val largura = lugarOlho.x - 4
        val visivel = nova.revelada == nova.chave
        val area = LinearLayout(contexto).apply {
            gravity = Gravity.CENTER_VERTICAL
            background = d.toque(Color.TRANSPARENT, 16)
            setPadding(d.px(16), 0, 0, 0)
            contentDescription = "Ver mensagem"
            addView(d.icone(R.drawable.mensagem, null, 44, 44, d.tema.destaque), LinearLayout.LayoutParams(d.px(44), d.px(44)))
            addView(
                LinearLayout(contexto).apply {
                    orientation = LinearLayout.VERTICAL
                    addView(d.texto(if (nova.dividida) 26 else 30, 600).apply {
                        text = RegrasMensagens.noAviso(nova.chave, nova.nome, nova.revelada)
                        maxLines = if (nova.dividida) 2 else 1
                    })
                    addView(d.texto(21, 500, d.tema.apoio).apply { text = "Toque para ver" })
                },
                LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = d.px(16) },
            )
            setOnClickListener { acoes.abrirDoAviso() }
        }
        por(d, quadro, area, Caixa(0, 0, largura, lugar.h))
        val descricao = if (visivel) "Ocultar quem mandou" else "Mostrar quem mandou"
        val olho = d.botao(if (visivel) R.drawable.olho_fechado else R.drawable.olho, descricao, 44, lugarOlho.h) { acoes.alternarNome(nova.chave) }
        por(d, quadro, olho, lugarOlho)
        val depois = d.botaoTexto("Fechar") { acoes.fecharAviso() }
        d.letra(depois, 21f)
        por(d, quadro, depois, lugarFechar)
    }

    private fun cartao(d: Desenho, quadro: FrameLayout, nova: CenaMensagem, conversa: Conversa, lugar: Caixa) {
        por(d, quadro, d.texto(30, 600).apply { text = conversa.nome }, Caixa(20, 10, lugar.w - 160, 64))
        por(d, quadro, d.botaoTexto("Fechar") { acoes.fecharCartao() }, Caixa(lugar.w - 132, 10, 120, 64))
        val pe = RegrasMensagens.botoes(nova.dividida)
        val miolo = Caixa(12, 84, lugar.w - 24, pe.first().y - 96)
        val aberta = nova.foto
        if (aberta != null) {
            por(d, quadro, ImageView(contexto).apply {
                setImageBitmap(aberta)
                scaleType = ImageView.ScaleType.FIT_CENTER
                contentDescription = "Fechar a foto"
                setOnClickListener { acoes.fecharFoto() }
            }, miolo)
        } else {
            por(d, quadro, mensagens(d, nova, conversa).also { posicionar(it, conversa) }, miolo)
        }
        responder(d, quadro, nova, conversa, pe)
    }

    /** A conversa inteira começa pela mais nova; refeita por outro motivo, fica onde a pessoa a deixou. */
    private fun posicionar(nova: ScrollView, conversa: Conversa) {
        val antes = rolagem?.takeIf { quantasNaRolagem == conversa.mensagens.size }?.scrollY
        rolagem = nova
        quantasNaRolagem = conversa.mensagens.size
        if (antes == null && !conversa.inteira) return
        nova.viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                nova.viewTreeObserver.removeOnPreDrawListener(this)
                nova.scrollTo(0, antes ?: nova.getChildAt(0).height)
                return true
            }
        })
    }

    private var rolagem: ScrollView? = null
    private var quantasNaRolagem = 0

    private fun mensagens(d: Desenho, nova: CenaMensagem, conversa: Conversa) = ScrollView(contexto).apply {
        isVerticalScrollBarEnabled = true
        addView(LinearLayout(contexto).apply {
            orientation = LinearLayout.VERTICAL
            for (mensagem in RegrasMensagens.noCartao(conversa)) {
                val medidas = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = d.px(10) }
                if (mensagem.tipo != TipoMensagem.AUDIO) {
                    addView(d.texto(27).apply {
                        text = mensagem.texto
                        maxLines = Int.MAX_VALUE
                        ellipsize = null
                        setPadding(d.px(8), 0, d.px(8), 0)
                    }, medidas)
                }
                val botao = when (mensagem.tipo) {
                    TipoMensagem.TEXTO -> null
                    TipoMensagem.FOTO -> botaoFoto(d, nova, mensagem)
                    TipoMensagem.AUDIO -> botaoAudio(d, nova, mensagem)
                }
                if (botao != null) addView(botao, LinearLayout.LayoutParams(-1, d.px(76)).apply { bottomMargin = d.px(10) })
            }
        })
    }

    private fun botaoFoto(d: Desenho, nova: CenaMensagem, mensagem: Mensagem) = when {
        mensagem.foto == null || nova.semFoto == mensagem.marca -> soTexto(d, NO_CELULAR)
        !nova.parado -> soTexto(d, "Foto: só com o carro parado")
        else -> d.botaoTexto("Ver foto") { acoes.verFoto(mensagem) }
    }

    private fun botaoAudio(d: Desenho, nova: CenaMensagem, mensagem: Mensagem): android.view.View {
        val estado = if (nova.audio.first == mensagem.marca) nova.audio.second else AudioMensagem.Estado.PARADO
        if (mensagem.duracaoS == null || estado == AudioMensagem.Estado.SEM_ARQUIVO) return soTexto(d, "Áudio. $NO_CELULAR")
        val tempo = "%d:%02d".format(mensagem.duracaoS / 60, mensagem.duracaoS % 60)
        val nome = when (estado) {
            AudioMensagem.Estado.PROCURANDO -> "Procurando…"
            AudioMensagem.Estado.TOCANDO -> "Parar o áudio"
            else -> "Ouvir áudio ($tempo)"
        }
        return d.botaoTexto(nome, estado == AudioMensagem.Estado.TOCANDO) { acoes.ouvir(mensagem) }
    }

    private fun soTexto(d: Desenho, texto: String) = d.texto(22, 500, d.tema.apoio, Gravity.CENTER).apply {
        text = texto
        maxLines = 2
        background = d.forma(d.tema.area, 12)
    }

    private fun responder(d: Desenho, quadro: FrameLayout, nova: CenaMensagem, conversa: Conversa, pe: List<Caixa>) {
        val inteiro = Caixa(pe.first().x, pe.first().y, pe.last().direita - pe.first().x, pe.last().base - pe.first().y)
        if (nova.enviando != null) {
            val cancelar = Caixa(inteiro.direita - 150, inteiro.y, 150, inteiro.h)
            por(d, quadro, d.texto(24, 600).apply {
                text = "Enviando a ${conversa.nome}:\n${nova.enviando}"
                maxLines = 5
            }, Caixa(inteiro.x + 8, inteiro.y, inteiro.w - 170, inteiro.h))
            por(d, quadro, d.botaoTexto("Cancelar", principal = true) { acoes.cancelar() }, cancelar)
            return
        }
        if (nova.resposta != null) {
            por(d, quadro, d.texto(26, 600, alinhar = Gravity.CENTER).apply { text = nova.resposta }, inteiro)
            return
        }
        if (!nova.responde) {
            por(d, quadro, d.texto(22, 500, d.tema.apoio, Gravity.CENTER).apply { text = "Responda no celular quando parar" }, inteiro)
            return
        }
        for ((frase, onde) in RegrasMensagens.FRASES.zip(pe)) {
            val botao = d.botaoTexto(frase) { acoes.responder(frase) }
            botao.maxLines = 3
            d.letra(botao, 22f)
            por(d, quadro, botao, onde)
        }
    }

    private companion object {
        const val NO_CELULAR = "Abra no celular quando parar"
    }
}
