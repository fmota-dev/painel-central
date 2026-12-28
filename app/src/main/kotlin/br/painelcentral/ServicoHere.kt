package br.painelcentral

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import java.io.FileNotFoundException
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.LocalDate
import java.util.concurrent.Executors
import org.json.JSONException

/** Fala com a HERE. Cada pedido é contado e gravado antes de sair. Nada do que ela diz, nem o endereço do pedido, vai ao registro. */
class ServicoHere(contexto: Context) : Here {
    private val app = contexto.applicationContext
    private val preferencias = app.getSharedPreferences("gps", Context.MODE_PRIVATE)
    private val contador = ContadorHere(preferencias.getString(CONTADOR, null))
    private val fila = Executors.newFixedThreadPool(3) { Thread(it, "gps-here") }
    private val principal = Handler(Looper.getMainLooper())

    @Volatile
    private var recusouEm: Long? = null

    fun temInternet(): Boolean {
        val redes = app.getSystemService(ConnectivityManager::class.java)
        return redes.getNetworkCapabilities(redes.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
    }

    /** [resposta] vem na thread principal, em até [LIMITE_MS]: o que se leu, ou o motivo de não ter vindo. */
    override fun <T> pedir(tipo: ContadorHere.Tipo, endereco: String, campos: List<Pair<String, String>>, corpo: String?, ler: (String) -> T, resposta: (T?, SemTransito?) -> Unit) {
        var respondido = false
        fun responder(lido: T?, aviso: SemTransito?) {
            if (respondido) return
            respondido = true
            resposta(lido, aviso)
        }
        if (BuildConfig.HERE.isEmpty() || !temInternet()) {
            principal.post { responder(null, SemTransito.SEM_INTERNET) }
            return
        }
        principal.postDelayed({ responder(null, SemTransito.SEM_INTERNET) }, LIMITE_MS)
        fila.execute {
            var lido: T? = null
            val aviso = liberar(tipo) ?: try {
                lido = ler(buscar(endereco, campos, corpo))
                null
            } catch (_: FileNotFoundException) {
                null
            } catch (_: IOException) {
                if (emPausa()) SemTransito.RECUSADO else SemTransito.SEM_INTERNET
            } catch (_: JSONException) {
                SemTransito.RECUSADO
            } catch (_: IllegalArgumentException) {
                SemTransito.RECUSADO
            }
            principal.post { responder(lido, aviso) }
        }
    }

    override fun daqui(ms: Long, acao: () -> Unit) {
        principal.postDelayed(acao, ms)
    }

    private fun emPausa() = recusouEm?.let { SystemClock.elapsedRealtime() - it < PAUSA_MS } == true

    private fun liberar(tipo: ContadorHere.Tipo): SemTransito? {
        if (emPausa()) return SemTransito.RECUSADO
        synchronized(contador) {
            val hoje = LocalDate.now()
            val aviso = contador.gastar(tipo, hoje.toEpochDay(), hoje.year * 12L + hoje.monthValue)
            // Na hora, e não "quando der": o app pode ser encerrado logo depois.
            preferencias.edit().putString(CONTADOR, contador.texto()).commit()
            return aviso
        }
    }

    private fun buscar(endereco: String, campos: List<Pair<String, String>>, corpo: String?): String {
        val pergunta = (campos + ("apiKey" to BuildConfig.HERE)).joinToString("&") { (nome, valor) -> "$nome=${escapar(valor)}" }
        val conexao = URL("$endereco?$pergunta").openConnection() as HttpURLConnection
        try {
            conexao.connectTimeout = LIMITE_MS.toInt()
            conexao.readTimeout = LIMITE_MS.toInt()
            if (corpo != null) {
                conexao.doOutput = true
                conexao.setRequestProperty("Content-Type", "application/json")
                conexao.outputStream.use { it.write(corpo.toByteArray()) }
            }
            val codigo = conexao.responseCode
            if (codigo == 401 || codigo == 403 || codigo == 429) recusouEm = SystemClock.elapsedRealtime()
            // O código de um lugar que não existe mais: ela respondeu, e a resposta é nada.
            if (codigo == 404) throw FileNotFoundException()
            // Sem o endereço: a mensagem do Android para este erro leva a chave junto.
            if (codigo != 200) throw IOException("resposta $codigo")
            // Lida até o fim e sem desligar, a conexão serve ao próximo pedido, que não espera por outra.
            return conexao.inputStream.use { it.readBytes().decodeToString() }
        } catch (e: IOException) {
            conexao.disconnect()
            throw e
        }
    }

    /** A HERE recusa o "=" e o ";" escapados no sentido do carro. */
    private fun escapar(valor: String) = URLEncoder.encode(valor, "UTF-8").replace("%3D", "=").replace("%3B", ";").replace("%2C", ",")

    private companion object {
        const val CONTADOR = "here"
        const val LIMITE_MS = 4_000L
        const val PAUSA_MS = 10 * 60_000L
    }
}

/** Quem leva os pedidos à HERE. */
interface Here {
    fun <T> pedir(tipo: ContadorHere.Tipo, endereco: String, campos: List<Pair<String, String>>, corpo: String?, ler: (String) -> T, resposta: (T?, SemTransito?) -> Unit)

