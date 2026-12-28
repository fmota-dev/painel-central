package br.painelcentral

import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** Contas sobre o mapa, em metros e graus. Serve para distâncias de uma viagem de carro. */
object Terra {
    const val METROS_POR_GRAU = 111_320.0

    fun metros(a: Lugar, b: Lugar): Double {
        val altura = sin(Math.toRadians(b.latitude - a.latitude) / 2)
        val lado = sin(Math.toRadians(b.longitude - a.longitude) / 2)
        val h = altura * altura + cos(Math.toRadians(a.latitude)) * cos(Math.toRadians(b.latitude)) * lado * lado
        return 2 * METROS_POR_GRAU * Math.toDegrees(asin(min(1.0, sqrt(h))))
    }

    /** Para onde se vai de [a] a [b], de 0 (norte) a 360, no sentido do relógio. */
    fun rumo(a: Lugar, b: Lugar): Double {
        val leste = (b.longitude - a.longitude) * cos(Math.toRadians(a.latitude))
        return (Math.toDegrees(atan2(leste, b.latitude - a.latitude)) + 360) % 360
    }

    /** Quanto virar de [de] para [para], de -180 a 180; positivo é para a direita. */
    fun virada(de: Double, para: Double) = ((para - de + 540) % 360 + 360) % 360 - 180

    fun adiante(de: Lugar, rumo: Double, metros: Double): Lugar {
        val r = Math.toRadians(rumo)
        return Lugar(
            de.latitude + cos(r) * metros / METROS_POR_GRAU,
            de.longitude + sin(r) * metros / METROS_POR_GRAU / cos(Math.toRadians(de.latitude)),
        )
    }
}

/** Uma medida do GPS. [velocidade] em metros por segundo, [quando] no relógio que não para. */
data class Posicao(val lugar: Lugar, val erro: Float, val velocidade: Float?, val rumo: Float?, val quando: Long) {
    val boa get() = erro <= ERRO_MAXIMO

    /** Parado, o GPS inventa a direção. */
    val rumoFirme get() = rumo?.toDouble()?.takeIf { (velocidade ?: 0f) >= ANDANDO }

    companion object {
        const val ERRO_MAXIMO = 50f
        const val ANDANDO = 2f
    }
}

/** Ponto do caminho mais perto de uma posição: a quantos [metros] do começo, e a que distância dela. */
data class NoCaminho(val metros: Double, val longe: Double)

/** Linha de uma rota sobre as ruas. */
class Caminho(val pontos: List<Lugar>) {
    private val soma = DoubleArray(pontos.size).also { for (i in 1 until pontos.size) it[i] = it[i - 1] + Terra.metros(pontos[i - 1], pontos[i]) }

    init {
        require(pontos.size >= 2) { "caminho sem pontos" }
    }

    val total get() = soma.last()

    /** Metros do começo até o ponto de número [indice]. */
    fun ate(indice: Int) = soma[indice.coerceIn(0, soma.size - 1)]

    private fun trecho(metros: Double): Int {
        val achado = soma.binarySearch(metros)
        return (if (achado >= 0) achado + 1 else -achado - 1).coerceIn(1, soma.size - 1)
    }

    fun em(metros: Double): Lugar {
        val m = metros.coerceIn(0.0, total)
        val i = trecho(m)
        val tamanho = soma[i] - soma[i - 1]
        val f = if (tamanho == 0.0) 0.0 else (m - soma[i - 1]) / tamanho
        val a = pontos[i - 1]
        val b = pontos[i]
        return Lugar(a.latitude + (b.latitude - a.latitude) * f, a.longitude + (b.longitude - a.longitude) * f)
    }

    /** Para onde o caminho vai ali; olha um pouco à frente, para a câmera começar a virar antes da esquina. */
    fun rumo(metros: Double, atras: Double = 4.0, frente: Double = 22.0): Double {
        val m = metros.coerceIn(0.0, total)
        val a = em(m - atras)
        val b = em(m + frente)
        return if (a == b) 0.0 else Terra.rumo(a, b)
    }

