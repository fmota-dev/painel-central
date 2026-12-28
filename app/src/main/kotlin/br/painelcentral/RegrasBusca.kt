package br.painelcentral

import br.painelcentral.LeitorHere.objetos
import java.text.Normalizer
import org.json.JSONObject

/** Um lugar que a busca devolveu. A posição que é da HERE não pode ser guardada: só vive até a rota acabar. */
data class Achado(val nome: String, val detalhe: String, val lugar: Lugar, val codigo: String, val metros: Double, val rua: String?)

/** O que a pessoa quis dizer. */
sealed interface Pedido {
    /** Um lugar que ela já guardou. */
    data class Guardado(val salvo: LugarSalvo) : Pedido

    /** Casa ou Trabalho, ainda sem lugar. */
    data class PorDefinir(val vaga: Vaga) : Pedido

    /** [oQue], perto de [onde] quando ela disse. */
    data class Procurar(val oQue: String, val onde: String?) : Pedido
}

object RegrasBusca {
    private const val LONGE_M = 400_000.0
    private const val MESMO_M = 300.0

    fun simples(texto: String): String {
        // Letra a letra, e não com Regex: passam por aqui os 16 mil nomes do mapa, e a primeira busca esperava 3,5 s por eles.
        val saida = StringBuilder(texto.length)
        for (c in Normalizer.normalize(texto.lowercase(), Normalizer.Form.NFD)) when {
            c in 'a'..'z' || c in '0'..'9' -> saida.append(c)
            c.category in ACENTOS -> Unit
            saida.isNotEmpty() && saida.last() != ' ' -> saida.append(' ')
        }
        return saida.trimEnd().toString()
    }

    private val ACENTOS = setOf(CharCategory.NON_SPACING_MARK, CharCategory.COMBINING_SPACING_MARK, CharCategory.ENCLOSING_MARK)

    private val COMECO = Regex("^(por favor )?((eu )?(quero|queria|vamos|vou|bora|pode|me|nos) )*(leva|leve|levar|ir|va|vai|navegar|dirigir|rota(?= (ate|pra|para|pro|ao) ))?( me)? ?(ate|pra|para|pro|ao|a)?( (o|a|minha|meu))? ")
    private val SEPARA = Regex(" (perto d[aeo]s?|proxim[oa] (a|ao|d[aeo])|n[ao]s?|em) ", RegexOption.IGNORE_CASE)

    /** Tira "me leva pra" e o que mais vier antes do lugar, sem mexer no nome dele. */
    fun limpar(texto: String): String {
        val palavras = texto.trim().trimEnd('.', '?', '!').split(Regex("\\s+"))
        // As contas são feitas sem acento; o que sobra sai do texto da pessoa, palavra por palavra.
        val sem = palavras.joinToString(" ") { simples(it).replace(" ", "") } + " "
        val fim = COMECO.find(sem)?.value ?: return palavras.joinToString(" ")
        if (!Regex("leva|leve|ir|vamos|vou|quero|queria|bora|va|navegar|dirigir|rota|pra|para").containsMatchIn(fim)) return palavras.joinToString(" ")
        val sobra = palavras.drop(fim.trim().split(' ').size)
        return (if (sobra.isEmpty()) palavras else sobra).joinToString(" ")
    }

    fun entender(texto: String, lugares: Lugares): Pedido {
        val limpo = limpar(texto)
        val chave = simples(limpo)
        for (vaga in Vaga.entries) {
            val salvo = lugares.em(vaga)
            val nomes = if (vaga.favorito) listOfNotNull(salvo?.nome) else listOf(vaga.nome)
            if (nomes.none { simples(it) == chave }) continue
            return if (salvo != null) Pedido.Guardado(salvo) else Pedido.PorDefinir(vaga)
        }
        val corte = SEPARA.find(limpo) ?: return Pedido.Procurar(limpo, null)
        val oQue = limpo.substring(0, corte.range.first).trim()
        val onde = limpo.substring(corte.range.last + 1).trim()
        return if (oQue.isEmpty() || onde.isEmpty()) Pedido.Procurar(limpo, null) else Pedido.Procurar(oQue, onde)
    }

    /** Os campos de uma busca perto de [perto]. */
    fun pedido(texto: String, perto: Lugar) = listOf(
        "q" to texto, "at" to "${perto.latitude},${perto.longitude}", "in" to "countryCode:BRA", "lang" to "pt-BR", "limit" to "20",
    )

    fun ler(resposta: String): List<Achado> = JSONObject(resposta).optJSONArray("items").objetos().mapNotNull(::achado)

