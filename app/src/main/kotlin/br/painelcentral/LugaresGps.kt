package br.painelcentral

import android.content.Context
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** Os quatro lugares que a pessoa guarda em Ajustes > GPS. */
enum class Vaga(val nome: String, val icone: Int) {
    CASA("Casa", R.drawable.gps_casa),
    TRABALHO("Trabalho", R.drawable.gps_trabalho),
    FAVORITO_1("Favorito 1", R.drawable.gps_estrela),
    FAVORITO_2("Favorito 2", R.drawable.gps_estrela);

    val favorito get() = this == FAVORITO_1 || this == FAVORITO_2
}

/**
 * Lugar guardado no celular. [lugar] é sempre uma posição do GPS do próprio carro: a que vem de uma busca não pode ser
 * guardada, e até a primeira chegada o lugar é reencontrado pelo [codigo]. [dito] é o que a pessoa falou, quando [nome] é outro.
 */
data class LugarSalvo(val nome: String, val lugar: Lugar? = null, val codigo: String? = null, val dito: String? = null) {
    /** Onde fica, se já dá para saber sem perguntar à HERE: o código de um lugar do mapa traz a posição. */
    val onde get() = lugar ?: codigo?.let(CodigoDoMapa::ler)
}

/** De onde o GPS tira os lugares da tela "Para onde?". */
interface Lugares {
    fun em(vaga: Vaga): LugarSalvo?
    val recentes: List<LugarSalvo>

    /** Uma rota começou para um lugar achado numa busca. */
    fun usou(dito: String, codigo: String) = Unit

    /** O carro chegou ao lugar deste código: dali em diante ele vale pela posição do próprio carro. */
    fun chegou(codigo: String, onde: Lugar) = Unit

    /** O código de um lugar guardado deixou de existir, e a pessoa escolheu outro. */
    fun trocou(antigo: String, novo: String) = Unit
}

/** Lugares guardados, sem Android. */
data class LivroDeLugares(val vagas: Map<Vaga, LugarSalvo> = emptyMap(), override val recentes: List<LugarSalvo> = emptyList()) : Lugares {
    override fun em(vaga: Vaga) = vagas[vaga]

    fun guardar(vaga: Vaga, salvo: LugarSalvo) = copy(vagas = vagas + (vaga to salvo))
    fun apagar(vaga: Vaga) = copy(vagas = vagas - vaga)

    /** "Usar onde estou agora": o favorito trocado de lugar continua com o nome que tinha. */
    fun aqui(vaga: Vaga, onde: Lugar) = guardar(vaga, LugarSalvo(if (vaga.favorito) em(vaga)?.nome ?: vaga.nome else vaga.nome, onde))

    /** Os dois últimos, sem repetir: o mesmo lugar só muda de nome e volta ao começo. */
    fun recente(dito: String, codigo: String) = copy(
        recentes = (listOf(LugarSalvo(dito, recentes.find { it.codigo == codigo }?.lugar, codigo)) + recentes.filter { it.codigo != codigo }).take(2),
    )

    private fun mudarTodos(codigo: String, como: (LugarSalvo) -> LugarSalvo): LivroDeLugares {
        fun novo(s: LugarSalvo) = if (s.codigo == codigo) como(s) else s
        return LivroDeLugares(vagas.mapValues { novo(it.value) }, recentes.map(::novo))
    }

    fun chegando(codigo: String, onde: Lugar) = mudarTodos(codigo) { it.copy(lugar = it.lugar ?: onde) }
    fun trocando(antigo: String, novo: String) = mudarTodos(antigo) { it.copy(codigo = novo, lugar = null) }

    /** Um recente vira Casa, Trabalho ou favorito. */
    fun promover(vaga: Vaga, recente: LugarSalvo) = guardar(vaga, recente.copy(nome = if (vaga.favorito) recente.nome else vaga.nome, dito = recente.nome))

    fun renomear(vaga: Vaga, nome: String): LivroDeLugares {
        val atual = vagas[vaga] ?: return this
        val limpo = nome.trim().take(NOME_MAXIMO)
        return if (!vaga.favorito || limpo.isEmpty()) this else guardar(vaga, atual.copy(nome = limpo))
    }

    fun texto(): String {
        val salvos = JSONObject()
        for ((vaga, salvo) in vagas) salvos.put(vaga.name, objeto(salvo))
        return JSONObject().put("vagas", salvos).put("recentes", JSONArray(recentes.map(::objeto))).toString()
    }

    companion object {
        private const val NOME_MAXIMO = 24

        fun ler(texto: String?): LivroDeLugares = try {
            val tudo = JSONObject(texto ?: "{}")
            val salvos = tudo.optJSONObject("vagas") ?: JSONObject()
            val recentes = tudo.optJSONArray("recentes") ?: JSONArray()
            LivroDeLugares(
                Vaga.entries.mapNotNull { vaga -> salvos.optJSONObject(vaga.name)?.let { vaga to salvo(it) } }.toMap(),
                List(recentes.length()) { salvo(recentes.getJSONObject(it)) },
            )
        } catch (_: JSONException) {
            LivroDeLugares()
        }

        private fun objeto(s: LugarSalvo) = JSONObject().put("nome", s.nome).putOpt("codigo", s.codigo).putOpt("dito", s.dito).apply {
            if (s.lugar != null) put("lat", s.lugar.latitude).put("lon", s.lugar.longitude)
        }

        private fun salvo(o: JSONObject) = LugarSalvo(
            o.getString("nome"),
            if (o.has("lat")) Lugar(o.getDouble("lat"), o.getDouble("lon")) else null,
            if (o.has("codigo")) o.getString("codigo") else null,
            if (o.has("dito")) o.getString("dito") else null,
        )
    }
}

/** O livro em uso. Só vive no celular: nem no registro, nem no diagnóstico. */
class LugaresGuardados(contexto: Context) : Lugares {
    private val preferencias = contexto.getSharedPreferences("gps", Context.MODE_PRIVATE)
    var livro = LivroDeLugares.ler(preferencias.getString(LUGARES, null))
        private set

    override fun em(vaga: Vaga) = livro.em(vaga)
    override val recentes get() = livro.recentes

    override fun usou(dito: String, codigo: String) = mudar(livro.recente(dito, codigo))
    override fun chegou(codigo: String, onde: Lugar) = mudar(livro.chegando(codigo, onde))
    override fun trocou(antigo: String, novo: String) = mudar(livro.trocando(antigo, novo))

    fun mudar(novo: LivroDeLugares) {
        livro = novo
        preferencias.edit().putString(LUGARES, novo.texto()).apply()
    }

    private companion object {
        const val LUGARES = "lugares"
    }
}