    fun parte(de: Double, ate: Double): List<Lugar> {
        val a = de.coerceIn(0.0, total)
        val b = ate.coerceIn(a, total)
        return buildList {
            add(em(a))
            for (i in soma.indices) if (soma[i] > a && soma[i] < b) add(pontos[i])
            add(em(b))
        }
    }

    /**
     * Onde [lugar] cai no caminho. Um caminho pode passar duas vezes pela mesma rua, na ida e na volta do retorno: entre
     * trechos igualmente perto, ganha o que vai para o mesmo lado que o carro e o mais perto de onde ele era [esperado].
     */
    fun projetar(lugar: Lugar, rumo: Double? = null, esperado: Double? = null): NoCaminho {
        val porLongitude = cos(Math.toRadians(lugar.latitude)) * Terra.METROS_POR_GRAU
        var melhor = NoCaminho(0.0, Double.MAX_VALUE)
        var menor = Double.MAX_VALUE
        for (i in 1 until pontos.size) {
            val ax = (pontos[i - 1].longitude - lugar.longitude) * porLongitude
            val ay = (pontos[i - 1].latitude - lugar.latitude) * Terra.METROS_POR_GRAU
            val dx = (pontos[i].longitude - lugar.longitude) * porLongitude - ax
            val dy = (pontos[i].latitude - lugar.latitude) * Terra.METROS_POR_GRAU - ay
            val quadrado = dx * dx + dy * dy
            if (quadrado == 0.0) continue
            val f = (-(ax * dx + ay * dy) / quadrado).coerceIn(0.0, 1.0)
            val longe = hypot(ax + f * dx, ay + f * dy)
            val metros = soma[i - 1] + (soma[i] - soma[i - 1]) * f
            var custo = longe
            if (rumo != null && abs(Terra.virada(Math.toDegrees(atan2(dx, dy)), rumo)) > 100) custo += OUTRO_LADO
            if (esperado != null) custo += min(DESVIO_MAXIMO, abs(metros - esperado) * DESVIO)
            if (custo < menor) {
                menor = custo
                melhor = NoCaminho(metros, longe)
            }
        }
        return melhor
    }

    private companion object {
        const val OUTRO_LADO = 30.0
        const val DESVIO = 0.02
        const val DESVIO_MAXIMO = 40.0
    }
}

/** O que fazer na esquina. */
enum class Giro {
    RETO, DIREITA, ESQUERDA, LEVE_DIREITA, LEVE_ESQUERDA, RETORNO, ROTATORIA, PARADA, CHEGADA;

    val paraEsquerda get() = this == ESQUERDA || this == LEVE_ESQUERDA
}

/** Uma instrução, a [em] metros do começo da rota. */
data class Curva(val em: Double, val giro: Giro, val rua: String? = null, val saida: Int? = null) {
    /** O que o cartão diz embaixo da distância. */
    fun texto(destino: String) = when {
        giro == Giro.CHEGADA -> "Chegada: $destino"
        giro == Giro.PARADA -> "Parada: $destino"
        giro == Giro.ROTATORIA -> if (saida == null) "Na rotatória" else "Na rotatória, ${saida}ª saída"
        rua != null -> rua
        giro == Giro.RETORNO -> "Faça o retorno"
        giro.paraEsquerda -> "Saída à esquerda"
        giro == Giro.RETO -> "Siga em frente"
        else -> "Saída à direita"
    }
}

/** A velocidade permitida entre dois metros do caminho. */
data class Limite(val de: Double, val ate: Double, val kmh: Int)

