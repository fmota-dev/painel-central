package br.painelcentral

import org.json.JSONArray
import org.json.JSONObject

/** Pedidos ao Valhalla do celular e a leitura do que ele responde. Sem Android. */
object LeitorValhalla {
    /** Com destino direto vêm até três caminhos; com paradas, o Valhalla só dá um. */
    fun pedidoDeRota(de: Lugar, rumo: Double?, pontos: List<Lugar>): String {
        val origem = ponto(de)
        if (rumo != null) origem.put("heading", rumo.toInt()).put("heading_tolerance", 60)
        val lugares = JSONArray().put(origem)
        for (p in pontos) lugares.put(ponto(p))
        val pedido = JSONObject().put("locations", lugares).put("costing", "auto").put("language", "pt-BR").put("units", "kilometers")
        if (pontos.size == 1) pedido.put("alternates", 2)
        return pedido.toString()
    }

    /** Quanto se anda para fazer [s]; sem [respeitar], como se não houvesse placa de proibido nem mão única. */
    fun pedidoDeSonda(s: Sonda, respeitar: Boolean): String {
        fun virado(l: Lugar, rumo: Double) = ponto(l).put("heading", rumo.toInt()).put("heading_tolerance", 45)
        val pedido = JSONObject().put("locations", JSONArray().put(virado(s.de, s.rumoDe)).put(virado(s.ate, s.rumoAte)))
            .put("costing", "auto").put("units", "kilometers").put("directions_type", "none")
        val auto = JSONObject()
        if (!respeitar) auto.put("ignore_restrictions", true).put("ignore_oneways", true)
        // Pelo mais curto: o mais rápido pode ser outro mesmo sem placa nenhuma.
        if (s.exata) auto.put("shortest", true)
        if (auto.length() > 0) pedido.put("costing_options", JSONObject().put("auto", auto))
        return pedido.toString()
    }

    /** O traço de outro mapa encaixado nas ruas deste, com a mão delas, mas sem as placas: são elas que se quer conferir. */
    fun pedidoDeRuas(caminho: Caminho): String {
        val forma = JSONArray()
        for (p in caminho.pontos) forma.put(ponto(p))
        return JSONObject().put("shape", forma).put("costing", "auto").put("shape_match", "map_snap")
            .put("costing_options", JSONObject().put("auto", JSONObject().put("ignore_restrictions", true)))
            .put("trace_options", JSONObject().put("gps_accuracy", 10).put("search_radius", 30))
            .put("filters", JSONObject().put("action", "include").put("attributes", JSONArray(listOf("shape"))))
            .toString()
    }

    fun ruas(resposta: String) = Caminho(linha(JSONObject(resposta).getString("shape")))

    fun metros(resposta: String) = JSONObject(resposta).getJSONObject("trip").getJSONObject("summary").getDouble("length") * 1000

    private fun ponto(l: Lugar) = JSONObject().put("lat", l.latitude).put("lon", l.longitude)

    /** Em que rua o carro está, pelas últimas posições, da mais antiga para a mais nova. */
    fun pedidoDeRua(ultimas: List<Posicao>): String {
        val forma = JSONArray()
        for (p in ultimas) forma.put(ponto(p.lugar).put("time", p.quando / 1000))
        val erro = ultimas.last().erro.toInt().coerceIn(5, 30)
        return JSONObject().put("shape", forma).put("costing", "auto").put("shape_match", "map_snap")
            .put("trace_options", JSONObject().put("gps_accuracy", erro).put("search_radius", 40))
            .put("filters", JSONObject().put("action", "include").put("attributes", JSONArray(listOf("matched.point", "matched.type"))))
            .toString()
    }

    /**
     * O ponto da rua onde a última posição caiu; nulo se ele não achou rua. Posições a menos de uns 10 m da anterior ele só
     * encaixa por aproximação, e elas contam apenas com [aproximada].
     */
    fun rua(resposta: String, aproximada: Boolean = false): Lugar? {
        val pontos = JSONObject(resposta).optJSONArray("matched_points") ?: return null
        val ultimo = pontos.optJSONObject(pontos.length() - 1) ?: return null
        val tipo = ultimo.optString("type")
        return if (tipo == "matched" || aproximada && tipo == "interpolated") Lugar(ultimo.getDouble("lat"), ultimo.getDouble("lon")) else null
    }

    fun rotas(resposta: String): List<Rota> {
        val tudo = JSONObject(resposta)
        val outras = tudo.optJSONArray("alternates")
        return (listOf(tudo) + if (outras == null) emptyList() else List(outras.length()) { outras.getJSONObject(it) })
            .map { rota(it.getJSONObject("trip")) }.sortedBy { it.segundos }
    }

