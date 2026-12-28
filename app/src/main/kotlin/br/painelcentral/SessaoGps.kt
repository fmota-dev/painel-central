package br.painelcentral

/** O que o GPS mostra por cima do mapa, ou no lugar dele. */
enum class TelaGps { MAPA, DESTINO, OUVINDO, DIGITANDO, ACHADOS, CAMINHOS, LEGENDA }

/** O que aconteceu, para o registro: nunca o lugar, a rua nem a posição. */
enum class EventoGps(val linha: String) {
    COMECOU("GPS: rota começou, do celular"),
    COMECOU_HERE("GPS: rota começou, da HERE"),
    RECALCULOU("GPS: rota recalculada, do celular"),
    RECALCULOU_HERE("GPS: rota recalculada, da HERE"),
    TROCOU("GPS: rota trocada por outra mais rápida, da HERE"),
    SEM_ROTA("GPS: nenhuma rota saiu dali"),
    CHEGOU("GPS: chegou"),
    ENCERROU("GPS: rota encerrada"),
}

/** Quanto falta até um lugar, como "Para onde?" mostra. */
data class Minutos(val valor: Int, val lento: Boolean)

/** Outro caminho, mais rápido que o de agora. */
class Oferta(val rota: Rota, val minutosAntes: Int, val ate: Long)

/**
 * Uma viagem: a posição do carro, o destino, os caminhos e a rota em andamento. Não depende da tela, que pode ser desmontada
 * e refeita no meio dela. Usar só na thread principal. [agora] é o relógio que não para.
 */
class SessaoGps(private val rotas: Rotas, private val busca: Busca, val lugares: Lugares, private val transitoACadaMs: Long = TRANSITO_MS, private val agora: () -> Long) {
    var tela = TelaGps.MAPA
        private set(valor) {
            field = valor
            aoExpor?.invoke()
        }

    /** Há nome de lugar à mostra: a cópia do diagnóstico para antes de a tela mudar. */
    val expoe get() = tela != TelaGps.MAPA || tocado != null || navegador?.let { it.fase == Fase.CHEGOU || it.parada != null || it.proximas.first?.giro in COM_NOME } == true
    var aoExpor: (() -> Unit)? = null
    private var expunha = false

    /** No último trecho o cartão da curva já diz "Chegada: Casa". */
    private fun conferirExposto() {
        if (expoe == expunha) return
        expunha = !expunha
        aoExpor?.invoke()
    }
    var posicao: Posicao? = null
        private set
    var navegador: Navegador? = null
        private set

    /** Destino em escolha na tela dos caminhos; nulo fora dela. */
    var escolha: Destino? = null
        private set
    var caminhos: List<Rota> = emptyList()
        private set

    /** Os caminhos ainda não vieram. */
    var calculando = false
        private set

    /** Minutos até cada lugar de "Para onde?". */
    val minutos = mutableMapOf<LugarSalvo, Minutos>()
    private val minutosEm = mutableMapOf<LugarSalvo, Long>()

    /** Qual dos [caminhos] a pessoa marcou. */
    var marcado = 0
        private set
    private var avisoDosCaminhos: SemTransito? = null

    /** Por que a rota está sem trânsito, enquanto é novidade. */
    var aviso: SemTransito? = null
        private set
    private var avisoAte = 0L
    var oferta: Oferta? = null
        private set
    private var recusada: Rota? = null
    private var recusadaEm = 0L
    private var transitoEm = 0L
    private var pedindoTransito = false
    private var semRotaDesde: Long? = null
    private var tentativasHere = 0
    var aoAcontecer: ((EventoGps) -> Unit)? = null

    /** Depois de cada posição e de cada passo: é a hora de a voz falar, com qualquer tela à mostra. */
    var aoPassar: ((Navegador?) -> Unit)? = null

    private val ultimas = ArrayDeque<Posicao>()
    private var conferindoRua = false
    private val carroNaRua = CarroNaRua()
    private var achandoRua = false

    /** Há mapa à mostra: sem ele, ninguém vê em que rua o carro é desenhado. */
    var comMapa: () -> Boolean = { true }