/** Caminho com as instruções e o tempo. [marcos] diz em quantos segundos se chega a cada metro. */
class Rota(
    val caminho: Caminho,
    val curvas: List<Curva>,
    private val marcos: List<Pair<Double, Double>>,
    /** A rua em que se anda mais. */
    val principal: String?,
    val daHere: Boolean = false,
    /** O tempo e os [lentos] contam o trânsito de agora. */
    val transito: Boolean = false,
    val lentos: List<Lento> = emptyList(),
    /** Segundos com as ruas livres. */
    val livre: Double = marcos.last().second,
    /** Como pedir de novo o tempo desta rota à HERE. */
    val codigo: String? = null,
    /** A que metro fica cada parada antes do destino. */
    val paradas: List<Double> = emptyList(),
    /** Só a HERE os dá. */
    val limites: List<Limite> = emptyList(),
    /** Como o [caminho] saiu do traço de quem fez a rota; nulo quando é o próprio traço. */
    private val encaixe: Encaixe? = null,
) {
    /** A mesma rota sobre as [ruas] do celular, que são as do mapa: o traço da HERE cai às vezes na pista contrária. */
    fun nasRuas(ruas: Caminho?): Rota {
        val e = ruas?.let { RegrasTraco.encaixar(caminho, it) } ?: return this
        return Rota(
            e.caminho, curvas.map { it.copy(em = e.novo(it.em)) }, marcos.map { (m, s) -> e.novo(m) to s }, principal, daHere, transito,
            lentos.map { it.copy(de = e.novo(it.de), ate = e.novo(it.ate)) }, livre, codigo, paradas.map(e::novo),
            limites.map { it.copy(de = e.novo(it.de), ate = e.novo(it.ate)) }, e,
        )
    }

    /** O ponto a [metros] do começo, no traço de quem fez a rota: é o que ele reconhece ao dar de novo o tempo dela. */
    fun noTracoOriginal(metros: Double) = encaixe?.let { it.original.em(it.antigo(metros)) } ?: caminho.em(metros)

    fun limite(metros: Double) = limites.firstOrNull { metros >= it.de && metros < it.ate }?.kmh

    /** A mesma rota, com o tempo e o trânsito que [nova] diz para o que falta a partir de [metros]. */
    fun comTransito(metros: Double, nova: Rota): Rota {
        val passados = segundos - faltam(metros)
        val escala = (caminho.total - metros) / nova.caminho.total
        fun aqui(m: Double) = metros + m * escala
        val inicio = if (metros > 0) listOf(0.0 to 0.0) else emptyList()
        return Rota(
            caminho, curvas, inicio + nova.marcos.map { (m, s) -> aqui(m) to passados + s }, principal, daHere, transito = true,
            lentos = nova.lentos.map { Lento(aqui(it.de), aqui(it.ate), it.parado) }, livre = passados + nova.livre,
            codigo = nova.codigo ?: codigo, paradas = paradas,
            limites = nova.limites.map { Limite(aqui(it.de), aqui(it.ate), it.kmh) }.ifEmpty { limites }, encaixe = encaixe,
        )
    }

    val segundos get() = marcos.last().second

    /** Segundos de [metros] até o fim. */
    fun faltam(metros: Double): Double {
        val i = marcos.indexOfFirst { it.first > metros }
        if (i < 0) return 0.0
        if (i == 0) return segundos
        val (m0, s0) = marcos[i - 1]
        val (m1, s1) = marcos[i]
        return segundos - (s0 + (s1 - s0) * (metros - m0) / (m1 - m0))
    }

    /** A primeira instrução ainda à frente, e a que vem depois dela, sem as [feitas] primeiras paradas. */
    fun proximas(metros: Double, feitas: Int = 0): Pair<Curva?, Curva?> {
        val cumprida = paradas.getOrNull(feitas - 1) ?: -1.0
        val faltam = curvas.asSequence().filter { it.em > metros + PASSOU && !(it.giro == Giro.PARADA && it.em <= cumprida + 1) }.take(2).toList()
        return faltam.getOrNull(0) to faltam.getOrNull(1)
    }

    private companion object {
        const val PASSOU = 3.0
    }
}

/** Para onde se vai. */
data class Destino(
    val nome: String,
    val lugar: Lugar,
    /** O código dele na HERE, se veio de uma busca. */
    val codigo: String? = null,
    /** O que a pessoa falou ou digitou: é com este nome que ele entra nos recentes. */
    val dito: String? = null,
    /** [lugar] é de onde o carro já esteve, e não da busca: só assim pode ser guardado. */
    val proprio: Boolean = true,
)

enum class Fase {
    EM_ROTA,

    /** Fora do caminho, esperando a rota nova. */
    RECALCULANDO,

    /** Fora do caminho, e nenhuma rota sai dali. */
    SEM_ROTA,
    SEM_SINAL,
    CHEGOU,
}