    fun achado(o: JSONObject): Achado? {
        val endereco = o.optJSONObject("address") ?: return null
        if (endereco.optString("countryCode") != "BRA") return null
        // A entrada do lugar, e não o centro: num shopping são quarteirões de diferença.
        val ponto = o.optJSONArray("access").objetos().firstOrNull() ?: o.optJSONObject("position") ?: return null
        fun campo(nome: String) = endereco.optString(nome).ifEmpty { null }
        val rua = campo("street")
        val comNumero = rua?.let { it + (campo("houseNumber")?.let { n -> ", $n" } ?: "") }
        val lugar = o.optString("resultType") == "place"
        val titulo = if (lugar) o.getString("title") else comNumero ?: campo("district") ?: campo("city") ?: o.getString("title")
        val detalhe = listOfNotNull(comNumero.takeIf { lugar }, campo("district").takeIf { it != titulo }, campo("city").takeIf { it != titulo && (campo("district") == null || !lugar) })
        return Achado(titulo, detalhe.distinct().joinToString(" · "), Lugar(ponto.getDouble("lat"), ponto.getDouble("lng")), o.getString("id"), o.optDouble("distance", 0.0), rua)
    }

    /** A HERE às vezes traz o mesmo lugar com dois códigos. */
    fun semRepetir(achados: List<Achado>) = achados.filterIndexed { i, a ->
        a.detalhe.isEmpty() || achados.take(i).none { it.nome == a.nome && it.detalhe == a.detalhe && Terra.metros(it.lugar, a.lugar) < MESMO_M }
    }

    /**
     * Os que valem mostrar, em ordem: os da [rua] pedida e os de nome igual ao dito primeiro, e entre esses o mais perto. O que
     * está a mais de 400 km do carro é engano: texto sem sentido devolve um lugar qualquer do país.
     */
    fun escolher(achados: List<Achado>, dito: String, carro: Lugar, rua: String? = null): List<Achado> {
        val chave = simples(dito)
        return achados.filter { Terra.metros(carro, it.lugar) <= LONGE_M }.distinctBy { it.codigo }
            .sortedWith(compareBy({ rua != null && it.rua != rua }, { simples(it.nome) != chave }, { it.metros })).let(::semRepetir)
    }
}

/** O que uma busca trouxe: os achados, ou por que não trouxe. */
class RespostaBusca(val achados: List<Achado>, val aviso: String? = null)

interface Busca {
    fun procurar(pedido: Pedido.Procurar, carro: Lugar, resposta: (RespostaBusca) -> Unit)

    /** O lugar deste código. Sem achado e sem aviso, o código não existe mais. */
    fun abrir(codigo: String, resposta: (RespostaBusca) -> Unit)
}

/** Procura na HERE. "Farmácia na Paulista" são duas perguntas: onde fica a avenida, e que farmácias há ali. */
class BuscaHere(private val here: ServicoHere) : Busca {
    override fun procurar(pedido: Pedido.Procurar, carro: Lugar, resposta: (RespostaBusca) -> Unit) {
        val onde = pedido.onde ?: return buscar(pedido.oQue, carro, null, carro, resposta)
        here.pedir(ContadorHere.Tipo.BUSCA, PROCURAR, RegrasBusca.pedido(onde, carro), null, RegrasBusca::ler) { lidos, aviso ->
            if (lidos == null) return@pedir resposta(RespostaBusca(emptyList(), texto(aviso)))
            // Rua ou bairro antes de loja com o nome da rua.
            val perto = lidos.filter { Terra.metros(carro, it.lugar) <= PERTO_M }
            val centro = perto.firstOrNull { it.rua != null && it.nome == it.rua } ?: perto.firstOrNull()
            if (centro == null) buscar("${pedido.oQue} ${pedido.onde}", carro, null, carro, resposta)
            else buscar(pedido.oQue, centro.lugar, centro.rua.takeIf { it == centro.nome }, carro, resposta)
        }
    }

    private fun buscar(texto: String, perto: Lugar, rua: String?, carro: Lugar, resposta: (RespostaBusca) -> Unit) =
        here.pedir(ContadorHere.Tipo.BUSCA, PROCURAR, RegrasBusca.pedido(texto, perto), null, RegrasBusca::ler) { lidos, aviso ->
            resposta(RespostaBusca(RegrasBusca.escolher(lidos.orEmpty(), texto, carro, rua), if (lidos == null) texto(aviso) else null))
        }

    override fun abrir(codigo: String, resposta: (RespostaBusca) -> Unit) =
        here.pedir(ContadorHere.Tipo.BUSCA, ABRIR, listOf("id" to codigo, "lang" to "pt-BR"), null, { listOfNotNull(RegrasBusca.achado(JSONObject(it))) }) { lido, aviso ->
            resposta(RespostaBusca(lido.orEmpty(), if (lido == null && aviso != null) texto(aviso) else null))
        }

    private fun texto(aviso: SemTransito?) = when (aviso) {
        SemTransito.ATE_AMANHA -> "Busca pausada até amanhã"
        SemTransito.ATE_O_MES -> "Busca pausada até o mês que vem"
        SemTransito.RECUSADO -> "Busca fora do ar"
        else -> SEM_INTERNET
    }

    companion object {
        const val SEM_INTERNET = "Sem internet para procurar"
        private const val PERTO_M = 400_000.0
        private const val PROCURAR = "https://discover.search.hereapi.com/v1/discover"
        private const val ABRIR = "https://lookup.search.hereapi.com/v1/lookup"
    }
}