    /** Onde desenhar o carro no mapa. */
    val noMapa: Posicao? get() {
        val aqui = posicao ?: return null
        val nav = navegador
        return if (nav == null || nav.foraDaRota) carroNaRua.em(aqui) else aqui.copy(lugar = nav.rota.caminho.em(nav.metros))
    }
    private var pedindoRota = false
    private var pediuEm = 0L
    private var chegouEm = 0L

    /** Radares e lombadas do mapa; vazia até a lista ser lida. */
    var avisos: List<AvisoNaVia> = emptyList()
        set(valor) {
            field = valor
            caminhoDosAvisos = null
        }
    private var caminhoDosAvisos: Caminho? = null
    private var doCaminho: List<Pair<Double, AvisoNaVia>> = emptyList()

    /** Os que ficam na rota em uso, cada um com o metro em que está; sem rota, vazia. */
    fun avisosDaRota(): List<Pair<Double, AvisoNaVia>> {
        val caminho = navegador?.takeIf { it.fase != Fase.CHEGOU }?.rota?.caminho ?: return emptyList()
        if (caminho !== caminhoDosAvisos) {
            caminhoDosAvisos = caminho
            doCaminho = RegrasAvisos.noCaminho(caminho, avisos)
        }
        return doCaminho
    }

    /** O radar e a lombada de que avisar agora, o mais perto antes. Fora da rota ou sem sinal, nenhum: não se sabe em que rua se está. */
    fun avisosAFrente(): List<AvisoAFrente> {
        val nav = navegador ?: return RegrasAvisos.semRota(avisos, posicao, agora())
        return if (nav.confiavel(agora())) RegrasAvisos.naRota(avisosDaRota(), nav.metros, nav.posicao?.velocidade) else emptyList()
    }

    /** O limite de onde o carro está. */
    fun limite(): Int? = navegador?.takeIf { it.confiavel(agora()) }?.let { it.rota.limite(it.metros) }

    val emRota get() = navegador != null && navegador?.fase != Fase.CHEGOU

    fun chegou(nova: Posicao) {
        val nav = navegador
        if (nova.boa) {
            posicao = nova
            ultimas.addLast(nova)
            while (ultimas.size > POSICOES || nova.quando - ultimas.first().quando > POSICOES * 2000L) ultimas.removeFirst()
            if (calculando) calcular()
            tentarRetomar()
        }
        if (nova.boa && (nav == null || nav.foraDaRota)) acharRua(nova)
        if (nav == null) return
        val antes = nav.fase
        val paradaAntes = nav.parada
        nav.posicao(nova)
        val parada = nav.parada
        if (parada !== paradaAntes) {
            aoExpor?.invoke()
            parada?.codigo?.let { lugares.chegou(it, nova.lugar) }
            // Com a tela da rota aberta, a parada já cumprida sai também da escolha.
            if (parada != null && parada in paradasEscolhidas) mudarParadas(paradasEscolhidas - parada)
        }
        if (nav.fase == Fase.CHEGOU && antes != Fase.CHEGOU) {
            semMaisParada()
            chegouEm = agora()
            nav.destino.codigo?.let { lugares.chegou(it, nova.lugar) }
            aoExpor?.invoke()
            aoAcontecer?.invoke(EventoGps.CHEGOU)
        }
        if (nova.boa) conferirRua(nav)
        passo()
    }

    /** Sem rota, ou fora dela: em que rua desenhar o carro. */
    private fun acharRua(nova: Posicao) {
        // O encaixe pede ao menos duas posições.
        if (achandoRua || ultimas.size < 2 || !comMapa()) return
        achandoRua = true
        rotas.ruaPerto(ultimas.toList()) { ponto ->
            achandoRua = false
            carroNaRua.chegou(nova, ponto)
        }
    }

    /** Só com o carro andando: parado, o tremor da posição o põe em qualquer rua. */
    private fun conferirRua(nav: Navegador) {
        val ultima = ultimas.last()
        if (conferindoRua || ultima.rumoFirme == null || ultimas.size < 4 || nav.fase == Fase.CHEGOU) return
        conferindoRua = true
        rotas.rua(ultimas.toList()) { ponto ->
            conferindoRua = false
            nav.naRua(ponto, ultima.quando)
            passo()
        }
    }