/** Acompanha o carro numa rota: onde ele está, o que vem à frente, se saiu do caminho e se chegou. Sem Android. */
class Navegador(rota: Rota, val destino: Destino, comecou: Long, paradas: List<Destino> = emptyList()) {
    /** As que ainda faltam, em ordem. */
    var paradas = paradas
        private set

    /** Onde o carro acabou de chegar, até ele voltar a andar. */
    var parada: Destino? = null
        private set
    private var ladoDaParada: String? = null
    private var parou = false
    private var paradaEm = 0.0

    /** Para onde se vai agora: a próxima parada ou o destino. */
    val alvo get() = paradas.firstOrNull() ?: destino

    /** Por onde a rota ainda passa, o destino por último. */
    val pontos get() = (paradas + destino).map { it.lugar }

    /** A que metro fica cada parada que falta: a rota pode ter sido feita antes de alguma já cumprida. */
    val metrosDasParadas get() = rota.paradas.takeLast(paradas.size)
    private val fimDoAlvo get() = if (paradas.isEmpty()) rota.caminho.total else metrosDasParadas.firstOrNull() ?: rota.caminho.total

    var rota = rota
        private set
    var fase = Fase.EM_ROTA
        private set

    /** Quanto do caminho já ficou para trás. */
    var metros = 0.0
        private set
    var posicao: Posicao? = null
        private set
    private var ultimaBoa = comecou
    private var foraDesde: Long? = null
    private var contraDesde: Long? = null
    private var outraDesde: Long? = null
    private var voltouDesde: Long? = null
    private var paradoDesde: Long? = null
    private var andou = false
    private var antesDoSinal = Fase.EM_ROTA

    val restante get() = max(0.0, rota.caminho.total - metros)
    val segundos get() = rota.faltam(metros)

    /** Estacionar perto da parada já a cumpre, e aí ela ainda está à frente na linha, mas não é mais instrução. */
    val proximas get() = rota.proximas(metros, rota.paradas.size - paradas.size)

    /** O carro está noutra rua, e não na linha da rota. */
    val foraDaRota get() = fase == Fase.RECALCULANDO || fase == Fase.SEM_ROTA

    /** Com o carro na rota e a posição recente. */
    fun confiavel(agora: Long) = fase == Fase.EM_ROTA && agora - ultimaBoa <= RECENTE_MS

    /** Curva e distância só quando são de confiar. */
    fun curva(agora: Long): Pair<Curva, Double>? {
        if (!confiavel(agora)) return null
        return proximas.first?.let { it to it.em - metros }
    }

    fun posicao(nova: Posicao) {
        if (fase == Fase.CHEGOU || !nova.boa) return
        val vinhaSemSinal = fase == Fase.SEM_SINAL
        val passou = nova.quando - ultimaBoa
        ultimaBoa = nova.quando
        posicao = nova
        if (vinhaSemSinal) {
            fase = antesDoSinal
            esquecerSuspeitas()
        }
        val previsto = metros + (nova.velocidade ?: 0f) * min(passou, LACUNA_MS) / 1000.0
        val aqui = rota.caminho.projetar(nova.lugar, nova.rumoFirme, previsto.takeIf { !vinhaSemSinal })
        val rumo = nova.rumoFirme
        val contra = rumo != null && abs(Terra.virada(rota.caminho.rumo(aqui.metros, atras = 10.0, frente = 10.0), rumo)) > CONTRAMAO
        if (aqui.longe <= FORA_M) metros = aqui.metros
        if ((nova.velocidade ?: 0f) >= Posicao.ANDANDO) andou = true
        seguirDaParada(nova)
        if (chegou(nova, aqui)) {
            if (paradas.isEmpty()) {
                fase = Fase.CHEGOU
                parada = null
                return
            }
            chegarNaParada(nova)
        }
        // Na parada, entrar no posto ou no estacionamento não é sair da rota.
        if (parada != null) return esquecerSuspeitas()
        val quando = nova.quando
        foraDesde = if (aqui.longe > FORA_M) foraDesde ?: quando else null
        contraDesde = if (contra) contraDesde ?: quando else null
        voltouDesde = if (aqui.longe <= VOLTOU_M && !contra && outraDesde == null) voltouDesde ?: quando else null
        when (fase) {
            Fase.EM_ROTA -> if (durou(foraDesde, quando, FORA_MS) || durou(contraDesde, quando, FORA_MS)) sair()
            Fase.RECALCULANDO, Fase.SEM_ROTA -> if (rumo != null && durou(voltouDesde, quando, VOLTOU_MS)) fase = Fase.EM_ROTA
            else -> Unit
        }
    }

