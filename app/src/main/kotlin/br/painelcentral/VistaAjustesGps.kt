package br.painelcentral

import android.annotation.SuppressLint
import android.os.SystemClock
import android.text.InputFilter
import android.text.InputType
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.TextView

/** Quando se pode salvar o lugar em que o carro está, e quando o teclado pode ficar aberto. Sem Android. */
object RegrasLugares {
    const val IDADE_MS = 10_000L

    /** A posição serve para guardar: dos últimos 10 s e com erro de até 50 m. */
    fun serve(posicao: Posicao?, agora: Long) = posicao != null && posicao.boa && agora - posicao.quando <= IDADE_MS

    /** Só com uma medida recente dizendo 0 km/h: sem medida, o carro pode estar andando. */
    fun podeDigitar(posicao: Posicao?, agora: Long) = posicao != null && RegrasVelocidade.kmh(posicao.velocidade, agora - posicao.quando) == 0
}

/** Casa, Trabalho e favoritos: salvar onde o carro está, dar nome e apagar. */
@SuppressLint("ViewConstructor")
class VistaAjustesGps(private val d: Desenho, private val lugares: LugaresGuardados, private val posicao: () -> Posicao?, fechar: () -> Unit) : FrameLayout(d.contexto) {
    private val cores = CoresGps(d.tema)
    private val linhas = FrameLayout(context)
    private val recado = d.texto(24, 600, cores.lento)
    private val porCima = FrameLayout(context)
    private var teclado: TecladoGps? = null

    init {
        d.por(this, d.texto(36, 600).apply { text = "GPS" }, 32, 36, 100, 48, 0f)
        d.por(this, recado, 140, 40, 650, 40, 0f)
        d.por(this, d.botaoTexto("Voltar", principal = true, aoTocar = fechar), 808, 28, 160, 64, 1f)
        addView(linhas, LayoutParams(-1, -1))
        addView(porCima, LayoutParams(-1, -1))
        montar()
    }

    private fun montar() {
        linhas.removeAllViews()
        for ((i, vaga) in Vaga.entries.withIndex()) {
            val salvo = lugares.em(vaga)
            val y = 96 + i * 86
            val nome = salvo?.nome ?: vaga.nome
            val detalhe = if (salvo == null) "Não definido" else if (vaga.favorito) "Toque para mudar o nome" else "Salvo"
            val cartao = CaixaGps(d, cores, vaga.icone, nome, detalhe, tamanhoIcone = 40) { if (salvo != null && vaga.favorito) darNome(vaga, nome) }
            if (salvo == null || !vaga.favorito) cartao.isClickable = false
            d.por(linhas, cartao, 32, y, 380, 78)
            val aqui = lugares.recentes.isEmpty()
            d.por(linhas, botao(if (aqui) "Usar onde estou agora" else "Salvar") { if (aqui) salvarAqui(vaga) else escolher(vaga) }, 424, y, 330, 78)
            if (salvo != null) d.por(linhas, botao("Apagar") { apagar(vaga, nome) }, 766, y, 202, 78)
        }
    }

    private fun botao(nome: String, aoTocar: () -> Unit) = d.botaoTexto(nome, aoTocar = aoTocar)

    private fun salvarAqui(vaga: Vaga) {
        val onde = posicao()
        if (!RegrasLugares.serve(onde, SystemClock.elapsedRealtime())) return recado.mostrar("Sem sinal de GPS. Tente de novo ao ar livre")
        lugares.mudar(lugares.livro.aqui(vaga, onde!!.lugar))
        recado.mostrar("${lugares.em(vaga)?.nome}: salvo onde o carro está")
        montar()
    }

    /** Onde o carro está, ou um dos lugares recentes. */
    private fun escolher(vaga: Vaga) {
        val caixa = FrameLayout(context).apply {
            background = d.tema.folha()
            isClickable = true
        }
        fun fechar() = porCima.removeAllViews()
        d.por(caixa, d.texto(36, 600).apply { text = "Salvar ${lugares.em(vaga)?.nome ?: vaga.nome}" }, 32, 36, 700, 48, 0f)
        d.por(caixa, d.botaoTexto("Cancelar", aoTocar = ::fechar), 788, 28, 180, 64, 1f)
        d.por(caixa, CaixaGps(d, cores, vaga.icone, "Usar onde estou agora", null, principal = true) { fechar(); salvarAqui(vaga) }, 32, 110, 936, 92, 0f)
        for ((i, recente) in lugares.recentes.withIndex()) {
            val detalhe = if (recente.onde == null) "Precisa de internet até a primeira chegada" else "Recente"
            d.por(caixa, CaixaGps(d, cores, R.drawable.gps_hora, recente.nome, detalhe) {
                fechar()
                lugares.mudar(lugares.livro.promover(vaga, recente))
                recado.mostrar("${lugares.em(vaga)?.nome}: salvo")
                montar()
            }, 32, 216 + i * 106, 936, 92, 0f)
        }
        porCima.removeAllViews()
        porCima.addView(caixa, LayoutParams(-1, -1))
    }