    /** Chama [acao], na thread principal, daqui a [ms]. */
    fun daqui(ms: Long, acao: () -> Unit)
}

/**
 * Rotas com o trânsito da HERE; sem ela, as do celular, já calculadas enquanto se espera. Caminho dela com conversão
 * proibida no mapa do celular não vale; se nenhum sobra, são as do celular, com o tempo que ela dá a cada uma. Tudo junto
 * cabe em [PRAZO_MS]: vencido, vale a do celular com o que já se sabe. Sem rota no celular, espera-se a da HERE até o fim.
 */
class RotasComTransito(private val celular: Rotas, private val here: Here) : Rotas {
    override fun pedir(de: Posicao, pontos: List<Lugar>, fonte: Fonte, resposta: (RespostaRotas) -> Unit) = when (fonte) {
        Fonte.CELULAR -> celular.pedir(de, pontos, fonte, resposta)
        Fonte.SO_TRANSITO -> pedirHere(de, pontos) { lidas, aviso ->
            if (lidas.isNullOrEmpty()) resposta(RespostaRotas(emptyList(), aviso))
            else celular.permitidas(lidas) { resposta(RespostaRotas(it, proibidas = it.isEmpty())) }
        }
        Fonte.COM_TRANSITO, Fonte.UMA -> Espera(if (fonte == Fonte.UMA) 1 else Int.MAX_VALUE, resposta).comecar(de, pontos)
    }

    private fun pedirHere(de: Posicao, pontos: List<Lugar>, resposta: (List<Rota>?, SemTransito?) -> Unit) =
        here.pedir(ContadorHere.Tipo.ROTA, ENDERECO + "routes", LeitorHere.pedidoDeRota(de, pontos), null, LeitorHere::rotas, resposta)