    private fun chegarNaParada(nova: Posicao) {
        ladoDaParada = lado()
        parada = paradas.first()
        paradaEm = metros
        paradas = paradas.drop(1)
        parou = (nova.velocidade ?: 0f) < PARADO
        andou = false
        paradoDesde = null
        if (fase != Fase.EM_ROTA) fase = Fase.EM_ROTA
    }

    /** Parou e voltou a andar, ou passou direto. */
    private fun seguirDaParada(nova: Posicao) {
        val onde = parada ?: return
        val velocidade = nova.velocidade ?: 0f
        if (velocidade < PARADO) parou = true
        if (parou && velocidade >= Posicao.ANDANDO || !parou && (metros - paradaEm > PASSOU_DIRETO_M || Terra.metros(nova.lugar, onde.lugar) > SAIU_M)) parada = null
    }

    /**
     * Em que ponto do mapa o carro estava em [quando], segundo as ruas do celular. A mais de [OUTRA_RUA_M] da rota, é outra
     * rua: numa posição só é engano comum, por isso só conta quando dura.
     */
    fun naRua(ponto: Lugar?, quando: Long) {
        if (fase == Fase.CHEGOU || fase == Fase.SEM_SINAL || parada != null) return
        val outra = ponto != null && rota.caminho.projetar(ponto).longe > OUTRA_RUA_M
        outraDesde = if (outra) outraDesde ?: quando else null
        if (outra) voltouDesde = null
        if (fase == Fase.EM_ROTA && durou(outraDesde, quando, OUTRA_MS)) sair()
    }

    /** Chamado de tempo em tempo: é a falta de posição que o relógio percebe. */
    fun relogio(agora: Long) {
        if (fase == Fase.CHEGOU || fase == Fase.SEM_SINAL || agora - ultimaBoa < SEM_SINAL_MS) return
        antesDoSinal = fase
        fase = Fase.SEM_SINAL
        paradoDesde = null
    }

    fun trocar(nova: Rota) {
        rota = nova
        metros = posicao?.let { nova.caminho.projetar(it.lugar, it.rumoFirme, 0.0).metros } ?: 0.0
        esquecerSuspeitas()
        if (fase == Fase.SEM_SINAL) antesDoSinal = Fase.EM_ROTA else fase = Fase.EM_ROTA
    }

    /** Só o tempo e o trânsito mudaram: o caminho é o mesmo, e nada do que se sabia dele se perde. */
    fun atualizar(mesma: Rota) {
        rota = mesma
    }

    fun semRota() {
        if (fase == Fase.RECALCULANDO) fase = Fase.SEM_ROTA
        if (fase == Fase.SEM_SINAL && antesDoSinal == Fase.RECALCULANDO) antesDoSinal = Fase.SEM_ROTA
    }

    /** Falta tão pouco que o destino aparece na janela, ou o carro parou perto dele: um portão, uma vaga na rua ao lado. */
    private fun chegou(nova: Posicao, aqui: NoCaminho): Boolean {
        val parado = nova.velocidade != null && nova.velocidade < PARADO
        paradoDesde = if (parado) paradoDesde ?: nova.quando else null
        if (fase == Fase.EM_ROTA && aqui.longe <= FORA_M && fimDoAlvo - aqui.metros < CHEGOU_M) return true
        return andou && durou(paradoDesde, nova.quando, PARADO_MS) && Terra.metros(nova.lugar, alvo.lugar) < PERTO_M
    }

    private fun sair() {
        fase = Fase.RECALCULANDO
        voltouDesde = null
    }

    private fun esquecerSuspeitas() {
        foraDesde = null
        contraDesde = null
        outraDesde = null
        voltouDesde = null
    }