    /** Chamado umas vezes por segundo, com ou sem posição nova. */
    fun passo() {
        if (tocado != null && agora() >= tocadoAte) tocado = null
        andar()
        conferirExposto()
        aoPassar?.invoke(navegador)
    }

    private fun andar() {
        val nav = navegador ?: return
        nav.relogio(agora())
        if (aviso != null && agora() >= avisoAte) aviso = null
        oferta?.let { if (agora() >= it.ate) recusar(it) }
        if (nav.fase == Fase.EM_ROTA && agora() >= transitoEm) verTransito(nav)
        when (nav.fase) {
            Fase.RECALCULANDO -> recalcular(nav)
            Fase.SEM_ROTA -> if (agora() - pediuEm >= NOVA_TENTATIVA_MS) recalcular(nav)
            Fase.CHEGOU -> if (agora() - chegouEm >= CHEGADA_MS) encerrar()
            else -> Unit
        }
    }

    private fun recalcular(nav: Navegador) {
        val aqui = nav.posicao ?: return
        if (pedindoRota) return
        pedindoRota = true
        pediuEm = agora()
        oferta = null
        val pontos = nav.pontos
        rotas.pedir(aqui, nav.pontos, if (podeHere()) Fonte.UMA else Fonte.CELULAR) { r ->
            pedindoRota = false
            // A pessoa pode ter encerrado, ou o carro voltado à rota, enquanto a conta era feita.
            if (nav !== navegador || nav.fase == Fase.EM_ROTA || nav.fase == Fase.CHEGOU || nav.pontos != pontos) return@pedir
            val nova = r.rotas.firstOrNull()
            if (nova != null) {
                semRotaDesde = null
                nav.trocar(nova)
                comecouRota(nova, r.aviso)
                aoAcontecer?.invoke(if (nova.daHere) EventoGps.RECALCULOU_HERE else EventoGps.RECALCULOU)
            } else {
                if (nav.fase == Fase.RECALCULANDO) aoAcontecer?.invoke(EventoGps.SEM_ROTA)
                if (semRotaDesde == null) {
                    semRotaDesde = agora()
                    tentativasHere = 0
                }
                nav.semRota()
            }
        }
    }

    /** Sem rota dali, insistir na HERE gastaria o limite do dia: só depois de 1, 5 e 10 min. */
    private fun podeHere(): Boolean {
        val desde = semRotaDesde ?: return true
        val espera = ESPERAS_HERE_MS.getOrNull(tentativasHere) ?: return false
        if (agora() - desde < espera) return false
        tentativasHere++
        return true
    }

    private fun comecouRota(rota: Rota, motivo: SemTransito?) {
        conferirExposto()
        oferta = null
        aviso = motivo.takeIf { !rota.transito }
        avisoAte = agora() + AVISO_MS
        transitoEm = agora() + if (rota.transito) transitoACadaMs else minOf(transitoACadaMs, SEM_TRANSITO_MS)
    }

    /** O trânsito de agora no caminho em uso e, se outro chega bem antes, a oferta de trocar. */
    private fun verTransito(nav: Navegador) {
        val aqui = nav.posicao ?: return
        if (pedindoTransito) return
        pedindoTransito = true
        transitoEm = agora() + transitoACadaMs
        val caminho = nav.rota.caminho
        val pontos = nav.pontos
        fun valeAinda() = nav === navegador && nav.pontos == pontos && nav.rota.caminho === caminho && nav.fase == Fase.EM_ROTA
        rotas.pedir(aqui, nav.pontos, Fonte.SO_TRANSITO) { r ->
            pedindoTransito = false
            if (!valeAinda() || r.rotas.isEmpty() && !r.proibidas) return@pedir
            val (iguais, outras) = r.rotas.partition { RegrasTransito.mesmo(nav.rota, nav.metros, it) }
            val igual = iguais.firstOrNull()
            if (igual != null) return@pedir comparar(nav, igual, outras)
            val metros = nav.metros
            rotas.tempo(nav.rota, metros) { tempo -> if (tempo != null && valeAinda()) comparar(nav, tempo, outras, metros) }
        }
    }

