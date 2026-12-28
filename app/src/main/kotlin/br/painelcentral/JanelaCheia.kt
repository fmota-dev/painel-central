package br.painelcentral

import android.Manifest
import android.annotation.SuppressLint
import android.app.ActivityManager
import android.app.ActivityOptions
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Rect
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Parcel
import android.os.Parcelable
import android.os.SystemClock
import android.provider.Settings
import kotlin.concurrent.thread

/** Abre os outros apps na parte esquerda da tela, a que a central mostra. Tudo depende de permissões dadas pelo PC. */
object JanelaCheia {
    private const val LIGADA = "telaCheiaLigada"
    private const val ANTES = "antes_"
    private const val MODO = "android.activity.windowingMode"
    private const val OPCOES_MIUI = "miui:activity.options.injector"
    private const val LIVRE = 5
    private const val INTEIRA = 1
    private val OPCOES = listOf("enable_freeform_support", "force_resizable_activities")
    private val PERMISSOES = listOf(Manifest.permission.WRITE_SECURE_SETTINGS, Manifest.permission.PACKAGE_USAGE_STATS)
    private val principal = Handler(Looper.getMainLooper())

    /** Pacotes postos em janela nesta conexão, para voltarem à tela inteira no fim. */
    private val abertos = mutableSetOf<String>()