    private fun durou(desde: Long?, agora: Long, quanto: Long) = desde != null && agora - desde >= quanto

    /** De que lado da rua fica a [parada] a que se chegou, ou para onde se vai; nulo quando é o próprio fim do caminho. */
    fun lado(): String? {
        if (parada != null) return ladoDaParada
        val fim = rota.caminho.em(fimDoAlvo)
        if (Terra.metros(fim, alvo.lugar) < SEM_LADO_M) return null
        val vindo = rota.caminho.rumo(fimDoAlvo, atras = 20.0, frente = 0.0)
        return if (Terra.virada(vindo, Terra.rumo(fim, alvo.lugar)) > 0) "à direita" else "à esquerda"
    }

    companion object {
        const val FORA_M = 50.0
        const val FORA_MS = 5_000L
        const val OUTRA_RUA_M = 18.0
        const val OUTRA_MS = 3_000L
        const val SEM_SINAL_MS = 10_000L
        const val RECENTE_MS = 4_000L
        const val CHEGOU_M = 40.0
        /** Parado a esta distância já é chegar. Mais longe, um sinal vermelho antes do destino encerrava a rota. */
        const val PERTO_M = 60.0
        private const val SAIU_M = 150.0
        const val PARADO_MS = 20_000L
        private const val PASSOU_DIRETO_M = 100.0
        private const val PARADO = 0.8f
        private const val CONTRAMAO = 120.0
        private const val VOLTOU_M = 15.0
        private const val VOLTOU_MS = 3_000L
        private const val LACUNA_MS = 5_000L
        private const val SEM_LADO_M = 8.0
    }
}

/**
 * Sem rota, onde desenhar o carro: na rua mais perto, porque o erro do GPS o poria no meio das casas. Só o desenho muda;
 * rotas e avisos seguem com a posição medida.
 */
class CarroNaRua {
    private var medida: Lugar? = null
    private var desenho: Posicao? = null

    /** [rua] é o ponto da rua para [nova]; nulo se não há rua por perto. */
    fun chegou(nova: Posicao, rua: Lugar?) {
        val antes = desenho
        val base = medida
        // Parado, a posição treme, e o carro pularia de uma rua para outra.
        if (nova.rumoFirme == null && antes != null && base != null && Terra.metros(base, nova.lugar) < TREMOR_M) {
            desenho = nova.copy(lugar = antes.lugar)
            return
        }
        if (rua == null || Terra.metros(rua, nova.lugar) > LONGE_M) return esquecer()
        medida = nova.lugar
        desenho = nova.copy(lugar = rua)
    }

    fun esquecer() {
        medida = null
        desenho = null
    }

    /** A conta da rua chega depois da posição: por um instante vale a da anterior. */
    fun em(crua: Posicao) = desenho?.takeIf { crua.quando - it.quando in 0..VELHA_MS } ?: crua

    companion object {
        /** Mais longe que isto da rua, é um estacionamento ou um terreno: ali o carro fica onde o GPS diz. */
        const val LONGE_M = 40.0
        const val TREMOR_M = 25.0
        const val VELHA_MS = 3_000L
    }
}

/** O que o mapa mostra num instante. */
data class Quadro(val lugar: Lugar, val rumo: Double, val zoom: Double)

/**
 * Leva o mapa atrás do carro sem trancos: a posição vem uma vez por segundo, e entre uma e outra ele segue na mesma
 * velocidade. Com tudo parado não devolve quadro nenhum, para não mandar imagem à toa à central.
 */
class CameraGps {
    private var atual: Quadro? = null
    private var antes = 0L
    private var metros: Double? = null
    private var daRota: Rota? = null

    /** Quanto a pessoa aproximou ou afastou, por cima do que a câmera escolhe sozinha. */
    private var ajuste = 0.0
    private var escolhido = 16.3

    /** Os botões de zoom, com o mapa seguindo o carro. */
    fun aproximar(mais: Boolean) {
        // O que passa do limite do mapa não se acumula: senão o toque contrário pareceria não responder.
        ajuste = dentro(dentro(escolhido + ajuste) + if (mais) PASSO_ZOOM else -PASSO_ZOOM) - escolhido
    }

