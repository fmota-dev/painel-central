package br.painelcentral

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.roundToInt

/** Pedidos à HERE e a leitura do que ela responde. Sem Android e sem a chave, que só quem envia conhece. */
object LeitorHere {
    /** Os campos de um pedido de rota passando por [pontos], o último deles o destino. */
    fun pedidoDeRota(de: Posicao, pontos: List<Lugar>): List<Pair<String, String>> = buildList {
        add("origin" to texto(de.lugar) + (de.rumoFirme?.let { ";course=${it.toInt()}" } ?: ""))
        add("destination" to texto(pontos.last()))
        for (parada in pontos.dropLast(1)) add("via" to texto(parada))
        add("alternatives" to "2")
        addAll(COMUNS)
    }

    /** O tempo atual de uma rota já pedida, a partir de [aqui]. */
    fun pedidoDeTempo(aqui: Lugar) = listOf("origin" to texto(aqui)) + COMUNS

    /** O tempo de uma rota feita no celular: vai a linha dela inteira. */
    fun corpoDaLinha(pontos: List<Lugar>): String =
        JSONObject().put("trace", JSONArray(pontos.map { JSONObject().put("lat", it.latitude).put("lng", it.longitude) })).toString()

    val COMUNS = listOf(
        "transportMode" to "car", "lang" to "pt-BR", "spans" to "names,length,dynamicSpeedInfo,speedLimit",
        "return" to "polyline,summary,turnByTurnActions,routeHandle",
    )

    private fun texto(l: Lugar) = "${"%.6f".format(java.util.Locale.ROOT, l.latitude)},${"%.6f".format(java.util.Locale.ROOT, l.longitude)}"

    /** As rotas da resposta, a mais rápida primeiro; vazia quando não há rua perto do destino. */
    fun rotas(resposta: String): List<Rota> = JSONObject(resposta).optJSONArray("routes").objetos().map(::rota).sortedBy { it.segundos }

    private fun rota(o: JSONObject): Rota {
        val pontos = mutableListOf<Lugar>()
        val curvas = mutableListOf<Curva>()
        val marcos = mutableListOf(0.0 to 0.0)
        val lentos = mutableListOf<Lento>()
        val paradas = mutableListOf<Double>()
        val limites = mutableListOf<Limite>()
        val porRua = mutableMapOf<String, Double>()
        var tempo = 0.0
        var livre = 0.0
        val trechos = o.getJSONArray("sections").objetos()
        // Cada parada fecha um trecho, e o seguinte começa no ponto em que ele acabou.
        val linhas = trechos.map { linha(it.getString("polyline")) }
        val inicios = mutableListOf<Int>()
        for (l in linhas) {
            val repete = pontos.isNotEmpty() && pontos.last() == l.first()
            inicios += if (repete) pontos.size - 1 else pontos.size
            pontos += if (repete) l.drop(1) else l
        }
        val caminho = Caminho(pontos)
        for ((n, trecho) in trechos.withIndex()) {
            fun em(ponto: Int) = caminho.ate(inicios[n] + ponto)
            val fim = em(linhas[n].size - 1)
            val resumo = trecho.getJSONObject("summary")
            livre += resumo.optDouble("baseDuration", resumo.getDouble("duration"))

            val spans = trecho.optJSONArray("spans").objetos()
            for ((i, s) in spans.withIndex()) {
                val de = em(s.getInt("offset"))
                val ate = if (i + 1 < spans.size) em(spans[i + 1].getInt("offset")) else fim
                s.optJSONArray("names").objetos().firstOrNull()?.let { porRua.merge(it.getString("value"), ate - de, Double::plus) }
                // Em metros por segundo. Abaixo de 20 km/h é engano do cadastro ou estacionamento.
                s.optDouble("speedLimit").takeIf { !it.isNaN() }?.let { (it * 3.6).roundToInt() }?.takeIf { it >= 20 }?.let { limites += Limite(de, ate, it) }
                val ritmo = s.optJSONObject("dynamicSpeedInfo") ?: continue
                Lento.de(de, ate, ritmo.optDouble("trafficSpeed"), ritmo.optDouble("baseSpeed"))?.let { lentos += it }
            }

            val passos = trecho.optJSONArray("turnByTurnActions").objetos()
            for ((i, p) in passos.withIndex()) {
                val aqui = em(p.getInt("offset"))
                curva(p, passos.getOrNull(i + 1), aqui)?.let { curvas += if (it.giro == Giro.CHEGADA && n < trechos.size - 1) it.copy(giro = Giro.PARADA) else it }
                val duracao = p.optDouble("duration", 0.0)
                tempo += duracao
                val proximo = passos.getOrNull(i + 1)?.let { em(it.getInt("offset")) } ?: fim
                if (proximo > marcos.last().first) marcos += proximo to tempo else marcos[marcos.size - 1] = marcos.last().copy(second = tempo)
            }
            if (passos.isEmpty()) {
                tempo += resumo.getDouble("duration")
                marcos += fim to tempo
            }
            if (n < trechos.size - 1) paradas += fim
        }
        return Rota(
            caminho, curvas, marcos, porRua.maxByOrNull { it.value }?.key, daHere = true, transito = true, lentos = lentos, livre = livre,
            codigo = o.optString("routeHandle").ifEmpty { null }, paradas = paradas, limites = limites,
        )
    }