    private fun rota(viagem: JSONObject): Rota {
        val pernas = viagem.getJSONArray("legs").let { l -> List(l.length()) { l.getJSONObject(it) } }
        val pontos = mutableListOf<Lugar>()
        val inicios = pernas.map { perna ->
            val linha = linha(perna.getString("shape"))
            val repete = pontos.isNotEmpty() && pontos.last() == linha.first()
            val inicio = if (repete) pontos.size - 1 else pontos.size
            pontos += if (repete) linha.drop(1) else linha
            inicio
        }
        val caminho = Caminho(pontos)
        val curvas = mutableListOf<Curva>()
        val marcos = mutableListOf(0.0 to 0.0)
        val paradas = mutableListOf<Double>()
        val porRua = mutableMapOf<String, Double>()
        var tempo = 0.0
        for ((n, perna) in pernas.withIndex()) {
            val passos = perna.getJSONArray("maneuvers").let { m -> List(m.length()) { m.getJSONObject(it) } }
            var placa = emptySet<String>()
            for ((i, passo) in passos.withIndex()) {
                val em = caminho.ate(inicios[n] + passo.getInt("begin_shape_index"))
                val rua = nome(passo)
                rua?.let { porRua.merge(it, passo.getDouble("length"), Double::plus) }
                val placaAqui = placa(passo)
                val giro = giro(passo.getInt("type"), placaAqui.isNotEmpty() && placaAqui != placa)
                    .let { if (it == Giro.CHEGADA && n < pernas.size - 1) Giro.PARADA else it }
                placa = placaAqui
                when (giro) {
                    null -> Unit
                    // A rotatória vem em dois passos, entrar e sair: a rua que interessa é a da saída.
                    Giro.ROTATORIA -> curvas += Curva(
                        em, giro, passos.getOrNull(i + 1)?.takeIf { it.getInt("type") == SAIR_DA_ROTATORIA }?.let(::nome) ?: rua,
                        passo.optInt("roundabout_exit_count").takeIf { it > 0 },
                    )
                    else -> curvas += Curva(em, giro, rua)
                }
                tempo += passo.getDouble("time")
                val fim = caminho.ate(inicios[n] + passo.getInt("end_shape_index"))
                if (fim > marcos.last().first) marcos += fim to tempo
            }
            if (n < pernas.size - 1) paradas += marcos.last().first
        }
        return Rota(caminho, curvas, marcos, porRua.maxByOrNull { it.value }?.key, paradas = paradas)
    }

    /** O nome que o motorista vê na placa da rua; o número da rodovia, só se não houver outro. */
    private fun nome(passo: JSONObject): String? {
        val nomes = textos(passo.optJSONArray("begin_street_names")) + textos(passo.optJSONArray("street_names"))
        return nomes.firstOrNull { !RODOVIA.matches(it) } ?: nomes.firstOrNull()
    }

    private fun textos(lista: JSONArray?) = if (lista == null) emptyList() else List(lista.length()) { lista.getString(it) }

    private fun placa(passo: JSONObject): Set<String> {
        val placa = passo.optJSONObject("sign") ?: return emptySet()
        val saida = mutableSetOf<String>()
        for (chave in listOf("exit_number_elements", "exit_branch_elements", "exit_toward_elements")) {
            val itens = placa.optJSONArray(chave) ?: continue
            for (i in 0 until itens.length()) saida += itens.getJSONObject(i).getString("text")
        }
        return saida
    }

    /** Nulo é o que não vira instrução. "Mantenha-se" só conta com [escolha], uma placa de saída nova. */
    private fun giro(tipo: Int, escolha: Boolean): Giro? = when (tipo) {
        10, 11, 18, 20 -> if (tipo == 18 || tipo == 20) Giro.LEVE_DIREITA else Giro.DIREITA
        14, 15 -> Giro.ESQUERDA
        9 -> Giro.LEVE_DIREITA
        16, 19, 21 -> Giro.LEVE_ESQUERDA
        12, 13 -> Giro.RETORNO
        23 -> Giro.LEVE_DIREITA.takeIf { escolha }
        24 -> Giro.LEVE_ESQUERDA.takeIf { escolha }
        26 -> Giro.ROTATORIA
        4, 5, 6 -> Giro.CHEGADA
        else -> null
    }

    /** Linha comprimida do Valhalla, com seis casas. */
    fun linha(texto: String): List<Lugar> = buildList {
        var i = 0
        var latitude = 0
        var longitude = 0
        fun proximo(): Int {
            var valor = 0
            var casa = 0
            do {
                val c = texto[i++].code - 63
                valor = valor or ((c and 31) shl casa)
                casa += 5
            } while (c >= 32)
            return if (valor and 1 != 0) (valor shr 1).inv() else valor shr 1
        }
        while (i < texto.length) {
            latitude += proximo()
            longitude += proximo()
            add(Lugar(latitude / 1e6, longitude / 1e6))
        }
    }

    private const val SAIR_DA_ROTATORIA = 27
    private val RODOVIA = Regex("""[A-Z]{2,3}-\d+.*""")
}