    private fun comparar(nav: Navegador, atual: Rota, outras: List<Rota>, metros: Double = nav.metros) {
        nav.atualizar(nav.rota.comTransito(metros, atual))
        val melhor = outras.firstOrNull() ?: return
        val antes = atual.segundos - melhor.segundos
        val jaRecusada = recusada?.takeIf { agora() - recusadaEm < RECUSADA_MS }?.let { RegrasTransito.mesmo(it, it.caminho.projetar(melhor.caminho.pontos.first()).metros, melhor) } == true
        if (antes >= RegrasTransito.GANHO_S && !jaRecusada) oferta = Oferta(melhor, (antes / 60).toInt(), agora() + OFERTA_MS)
    }

    private fun recusar(o: Oferta) {
        oferta = null
        recusada = o.rota
        recusadaEm = agora()
    }

    /** O botão "Trocar". */
    fun trocar() {
        val nova = oferta?.rota ?: return
        val nav = navegador ?: return
        nav.trocar(nova)
        comecouRota(nova, null)
        aoAcontecer?.invoke(EventoGps.TROCOU)
    }

    /** O ícone do mapa em que a pessoa tocou, só sem rota. */
    var tocado: LugarNoMapa? = null
        private set
    private var tocadoAte = 0L

    /** Nulo é o toque fora dos ícones. */
    fun tocar(qual: LugarNoMapa?) {
        if (tela != TelaGps.MAPA || emRota) return
        tocado = qual
        tocadoAte = agora() + TOCADO_MS
        conferirExposto()
    }

    fun irAoTocado() {
        val alvo = tocado ?: return
        tocado = null
        // O ponto escolhido à mão entra nos recentes; o ícone está sempre ali.
        verCaminhos(if (alvo.tipo != null) Destino(alvo.nome, alvo.lugar) else Destino(alvo.nome, alvo.lugar, CodigoDoMapa.de(alvo.lugar), alvo.nome))
    }

    fun abrirLegenda() {
        tocado = null
        tela = TelaGps.LEGENDA
    }

    fun abrirDestino() {
        tocado = null
        limparBusca()
        tela = TelaGps.DESTINO
        val aqui = posicao ?: return
        for (salvo in (Vaga.entries.mapNotNull(lugares::em) + lugares.recentes).distinct()) {
            val onde = salvo.onde ?: continue
            // Só Casa e Trabalho gastam pedidos da HERE, e no máximo um a cada 5 min.
            val doDia = salvo == lugares.em(Vaga.CASA) || salvo == lugares.em(Vaga.TRABALHO)
            if (doDia && minutosEm[salvo]?.let { agora() - it < TRANSITO_MS } == true) continue
            minutos.remove(salvo)
            rotas.pedir(aqui, listOf(onde), if (doDia) Fonte.UMA else Fonte.CELULAR) { r ->
                val rota = r.rotas.firstOrNull() ?: return@pedir
                minutos[salvo] = Minutos(TextosGps.minutos(rota.segundos), rota.transito && rota.segundos >= rota.livre * 1.2)
                // Sem o trânsito, tenta de novo mais cedo, mas não a cada vez que a tela abre: cada tentativa conta no limite do dia.
                minutosEm[salvo] = if (rota.transito) agora() else agora() - TRANSITO_MS + SEM_TRANSITO_MS
            }
        }
    }

    /** O que já se entendeu da fala. */
    var ouvido = ""
        private set
    var achados: List<Achado> = emptyList()
        private set
    val minutosDosAchados = mutableMapOf<String, Int>()

    /** Pela rua, e não em linha reta. */
    val metrosDosAchados = mutableMapOf<String, Double>()
    var buscando = false
        private set

    /** Por que a fala ou a busca não deu em nada. */
    var recado: String? = null
        private set

    /** Por que a HERE não respondeu, quando os achados são só os do mapa do celular. */
    var semHere: String? = null
        private set

    /** Pediram Casa ou Trabalho, que ainda não têm lugar. */
    var aoDefinir: (() -> Unit)? = null
    private var dito = ""
    private var codigoVelho: String? = null

    /** Muda a cada busca: a resposta que chega depois de a pessoa desistir não abre tela nenhuma. */
    private var vez = 0

    private fun limparBusca() {
        vez++
        ouvido = ""
        achados = emptyList()
        minutosDosAchados.clear()
        metrosDosAchados.clear()
        buscando = false
        recado = null
        semHere = null
        codigoVelho = null
    }

