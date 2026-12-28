package br.painelcentral

import android.content.Context
import android.os.Handler
import android.os.Looper
import java.util.concurrent.Executors

/** Um lugar com nome no OpenStreetMap. */
class NomeNoMapa(val nome: String, val detalhe: String, val lugar: Lugar, cidade: String = "") {
    val chave = RegrasBusca.simples(nome)
    val palavras = RegrasNomes.semVazias(chave)
    val doDetalhe by lazy { RegrasNomes.palavras("$detalhe $cidade") }

    /** O bairro traz só o próprio nome no detalhe; um prédio com o nome dele traz a rua. */
    val eBairro get() = detalhe.isEmpty() || RegrasBusca.simples(detalhe.substringBefore(" · ")) == chave
}

/**
 * O código de um lugar que não veio da HERE é a própria posição: ela pode ser guardada, e reabrir não precisa de internet.
 */
object CodigoDoMapa {
    private const val COMECO = "mapa:"

    fun de(lugar: Lugar) = "$COMECO${lugar.latitude},${lugar.longitude}"

    fun ler(codigo: String): Lugar? {
        if (!codigo.startsWith(COMECO)) return null
        val (latitude, longitude) = codigo.removePrefix(COMECO).split(',').map { it.toDoubleOrNull() }.takeIf { it.size == 2 } ?: return null
        return if (latitude == null || longitude == null) null else Lugar(latitude, longitude)
    }
}

/**
 * Junta o que a HERE achou com os nomes do OpenStreetMap: a HERE põe alguns lugares no ponto errado, e outros ela não tem.
 * Onde as duas discordam, aparecem os dois, cada um com a sua rua: não há como saber daqui qual está certa.
 */
object RegrasNomes {
    private const val MESMO_M = 300.0
    private const val VIZINHO_M = 3000.0
    private const val NO_BAIRRO_M = 2500.0
    private const val LONGE_M = 400_000.0
    private const val NA_CIDADE_M = 30_000.0
    private const val QUANTOS = 10
    private val VAZIAS = setOf("a", "o", "as", "os", "e", "de", "do", "da", "dos", "das", "em", "no", "na")
    private val COM_NUMERO = Regex(", \\d")

    fun palavras(texto: String) = semVazias(RegrasBusca.simples(texto))

    fun semVazias(simples: String) = simples.split(' ').filter { it.isNotEmpty() && it !in VAZIAS }

    fun ler(linhas: Sequence<String>) = linhas.mapNotNull { linha ->
        val c = linha.split('\t')
        if (c.size != 5) null else NomeNoMapa(c[0], c[1], Lugar(c[2].toDouble(), c[3].toDouble()), c[4])
    }.toList()

    private fun achado(n: NomeNoMapa, carro: Lugar) = Achado(n.nome, n.detalhe, n.lugar, CodigoDoMapa.de(n.lugar), Terra.metros(carro, n.lugar), null)

    /** Os de nome com todas as palavras ditas e, dito um bairro ou uma rua, só os de lá. */
    private fun pedidos(nomes: List<NomeNoMapa>, pedido: Pedido.Procurar, carro: Lugar): List<Achado> {
        val ditas = palavras(pedido.oQue)
        if (ditas.isEmpty()) return emptyList()
        var achados = nomes.filter { it.palavras.containsAll(ditas) }
        pedido.onde?.let { onde ->
            val la = palavras(onde)
            val centros = RegrasBusca.simples(onde).let { chave -> nomes.filter { it.chave == chave && it.eBairro } }
            achados = achados.filter { n -> n.doDetalhe.containsAll(la) || centros.any { Terra.metros(it.lugar, n.lugar) <= NO_BAIRRO_M } }
        }
        return achados.map { achado(it, carro) }.filter { it.metros <= LONGE_M }.sortedWith(compareBy({ !eEsse(it, pedido) }, { it.metros }))
            .let(::umPorBairro).take(QUANTOS)
    }

    /** Um loteamento e as partes dele têm o mesmo nome, a poucas ruas um do outro. */
    private fun umPorBairro(achados: List<Achado>) = achados.filterIndexed { i, a -> achados.take(i).none { it.nome == a.nome && Terra.metros(it.lugar, a.lugar) < VIZINHO_M } }

    /**
     * O nome dito inteiro, e perto: só este do mapa passa à frente de um mais próximo. "Hospital" e "Aeroporto" são nome de
     * lugar em cidades a mais de 100 km, e ali o nome igual não quer dizer nada.
     */
    private fun eEsse(a: Achado, pedido: Pedido.Procurar) =
        a.metros <= NA_CIDADE_M && palavras(a.nome).size >= 2 && RegrasBusca.simples(a.nome) == RegrasBusca.simples(pedido.oQue)