    fun semAjuste() {
        ajuste = 0.0
    }

    /** A próxima chamada desenha, mesmo sem nada ter mudado. */
    fun recomecar() {
        atual = null
    }

    /** Onde o carro aparece na rota; nulo sem ela. */
    val naRota get() = metros

    fun passo(agora: Long, posicao: Posicao, navegador: Navegador?): Quadro? {
        val velho = atual
        val dt = if (velho == null) 0.0 else ((agora - antes) / 1000.0).coerceIn(0.0, 0.2)
        antes = agora
        val velocidade = (posicao.velocidade ?: 0f).toDouble().let { if (it < PARADO) 0.0 else it }
        val seguido = velocidade * ((agora - posicao.quando) / 1000.0).coerceIn(0.0, ADIVINHA_S)
        val rota = navegador?.rota.takeIf { navegador?.fase == Fase.EM_ROTA || navegador?.fase == Fase.SEM_SINAL || navegador?.fase == Fase.CHEGOU }

        val lugar: Lugar
        val rumo: Double
        if (rota != null) {
            val alvo = min(navegador!!.metros + seguido, rota.caminho.total)
            val onde = metros.takeIf { daRota === rota }
            val novo = if (onde == null || abs(alvo - onde) > SALTO_M) alvo else aproximar(onde + velocidade * dt, alvo, dt)
            metros = novo
            lugar = rota.caminho.em(novo)
            rumo = rota.caminho.rumo(min(novo, rota.caminho.total - 5))
        } else {
            metros = null
            rumo = posicao.rumoFirme ?: velho?.rumo ?: posicao.rumo?.toDouble() ?: 0.0
            val alvo = Terra.adiante(posicao.lugar, rumo, seguido)
            lugar = if (velho == null || Terra.metros(velho.lugar, alvo) > SALTO_M) alvo else {
                val f = min(1.0, dt * PRESSA)
                val levado = Terra.adiante(velho.lugar, rumo, velocidade * dt)
                Lugar(levado.latitude + (alvo.latitude - levado.latitude) * f, levado.longitude + (alvo.longitude - levado.longitude) * f)
            }
        }
        daRota = rota

        val falta = if (rota == null) null else navegador!!.proximas.first?.let { it.em - navegador.metros }
        escolhido = zoom(rota != null, falta, velocidade * 3.6)
        val zoom = dentro(escolhido + ajuste)
        val f = min(1.0, dt * PRESSA)
        // Quase lá já é lá: senão o fim do movimento seriam muitos desenhos que ninguém nota.
        val falta360 = velho?.let { Terra.virada(it.rumo, rumo) } ?: 0.0
        val novo = Quadro(
            lugar,
            if (velho == null || abs(falta360) < 0.7) rumo else (velho.rumo + falta360 * f + 360) % 360,
            if (velho == null || abs(zoom - velho.zoom) < 0.03) zoom else velho.zoom + (zoom - velho.zoom) * f,
        )
        val mudou = velho == null || Terra.metros(velho.lugar, novo.lugar) > 0.05 || abs(Terra.virada(velho.rumo, novo.rumo)) > 0.05 ||
            abs(velho.zoom - novo.zoom) > 0.002
        if (mudou) atual = novo
        return novo.takeIf { mudou }
    }

    private fun aproximar(de: Double, para: Double, dt: Double) = de + (para - de) * min(1.0, dt * PRESSA)

    companion object {
        /**
         * Quantos metros à frente do carro a linha da rota começa, para nascer escondida embaixo dele. O desenho do carro cobre
         * uns 40 pontos da tela à frente de onde ele está; com o mapa inclinado, 40 do mapa ocupam menos que isso, e sobra folga para o
         * corte da linha e para a ponta redonda dela.
         */
        fun sobOCarro(zoom: Double) = 40 * METROS_NO_ZOOM_0 / 2.0.pow(zoom)

        /** Metros em cada ponto do mapa no zoom 0, na altura da [Regiao]. */
        private val METROS_NO_ZOOM_0 = 78_271.5 * kotlin.math.cos(Math.toRadians(Regiao.PARTIDA.latitude))

        /** Perto da curva aproxima; depressa, mostra mais longe. */
        fun zoom(emRota: Boolean, faltaParaCurva: Double?, kmh: Double) = when {
            !emRota -> 16.3
            faltaParaCurva != null && faltaParaCurva < 220 -> 17.4
            kmh > 60 -> 15.7
            else -> 16.5
        }

        /** Mais longe já não se lê rua; mais perto, só há o desenho dela. */
        fun dentro(zoom: Double) = zoom.coerceIn(9.0, 18.5)

        const val PASSO_ZOOM = 0.8
        private const val PRESSA = 2.5
        private const val SALTO_M = 80.0
        private const val ADIVINHA_S = 3.0
        private const val PARADO = 0.8
    }
}

