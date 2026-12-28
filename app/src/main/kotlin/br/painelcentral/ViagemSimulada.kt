package br.painelcentral

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import kotlin.math.min
import kotlin.math.sqrt

/** Carro de mentira, que anda sobre um caminho e freia nas curvas. Sem Android. */
class CarroDeMentira(private var caminho: Caminho) {
    var metros = 0.0
        private set
    var velocidade = 0.0
        private set

    val aqui get() = caminho.em(metros)
    val rumo get() = caminho.rumo(min(metros, caminho.total - 5), atras = 3.0, frente = 8.0)

    fun seguir(novo: Caminho) {
        metros = novo.projetar(aqui, rumo.takeIf { velocidade > 1 }, 0.0).metros
        caminho = novo
    }

    /** [falta] é a distância até a próxima curva. Sem rota ele para, e dá para experimentar o teclado. */
    fun andar(segundos: Double, falta: Double?, parar: Boolean = false) {
        val resto = caminho.total - metros
        val alvo = if (parar) 0.0 else min((if (falta != null && falta < PERTO) DEVAGAR else NORMAL) / 3.6, sqrt(2 * FREIO * resto))
        velocidade = if (alvo > velocidade) min(alvo, velocidade + ACELERA * segundos) else maxOf(alvo, velocidade - FREIO * segundos)
        metros = min(caminho.total, metros + velocidade * segundos)
        if (caminho.total - metros < 1) velocidade = 0.0
    }

    /** Pula a reta até a próxima curva, a [falta] metros: primeiro para antes do aviso de longe, depois para antes do de perto. */
    fun adiantar(falta: Double) {
        val sobra = if (falta > 400) 330.0 else 110.0
        if (falta > sobra) metros += falta - sobra
    }

    fun posicao(quando: Long) = Posicao(aqui, 5f, velocidade.toFloat(), rumo.toFloat(), quando)

    private companion object {
        const val PERTO = 90.0
        const val DEVAGAR = 22.0
        const val NORMAL = 58.0
        const val ACELERA = 2.5
        const val FREIO = 3.0
    }
}

/** Lugares inventados, em pontos públicos da [Regiao]. */
object LugaresDeMentira : Lugares {
    private val vagas = mapOf(
        Vaga.CASA to LugarSalvo("Casa", Regiao.CASA),
        Vaga.TRABALHO to LugarSalvo("Trabalho", Regiao.TRABALHO),
        Vaga.FAVORITO_1 to LugarSalvo("Mãe", Regiao.FAVORITO_1),
        Vaga.FAVORITO_2 to LugarSalvo("Academia", Regiao.FAVORITO_2),
    )
    override fun em(vaga: Vaga) = vagas[vaga]
    override val recentes = listOf(Regiao.RECENTE, Regiao.DESTINO)
}

/** Trânsito inventado sobre as rotas do celular: a primeira fica lenta, e na atualização outra chega antes. */
class TransitoDeMentira(private val celular: Rotas) : Rotas by celular {
    override fun pedir(de: Posicao, pontos: List<Lugar>, fonte: Fonte, resposta: (RespostaRotas) -> Unit) = celular.pedir(de, pontos, Fonte.CELULAR) { r ->
        if (fonte == Fonte.CELULAR) return@pedir resposta(r)
        val primeira = r.rotas.firstOrNull() ?: return@pedir resposta(r)
        fun responder(outra: Rota?) {
            // Em rota, o caminho em uso atrasa até o outro chegar 4 min antes, para a oferta de trocar aparecer.
            val atraso = if (fonte == Fonte.SO_TRANSITO && outra != null) maxOf(0.0, outra.segundos + 240 - primeira.segundos) else 0.0
            resposta(RespostaRotas(listOfNotNull(inventar(primeira, true, atraso), outra?.let { inventar(it, false, 0.0) })))
        }
        val outra = r.rotas.getOrNull(1)
        // Sem outro caminho do celular, vale o que passa pelo desvio, enquanto ele está à frente.
        if (outra != null || pontos.size > 1 || !(de.lugar.latitude > Regiao.DESVIO.latitude && pontos.last().latitude < Regiao.DESVIO.latitude)) return@pedir responder(outra)
        celular.pedir(de, listOf(Regiao.DESVIO) + pontos, Fonte.CELULAR) { responder(it.rotas.firstOrNull()?.let(::semParada)) }
    }

    override fun tempo(rota: Rota, metros: Double, resposta: (Rota?) -> Unit) {
        val falta = rota.caminho.parte(metros, rota.caminho.total)
        resposta(inventar(Rota(Caminho(falta), emptyList(), listOf(0.0 to 0.0, Caminho(falta).total to rota.faltam(metros)), null), true, 420.0))
    }