    /** "Continue" e "mantenha-se" vêm em excesso: só contam quando a rua muda ou há placa de saída. */
    private fun curva(p: JSONObject, seguinte: JSONObject?, em: Double): Curva? {
        val direita = p.optString("direction") == "right"
        val rua = rua(p.optJSONObject("nextRoad"))
        fun leve() = if (direita) Giro.LEVE_DIREITA else Giro.LEVE_ESQUERDA
        val giro = when (p.getString("action")) {
            "turn" -> if (p.optString("severity") == "light") leve() else if (direita) Giro.DIREITA else Giro.ESQUERDA
            "uTurn" -> Giro.RETORNO
            "exit", "ramp", "enterHighway" -> if (p.has("direction")) leve() else return null
            "keep" -> if (p.has("signpost") || rua != null && rua != rua(p.optJSONObject("currentRoad"))) leve() else return null
            "roundaboutEnter", "roundaboutPass" -> {
                val saida = seguinte?.takeIf { it.getString("action") == "roundaboutExit" } ?: p
                return Curva(em, Giro.ROTATORIA, rua(saida.optJSONObject("nextRoad")) ?: rua, saida.optInt("exit").takeIf { it > 0 })
            }
            "arrive" -> Giro.CHEGADA
            else -> return null
        }
        return Curva(em, giro, rua.takeIf { giro != Giro.CHEGADA })
    }

    private fun rua(o: JSONObject?) = (o?.optJSONArray("name").objetos() + o?.optJSONArray("number").objetos()).firstOrNull()?.getString("value")

    fun JSONArray?.objetos(): List<JSONObject> = if (this == null) emptyList() else List(length()) { getJSONObject(it) }

    private const val LETRAS = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"

    /** A linha no formato "flexible polyline" da HERE: versão, precisão e diferenças, em base 64. */
    fun linha(texto: String): List<Lugar> {
        var i = 0
        fun numero(): Long {
            var valor = 0L
            var casa = 0
            while (true) {
                val v = LETRAS.indexOf(texto[i++])
                require(v >= 0) { "linha estragada" }
                valor = valor or ((v and 31).toLong() shl casa)
                if (v and 32 == 0) return valor
                casa += 5
            }
        }
        fun diferenca() = numero().let { if (it and 1L == 1L) (it shr 1).inv() else it shr 1 }
        require(numero() == 1L) { "versão da linha" }
        val cabeca = numero().toInt()
        val escala = Math.pow(10.0, (cabeca and 15).toDouble())
        val altura = cabeca shr 4 and 7 != 0
        var lat = 0L
        var lng = 0L
        return buildList {
            while (i < texto.length) {
                lat += diferenca()
                lng += diferenca()
                if (altura) diferenca()
                add(Lugar(lat / escala, lng / escala))
            }
        }
    }
}