    /** Nada veio, nem da HERE: vale o nome do mapa que começa o que foi dito, como em "relógio do sol orla norte". */
    private fun comecando(nomes: List<NomeNoMapa>, pedido: Pedido.Procurar, carro: Lugar): List<Achado> {
        val ditas = palavras(pedido.oQue)
        return nomes.filter { it.palavras.size in 2 until ditas.size && ditas.take(it.palavras.size) == it.palavras }
            .map { achado(it, carro) }.filter { it.metros <= NA_CIDADE_M }.sortedWith(compareBy({ -palavras(it.nome).size }, { it.metros })).take(QUANTOS)
    }

    private fun mesmo(a: Achado, b: Achado): Boolean {
        if (Terra.metros(a.lugar, b.lugar) > MESMO_M) return false
        val (x, y) = palavras(a.nome) to palavras(b.nome)
        return x.containsAll(y) || y.containsAll(x)
    }

    /**
     * O que o mapa chama de "Relógio do Sol" e a HERE, de "Relógio do Sol Orla Norte", noutro ponto ali perto. Nome que se
     * repete por ali é de rede de lojas, e o de bairro não é o do lugar.
     */
    private fun outroPonto(nomes: List<NomeNoMapa>, daHere: Achado, carro: Lugar): Achado? {
        val titulo = palavras(daHere.nome)
        return nomes.filter { it.palavras.size in 2 until titulo.size && titulo.take(it.palavras.size) == it.palavras && !it.eBairro && Terra.metros(it.lugar, daHere.lugar) <= VIZINHO_M }
            .singleOrNull()?.takeIf { Terra.metros(it.lugar, daHere.lugar) > MESMO_M }?.let { achado(it, carro) }
    }

    fun juntar(daHere: List<Achado>, nomes: List<NomeNoMapa>, pedido: Pedido.Procurar, carro: Lugar): List<Achado> {
        val chave = RegrasBusca.simples(pedido.oQue)
        val achadosNoMapa = pedidos(nomes, pedido, carro)
        if (daHere.isEmpty() && achadosNoMapa.isEmpty()) return RegrasBusca.semRepetir(comecando(nomes, pedido, carro))
        val doMapa = achadosNoMapa.filter { n -> daHere.none { mesmo(it, n) } }
        // Os da HERE já vêm em ordem. O nome só parecido fica depois deles: "aeroporto" é o aeroporto, e não o Jardim Aeroporto.
        val (esses, parecidos) = doMapa.partition { eEsse(it, pedido) }
        val (iguais, outros) = daHere.partition { RegrasBusca.simples(it.nome) == chave }
        val juntos = if (iguais.isEmpty()) esses + daHere + parecidos
        else if (pedido.onde == null) (iguais + esses).sortedBy { it.metros } + outros + parecidos
        else daHere + esses + parecidos
        // Sem número, o endereço da HERE é incerto: o ponto do mapa vem antes.
        val comVizinhos = juntos.flatMap { a ->
            val outro = if (a in daHere) outroPonto(nomes, a, carro)?.takeIf { n -> daHere.none { mesmo(it, n) } } else null
            if (outro == null) listOf(a) else if (COM_NUMERO.containsMatchIn("${a.nome} ${a.detalhe}")) listOf(a, outro) else listOf(outro, a)
        }
        return RegrasBusca.semRepetir(comVizinhos.distinctBy { it.codigo })
    }
}

/** A lista fica no próprio app (`ferramentas/gps/gerar-lugares.py`) e é lida ao abrir o GPS, para a primeira busca não esperar por ela. */
class NomesDoMapa(private val contexto: Context) {
    private val fila = Executors.newSingleThreadExecutor { Thread(it, "gps-nomes") }
    private val principal = Handler(Looper.getMainLooper())
    private val nomes by lazy { contexto.assets.open("lugares.tsv").bufferedReader().useLines(RegrasNomes::ler) }

    init {
        fila.execute { nomes }
    }

    fun <T> usar(conta: (List<NomeNoMapa>) -> T, resposta: (T) -> Unit) = fila.execute {
        val pronto = conta(nomes)
        principal.post { resposta(pronto) }
    }
}

/** A busca da HERE com os nomes do mapa; sem internet, só eles. */
class BuscaComMapa(private val here: Busca, private val nomes: NomesDoMapa) : Busca {
    override fun procurar(pedido: Pedido.Procurar, carro: Lugar, resposta: (RespostaBusca) -> Unit) = here.procurar(pedido, carro) { r ->
        nomes.usar({ RegrasNomes.juntar(r.achados, it, pedido, carro) }) { juntos -> resposta(RespostaBusca(juntos, r.aviso)) }
    }

    override fun abrir(codigo: String, resposta: (RespostaBusca) -> Unit) {
        val lugar = CodigoDoMapa.ler(codigo) ?: return here.abrir(codigo, resposta)
        resposta(RespostaBusca(listOf(Achado("", "", lugar, codigo, 0.0, null))))
    }
}