    private fun permitida(contexto: Context) = Diagnosticos.permitido(contexto) &&
        PERMISSOES.all { contexto.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

    fun ligada(contexto: Context) = preferencias(contexto).getBoolean(LIGADA, true)

    fun ligar(contexto: Context, sim: Boolean) = preferencias(contexto).edit().putBoolean(LIGADA, sim).apply()

    /** O aparelho e a central servem para a tela cheia, esteja ela ligada ou não. */
    fun disponivel(contexto: Context) =
        MedidaToque.modo(contexto) == ModoToque.FRACAO || RegrasJanela.usar(MedidaToque.modo(contexto), permitida(contexto), ligada = true)

    fun emUso() = RegrasJanela.emUso(Central.parte, ServicoEspelho.ativo)

    /** Decide como encher a central. Procura o ajudante: chamar fora da thread da tela. */
    fun escolher(contexto: Context): Cheia {
        val modo = MedidaToque.modo(contexto)
        val ligada = ligada(contexto)
        // Sem poder cobrir a tela do celular, o toque da central cairia no que estivesse nela.
        val ajudante = ligada && modo == ModoToque.FRACAO && Settings.canDrawOverlays(contexto) &&
            Ajudante.esperarVivo(RegrasCabo.RESPOSTA_MS)
        return RegrasJanela.escolher(modo, ajudante, permitida(contexto), ligada)
    }

    /** Liga as opções de janela do Android, guardando antes o que havia: elas valem para o celular inteiro. */
    @Synchronized
    fun preparar(contexto: Context) {
        if (!emUso()) return
        val guardado = preferencias(contexto)
        try {
            for (opcao in OPCOES) {
                if (!guardado.contains(ANTES + opcao)) {
                    val antes = Settings.Global.getInt(contexto.contentResolver, opcao, 0)
                    // Gravado de verdade antes da mudança: se o app morrer, ainda dá para devolver.
                    @SuppressLint("ApplySharedPref")
                    val gravou = guardado.edit().putInt(ANTES + opcao, antes).commit()
                    if (!gravou) return
                }
                Settings.Global.putInt(contexto.contentResolver, opcao, 1)
            }
        } catch (e: RuntimeException) {
            Registro.anotar("Janela livre indisponível: $e")
        }
    }

    /** Sem a central, tudo volta ao que era. Pode ser chamado à toa, de qualquer thread. */
    fun devolver(contexto: Context) {
        BotoesAndroid.devolver(contexto)
        val guardado = preferencias(contexto)
        if (OPCOES.none { guardado.contains(ANTES + it) }) return
        val aplicacao = contexto.applicationContext
        thread(name = "janela-devolver") { devolverAgora(aplicacao) }
    }

    @Synchronized
    private fun devolverAgora(contexto: Context) {
        // O cabo pode ter voltado enquanto esta vez esperava.
        if (emUso()) return
        val guardado = preferencias(contexto)
        val mudadas = OPCOES.filter { guardado.contains(ANTES + it) }
        if (mudadas.isEmpty()) return
        val voltar = synchronized(abertos) { abertos.toList().also { abertos.clear() } }
        // Com as opções ainda ligadas: depois delas, o Android ignora a troca e o app fica preso na janela.
        val inteira = ActivityOptions.makeBasic().setLaunchBounds(Rect()).toBundle().apply { putInt(MODO, INTEIRA) }
        // Voltar à tela inteira traz o app para a frente: quem está na frente agora fica por último.
        val naFrente = if (voltar.isEmpty()) null else Diagnosticos.tarefaNaFrente(contexto)
        val tarefas = voltar.mapNotNull { tarefa(contexto, it) }.sortedBy { it == naFrente }
        for (tarefa in tarefas) {
            repeat(2) {
                mover(contexto, tarefa, inteira)
                SystemClock.sleep(300)
            }
        }
        if (naFrente != null && tarefas.isNotEmpty() && naFrente !in tarefas) mover(contexto, naFrente, null)
        try {
            for (opcao in mudadas) {
                Settings.Global.putInt(contexto.contentResolver, opcao, guardado.getInt(ANTES + opcao, 0))
                guardado.edit().remove(ANTES + opcao).apply()
            }
            Registro.anotar("Opções de janela devolvidas")
        } catch (e: RuntimeException) {
            Registro.anotar("Opções de janela não voltaram: $e")
        }
    }

    /**
     * Abre [intencao] em [limites], pontos da tela deitada. Com [continuar], o app já aberto volta como estava;
     * sem ele, vai para a tela pedida. [falhou] roda na thread principal.
     */
    fun abrir(
        contexto: Context, intencao: Intent, pacote: String, limites: Rect, continuar: Boolean = true,
        falhou: (RuntimeException) -> Unit,
    ) {
        val opcoes = opcoes(limites)
        synchronized(abertos) {
            // O último aberto fica por último, e é ele que termina na frente ao tirar o cabo.
            abertos -= pacote
            abertos += pacote
        }
        // Achar a tarefa lê o estado do Android, o que demora: fora da thread da tela.
        thread(name = "janela-cheia") {
            preparar(contexto)
            // A MIUI só aceita o tamanho de verdade ao iniciar o app; trazer a tarefa a encolhe de novo.
            val tarefa = if (continuar && !daMiui(opcoes)) tarefa(contexto, pacote) else null
            principal.post {
                try {
                    if (tarefa == null) {
                        contexto.startActivity(intencao, opcoes)
                        reposicionar(contexto, pacote, opcoes)
                    } else {
                        // Já aberto em tela inteira: a primeira chamada só o converte em janela, a segunda a posiciona.
                        mover(contexto, tarefa, opcoes)
                        principal.postDelayed({ mover(contexto, tarefa, opcoes) }, 400)
                    }
                } catch (e: RuntimeException) {
                    falhou(e)
                }
            }
        }
    }

    private fun daMiui(opcoes: Bundle) = opcoes.containsKey(OPCOES_MIUI)

    private fun tarefa(contexto: Context, pacote: String) = Diagnosticos.tarefa(contexto, pacote)

    @SuppressLint("MissingPermission")
    private fun mover(contexto: Context, tarefa: Int, opcoes: Bundle?) {
        try {
            contexto.getSystemService(ActivityManager::class.java).moveTaskToFront(tarefa, 0, opcoes)
        } catch (e: RuntimeException) {
            Registro.anotar("App não foi para a janela: $e")
        }
    }

    private fun opcoes(limites: Rect): Bundle =
        ActivityOptions.makeBasic().setLaunchBounds(limites).toBundle().apply {
            putInt(MODO, LIVRE)
            escalaInteira(this)
        }

    /**
     * A MIUI encolhe toda janela livre, a menos que as opções dela peçam o tamanho de verdade. O Android bloqueia
     * o método que as muda, mas elas vêm no Bundle público: aqui são copiadas com a escala em 1.
     * Nos outros celulares não existem.
     */
    @Suppress("DEPRECATION")
    private fun escalaInteira(opcoes: Bundle) {
        val copia = Parcel.obtain()
        try {
            val daMiui = opcoes.getParcelable<Parcelable>(OPCOES_MIUI) ?: return
            copia.writeParcelable(daMiui, 0)
            copia.setDataPosition(0)
            copia.readString() // nome da classe
            val escala = copia.dataPosition()
            // Escala por definir (-1) e três sim/não: outro formato é de outra versão, e fica como veio.
            if (copia.dataSize() - escala != 4 * Int.SIZE_BYTES || copia.readFloat() != -1f) {
                Registro.anotar("Opções de janela da MIUI em outro formato")
                return
            }
            copia.setDataPosition(escala)
            copia.writeFloat(1f)
            copia.setDataPosition(0)
            opcoes.putParcelable(OPCOES_MIUI, copia.readParcelable(Parcelable::class.java.classLoader))
        } catch (e: RuntimeException) {
            Registro.anotar("Janela da MIUI sem tamanho real: $e")
        } finally {
            copia.recycle()
        }
    }

    /** A MIUI desvia do furo da câmera a janela de um app recém-iniciado; mover a tarefa a põe no lugar pedido. */
    private fun reposicionar(contexto: Context, pacote: String, opcoes: Bundle) {
        if (!daMiui(opcoes)) return
        principal.postDelayed({
            thread(name = "janela-lugar") {
                val tarefa = tarefa(contexto, pacote)
                // Se a pessoa já saiu do app, ele não volta para a frente.
                if (tarefa != null && tarefa == Diagnosticos.tarefaNaFrente(contexto)) mover(contexto, tarefa, opcoes)
            }
        }, 1000)
    }

    private fun preferencias(contexto: Context) = contexto.getSharedPreferences("ajustes", Context.MODE_PRIVATE)
}
