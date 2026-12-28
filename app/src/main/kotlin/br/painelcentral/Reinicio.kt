package br.painelcentral

import android.annotation.SuppressLint
import android.app.Activity
import android.app.ActivityOptions
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.view.Display

/**
 * Encerra o app por completo e, se for o caso, o abre de novo. Só assim se solta uma conexão USB morta: a leitura
 * dela fica presa no sistema, e fechar o arquivo não a acorda.
 */
object Reinicio {
    private const val ULTIMO = "ultimoReinicio"
    const val ESPERA_MS = 700L

    /** Enquanto vale, nada pode reabrir o painel nem a imagem: cobririam a tela que faz o reinício. */
    @Volatile
    var emCurso = false
        private set

    /** Sem o cabo, só encerra. Com ele, reabre para tentar de novo, mas não sem parar. */
    fun porConexaoPresa(contexto: Context, semCabo: Boolean) {
        val principal = Handler(Looper.getMainLooper())
        if (semCabo) {
            principal.post { fazer(contexto, reabrir = false) }
            return
        }
        val salvo = contexto.getSharedPreferences("ajustes", Context.MODE_PRIVATE)
        val ultimo = if (salvo.contains(ULTIMO)) salvo.getLong(ULTIMO, 0) else null
        val agora = SystemClock.elapsedRealtime()
        if (!RegrasCabo.podeReiniciar(ultimo, agora)) return
        // Gravado na hora: o processo acaba em seguida.
        @SuppressLint("ApplySharedPref")
        salvo.edit().putLong(ULTIMO, agora).commit()
        principal.post { fazer(contexto, reabrir = TelaPainel.retomada || CelularLivre.livre) }
    }

    /**
     * [reabrir] só com o painel na frente, no celular ou, com ele livre, na tela virtual: o Android não deixa um app
     * escondido abrir telas.
     */
    fun fazer(contexto: Context, reabrir: Boolean) {
        if (emCurso) return
        emCurso = true
        Registro.anotar(if (reabrir) "Reiniciando o app" else "Encerrando o app para soltar o cabo")
        if (reabrir) {
            contexto.startActivity(
                Intent(contexto, TelaReinicio::class.java).putExtra(TelaReinicio.PROCESSO, Process.myPid())
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                // Pedido pela central, a tela iria para a virtual, que vai acabar.
                ActivityOptions.makeBasic().setLaunchDisplayId(Display.DEFAULT_DISPLAY).toBundle(),
            )
        }
        if (reabrir) SomDoCarro.guardarConta(contexto)
        Central.abandonar()
        ServicoEspelho.parar(contexto)
        JanelaCheia.devolver(contexto)
        // Reabrindo, quem encerra é a outra tela; se ela não agir, o app não pode ficar preso no meio.
        val espera = if (reabrir) 4 * ESPERA_MS else ESPERA_MS
        Handler(Looper.getMainLooper()).postDelayed({ Process.killProcess(Process.myPid()) }, espera)
    }
}

/** Só à mostra o painel abre o USB: reaberto com o celular apagado, a central ficaria sem imagem até alguém o acender. */
fun Activity.sobreOBloqueio(pode: Boolean) {
    if (Build.VERSION.SDK_INT < 27) return
    setShowWhenLocked(pode)
    setTurnScreenOn(pode)
}

/** Roda em processo próprio, para sobreviver ao fim do outro. */
class TelaReinicio : Activity() {
    private val principal = Handler(Looper.getMainLooper())

    override fun onCreate(estado: Bundle?) {
        super.onCreate(estado)
        if (estado != null) return finish()
        sobreOBloqueio(true)
        // Tempo para o serviço devolver as telas e as opções do Android.
        principal.postDelayed({
            intent.getIntExtra(PROCESSO, 0).takeIf { it > 0 }?.let(Process::killProcess)
            principal.postDelayed({
                startActivity(
                    Intent(this, TelaPainel::class.java).setAction(Intent.ACTION_MAIN).putExtra(REABERTO, true)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
                )
                finishAndRemoveTask()
            }, 300)
        }, Reinicio.ESPERA_MS)
    }

    companion object {
        const val PROCESSO = "processo"
        const val REABERTO = "reaberto"
    }
}