    /** Um pedido em andamento. [comTempo] é a quantas das rotas do celular se pergunta o tempo, se for preciso. */
    private inner class Espera(private val comTempo: Int, private val resposta: (RespostaRotas) -> Unit) {
        private var respondido = false
        private var doCelular: List<Rota>? = null

        /** Já se sabe que valem as do celular; até lá, esperam pela HERE. */
        private var usarCelular = false
        private var aviso: SemTransito? = null
        private var recusadas: List<Rota>? = null
        private var vencido = false

        /** Ainda pode vir uma rota da HERE. */
        private var aberta = true
        private var respondeu = false
        private val tempos = mutableMapOf<Int, Rota>()
        private var faltam: Int? = null

        fun comecar(de: Posicao, pontos: List<Lugar>) {
            celular.pedir(de, pontos, Fonte.CELULAR) {
                doCelular = it.rotas
                seguir()
            }
            here.daqui(PRAZO_MS) {
                vencido = true
                if (!usarCelular) aviso = if (respondeu) SemTransito.RECUSADO else SemTransito.SEM_INTERNET
                usarCelular = true
                seguir()
            }
            pedirHere(de, pontos) { lidas, motivo ->
                respondeu = true
                if (respondido) return@pedirHere
                if (lidas.isNullOrEmpty()) {
                    aberta = false
                    aviso = motivo
                    usarCelular = true
                    return@pedirHere seguir()
                }
                celular.permitidas(lidas) { boas ->
                    if (respondido) return@permitidas
                    if (boas.isNotEmpty()) return@permitidas responder(RespostaRotas(boas))
                    aberta = false
                    recusadas = lidas
                    usarCelular = true
                    seguir()
                }
            }
        }

        private fun seguir() {
            val minhas = doCelular ?: return
            if (respondido || !usarCelular) return
            val delas = recusadas
            when {
                minhas.isEmpty() && aberta -> Unit
                // Sem rota no celular, a dela ainda é melhor que nenhuma.
                minhas.isEmpty() && delas != null -> responder(RespostaRotas(delas))
                minhas.isEmpty() || delas == null || vencido || faltam == 0 -> responder(juntar(minhas))
                faltam == null -> perguntar(minhas)
            }
        }

        private fun perguntar(minhas: List<Rota>) {
            val quais = minhas.take(comTempo)
            faltam = quais.size
            for ((i, rota) in quais.withIndex()) pedirTempo(rota, 0.0) { t, motivo ->
                if (t != null) tempos[i] = rota.comTransito(0.0, t) else aviso = motivo ?: SemTransito.RECUSADO
                faltam = faltam!! - 1
                seguir()
            }
        }

        /** Tempo sem trânsito, ao lado de um com, pareceria o mais rápido: havendo algum com, só eles valem. */
        private fun juntar(minhas: List<Rota>): RespostaRotas {
            val comTransito = tempos.values.filter { it.transito }.sortedBy { it.segundos }
            return if (comTransito.isNotEmpty()) RespostaRotas(comTransito) else RespostaRotas(minhas, aviso ?: SemTransito.SEM_INTERNET)
        }

        private fun responder(r: RespostaRotas) {
            respondido = true
            resposta(r)
        }
    }

    override fun tempo(rota: Rota, metros: Double, resposta: (Rota?) -> Unit) = pedirTempo(rota, metros) { r, _ -> resposta(r) }

    private fun pedirTempo(rota: Rota, metros: Double, resposta: (Rota?, SemTransito?) -> Unit) {
        val aqui = rota.noTracoOriginal(metros)
        val primeira = { lidas: List<Rota>?, aviso: SemTransito? -> resposta(lidas?.firstOrNull(), aviso) }
        if (rota.codigo != null) {
            here.pedir(ContadorHere.Tipo.ROTA, ENDERECO + "routes/" + rota.codigo, LeitorHere.pedidoDeTempo(aqui), null, LeitorHere::rotas, primeira)
        } else {
            val linha = LeitorHere.corpoDaLinha(rota.caminho.parte(metros, rota.caminho.total))
            here.pedir(ContadorHere.Tipo.ROTA, ENDERECO + "import", LeitorHere.COMUNS, linha, LeitorHere::rotas, primeira)
        }
    }

    override fun rua(ultimas: List<Posicao>, resposta: (Lugar?) -> Unit) = celular.rua(ultimas, resposta)

    override fun ruaPerto(ultimas: List<Posicao>, resposta: (Lugar?) -> Unit) = celular.ruaPerto(ultimas, resposta)

    override fun permitidas(rotas: List<Rota>, resposta: (List<Rota>) -> Unit) = celular.permitidas(rotas, resposta)

    private companion object {
        /** A rota nova tem de vir em até 5 s. */
        const val PRAZO_MS = 4_300L
        const val ENDERECO = "https://router.hereapi.com/v8/"
    }
}