    fun ouvir() {
        limparBusca()
        tela = TelaGps.OUVINDO
    }

    fun digitar() {
        limparBusca()
        tela = TelaGps.DIGITANDO
    }

    fun ouviu(parte: String) {
        ouvido = parte
    }

    /** Nada foi entendido, ou não há como ouvir. */
    fun falhou(motivo: String) {
        recado = motivo
    }

    /** O que a pessoa falou ou digitou. */
    fun procurar(texto: String) {
        when (val pedido = RegrasBusca.entender(texto, lugares)) {
            is Pedido.Guardado -> usar(pedido.salvo)
            is Pedido.PorDefinir -> {
                fecharFolha()
                aoDefinir?.invoke()
            }
            is Pedido.Procurar -> buscar(pedido, RegrasBusca.limpar(texto).replaceFirstChar { it.uppercase() })
        }
    }

    private fun buscar(pedido: Pedido.Procurar, comoFoiDito: String, trocar: String? = null) {
        limparBusca()
        codigoVelho = trocar
        dito = comoFoiDito
        tela = TelaGps.ACHADOS
        val aqui = posicao ?: return falhou("Sem sinal de GPS")
        buscando = true
        val minha = vez
        busca.procurar(pedido, aqui.lugar) { r ->
            if (minha != vez) return@procurar
            buscando = false
            achados = r.achados
            if (r.achados.isEmpty()) recado = r.aviso ?: "Não achei" else semHere = r.aviso
            medir(r.achados, aqui, minha)
        }
    }

    /** Um lugar por vez: escolhido um deles, a rota dele não espera a conta dos outros. */
    private fun medir(faltam: List<Achado>, aqui: Posicao, minha: Int) {
        val a = faltam.firstOrNull() ?: return
        rotas.pedir(aqui, listOf(a.lugar), Fonte.CELULAR) { rota ->
            if (minha != vez || tela != TelaGps.ACHADOS) return@pedir
            rota.rotas.firstOrNull()?.let {
                minutosDosAchados[a.codigo] = TextosGps.minutos(it.segundos)
                metrosDosAchados[a.codigo] = it.caminho.total
            }
            medir(faltam.drop(1), aqui, minha)
        }
    }

    fun escolher(achado: Achado) {
        codigoVelho?.let { lugares.trocou(it, achado.codigo) }
        verCaminhos(Destino(achado.nome, achado.lugar, achado.codigo, dito, proprio = false))
    }

    /** Um lugar guardado. O que veio de busca e onde o carro nunca chegou é reencontrado pelo código, nunca por outra busca. */
    fun usar(salvo: LugarSalvo) {
        val recente = salvo in lugares.recentes
        val dito = salvo.dito ?: salvo.nome
        val onde = salvo.lugar
        if (onde != null) return verCaminhos(Destino(salvo.nome, onde, salvo.codigo, salvo.nome.takeIf { recente }))
        val codigo = salvo.codigo ?: return
        limparBusca()
        tela = TelaGps.ACHADOS
        buscando = true
        val minha = vez
        busca.abrir(codigo) { r ->
            if (minha != vez) return@abrir
            buscando = false
            val achado = r.achados.firstOrNull()
            when {
                achado != null -> verCaminhos(Destino(salvo.nome, achado.lugar, codigo, salvo.nome.takeIf { recente }, proprio = false))
                r.aviso == BuscaHere.SEM_INTERNET -> recado = "Precisa de internet até a primeira chegada"
                r.aviso != null -> recado = r.aviso
                else -> (RegrasBusca.entender(dito, SemLugares) as? Pedido.Procurar)?.let { buscar(it, dito, codigo) } ?: falhou("Não achei")
            }
        }
    }

    /** Paradas da rota em escolha, em ordem, antes do destino. */
    var paradasEscolhidas: List<Destino> = emptyList()
        private set

    /** O próximo lugar escolhido entra como parada, e não como destino. */
    var pondoParada = false
        private set
    val cabeParada get() = emRota && paradasEscolhidas.size < MAXIMO_PARADAS

    fun porParada() {
        if (!cabeParada || escolha == null) return
        pondoParada = true
        abrirDestino()
    }