    /** A passagem pelo desvio é só um caminho, não uma parada. */
    private fun semParada(r: Rota) = Rota(r.caminho, r.curvas.filter { it.giro != Giro.PARADA }, listOf(0.0 to 0.0, r.caminho.total to r.segundos), r.principal)

    private fun inventar(rota: Rota, lenta: Boolean, atraso: Double): Rota {
        val total = rota.caminho.total
        val lentos = if (lenta) listOf(Lento(total * 0.05, total * 0.12, false), Lento(total * 0.12, total * 0.16, true)) else emptyList()
        return Rota(rota.caminho, rota.curvas, listOf(0.0 to 0.0, total to rota.segundos + atraso), rota.principal, transito = true, lentos = lentos, paradas = rota.paradas)
    }
}

/** Farmácias inventadas, para qualquer pedido. */
object BuscaDeMentira : Busca {
    private val farmacias = Regiao.FARMACIAS.mapIndexed { i, (nome, detalhe, lugar) -> Achado(nome, detalhe, lugar, "$i", 0.0, null) }

    override fun procurar(pedido: Pedido.Procurar, carro: Lugar, resposta: (RespostaBusca) -> Unit) = resposta(RespostaBusca(farmacias))
    override fun abrir(codigo: String, resposta: (RespostaBusca) -> Unit) = resposta(RespostaBusca(farmacias.filter { it.codigo == codigo }))
}

/** Uma viagem de exemplo na [Regiao], sem GPS, sem internet e sem mexer nos lugares da pessoa. */
class ViagemSimulada(private val rotas: Rotas) {
    val sessao = SessaoGps(TransitoDeMentira(rotas), BuscaDeMentira, LugaresDeMentira, transitoACadaMs = 15_000, agora = SystemClock::elapsedRealtime)
    private val principal = Handler(Looper.getMainLooper())
    private val carro = CarroDeMentira(Caminho(listOf(Regiao.PARTIDA, Terra.adiante(Regiao.PARTIDA, 110.0, 30.0))))
    private var seguindo: Caminho? = null
    private var foraDaRota = false

    var semSinal = false
        private set

    private val aCadaSegundo = object : Runnable {
        override fun run() {
            principal.postDelayed(this, 1000)
            val rota = sessao.navegador?.rota
            if (rota != null && rota.caminho !== seguindo) {
                val primeira = seguindo == null
                seguindo = rota.caminho
                foraDaRota = false
                carro.seguir(rota.caminho)
                if (primeira) adiantar()
            }
            carro.andar(1.0, rota?.takeIf { !foraDaRota }?.proximas(carro.metros)?.first?.let { it.em - carro.metros }, parar = rota == null && seguindo != null)
            if (!semSinal) sessao.chegou(carro.posicao(SystemClock.elapsedRealtime())) else sessao.passo()
        }
    }

    fun comecar() {
        val destino = LugaresDeMentira.recentes.last()
        val aqui = carro.posicao(SystemClock.elapsedRealtime())
        sessao.chegou(aqui)
        rotas.pedir(aqui, listOf(destino.lugar!!), Fonte.CELULAR) { r ->
            val rota = r.rotas
            if (rota.isNotEmpty() && sessao.tela == TelaGps.MAPA && sessao.navegador == null) sessao.comecar(Destino(destino.nome, destino.lugar), rota.first())
        }
        aCadaSegundo.run()
    }

    fun parar() = principal.removeCallbacksAndMessages(null)

    fun alternarSinal() {
        semSinal = !semSinal
    }

    fun adiantar() {
        val rota = sessao.navegador?.takeIf { it.fase == Fase.EM_ROTA && !foraDaRota }?.rota ?: return
        rota.proximas(carro.metros).first?.let { carro.adiantar(it.em - carro.metros) }
    }

    /** O carro passa a seguir para uns 500 m ao lado, do outro lado da próxima curva. */
    fun sairDaRota() {
        val nav = sessao.navegador ?: return
        if (foraDaRota || nav.fase != Fase.EM_ROTA) return
        val lado = if (nav.rota.proximas(carro.metros).first?.giro?.paraEsquerda == true) 90.0 else -90.0
        rotas.pedir(carro.posicao(SystemClock.elapsedRealtime()), listOf(Terra.adiante(carro.aqui, carro.rumo + lado, 500.0)), Fonte.CELULAR) { r ->
            val desvio = r.rotas
            if (desvio.isEmpty() || nav.rota.caminho !== seguindo) return@pedir
            foraDaRota = true
            carro.seguir(desvio.first().caminho)
        }
    }
}
