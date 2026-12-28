package br.painelcentral

import android.view.Gravity
import android.widget.FrameLayout
import android.widget.ScrollView

/** Ferramentas de teste: reiniciar o app, diagnóstico ao vivo, simulação das mensagens e da viagem, área de toque e registro. */
class VistaDiagnostico(
    d: Desenho, alternarAoVivo: () -> Unit, reiniciar: () -> Unit, testarBordas: () -> Unit, simular: () -> Unit, simularViagem: () -> Unit, fechar: () -> Unit,
) : FrameLayout(d.contexto) {
    private val aoVivo = d.botaoTexto("", aoTocar = alternarAoVivo)
    private val simulacao = d.botaoTexto("", aoTocar = simular)
    private val viagem = d.botaoTexto("", aoTocar = simularViagem)
    private val registro = d.texto(16, 400).apply {
        maxLines = Int.MAX_VALUE
        ellipsize = null
        gravity = Gravity.TOP
        setTextIsSelectable(true)
    }

    init {
        d.por(this, d.texto(36, 600).apply { text = "Diagnóstico" }, 32, 36, 236, 48, 0f)
        d.por(this, d.botaoTexto("Reiniciar", aoTocar = reiniciar), 284, 28, 164, 64, 1f)
        d.por(this, aoVivo, 464, 28, 328, 64, 1f)
        d.por(this, d.botaoTexto("Voltar", principal = true, aoTocar = fechar), 808, 28, 160, 64, 1f)
        d.por(this, d.botaoTexto("Testar o toque nas bordas", aoTocar = testarBordas), 32, 104, 460, 64, 0f)
        d.por(this, AreaToque(context), 32, 184, 460, 242, 0f)
        val rolagem = ScrollView(context).apply {
            background = d.forma(d.tema.area, 12)
            val borda = d.px(12)
            setPadding(borda, borda, borda, borda)
            addView(registro)
        }
        d.por(this, simulacao, 508, 104, 240, 64, 1f)
        d.por(this, viagem, 760, 104, 208, 64, 1f)
        d.por(this, rolagem, 508, 184, 460, 242, 1f)
    }

    fun atualizar(ligado: Boolean, comCabo: Boolean) {
        for ((botao, nome) in listOf(simulacao to "Simular mensagens", viagem to "Simular viagem")) {
            botao.mostrar(if (comCabo) "Só sem o cabo" else nome)
            botao.isEnabled = !comCabo
            botao.alpha = if (comCabo) 0.5f else 1f
        }
        aoVivo.mostrar(if (ligado) "Desligar ao vivo" else "Colar e ligar ao vivo")
        registro.mostrar(Registro.texto())
    }
}