    /** O botão de parada, em viagem: escolher já o lugar, sem passar pela tela da rota nem gastar um pedido com ela. */
    fun novaParada() {
        val nav = navegador ?: return
        if (!cabeNovaParada) return
        escolha = nav.destino
        paradasEscolhidas = nav.paradas
        pondoParada = true
        abrirDestino()
    }

    val cabeNovaParada get() = navegador?.let { it.fase != Fase.CHEGOU && it.paradas.size < MAXIMO_PARADAS } == true

    fun tirarParada(qual: Int) = mudarParadas(paradasEscolhidas.filterIndexed { i, _ -> i != qual })

    /** "Ir antes": troca com a de cima. */
    fun adiantarParada(qual: Int) {
        if (qual !in 1..paradasEscolhidas.lastIndex) return
        mudarParadas(paradasEscolhidas.toMutableList().apply { add(qual - 1, removeAt(qual)) })
    }

    private fun mudarParadas(novas: List<Destino>) {
        val destino = escolha ?: return
        if (tela == TelaGps.CAMINHOS) abrirCaminhos(destino, novas) else paradasEscolhidas = novas
    }

    /** A rota acabou com "Parar onde?" aberto: o próximo lugar é destino, e não parada de quem já chegou. */
    private fun semMaisParada() {
        if (!pondoParada) return
        pondoParada = false
        escolha = null
        paradasEscolhidas = emptyList()
    }

    fun verCaminhos(destino: Destino) {
        val fim = escolha
        if (pondoParada && fim != null) abrirCaminhos(fim, paradasEscolhidas + destino) else abrirCaminhos(destino, emptyList())
    }

    private fun abrirCaminhos(destino: Destino, paradas: List<Destino>) {
        limparBusca()
        pondoParada = false
        escolha = destino
        paradasEscolhidas = paradas
        tela = TelaGps.CAMINHOS
        caminhos = emptyList()
        marcado = 0
        calculando = true
        if (posicao != null) calcular()
    }

    /** O botão "Rota", em viagem: os caminhos a partir dali. */
    fun verRota() {
        navegador?.let { abrirCaminhos(it.destino, it.paradas) }
    }

    private var conta = 0

    private fun calcular() {
        val destino = escolha ?: return
        val aqui = posicao ?: return
        calculando = false
        esperandoResposta = true
        val minha = ++conta
        rotas.pedir(aqui, (paradasEscolhidas + destino).map { it.lugar }, Fonte.COM_TRANSITO) { r ->
            if (minha != conta || escolha !== destino) return@pedir
            esperandoResposta = false
            caminhos = r.rotas.take(if (paradasEscolhidas.isEmpty()) 3 else 1)
            avisoDosCaminhos = r.aviso
        }
    }

    private var esperandoResposta = false

    /** Nem esperando o sinal, nem a conta: não há caminho mesmo. */
    val semCaminho get() = tela == TelaGps.CAMINHOS && !calculando && !esperandoResposta && caminhos.isEmpty()

    fun marcar(qual: Int) {
        if (qual in caminhos.indices) marcado = qual
    }

    fun ir() {
        comecar(escolha ?: return, caminhos.getOrNull(marcado) ?: return, avisoDosCaminhos, paradasEscolhidas)
        fecharFolha()
    }

    fun comecar(destino: Destino, rota: Rota, motivo: SemTransito? = null, paradas: List<Destino> = emptyList()) {
        val jaIam = navegador?.paradas.orEmpty()
        val nav = Navegador(rota, destino, agora(), paradas)
        posicao?.let { if (agora() - it.quando < Navegador.RECENTE_MS) nav.posicao(it) }
        navegador = nav
        tocado = null
        retomando = null
        pedindoRota = false
        for (d in (paradas - jaIam.toSet()) + destino) if (d.codigo != null && d.dito != null) lugares.usou(d.dito, d.codigo)
        semRotaDesde = null
        recusada = null
        pedindoTransito = false
        comecouRota(rota, motivo)
        aoAcontecer?.invoke(if (rota.daHere) EventoGps.COMECOU_HERE else EventoGps.COMECOU)
    }

