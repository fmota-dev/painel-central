package br.painelcentral

import android.app.ActivityOptions
import android.content.Context
import android.content.Intent
import android.os.Bundle

/** O painel dentro da tela virtual que a central mostra. Quem cuida do cabo é a [TelaPainel], na tela do celular. */
class TelaCentral : TelaPainel() {
    override val naCentral get() = true

    override fun onCreate(estado: Bundle?) {
        super.onCreate(estado)
        atual = this
    }

    override fun onResume() {
        super.onResume()
        Ajudante.saida(false)
    }

    /** Só as telas do próprio Android abrem por aqui, e elas escondem o botão de voltar. */
    override fun startActivity(intencao: Intent) {
        super.startActivity(intencao)
        Ajudante.saida(true)
    }

    override fun onDestroy() {
        if (atual === this) atual = null
        super.onDestroy()
    }

    companion object {
        private var atual: TelaCentral? = null

        /**
         * Abre o painel, ou o traz para a frente, na tela virtual de número [tela]. Sem avisar o app da frente de que a
         * pessoa saiu dele: com o aviso, o Maps em rota encolhe numa janela sobre o painel.
         */
        fun abrir(contexto: Context, tela: Int, acao: String? = null) = contexto.startActivity(
            Intent(contexto, TelaCentral::class.java).setAction(acao)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION),
            ActivityOptions.makeBasic().setLaunchDisplayId(tela).toBundle(),
        )

        /** Antes de a tela virtual acabar: senão o painel dela iria parar na do celular. */
        fun fechar() {
            atual?.finishAndRemoveTask()
        }
    }
}