/** Quantos desenhos por segundo o mapa pode fazer nesta conexão; quem envia a imagem, em outra linha de execução, avisa do engasgo. */
object RitmoMapa {
    const val NORMAL = 30
    const val DEVAGAR = 15

    @Volatile
    private var engasgouNa = -1

    /** Verdadeiro se foi agora que o ritmo caiu. */
    fun enviou(conexao: Int, demora: Long, mapaNaTela: Boolean): Boolean {
        if (!mapaNaTela || !RitmoImagemCompleta.engasgou(demora) || engasgouNa == conexao) return false
        engasgouNa = conexao
        return true
    }

    fun quadros(conexao: Int) = if (engasgouNa == conexao) DEVAGAR else NORMAL
}

/**
 * Com o carro parado o mapa não se redesenha, e a superfície dele às vezes nasce preta, ou fica assim quando uma ligação
 * mexe nas telas (visto no emulador, 2026-12-26). Algumas repinturas depois de cada um desses momentos o devolvem.
 */
class Repintura {
    private var desde = 0L
    private var feitas = QUANDO.size
    private var porCima: Any? = null

    fun recomecar(agora: Long) {
        desde = agora
        feitas = 0
    }

    /** [oQue] está sobre o mapa: ligação, mensagem. */
    fun hora(agora: Long, oQue: Any?): Boolean {
        if (oQue != porCima) {
            porCima = oQue
            recomecar(agora)
        }
        if (feitas == QUANDO.size || agora - desde < QUANDO[feitas]) return false
        feitas++
        return true
    }

    private companion object {
        val QUANDO = longArrayOf(500, 1000, 2000, 4000, 8000)
    }
}

/** Textos do GPS. */
object TextosGps {
    /** Distância até a curva: número e unidade. Perto, de 10 em 10; longe, de 50 em 50. */
    fun distancia(metros: Double): Pair<String, String> {
        if (metros >= 1000) return quilometros(metros) to "km"
        val passo = if (metros > 300) 50 else 10
        val redondo = max(10, (metros / passo).roundToInt() * passo)
        return if (redondo >= 1000) "1,0" to "km" else redondo.toString() to "m"
    }

    fun quilometros(metros: Double): String {
        val decimos = (metros / 100).roundToInt()
        return "${decimos / 10},${decimos % 10}"
    }

    fun minutos(segundos: Double) = max(1, (segundos / 60).roundToInt())

    /** O nome curto, como se fala: "Campos Sales". */
    fun semAvenida(rua: String) = rua.replace(TIPO, "").ifEmpty { rua }

    private val TIPO = Regex("""^(Avenida|Rua|Rodovia|Travessa) ((Engenheiro|Senador|Governador|Deputado|Doutor|Coronel|Capitão|Prefeito|Presidente|General|Professor|Almirante) )?""")

    fun chegou(nome: String, lado: String?) = if (lado == null) nome else "$nome, $lado"
}

enum class EntradaGps(val recado: String?) {
    ABRIR(null),
    SEM_TELA_CHEIA("O GPS precisa da tela cheia"),
    SEM_DADOS("Falta instalar os dados do GPS pelo PC");

    companion object {
        fun ao(conectada: Boolean, telaCheia: Boolean, dados: Boolean) = when {
            // Sem o cabo, o GPS vale no próprio celular, na proporção da central.
            conectada && !telaCheia -> SEM_TELA_CHEIA
            !dados -> SEM_DADOS
            else -> ABRIR
        }
    }
}
