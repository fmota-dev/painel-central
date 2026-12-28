package br.painelcentral

import android.content.Context
import android.os.Build
import android.view.MotionEvent
import kotlin.concurrent.thread

/** Descobre, no primeiro toque de cada conexão, como a central manda a posição do dedo. */
object MedidaToque {
    private const val MODO = "modoToque"
    private const val DESMENTIDO = "toqueDesmentido"
    private var medida = -1

    /** Resultado da última medida; nulo enquanto não houver. */
    fun modo(contexto: Context): ModoToque? =
        preferencias(contexto).getString(MODO, null)?.let { nome -> ModoToque.entries.find { it.name == nome } }

    /** Chamado a cada toque no painel. Mede uma vez por conexão, fora da thread da tela; [aoDesmentir] avisa que a tela cheia não serve. */
    fun observar(contexto: Context, evento: MotionEvent, aoDesmentir: () -> Unit) {
        if (evento.actionMasked != MotionEvent.ACTION_DOWN || !Central.conectada || medida == Central.conexoes) return
        val dispositivo = evento.device ?: return
        // O dedo na própria tela do celular não diz nada sobre a central.
        if (dispositivo.isVirtual || (Build.VERSION.SDK_INT >= 29 && !dispositivo.isExternal)) return
        val parte = Central.parte
        if (parte != null) {
            // Na tela cheia a faixa não diz mais nada; o que se vigia é o toque cair fora do que a central mostra.
            if (!RegrasJanela.desmentida(evento.rawX, parte)) return
            medida = Central.conexoes
            preferencias(contexto).edit().putBoolean(DESMENTIDO, true).apply()
            gravar(contexto, ModoToque.FRACAO)
            Registro.anotar("Toque da central fora da parte enviada: a tela cheia sai na próxima conexão")
            aoDesmentir()
            return
        }
        medida = Central.conexoes
        val aplicacao = contexto.applicationContext
        val informada = Central.tela
        val real = Central.telaReal.maior
        thread(name = "medida-toque") { medir(aplicacao, dispositivo.id, informada, real) }
    }

    private fun medir(contexto: Context, dispositivo: Int, informada: TelaInformada, real: Int) {
        val faixa = Diagnosticos.faixaDoToque(contexto, dispositivo)
        if (faixa == null) {
            Registro.anotar("Toque da central: não deu para medir")
            return
        }
        val medido = RegrasToque.modo(faixa, informada.maior, real)
        val modo = RegrasToque.aGravar(medido, preferencias(contexto).getBoolean(DESMENTIDO, false))
        gravar(contexto, modo)
        Registro.anotar("Toque da central: faixa ${faixa.first}x${faixa.second}, informado ${informada.maior}x${informada.menor}: ${modo.texto}")
    }

    private fun gravar(contexto: Context, modo: ModoToque) =
        preferencias(contexto).edit().putString(MODO, modo.name).apply()

    private fun preferencias(contexto: Context) = contexto.getSharedPreferences("ajustes", Context.MODE_PRIVATE)
}
