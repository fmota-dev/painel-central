package br.painelcentral

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.valhalla.valhalla.Valhalla
import com.valhalla.valhalla.config.ValhallaConfigFactory
import com.valhalla.valhalla.config.ValhallaConfigManager
import java.io.File
import java.util.concurrent.Executors

/** De onde a rota pode vir. */
enum class Fonte {
    CELULAR,

    /** Da HERE e, se ela não responder, do celular. */
    COM_TRANSITO,

    /** Só da HERE. */
    SO_TRANSITO,

    /** Como [COM_TRANSITO], quando só a primeira rota interessa: gasta no máximo dois pedidos. */
    UMA,
}

/** [aviso] diz por que veio sem trânsito, quando ele foi pedido; [proibidas], que os caminhos da HERE tinham todos conversão proibida. */
class RespostaRotas(val rotas: List<Rota>, val aviso: SemTransito? = null, val proibidas: Boolean = false)

/** Quem calcula rotas. As respostas chegam na thread principal. */
interface Rotas {
    /** Os caminhos de [de] até o último dos [pontos], passando pelos outros, o melhor primeiro; nenhum se não há. */
    fun pedir(de: Posicao, pontos: List<Lugar>, fonte: Fonte, resposta: (RespostaRotas) -> Unit)

    /** [rota] com o tempo de agora para o que falta dela a partir de [metros]; nula se não deu para saber. */
    fun tempo(rota: Rota, metros: Double, resposta: (Rota?) -> Unit)

    /** Em que ponto das ruas do celular a última destas posições está; nulo se não deu para saber. */
    fun rua(ultimas: List<Posicao>, resposta: (Lugar?) -> Unit)

    /** Como [rua], mas vale também com o carro parado ou devagar: serve para desenhar, e não para dizer que ele saiu da rota. */
    fun ruaPerto(ultimas: List<Posicao>, resposta: (Lugar?) -> Unit)

    /** Das [rotas], as que não têm conversão proibida no mapa do celular, desenhadas sobre as ruas dele. */
    fun permitidas(rotas: List<Rota>, resposta: (List<Rota>) -> Unit) = resposta(rotas)
}

/** O Valhalla, com as rotas guardadas no celular. Abrir leva uns 3 s; depois, uma rota na cidade sai em menos de meio. */
class RotasCelular private constructor(private val contexto: Context, private val pasta: File) : Rotas {
    private val fila = Executors.newSingleThreadExecutor { Thread(it, "gps-rotas") }
    private val principal = Handler(Looper.getMainLooper())
    private val motor by lazy {
        val guardar = ValhallaConfigManager(contexto)
        guardar.writeConfig(ValhallaConfigFactory.usingTileExtract(File(pasta, RegrasDados.ROTAS).path))
        Valhalla(guardar.getAbsolutePath())
    }

    override fun pedir(de: Posicao, pontos: List<Lugar>, fonte: Fonte, resposta: (RespostaRotas) -> Unit) = fazer(RespostaRotas(emptyList()), resposta) {
        RespostaRotas(LeitorValhalla.rotas(motor.routeRaw(LeitorValhalla.pedidoDeRota(de.lugar, de.rumoFirme, pontos))))
    }

    override fun tempo(rota: Rota, metros: Double, resposta: (Rota?) -> Unit) = resposta(null)

    override fun rua(ultimas: List<Posicao>, resposta: (Lugar?) -> Unit) = fazer(null, resposta) {
        LeitorValhalla.rua(motor.traceAttributesRaw(LeitorValhalla.pedidoDeRua(ultimas)))
    }

    override fun ruaPerto(ultimas: List<Posicao>, resposta: (Lugar?) -> Unit) = fazer(null, resposta) {
        LeitorValhalla.rua(motor.traceAttributesRaw(LeitorValhalla.pedidoDeRua(ultimas)), aproximada = true)
    }

    override fun permitidas(rotas: List<Rota>, resposta: (List<Rota>) -> Unit) = fazer(rotas, resposta) {
        // Os caminhos da mesma resposta repetem conversões.
        val feitas = mutableMapOf<Pair<Sonda, Boolean>, Double?>()
        fun contar(s: Sonda, respeitar: Boolean) = (s to respeitar).let { qual ->
            if (qual !in feitas) feitas[qual] = medir(s, respeitar)
            feitas[qual]
        }
        rotas.mapNotNull { r ->
            val ruas = encaixar(r.caminho)
            if (RegrasConversao.permitida(r, ruas, ::contar)) r.nasRuas(ruas) else null
        }
    }

    private fun encaixar(caminho: Caminho) = try {
        val parte = if (caminho.total > RegrasTraco.MAXIMO_M) Caminho(caminho.parte(0.0, RegrasTraco.MAXIMO_M)) else caminho
        LeitorValhalla.ruas(motor.traceAttributesRaw(LeitorValhalla.pedidoDeRuas(parte)))
    } catch (_: Exception) {
        null
    }

    private fun medir(sonda: Sonda, respeitar: Boolean) = try {
        LeitorValhalla.metros(motor.routeRaw(LeitorValhalla.pedidoDeSonda(sonda, respeitar)))
    } catch (_: Exception) {
        null
    }

    private fun <T> fazer(senao: T, resposta: (T) -> Unit, conta: () -> T) {
        fila.execute {
            // Lugar sem rua por perto e resposta estranha chegam como erro, e para quem pediu são a mesma coisa: não há.
            val saida = try {
                conta()
            } catch (_: Exception) {
                senao
            }
            principal.post { resposta(saida) }
        }
    }

    /** Já deixa as rotas abertas, para a primeira não demorar. */
    fun aquecer() = fazer(Unit, {}) { motor }

    companion object {
        private var unica: RotasCelular? = null

        fun de(contexto: Context, pasta: File) = unica ?: RotasCelular(contexto.applicationContext, pasta).also { unica = it }
    }
}