    private fun apagar(vaga: Vaga, nome: String) {
        porCima.removeAllViews()
        porCima.addView(
            d.pergunta(cores, "Apagar $nome?", "Apagar") { sim ->
                porCima.removeAllViews()
                if (sim) {
                    lugares.mudar(lugares.livro.apagar(vaga))
                    recado.mostrar("$nome: apagado")
                    montar()
                }
            },
            LayoutParams(-1, -1),
        )
    }

    private fun darNome(vaga: Vaga, atual: String) {
        if (!RegrasLugares.podeDigitar(posicao(), SystemClock.elapsedRealtime())) return recado.mostrar(TecladoGps.SO_PARADO)
        val novo = TecladoGps(d, cores, "Nome do favorito", rascunho ?: atual) { nome ->
            fecharTeclado()
            if (nome != null) {
                rascunho = null
                lugares.mudar(lugares.livro.renomear(vaga, nome))
                montar()
            }
        }
        teclado = novo
        porCima.removeAllViews()
        porCima.addView(novo, LayoutParams(-1, -1))
        novo.abrir()
    }

    /** O que se digitava quando o carro começou a andar. */
    private var rascunho: String? = null

    private fun fecharTeclado() {
        teclado?.fechar()
        teclado = null
        porCima.removeAllViews()
    }

    /** Chamado a cada segundo: com o carro andando, o teclado fecha. */
    fun atualizar() {
        val aberto = teclado ?: return
        if (RegrasLugares.podeDigitar(posicao(), SystemClock.elapsedRealtime())) return
        rascunho = aberto.texto
        fecharTeclado()
        recado.mostrar(TecladoGps.SO_PARADO)
    }
}

/** Campo de texto do GPS, com o teclado do Android. Quem o abre garante que o carro está parado. */
@SuppressLint("ViewConstructor")
class TecladoGps(d: Desenho, cores: CoresGps, titulo: String, inicial: String, private val aoAcabar: (String?) -> Unit) : FrameLayout(d.contexto) {
    private val campo: EditText = EditText(context).apply {
        setText(inicial)
        setSelection(text.length)
        d.letra(this, 34f)
        setTextColor(d.tema.texto)
        setPadding(d.px(20), 0, d.px(20), 0)
        background = d.forma(cores.area, 12)
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
        filters = arrayOf(InputFilter.LengthFilter(80))
        // Deitado, o Android trocaria a tela inteira pelo campo.
        imeOptions = EditorInfo.IME_ACTION_DONE or EditorInfo.IME_FLAG_NO_EXTRACT_UI or EditorInfo.IME_FLAG_NO_FULLSCREEN
        setOnEditorActionListener { _: TextView, _, _ ->
            aoAcabar(texto)
            true
        }
    }
    val texto: String get() = campo.text.toString()

    init {
        background = d.tema.folha()
        isClickable = true
        d.por(this, d.texto(30, 600).apply { text = titulo }, 28, 10, 500, 44, 0f, 0f)
        d.por(this, campo, 28, 58, 620, 76, 0f, 0f)
        d.por(this, d.botaoTexto("Pronto", principal = true) { aoAcabar(texto) }, 660, 58, 156, 76, 0f, 0f)
        d.por(this, d.botaoTexto("Cancelar") { aoAcabar(null) }, 828, 58, 156, 76, 0f, 0f)
    }

    private val teclas get() = context.getSystemService(InputMethodManager::class.java)

    fun abrir() {
        campo.requestFocus()
        campo.post { teclas.showSoftInput(campo, 0) }
    }

    fun fechar() {
        teclas.hideSoftInputFromWindow(campo.windowToken, 0)
        campo.clearFocus()
    }

    companion object {
        const val SO_PARADO = "Só com o carro parado"
    }
}