    /** As paradas que faltavam e o destino de antes de o app se reiniciar, até a rota voltar. */
    var retomando: List<LugarSalvo>? = null
        private set
    private var retomarDesde = 0L
    private var tentouRetomar: Long? = null

    fun retomar(alvos: List<LugarSalvo>) {
        if (navegador != null || alvos.isEmpty()) return
        retomando = alvos
        retomarDesde = agora()
        tentouRetomar = null
        tentarRetomar()
    }

    private fun tentarRetomar() {
        val alvos = retomando ?: return
        if (agora() - retomarDesde >= EsperaCabo.LIMITE_MS) {
            retomando = null
            return
        }
        val aqui = posicao?.takeIf { agora() - it.quando < Navegador.RECENTE_MS } ?: return
        val primeira = tentouRetomar == null
        if (tentouRetomar?.let { agora() - it < NOVA_TENTATIVA_MS } == true) return
        tentouRetomar = agora()
        reencontrar(alvos, emptyList()) { achados ->
            rotas.pedir(aqui, achados.map { it.lugar }, if (primeira) Fonte.UMA else Fonte.CELULAR) { r ->
                val rota = r.rotas.firstOrNull()
                if (retomando === alvos && rota != null) comecar(achados.last(), rota, r.aviso, achados.dropLast(1))
            }
        }
    }

    /** Um por vez. Sem internet para algum, tenta na próxima; o código que não existe mais derruba só a parada dele. */
    private fun reencontrar(alvos: List<LugarSalvo>, prontos: List<Destino>, pronto: (List<Destino>) -> Unit) {
        val alvo = alvos.getOrNull(prontos.size) ?: return pronto(prontos)
        val lugar = alvo.lugar
        if (lugar != null) return reencontrar(alvos, prontos + Destino(alvo.nome, lugar, alvo.codigo), pronto)
        busca.abrir(alvo.codigo ?: return) { r ->
            val achado = r.achados.firstOrNull()
            when {
                achado != null -> reencontrar(alvos, prontos + Destino(alvo.nome, achado.lugar, alvo.codigo, proprio = false), pronto)
                r.aviso != null || retomando !== alvos -> Unit
                alvo == alvos.last() -> retomando = null
                else -> {
                    tentouRetomar = null
                    retomando = alvos - alvo
                }
            }
        }
    }

    /** O X: volta ao mapa como estava, com a rota de antes se havia uma. */
    fun fecharFolha() {
        limparBusca()
        tela = TelaGps.MAPA
        escolha = null
        pondoParada = false
        paradasEscolhidas = emptyList()
        caminhos = emptyList()
        calculando = false
        esperandoResposta = false
    }

    fun encerrar() {
        if (navegador == null) return
        val chegou = navegador?.fase == Fase.CHEGOU
        // Ao chegar, a pessoa pode já estar escolhendo o próximo lugar.
        val daRota = escolha === navegador?.destino
        navegador = null
        oferta = null
        aviso = null
        semMaisParada()
        conferirExposto()
        aoExpor?.invoke()
        aoPassar?.invoke(null)
        if (!chegou) aoAcontecer?.invoke(EventoGps.ENCERROU)
        if (tela == TelaGps.CAMINHOS && daRota) fecharFolha()
    }

    companion object {
        const val TOCADO_MS = 15_000L
        private val COM_NOME = setOf(Giro.CHEGADA, Giro.PARADA)
        const val MAXIMO_PARADAS = 3
        const val POSICOES = 6
        const val NOVA_TENTATIVA_MS = 15_000L
        const val CHEGADA_MS = 30_000L
        const val TRANSITO_MS = 5 * 60_000L

        /** Rota que ainda não tem trânsito tenta antes: a internet pode ter voltado. */
        private const val SEM_TRANSITO_MS = 2 * 60_000L
        const val AVISO_MS = 10_000L
        const val OFERTA_MS = 30_000L
        const val RECUSADA_MS = 10 * 60_000L
        private val ESPERAS_HERE_MS = listOf(60_000L, 5 * 60_000L, 10 * 60_000L)
    }
}

/** Para entender um texto sem confundi-lo com um lugar guardado. */
private object SemLugares : Lugares {
    override fun em(vaga: Vaga): LugarSalvo? = null
    override val recentes = emptyList<LugarSalvo>()
}
